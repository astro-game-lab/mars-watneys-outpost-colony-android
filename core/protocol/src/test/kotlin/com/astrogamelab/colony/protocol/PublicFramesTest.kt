package com.astrogamelab.colony.protocol

import kotlinx.serialization.json.*
import java.util.zip.GZIPInputStream
import org.junit.Assert.*
import org.junit.Test

class PublicFramesTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private fun fixtures(): List<JsonObject> = (1..9).flatMap { n ->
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
    @Test fun all146PublicProfilesAndDeltas() {
        val fs=fixtures()
        assertEquals(146,fs.size);assertEquals(146,fs.map(::id).toSet().size)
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
    private fun preservedDice(f: JsonObject)=json.decodeFromJsonElement<PublicSnapshot>(f.getValue("snapshot")).view.lastRoll
}
