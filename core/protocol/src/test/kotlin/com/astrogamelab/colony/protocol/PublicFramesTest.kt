package com.astrogamelab.colony.protocol

import kotlinx.serialization.json.*
import java.util.zip.GZIPInputStream
import org.junit.Assert.*
import org.junit.Test

class PublicFramesTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val manifest by lazy{javaClass.getResourceAsStream("/manifest.json")!!.bufferedReader().use{json.parseToJsonElement(it.readText()).jsonObject.getValue("fixtures").jsonArray}}
    private fun fixtures(): List<JsonObject> = (1..((manifest.size+17)/18)).flatMap { n ->
        javaClass.getResourceAsStream("/public-fixtures-$n.json.gz")?.let { input ->
            GZIPInputStream(input).bufferedReader().use { json.parseToJsonElement(it.readText()).jsonArray.map { v -> v.jsonObject } }
        } ?: emptyList()
    }
    private fun id(f: JsonObject)=f.getValue("id").jsonPrimitive.content
    private fun frame(f: JsonObject,key: String)=f.getValue(key).jsonObject
    private fun render(frame: JsonObject)=frame.toString()
    private fun applied(result: FrameResult,label: String): FrameResult.Applied {
        assertTrue("$label: $result",result is FrameResult.Applied)
        return result as FrameResult.Applied
    }
    @Test fun allPublicProfilesAndDeltas() {
        val fs=fixtures()
        assertEquals(manifest.size,fs.size);assertEquals(manifest.size,fs.map(::id).toSet().size)
        assertEquals(146,manifest.count{it.jsonObject.getValue("version").jsonPrimitive.int<6})
        assertTrue("Discovery seat matrix missing",manifest.count{it.jsonObject.getValue("version").jsonPrimitive.int==6}>=28)
        assertEquals(discoveryScenarios.flatMap{s->(3..6).map{seat->"discovery-$s-$seat-variable"}}.toSet(),fs.filter{id(it).startsWith("discovery-")}.map(::id).toSet())
        for(f in fs) {
            val reducer=PublicFrameReducer(id(f))
            // Type decode explicitly here so a fixture mismatch includes a field path.
            json.decodeFromJsonElement<PublicSnapshot>(frame(f,"initial").getValue("snapshot"))
            json.decodeFromJsonElement<PublicSnapshot>(f.getValue("expected"))
            applied(reducer.accept(render(frame(f,"initial"))),"initial "+id(f))
            applied(reducer.accept(render(frame(f,"before"))),"before "+id(f))
            val after=applied(reducer.accept(render(frame(f,"delta"))),"delta "+id(f))
            val expected=f.getValue("expected").jsonObject
            assertEquals(id(f),json.decodeFromJsonElement<PublicSnapshot>(expected),after.state.publicSnapshot)
            assertEquals(id(f),expected.getValue("view"),after.state.rawView)
            assertEquals(3L,after.state.seq)
            assertEquals(FrameResult.Ignored,reducer.accept(render(frame(f,"delta"))))
            for(scene in f["scenes"]?.jsonArray.orEmpty()){
                val sc=scene.jsonObject;val r=PublicFrameReducer(id(f))
                applied(r.accept(render(frame(sc,"before"))),"before "+id(f))
                val next=applied(r.accept(render(frame(sc,"delta"))),"scene "+id(f))
                assertEquals(sc.getValue("expected").jsonObject.getValue("view"),next.state.rawView)
                assertEquals(json.decodeFromJsonElement<PublicSnapshot>(sc.getValue("expected")),next.state.publicSnapshot)
            }
        }
    }
    @Test fun publicVpCountAndLegacySnapshotCompatibility() {
        val f=fixtures().first()
        val initial=frame(f,"initial")
        val snap=initial.getValue("snapshot").jsonObject
        val v=snap.getValue("view").jsonObject
        val oldPlayers=v.getValue("players").jsonArray
        val legacy=JsonArray(oldPlayers.map{JsonObject(it.jsonObject-"vpCards")})
        fun withPlayers(players:JsonArray)=JsonObject(initial+("snapshot" to JsonObject(snap+("view" to JsonObject(v+("players" to players))))))
        val reducedOld=applied(PublicFrameReducer(id(f)).accept(render(withPlayers(legacy))),"legacy")
        assertNull(reducedOld.state.publicSnapshot!!.view.players[0].vpCards)
        val publicPlayers=JsonArray(legacy.mapIndexed{i,p->JsonObject(p.jsonObject+mapOf("vpCards" to JsonPrimitive(if(i==0)4 else 0),"points" to JsonPrimitive(if(i==0)10 else p.jsonObject.getValue("points").jsonPrimitive.int)))})
        val dto=applied(PublicFrameReducer(id(f)).accept(render(withPlayers(publicPlayers))),"public VP")
        assertEquals(4,dto.state.publicSnapshot!!.view.players[0].vpCards)
        assertEquals(10,dto.state.publicSnapshot!!.view.players[0].points)
        val invalid=JsonArray(publicPlayers.mapIndexed{i,p->if(i==0)JsonObject(p.jsonObject+("vpCards" to JsonPrimitive(11)))else p})
        assertTrue(PublicFrameReducer(id(f)).accept(render(withPlayers(invalid))) is FrameResult.Reconnect)
    }
    @Test fun wrongBasePrivatePayloadAndTerminal() {
        val f=fixtures().first()
        val reducer=PublicFrameReducer(id(f))
        val initial=frame(f,"initial")
        val delta=frame(f,"delta")
        applied(reducer.accept(render(initial)),"initial")
        val preserved=reducer.state
        assertTrue(reducer.accept(render(delta)) is FrameResult.Reconnect)
        assertEquals(preserved,reducer.state)
        val mismatched=JsonObject(initial+("matchId" to JsonPrimitive("foreign")))
        assertTrue(reducer.accept(render(mismatched)) is FrameResult.Reconnect)
        assertTrue(reducer.accept(render(JsonObject(initial+("hand" to JsonPrimitive("private"))))) is FrameResult.Reconnect)
        assertEquals(preserved,reducer.state)
        assertEquals(FrameResult.Unsupported,reducer.accept(render(JsonObject(initial+("protocol" to JsonPrimitive(2))))))
        val terminal=buildJsonObject { put("protocol",1);put("type","terminal");put("matchId",id(f));put("reason","abandoned") }
        assertTrue(reducer.accept(render(terminal)) is FrameResult.Terminal)
        assertEquals("abandoned",reducer.state.ended)
        assertEquals(FrameResult.Ignored,reducer.accept(render(initial)))
    }
    @Test fun prosperityPrivateHoldingsAndPlayerActionsRemainRejected() {
        val f=fixtures().first { id(it).startsWith("prosperity-field-survey-") }
        val initial=frame(f,"initial")
        val snap=initial.getValue("snapshot").jsonObject
        val v=snap.getValue("view").jsonObject
        val reducer=PublicFrameReducer(id(f))
        val baseline=applied(reducer.accept(render(initial)),"public survey fixture").state
        fun withView(view:JsonObject)=JsonObject(initial+mapOf(
            "seq" to JsonPrimitive(baseline.seq+1),
            "snapshot" to JsonObject(snap+("view" to view))))
        val players=v.getValue("players").jsonArray
        for(key in listOf("hand","cards","development","mySamples","held","available","spent","resources")){
            val privatePlayers=JsonArray(players.mapIndexed { i,p ->
                if(i==0)JsonObject(p.jsonObject+(key to JsonArray(emptyList())))else p })
            assertTrue("private field $key",reducer.accept(render(withView(JsonObject(v+("players" to privatePlayers))))) is FrameResult.Reconnect)
            assertEquals(baseline,reducer.state)
        }
        val actions=buildJsonArray{add(buildJsonObject{put("type","trade")})}
        assertTrue(reducer.accept(render(withView(JsonObject(v+("actions" to actions))))) is FrameResult.Reconnect)
        assertEquals(baseline,reducer.state)
    }
    @Test fun privateSeatClockNeverEntersPublicSnapshotsDeltasOrEvents() {
        val fs=fixtures()
        for(f in listOf(fs.first(),fs.first{id(it)=="discovery-grand-discovery-6-variable"})){
            val reducer=PublicFrameReducer(id(f))
            val before=frame(f,"before")
            val baseline=applied(reducer.accept(render(before)),"clean public baseline").state
            val clock=buildJsonObject {
                put("kind","mandatory");put("deadline",123456789L)
                put("remaining",12000);put("frozen",false);put("serverNow",123444789L)
            }
            val delta=frame(f,"delta")
            val snapshot=delta.getValue("snapshot").jsonObject
            val supplied= snapshot.getValue("view").jsonObject
            val full=JsonObject(before+("seq" to JsonPrimitive(baseline.seq+1)))
            val fullSnapshot=full.getValue("snapshot").jsonObject
            val fullView=fullSnapshot.getValue("view").jsonObject
            val privateEnvelope=JsonObject(full+("clock" to clock))
            val privateSnapshot=JsonObject(full+("snapshot" to JsonObject(fullSnapshot+("clock" to clock))))
            val privateFullView=JsonObject(full+("snapshot" to JsonObject(fullSnapshot+("view" to JsonObject(fullView+("clock" to JsonNull))))))
            val privateDelta=JsonObject(delta+("snapshot" to JsonObject(snapshot+("view" to JsonObject(supplied+("clock" to clock))))))
            val privateEvents=buildJsonArray { add(buildJsonObject {
                put("seq",baseline.seq+1);put("events",buildJsonArray { add(buildJsonObject {put("type","turn");put("actor",0);put("turn",1);put("clock",clock)}) })
            }) }
            val privateEventFrame=JsonObject(full+("events" to privateEvents))
            for(bad in listOf(privateEnvelope,privateSnapshot,privateFullView,privateDelta,privateEventFrame)){
                assertTrue("reject even a null or nested private clock",reducer.accept(render(bad)) is FrameResult.Reconnect)
                assertEquals(baseline,reducer.state)
            }
            val valid=applied(reducer.accept(render(delta)),"clock-free public delta remains valid")
            assertEquals(f.getValue("expected").jsonObject.getValue("view"),valid.state.rawView)
        }
    }
    @Test fun removingKeysAndReconnectSnapshot() {
        val f=fixtures().first()
        val before=frame(f,"before")
        val reducer=PublicFrameReducer(id(f))
        applied(reducer.accept(render(before)),"before")
        val snap=before.getValue("snapshot").jsonObject
        val oldView=snap.getValue("view").jsonObject
        val partial=JsonObject(snap+("view" to buildJsonObject {}))
        val delta=buildJsonObject {
            put("protocol",1);put("type","snapshot");put("matchId",id(f));put("seq",3);put("baseSeq",2)
            put("snapshot",partial);put("removed",JsonArray(listOf(JsonPrimitive("lastRoll"))));put("events",JsonArray(emptyList()))
        }
        val out=applied(reducer.accept(render(delta)),"removed")
        assertNull(out.state.publicSnapshot!!.view.lastRoll)
        assertEquals(JsonObject(oldView-"lastRoll"),out.state.rawView)
        assertEquals("Preserve last dice independently of snapshot clearing",preservedDice(before),out.state.lastDice)
        val full=JsonObject(frame(f,"before")+mapOf("seq" to JsonPrimitive(4),"resyncRequired" to JsonPrimitive(true)))
        assertTrue(applied(reducer.accept(render(full)),"resync").resync)
    }
    @Test fun discoveryNestedPrivateAndMalformedGeometryRejectedAtomically(){
        val f=fixtures().first{id(it)=="discovery-grand-discovery-6-variable"}
        val before=frame(f,"before")
        val r=PublicFrameReducer(id(f))
        applied(r.accept(render(before)),"public Discovery")
        val expected=f.getValue("expected").jsonObject;val v=expected.getValue("view").jsonObject
        val d=v.getValue("discovery").jsonObject;val dg=v.getValue("discoveryGeometry").jsonObject
        val baseline=r.state
        fun replaceView(view:JsonObject,invalid:Boolean=true):FrameResult {
            val frame=JsonObject(before+mapOf("seq" to JsonPrimitive(3),"snapshot" to JsonObject(expected+("view" to view))))
            val result=r.accept(frame.toString())
            if(invalid){assertTrue("Rejected malformed Discovery: $result",result is FrameResult.Reconnect);assertEquals(baseline,r.state)}
            return result
        }
        for(key in listOf("privateFog","mintNumbers","purchases","secretEntitlement","hiddenSite","pendingReveal")){
            replaceView(JsonObject(v+("discovery" to JsonObject(d+(key to JsonObject(emptyMap()))))))
        }
        val roverEntry=d.getValue("rovers").jsonObject.entries.first()
        val cargo=buildJsonArray{repeat(2){i->add(buildJsonObject{put("id","invalid-$i");put("kind","colonist")})}}
        val badRover=JsonObject(roverEntry.value.jsonObject+("cargo" to cargo))
        replaceView(JsonObject(v+("discovery" to JsonObject(d+("rovers" to JsonObject(d.getValue("rovers").jsonObject+(roverEntry.key to badRover)))))))
        // Opening fixture necessarily contains concealed regions. Do not
        // conditionally skip this adversarial test when a late game is fully revealed.
        val initial=frame(f,"initial").getValue("snapshot").jsonObject.getValue("view").jsonObject
        val hidden=initial.getValue("tiles").jsonArray.first{it.jsonObject.getValue("resource").jsonPrimitive.content=="unknown"}.jsonObject.getValue("id").jsonPrimitive.content
        val initialD=initial.getValue("discovery").jsonObject
        val bad=buildJsonObject{put("kind","mint");put("number",8);put("crews",JsonArray(emptyList()))}
        replaceView(JsonObject(initial+("discovery" to JsonObject(initialD+("sites" to JsonObject(initialD.getValue("sites").jsonObject+(hidden to bad)))))))
        replaceView(JsonObject(v+("discoveryGeometry" to JsonObject(dg+("secretRegionPool" to JsonArray(emptyList()))))))
        val geometry=v.getValue("geometry").jsonObject
        val badBounds=buildJsonObject{put("x",buildJsonArray{add(0)});put("y",buildJsonArray{add(0);add(1)})}
        replaceView(JsonObject(v+("geometry" to JsonObject(geometry+("bounds" to badBounds)))))
        val edgeEntry=geometry.getValue("edges").jsonObject.entries.first()
        val end=edgeEntry.value.jsonObject.getValue("ends").jsonArray.first()
        val badEdge=JsonObject(edgeEntry.value.jsonObject+("ends" to JsonArray(listOf(end,end))))
        replaceView(JsonObject(v+("geometry" to JsonObject(geometry+("edges" to JsonObject(geometry.getValue("edges").jsonObject+(edgeEntry.key to badEdge)))))))
        val tiles=v.getValue("tiles").jsonArray
        val badNumber=JsonArray(tiles.mapIndexed{i,t->if(i==0)JsonObject(t.jsonObject+("number" to JsonPrimitive(99)))else t})
        replaceView(JsonObject(v+("tiles" to badNumber)))
        val actions=buildJsonArray{add(buildJsonObject{put("type","discoveryMoveRover")})}
        replaceView(JsonObject(v+("actions" to actions)))
        val invalidProfile=JsonObject(v.getValue("config").jsonObject+("mapRevision" to JsonPrimitive(0)))
        assertEquals(FrameResult.Unsupported,replaceView(JsonObject(v+("config" to invalidProfile)),false))
        assertEquals(baseline,r.state)
        val forged=buildJsonObject{
            put("type","discoveryCapture")
            put("tile",v.getValue("tiles").jsonArray[0].jsonObject.getValue("id"))
            put("hero",0);put("participants",buildJsonArray{add(0);add(1)})
            put("rolls",buildJsonArray{
                add(buildJsonObject{put("actor",0);put("die",4);put("crew",2);put("total",6);put("secretFutureRoll",6)})
                add(buildJsonObject{put("actor",1);put("die",2);put("crew",1);put("total",3)})
            })
        }
        val batch=buildJsonObject{put("seq",3);put("events",buildJsonArray{add(forged)})}
        val forgedFrame=JsonObject(before+mapOf("seq" to JsonPrimitive(3),"snapshot" to expected,"events" to JsonArray(listOf(batch))))
        assertTrue(r.accept(forgedFrame.toString()) is FrameResult.Reconnect);assertEquals(baseline,r.state)
        applied(replaceView(v,false),"valid Discovery after malformed")
    }
    @Test fun discoveryCaptureAcceptsAutomaticHeroOnlyWithoutDice(){
        val f=fixtures().first{id(it)=="discovery-grand-discovery-6-variable"}
        val before=frame(f,"before");val expected=f.getValue("expected").jsonObject
        val tile=expected.getValue("view").jsonObject.getValue("tiles").jsonArray.first().jsonObject.getValue("id")
        val r=PublicFrameReducer(id(f));applied(r.accept(render(before)),"before capture event")
        val baseline=r.state
        fun event(participants:List<Int>,rolls:JsonArray,hero:Int=0)=buildJsonObject{
            put("type","discoveryCapture");put("tile",tile);put("hero",hero)
            put("participants",buildJsonArray{participants.forEach{add(it)}});put("rolls",rolls)
        }
        fun next(e:JsonObject)=JsonObject(before+mapOf("seq" to JsonPrimitive(3),"snapshot" to expected,
            "events" to buildJsonArray{add(buildJsonObject{put("seq",3);put("events",buildJsonArray{add(e)})})}))
        val dice=buildJsonArray{add(buildJsonObject{put("actor",0);put("die",4);put("crew",3);put("total",7)})}
        assertTrue(r.accept(render(next(event(listOf(0),dice)))) is FrameResult.Reconnect)
        assertEquals(baseline,r.state)
        assertTrue(r.accept(render(next(event(listOf(0,1),JsonArray(emptyList()))))) is FrameResult.Reconnect)
        assertEquals(baseline,r.state)
        val sole=event(listOf(0),JsonArray(emptyList()))
        val accepted=applied(r.accept(render(next(sole))),"automatic sole hero")
        assertEquals(sole,accepted.notices.single().payload)
    }
    private fun preservedDice(f: JsonObject)=json.decodeFromJsonElement<PublicSnapshot>(f.getValue("snapshot")).view.lastRoll
}
