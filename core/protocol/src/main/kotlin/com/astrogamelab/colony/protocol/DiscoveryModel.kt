package com.astrogamelab.colony.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/**
 * Engine v6 public spectator additions. These are visible pieces and published
 * annotations only, not player commands, entitlement decisions or a rule engine.
 */
@Serializable data class DiscoveryCargo(val kind:String,val id:String)
@Serializable data class DiscoveryCrew(val owner:Int,val id:String)
@Serializable data class DiscoveryRover(
    val id:String,val owner:Int,val edge:String,val cargo:List<DiscoveryCargo>,
    val remaining:Int?=null,val finished:Boolean?=null,val inTransit:Boolean?=null
)
@Serializable data class DiscoveryDepot(val owner:Int,val cargo:List<DiscoveryCargo>)
@Serializable data class DiscoverySite(
    val kind:String,val number:Int?=null,val index:Int?=null,val benefit:String?=null,
    val region:String?=null,val crews:List<DiscoveryCrew> = emptyList(),
    val meteorite:DiscoveryCargo?=null,val captured:Boolean?=null
)
@Serializable data class DiscoveryMission(
    val positions:List<Int>,val leader:Int?=null,val steps:Int,val milestones:List<Int>
)
@Serializable data class DiscoveryPirate(val owner:Int?=null,val hex:String?=null)
@Serializable data class DiscoveryBenefit(val drive:Int=0,val intelligence:List<Int> = emptyList(),val exchange:Int=0)
@Serializable data class DiscoveryMovement(val actor:Int,val selected:String?=null,val finished:List<String> = emptyList())
@Serializable data class Discovery(
    val rovers:Map<String,DiscoveryRover>,val depots:Map<String,DiscoveryDepot>,
    val sites:Map<String,DiscoverySite>,val missions:Map<String,DiscoveryMission>,
    val credits:List<Int>,val pirate:DiscoveryPirate?=null,
    val benefits:List<DiscoveryBenefit> = emptyList(),val movement:DiscoveryMovement?=null,
    val goal:Int?=null
)
@Serializable data class DiscoveryMissionControl(val tile:String,val vertices:List<String>)
@Serializable data class DiscoveryOutpost(val tile:String,val number:Int?=null)
@Serializable data class DiscoveryField(val tile:String,val index:Int)
@Serializable data class DiscoveryStation(val tile:String,val benefit:String,val index:Int?=null)
@Serializable data class DiscoveryGeometry(
    val missionControl:DiscoveryMissionControl?=null,
    val surveySites:List<SurveySite> = emptyList(),val surveyBasins:List<SurveyBasin> = emptyList(),
    val regions:Map<String,String> = emptyMap(),val pirateFrame:List<Double>?=null,val pirateExcluded:List<String> = emptyList(),
    val pirateOutposts:List<DiscoveryOutpost> = emptyList(),
    val meteoriteFields:List<DiscoveryField> = emptyList(),
    val researchStations:List<DiscoveryStation> = emptyList()
)

internal val discoveryScenarios=setOf("new-horizons","pirate-outposts","meteorite-recovery","research-partnerships","grand-discovery","martian-renaissance","survey-expedition")
internal val discoveryMissions=setOf("liberation","recovery","innovation")
internal val discoveryBenefits=setOf("drive","intelligence","exchange")
internal val discoveryCargoKinds=setOf("colonist","crew","meteorite","prototype")
internal val discoverySiteKinds=setOf("pirate-outpost","mint","meteorite-field","research-station")

internal fun validateDiscovery(v:PublicView){
    val d=requireNotNull(v.discovery);val dg=requireNotNull(v.discoveryGeometry);val g=v.geometry
    val owners=0 until v.config.seats
    val tileById=v.tiles.associateBy{it.id}
    // Geometry is a public rendering input, not a rule decision. Validate
    // every shape the native camera/painter indexes before committing a frame.
    val bounds=requireNotNull(g.bounds)
    require(bounds.x.size==2&&bounds.y.size==2&&bounds.x[0]<bounds.x[1]&&bounds.y[0]<bounds.y[1])
    require((bounds.x+bounds.y).all{it in -10000..10000})
    require(tileById.size==v.tiles.size&&g.tiles.map{it.id}.toSet().size==g.tiles.size)
    require(g.tiles.all{it.x in -10000..10000&&it.y in -10000..10000&&it.corners.distinct().size==6&&it.sides.distinct().size==6})
    require(g.vertices.values.all{it.tiles.distinct().size==it.tiles.size&&it.tiles.all{tile->tile in tileById}})
    require(g.edges.values.all{edge->
        val a=g.vertices.getValue(edge.ends[0]);val b=g.vertices.getValue(edge.ends[1])
        edge.ends.distinct().size==2&&(a.x!=b.x||a.y!=b.y)&&edge.tiles.size in 1..2&&edge.tiles.distinct().size==edge.tiles.size&&edge.tiles.all{it in tileById}
    })
    require(g.frame.values.all{position->position.size==2&&position.all{it.isFinite()&&it in -10000.0..10000.0}})
    val visibleKinds=setOf("P","M","O","F","W","B","barren","open","unknown","survey-basin","mission-control","meteorite-field","pirate-outpost","mint","research-station")
    require(v.tiles.all{it.resource in visibleKinds&&
        (it.number==null||it.number in 2..12&&it.number!=7)&&
        (it.resource !in setOf("unknown","open","pirate-outpost","mission-control","meteorite-field","research-station")||it.number==null)})
    fun visible(id:String)=tileById[id]?.resource?.let{it!="unknown"}==true
    fun id(s:String)=s.length in 1..128
    val cargoIds=mutableSetOf<String>()
    fun cargo(items:List<DiscoveryCargo>){
        require(items.size<=2&&items.fold(0){n,c->n+if(c.kind in setOf("colonist","meteorite"))2 else 1}<=2)
        for(c in items)require(c.kind in discoveryCargoKinds&&id(c.id)&&cargoIds.add(c.id))
    }
    require(d.rovers.size<=72&&d.depots.size<=72&&d.sites.size<=256)
    require(v.config.mode=="variable"&&v.config.rulesetVersion==1)
    require(v.rovers.isEmpty()) // persistent route Rovers are never mobile units
    for((key,r) in d.rovers){
        require(id(key)&&r.id==key&&r.owner in owners&&r.edge in g.edges)
        require(g.edges.getValue(r.edge).tiles.all{it in tileById})
        require(r.remaining==null||r.remaining in 0..64)
        cargo(r.cargo)
    }
    d.rovers.values.groupBy{it.edge}.values.forEach{rs->
        require(rs.count{it.inTransit!=true}<=2&&rs.count{it.inTransit==true}<=1)
    }
    for((vertex,depot) in d.depots){
        require(vertex in g.vertices&&depot.owner in owners&&v.buildings[vertex]?.let{it.owner==depot.owner&&it.kind=="depot"}==true)
        cargo(depot.cargo)
    }
    for((tile,site) in d.sites){
        require(visible(tile)&&site.kind in discoverySiteKinds&&tileById[tile]?.resource==site.kind)
        require(site.number==null||site.kind=="mint"&&site.number in (2..12)&&site.number!=7)
        if(site.kind=="mint")require(site.number!=null&&site.number==tileById[tile]?.number)
        require(site.index==null||(site.kind=="meteorite-field"||site.kind=="research-station"&&site.benefit=="intelligence")&&site.index in 1..6)
        require(site.benefit==null||site.kind=="research-station"&&site.benefit in discoveryBenefits)
        require(site.region==null||site.region in setOf("home","north","south","transit"))
        require(site.crews.size<=24&&site.crews.all{it.owner in owners&&id(it.id)&&cargoIds.add(it.id)})
        site.meteorite?.let{require(site.kind=="meteorite-field"&&it.kind=="meteorite");cargo(listOf(it))}
    }
    val expectedMissions=when(v.config.scenarioId){
        "new-horizons","survey-expedition"->emptySet()
        "pirate-outposts"->setOf("liberation")
        "meteorite-recovery"->setOf("liberation","recovery")
        "research-partnerships"->setOf("recovery","innovation")
        else->discoveryMissions
    }
    require(d.missions.keys==expectedMissions)
    require((d.pirate!=null)==(v.config.scenarioId !in setOf("new-horizons","survey-expedition")))
    require(d.goal==v.goal&&d.goal in 1..64)
    v.prosperityPhase?.let{require(v.config.scenarioId=="survey-expedition"&&it.kind=="survey-replace"&&it.actor in owners)}
    for((_,m) in d.missions){
        require(m.steps in 1..64&&m.positions.size==v.config.seats&&m.positions.all{it in 0..m.steps})
        require(m.leader==null||m.leader in owners)
        require(m.milestones.size==m.steps+1&&m.milestones.firstOrNull()==0&&m.milestones.all{it in 0..64}&&m.milestones.zipWithNext().all{(a,b)->a<=b})
        if(m.leader!=null)require(m.positions[m.leader]==m.positions.maxOrNull()&&m.positions[m.leader]>0)
    }
    require(d.credits.size==v.config.seats&&d.credits.all{it>=0})
    require(d.benefits.size==v.config.seats)
    require(d.benefits.all{it.drive in 0..2&&it.exchange in 0..2&&it.intelligence.distinct().size==it.intelligence.size&&it.intelligence.all{n->n in 4..5}})
    d.pirate?.let{require((it.owner==null&&(it.hex==null||it.hex=="frame"))||(it.owner!=null&&it.owner in owners&&it.hex?.let(::visible)==true))}
    d.movement?.let{m->
        require(m.actor in owners&&m.finished.distinct().size==m.finished.size&&m.finished.all(::id))
        require(m.selected==null||d.rovers[m.selected]?.owner==m.actor)
    }
    require(d.goal==null||d.goal in 1..64)
    dg.missionControl?.let{require(visible(it.tile)&&tileById[it.tile]?.resource=="mission-control"&&it.vertices.isNotEmpty()&&it.vertices.distinct().size==it.vertices.size&&it.vertices.all{n->n in g.tiles.first{t->t.id==it.tile}.corners})}
    require(dg.regions.keys==tileById.keys)
    require(dg.regions.all{(tile,region)->tile in tileById&&region in setOf("home","north","south","transit")})
    require(dg.pirateFrame==null||dg.pirateFrame.size==2&&dg.pirateFrame.all{it.isFinite()&&it in -10000.0..10000.0})
    require(dg.pirateExcluded.all{it in tileById})
    require(dg.pirateOutposts.all{visible(it.tile)&&d.sites[it.tile]?.kind in setOf("pirate-outpost","mint")&&it.number==d.sites[it.tile]?.number})
    require(dg.meteoriteFields.all{visible(it.tile)&&d.sites[it.tile]?.kind=="meteorite-field"&&it.index in 1..6&&it.index==d.sites[it.tile]?.index})
    require(dg.researchStations.all{visible(it.tile)&&d.sites[it.tile]?.kind=="research-station"&&it.benefit in discoveryBenefits&&it.benefit==d.sites[it.tile]?.benefit&&it.index?.let{n->n in 4..5}!=false})
    require(dg.surveySites.all{it.center.size==2&&it.center.all{n->n in -10000..10000}&&it.number in 2..12&&it.number!=7&&it.edges.size==2&&it.vertices.size==3&&it.edges.all{e->e in g.edges}&&it.vertices.all{n->n in g.vertices}})
    require(dg.surveyBasins.all{visible(it.id)&&it.numbers.all{n->n in 2..12}})
    v.players.forEach{p->
        val expected=d.missions.mapValues{(_,m)->m.milestones[m.positions[p.id]]+if(m.leader==p.id)1 else 0}
        require(p.missionVP==expected)
    }
}


/** New committed public events have bounded scalar fields and explicit nested
 * roll fields; a historical Rover may since have become a Habitat, so only
 * public identity/geometry shape is validated, not current action legality. */
internal fun validateDiscoveryEvent(v:PublicView,type:String,p:JsonObject){
    val owners=0 until v.config.seats
    fun num(o:JsonObject,key:String)=o.getValue(key).jsonPrimitive.takeUnless{it.isString}?.int?:error("Invalid event number")
    fun str(o:JsonObject,key:String)=o.getValue(key).jsonPrimitive.takeIf{it.isString}?.content?:error("Invalid event label")
    fun actor(o:JsonObject,key:String="actor")=num(o,key).also{require(it in owners)}
    fun tile(key:String="tile"){require(str(p,key) in v.tiles.map{it.id})}
    when(type){
        "discoveryReveal"->{actor(p);tile();require(str(p,"resource") in setOf("P","M","O","F","W","B","open","pirate-outpost","meteorite-field","research-station","mint"))}
        "discoveryCapture"->{
            tile();val hero=actor(p,"hero")
            val participants=p.getValue("participants").jsonArray.map{it.jsonPrimitive.takeUnless{x->x.isString}?.int?:error("Invalid participant")}
            require(participants.isNotEmpty()&&participants.distinct().size==participants.size&&participants.all{it in owners}&&hero in participants)
            val rolls=p.getValue("rolls").jsonArray;require(rolls.size<=1024)
            // An unopposed contributor is automatically the capture hero.
            // A public event must not invent dice for that case, or omit
            // the actual committed rolls when several contributors compete.
            if(participants.size==1)require(rolls.isEmpty())else require(rolls.size>=participants.size)
            val rolledActors=mutableSetOf<Int>()
            rolls.forEach{element->
                val row=element.jsonObject;require(row.keys==setOf("actor","die","crew","total"))
                val rolledActor=actor(row);require(rolledActor in participants);rolledActors+=rolledActor
                val die=num(row,"die");val crew=num(row,"crew");require(die in 1..6&&crew in 1..3&&num(row,"total")==die+crew)
            }
            if(participants.size>1)require(rolledActors==participants.toSet())
        }
        "discoverySearch"->{actor(p);require(num(p,"die") in 1..6);if(p["tile"]!=JsonNull)tile()}
        "discoveryChase"->{actor(p);require(str(p,"rover").length in 1..128&&num(p,"die") in 1..6);p.getValue("success").jsonPrimitive.boolean}
        "discoveryDelivery"->{actor(p);require(str(p,"mission") in setOf("recovery","innovation"))}
        "discoveryFound"->{actor(p);require(str(p,"vertex") in v.geometry.vertices)}
    }
}
