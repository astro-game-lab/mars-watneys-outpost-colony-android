package com.astrogamelab.colony.android

import com.astrogamelab.colony.protocol.*
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class CountLabelsTest {
    private fun snapshot(n:Int):PublicSnapshot {
        val player=PublicPlayer(0,n,Inventory(road=15-n,habitat=5-n,base=4-n,rover=15-n),
            played=List(n){"guardian"},vpCards=n)
        val guardians=(0 until n).associate{"edge-$it" to Guardian(0,1,true)}
        val view=PublicView(
            version=5,revision=1,config=GameConfig(3,"fixed",gameType="prosperity",scenarioId="badlands-cargo"),
            phase="action",active=0,turn=1,geometry=Geometry(emptyList(),emptyMap(),emptyMap()),
            tiles=emptyList(),stations=emptyList(),roads=emptyMap(),buildings=emptyMap(),
            players=listOf(player),supplyPods=SupplyPods(emptyList(),listOf(n)),
            encounters=Encounters(emptyList(),listOf(n),listOf(false)),
            creditStatus=CreditStatus(listOf(n),listOf(null)),
            prosperityGeometry=ProsperityGeometry(bridgeSites=listOf("bridge")),
            bridges=(0 until n).associate{"bridge-$it" to 0},
            invasion=Invasion(emptyMap(),guardians,listOf(n)),
            freight=Freight(listOf(FreightHauler(0,level=1,movement=n,delivered=n,deliveryReward=n)),emptyList()))
        return PublicSnapshot(view,listOf("Atlas123"),emptyList())
    }

    @Test fun countGrammarRegularAndIrregular(){
        val nouns=mapOf("VP card" to "VP cards","Habitat" to "Habitats","Outpost" to "Outposts",
            "Road" to "Roads","Rover" to "Rovers","Guardian" to "Guardians","Credit" to "Credits",
            "Bridge" to "Bridges","Marauder" to "Marauders","delivery" to "deliveries",
            "occupied hex" to "occupied hexes","Credential" to "Credentials","defence" to "defences",
            "seat" to "seats","PLAYER" to "PLAYERS","Data" to "Data","Money" to "Money")
        for((singular,plural) in nouns)for(n in listOf(-2,-1,0,1,2)){
            assertEquals("$n "+(if(n==1||n==-1)singular else plural),countLabel(n,singular,plural))
        }
    }

    @Test fun publicPlayerPanelUsesCountGrammar(){
        val nouns=mapOf("VP card" to "VP cards","Habitat" to "Habitats","Outpost" to "Outposts",
            "Road" to "Roads","Rover" to "Rovers","Guardian" to "Guardians",
            "secured Supply Pod" to "secured Supply Pods","Sentinel cleared" to "Sentinels cleared",
            "Credit" to "Credits","Bridge" to "Bridges","Captured Marauder" to "Captured Marauders",
            "deployed Guardian" to "deployed Guardians")
        for(n in 0..2){
            val details=playerDetails(snapshot(n),0).split(" · ")
            for((singular,plural) in nouns)assertTrue(details.toString(), ("$n "+(if(n==1)singular else plural)) in details)
            assertTrue(details.toString(),("$n "+(if(n==1)"delivery" else "deliveries")) in details)
        }
    }

    @Test fun publicEventMessagesUseCountGrammar(){
        val sample=snapshot(1)
        fun event(type:String,key:String,n:Int)=eventText(PublicEvent(EventId(1,0),type,
            buildJsonObject{put("actor",0);put("id",0);put(key,n)}),sample)
        for(n in 0..2){
            assertEquals("Atlas123 captured "+countLabel(n,"Marauder"),event("capture","change",n))
            assertEquals("Marauders · "+countLabel(n,"occupied hex","occupied hexes"),event("invasion","occupied",n))
            assertEquals("Atlas123 · "+(if(n>0)"+" else "")+countLabel(n,"Credit"),event("credits","change",n))
        }
        assertEquals("Atlas123 · -1 Credit",event("credits","change",-1))
        assertEquals("Atlas123 · Pirate Outpost encounter · 1 Rover lost",event("outpostBattle","lost",1))
        assertEquals("Atlas123 · Pirate Outpost encounter · 2 Rovers lost",event("outpostBattle","lost",2))
    }
    @Test fun soleDiscoveryCaptureAnnouncesAutomaticHeroWithoutFabricatedDice(){
        val payload=buildJsonObject{
            put("tile","t3,1");put("hero",0);put("participants",buildJsonArray{add(0)})
            put("rolls",buildJsonArray{})
        }
        val notice=eventText(PublicEvent(EventId(3,0),"discoveryCapture",payload),snapshot(1))
        assertEquals("Pirate Outpost captured · Atlas123 is the automatic hero and earns the capture reward",notice)
        assertFalse(notice.contains(" + "))
    }

    @Test fun discoveryRevealUsesCanonicalTerrainAndFacilityNames(){
        val labels=mapOf("open" to "Open terrain","B" to "Barren ground",
            "P" to "Solar plains","M" to "Mineral deposits","O" to "Atmospheric processing zones",
            "F" to "Agricultural zones","W" to "Ice fields","pirate-outpost" to "Pirate Outpost",
            "meteorite-field" to "Meteorite Field","research-station" to "Research Station")
        for((resource,label) in labels){
            val payload=buildJsonObject{put("actor",0);put("tile","t3,1");put("resource",resource)}
            assertEquals("Atlas123 discovered $label",eventText(PublicEvent(EventId(1,0),"discoveryReveal",payload),snapshot(1)))
        }
    }

}
