package com.astrogamelab.colony.protocol

import kotlinx.serialization.json.*

/** Public-only protocol. A frame either commits atomically or leaves previous state intact. */
private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; isLenient = false; coerceInputValues = false }
// Legacy envelope remains additive. New v6 projection subtrees are strict
// to fail closed if a server accidentally includes unknown nested private fields.
private val strictDiscoveryJson=Json { ignoreUnknownKeys=false; explicitNulls=false; isLenient=false }
private const val MAX_FRAME = 2 * 1024 * 1024
private const val MAX_SEQ = 9_007_199_254_740_991L
private val excluded = setOf("hand","cards","resources","basic","commodities","development","held","layout","seed","initial","log","fog","deck","deckSize","available","owed","offer","lastTrade","progressChoice","choice","effect","privateIds","targets","rewardCards","stationBag","known","pendingPort","retreat","contract","token","proof","email","memory","mySamples","pool","pools","spent","hands","deckDiscard","prosperityFlow","replacedTurn","attempted","clock")
private val eventFields = mapOf(
    "dice" to setOf("roll"), "award" to setOf("award"), "turn" to setOf("actor","turn"),
    "structure" to setOf("actor","kind","vertex"), "route" to setOf("actor","kind","edge"),
    "outpostLost" to setOf("actor"), "trade" to setOf("actor","partner"),
    "project" to setOf("actor","id","level"), "research" to setOf("actor","change"),
    "outpostBattle" to setOf("id","die","power","lost"), "convoy" to setOf("power","safe","results"),
    "podSecured" to setOf("actor","count"), "pipelineCredit" to setOf("actor","change"),
    "pipelineComplete" to emptySet(), "encounterCleared" to setOf("actor","count"),
    "outbreak" to setOf("deployed","cleared"),
    "contamination" to setOf("actor"), "credits" to setOf("actor","change"),
    "carrier" to setOf("actor","edge"),"invasion" to setOf("occupied"),"capture" to setOf("actor","change"),
    "discoveryReveal" to setOf("actor","tile","resource"),"discoveryCapture" to setOf("tile","participants","hero","rolls"),
    "discoverySearch" to setOf("actor","die","tile"),"discoveryChase" to setOf("actor","rover","die","success"),
    "discoveryDelivery" to setOf("actor","mission"),"discoveryFound" to setOf("actor","vertex"),
    "haulerUpgrade" to setOf("actor","level"),"cargoDelivery" to setOf("actor","count"), "finished" to setOf("winner","winners")
)
private val frontier = setOf("beyond-the-outpost","territories","into-the-unknown","across-the-barrens","lost-expedition","science-exchange","pirate-territory","great-projects","uncharted-lands","sentinel-outbreak")
private val dominion = setOf("beyond-the-outpost","across-the-barrens","uncharted-lands","lost-expedition","science-exchange","salvage-fields","deep-frontier","dwindling-reserves","water-lifeline","forbidden-zone")

private val prosperity = setOf("field-survey","canyons","trade-routes","marauder-invasion","freight","marauder-siege","economic-supremacy","badlands-cargo","territorial-trade","canyon-defense")

data class EventId(val seq: Long, val index: Int)
data class PublicEvent(val id: EventId, val type: String, val payload: JsonObject)
data class FrameState(
    val matchId: String,
    val seq: Long = -1,
    val publicSnapshot: PublicSnapshot? = null,
    internal val rawView: JsonObject? = null,
    val lastDice: Roll? = null,
    val ended: String? = null
)
sealed interface FrameResult {
    data class Welcome(val name: String) : FrameResult
    data class Applied(val state: FrameState, val notices: List<PublicEvent>, val resync: Boolean) : FrameResult
    data class Terminal(val state: FrameState) : FrameResult
    data object Ignored : FrameResult
    data class Reconnect(val reason: String, val requestFull: Boolean = true) : FrameResult
    data object Unsupported : FrameResult
}
class PublicFrameReducer(private val matchId: String) {
    init { require(matchId.isNotBlank() && matchId.length <= 160) }
    var state: FrameState = FrameState(matchId)
        private set

    /** On an invalid delta reconnect with a new admission and a full snapshot (since=0). */
    fun accept(text: String): FrameResult {
        if(text.length > MAX_FRAME || text.toByteArray(Charsets.UTF_8).size > MAX_FRAME) return FrameResult.Reconnect("Frame exceeds bound")
        return try {
            val frame = json.parseToJsonElement(text).jsonObject
            audit(frame)
            val protocol = frame.requiredLong("protocol")
            if(protocol != 1L) return FrameResult.Unsupported
            if(frame.requiredString("matchId") != matchId) return FrameResult.Reconnect("Unexpected match")
            when(frame.requiredString("type")) {
                "welcome" -> {
                    frame.requiredSequence("seq")
                    FrameResult.Welcome(frame.requiredString("name").also { require(it.length in 1..64) })
                }
                "terminal" -> {
                    if(state.ended != null) return FrameResult.Ignored
                    val reason = frame.requiredString("reason")
                    require(reason == "abandoned")
                    val terminal = state.copy(ended = reason)
                    state = terminal
                    FrameResult.Terminal(terminal)
                }
                "snapshot" -> merge(frame)
                else -> FrameResult.Reconnect("Unknown frame kind")
            }
        } catch (_: UnsupportedProfile) { FrameResult.Unsupported }
          catch (_: Exception) { FrameResult.Reconnect("Invalid public frame") }
    }

    private fun merge(frame: JsonObject): FrameResult {
        val seq = frame.requiredSequence("seq")
        val resync = frame["resyncRequired"]?.jsonPrimitive?.booleanOrNull ?: false
        if(state.ended != null) return FrameResult.Ignored
        if(seq < state.seq) return FrameResult.Ignored
        val snapshot = frame["snapshot"]!!.jsonObject
        val suppliedView = snapshot["view"]!!.jsonObject
        val delta = frame["baseSeq"]
        if(delta != null && seq == state.seq) return FrameResult.Ignored
        val raw = if(delta != null) {
            if(frame.requiredSequence("baseSeq") != state.seq || state.rawView == null || resync)
                return FrameResult.Reconnect("Missing delta base")
            val merged = state.rawView!!.toMutableMap()
            merged.putAll(suppliedView)
            val removed = frame["removed"]?.jsonArray ?: JsonArray(emptyList())
            for(key in removed) {
                val name = key.jsonPrimitive.content
                require(name.length <= 128 && name !in suppliedView)
                merged.remove(name)
            }
            JsonObject(merged)
        } else {
            require(frame["removed"] == null || frame["removed"]!!.jsonArray.isEmpty())
            suppliedView
        }
        val decoded = json.decodeFromJsonElement<PublicSnapshot>(JsonObject(snapshot + ("view" to raw)))
        // Compatibility checks run before committing any field.
        validate(decoded)
        if(decoded.view.version==6){
            strictDiscoveryJson.decodeFromJsonElement<Discovery>(raw.getValue("discovery"))
            strictDiscoveryJson.decodeFromJsonElement<DiscoveryGeometry>(raw.getValue("discoveryGeometry"))
        }
        val notices = mutableListOf<PublicEvent>()
        var previous = -1L
        val batches = frame["events"]?.jsonArray ?: JsonArray(emptyList())
        if(resync) require(batches.isEmpty())
        for(entry in batches) {
            val batch = entry.jsonObject
            val eventSeq = batch.requiredSequence("seq")
            require(eventSeq > previous && eventSeq <= seq)
            previous = eventSeq
            for((index,event) in batch["events"]!!.jsonArray.withIndex()) {
                val payload = event.jsonObject
                val type = payload.requiredString("type")
                val allowed = eventFields[type]
                if(type.startsWith("discovery")&&allowed!=null){
                    require(decoded.view.version==6&&payload.keys.all{it=="type"||it in allowed})
                    validateDiscoveryEvent(decoded.view,type,payload)
                }
                if(eventSeq > state.seq && !resync && allowed != null && notices.size < 1024)
                    notices += PublicEvent(EventId(eventSeq,index),type,JsonObject(payload.filterKeys { it == "type" || it in allowed }))
            }
        }
        var lastDice = state.lastDice
        for(event in notices) if(event.type == "dice") {
            val roll = event.payload["roll"]?.let { json.decodeFromJsonElement<Roll>(it) }
            if(roll != null) lastDice = roll
        }
        val current = decoded.view.lastRoll
        if(current != null && (lastDice == null || (current.revision ?: -1L) >= (lastDice.revision ?: -1L))) lastDice = current
        val next = FrameState(matchId,seq,decoded,raw,lastDice,decoded.closed ?: if(decoded.view.phase == "finished") "finished" else null)
        state = next
        return FrameResult.Applied(next,notices,resync)
    }
}

private class UnsupportedProfile : RuntimeException()
private fun JsonObject.requiredLong(k: String): Long = get(k)?.jsonPrimitive?.takeUnless { it.isString }?.longOrNull ?: error("Invalid number")
private fun JsonObject.requiredSequence(k: String): Long = requiredLong(k).also { require(it in 0..MAX_SEQ) }
private fun JsonObject.requiredString(k: String): String = get(k)?.jsonPrimitive?.takeIf { it.isString }?.content ?: error("Invalid string")
private fun audit(value: JsonElement, depth: Int = 0) {
    require(depth <= 40)
    when(value) {
        is JsonObject -> value.forEach { (key,child) -> require(key !in excluded); audit(child,depth+1) }
        is JsonArray -> value.forEach { audit(it,depth+1) }
        else -> Unit
    }
}
private fun validate(s: PublicSnapshot) {
    val v=s.view; val c=v.config; val g=v.geometry
    if(v.version !in 1..6 || c.rulesetVersion?.let { it != 1 } == true ||
        when(c.gameType) {
            "base" -> v.version != 1 || c.scenarioId != null
            "ascendancy" -> v.version != 3 || c.scenarioId != null
            "frontier" -> c.scenarioId !in frontier || v.version != if(c.scenarioId == "sentinel-outbreak") 4 else 2
            "dominion" -> v.version != 4 || c.scenarioId !in dominion
            "prosperity" -> v.version != 5 || c.scenarioId !in prosperity || c.mapRevision != (if(c.scenarioId=="field-survey")2027 else 2026)
            "discovery" -> v.version != 6 || c.scenarioId !in discoveryScenarios || c.mapRevision != 2027 || c.rulesetVersion!=1 || c.mode!="variable" || c.profileId!="discovery/${c.scenarioId}/${c.seats}/${c.mode}/v1"
            else -> true
        }) throw UnsupportedProfile()
    require(c.seats in 3..6 && c.mode in setOf("fixed","variable"))
    require(v.revision in 0..MAX_SEQ && v.turn>=0 && v.active in 0 until c.seats)
    require(v.actions.isEmpty() && v.players.map { it.id } == (0 until c.seats).toList())
    require(v.players.all { p -> p.vpCards?.let { it in 0..(if(v.version==5) 64 else p.points) } ?: true })
    require(s.names.size==c.seats && s.names.all { it.length in 1..64 } && s.bots.distinct().size == s.bots.size && s.bots.all { it in 0 until c.seats })
    require(c.assignment?.colors?.let { it.size==c.seats && it.distinct().size==it.size && it.all { n -> n in 0..5 } } ?: true)
    require(v.tiles.map { it.id }.toSet() == g.tiles.map { it.id }.toSet() && v.tiles.size == g.tiles.size && v.tiles.size in 1..256)
    require(v.tiles.all { it.resource != "unknown" || it.number == null })
    require(g.vertices.size in 1..1536 && g.edges.size in 1..1536)
    require(g.vertices.all { (id,p) -> id == p.id && p.x in -10000..10000 && p.y in -10000..10000 })
    require(g.edges.all { (id,e) -> id == e.id && e.ends.size == 2 && e.ends.all { it in g.vertices } })
    require(g.tiles.all { it.corners.size==6 && it.sides.size==6 && it.corners.all { id -> id in g.vertices } && it.sides.all { id -> id in g.edges } })
    require(v.stations.all { it.edge in g.edges })
    require(v.roads.keys.all { it in g.edges } && v.rovers.keys.all { it in g.edges } && v.buildings.keys.all { it in g.vertices } && v.units.keys.all { it in g.vertices })
    require(v.roads.values.all { it in 0 until c.seats } && v.rovers.values.all { it in 0 until c.seats })
    require(v.buildings.values.all { it.owner == null || it.owner in 0 until c.seats } && v.units.values.all { it.owner in 0 until c.seats && it.rank in 1..3 })
    if(v.version==5) {
        val pg=requireNotNull(v.prosperityGeometry);val tiles=v.tiles.map{it.id}.toSet();val owners=0 until c.seats
        require(pg.surveySites.all{it.number in 2..12 && it.center.size==2 && it.edges.size==2 && it.vertices.size==3 && it.edges.all{e->e in g.edges} && it.vertices.all{n->n in g.vertices}})
        require(pg.surveyBasins.all{it.id in tiles && it.numbers.all{n->n in 2..12}})
        require(pg.canyonPaths.all{path->path.all{it in tiles}} && pg.bridgeSites.all{it in g.edges})
        require(pg.extraRolls.all{(t,ns)->t in tiles && ns.all{it in 2..12}})
        require(pg.logisticsHubs.all{it in tiles} && pg.guardianPosts.all{it in tiles} && pg.occupationSites.all{it in tiles})
        require(pg.carrierOrigins.all{it.edge in g.edges && it.from in g.vertices && it.to in g.vertices && it.hub in tiles})
        require(pg.blockedVertices.all{it in g.vertices} && pg.facilitySites.all{(t,f)->t in tiles && f.center in g.vertices && f.spokes.all{it in g.vertices}})
        require(v.bridges.all{(e,n)->e in pg.bridgeSites && n in owners && v.roads[e]==n})
        v.prosperityPhase?.let{require(it.actor in owners && it.turn?.let{n->n>=0}==true && it.id?.matches(Regex("prosperity-[0-9]+"))==true)}
        v.survey?.let{require((it.contaminatedHolder==null || it.contaminatedHolder in owners) && it.winTargets.size==c.seats)}
        v.creditStatus?.let{require(it.balances.size==c.seats && it.balances.all{n->n>=0} && it.wealth.size==c.seats)}
        v.carriers?.let{require(it.supply>=0 && it.pieces.all{p->p.edge in g.edges && p.from in g.vertices && p.to in g.vertices})}
        v.invasion?.let{require(it.occupation.all{(t,n)->t in tiles && n>=0} && it.captured.size==c.seats && it.captured.all{n->n>=0} && it.guardians.all{(e,u)->e in g.edges && u.owner in owners && u.rank in 1..3})}
        v.freight?.let{require(it.haulers.map{h->h.owner}==owners.toList() && it.haulers.all{h->(h.position==null || h.position in g.vertices) && h.level in 1..5 && h.movement>=0 && h.delivered>=0} && it.obstacles.all{o->o.edge in g.edges})}
    }
    if(v.version==6)validateDiscovery(v) else require(v.discovery==null&&v.discoveryGeometry==null)
    require(s.closed==null || s.closed=="finished")
}
