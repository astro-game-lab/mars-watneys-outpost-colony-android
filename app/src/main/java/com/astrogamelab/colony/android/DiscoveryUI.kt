package com.astrogamelab.colony.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.astrogamelab.colony.protocol.*
import com.astrogamelab.colony.render.*

private fun label(kind:String)=kind.split("-").joinToString(" "){it.replaceFirstChar{c->c.uppercase()}}
private val benefitDescriptions=mapOf("drive" to "Drive Upgrade · +1 Rover movement point","intelligence" to "Pirate Intelligence · Improved chance to chase away the Space Pirate","exchange" to "Exchange License · One additional resource-to-Credits exchange")

/** Public mission progress is displayed in player-colour lanes only.
 * No private moves, player names, numeric scale, VP column or leader marker. */
@Composable internal fun DiscoveryMissionTracks(v:PublicView,sprites:Sprites){
    val d=v.discovery?:return
    val titles=listOf(Triple("liberation","pirate-outpost",Color(0xfff3c782)),Triple("recovery","meteorite",Color(0xff9ed9f0)),Triple("innovation","prototype",Color(0xffa5ddb3)))
    for((key,art,ink) in titles){
        val mission=d.missions[key]?:continue
        Column(Modifier.fillMaxWidth().testTag("mission-track-$key").background(Color(0xff182a35),RoundedCornerShape(ui(9))).border(ui(1),Color(0xff9b815f),RoundedCornerShape(ui(9))).padding(ui(8))){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(7))){
                val bitmap=remember(art){sprites.get("discovery/$art.png")?.asImageBitmap()}
                if(bitmap!=null)Image(bitmap,null,Modifier.size(ui(23)))
                TextLine(label(key),14,true,color=ink)
            }
            Spacer(Modifier.height(ui(4)))
            mission.positions.forEachIndexed{i,pos->
                val lane=missionLane(pos,mission.steps)
                val color=Color(ownerColor(v,i))
                Canvas(Modifier.fillMaxWidth().height(ui(15)).testTag("mission-lane-$key-$i").semantics { contentDescription="$pos of ${mission.steps} completed" }){
                    val sx=size.width/252f;val sy=size.height/15f
                    fun at(p:Point)=Offset(p.x.toFloat()*sx,p.y.toFloat()*sy)
                    fun stroke(v:Float)=v*sy
                    drawLine(Color(0xff4d616b),at(lane.start),at(lane.end),stroke(2f))
                    if(pos>0)drawLine(color,at(lane.start),at(lane.progress),stroke(2.6f))
                    lane.ticks.forEachIndexed{tick,p->
                        val mid=at(p)
                        drawLine(if(tick<pos)Color(0xffa2acb0)else Color(0xff79878e),mid-Offset(0f,2.5f*sy),mid+Offset(0f,2.5f*sy),stroke(.8f))
                    }
                    drawCircle(color,stroke(4.7f),at(lane.start))
                    if(lane.complete){
                        drawCircle(color,stroke(4.7f),at(lane.end))
                        drawCircle(Color(0xfff5e5d7),stroke(4.7f),at(lane.end),style=Stroke(stroke(1f)))
                    }
                }
            }
        }
    }
}

/** Touch inspection uses the exact same public layout as painting, with
 * topmost stacked cargo tested first. Nothing can become a player action. */
internal fun inspectDiscovery(s:PublicSnapshot,w:WorldGeometry,p:Point):String?{
    val d=s.view.discovery?:return null
    val pieces=w.discoveryPieces()
    fun cargoInfo(c:VisibleCargo,owner:Int,holder:String)=countLabel(c.quantity,label(c.kind),if(c.kind=="crew")"Crew" else label(c.kind)+"s")+" · $holder · "+s.names[owner]
    for(depot in pieces.depots.asReversed())for(c in depot.cargo.asReversed())if(c.at.distance(p)<c.radius)return cargoInfo(c,depot.depot.owner,"Depot")
    for(rover in pieces.rovers.asReversed())for(c in rover.cargo.asReversed())if(c.at.distance(p)<c.radius)return cargoInfo(c,rover.rover.owner,"Rover")
    for(rover in pieces.rovers.asReversed())if(rover.at.distance(p)<EXPEDITION_ROVER_RADIUS)return "Rover · "+s.names[rover.rover.owner]+if(rover.rover.inTransit==true)" · In transit" else ""
    for(depot in pieces.depots)if(depot.at.distance(p)<EXPEDITION_DEPOT_RADIUS)return "Depot · "+s.names[depot.depot.owner]
    if(w.discoveryPiratePosition()?.distance(p)?.let{it<EXPEDITION_PIRATE_RADIUS}==true)return "Space Pirate"+(d.pirate?.owner?.let{" · "+s.names[it]}?:"")
    for(tile in s.view.tiles){
        val site=w.discoverySite(tile.id)?:continue;val center=w.tile(tile.id)
        if(site.kind=="research-station"&&p.distance(center+Point(54.0,-30.6))<14.4)return benefitDescriptions[site.benefit]
        if(site.kind=="meteorite-field"&&site.meteorite!=null&&p.distance(center+Point(33.0,31.0))<14.25)return "Meteorite · Collect with an adjacent empty Rover."
        for((crew,at) in w.discoverySiteCrewPositions(tile.id,site).asReversed())if(p.distance(at)<12.0){
            val n=site.crews.count{it.owner==crew.owner}
            return countLabel(n,"Crew","Crew")+" · "+s.names[crew.owner]+" · "+when(site.kind){"research-station"->"Assigned";"mint"->"Awaiting recovery";else->"Committed"}
        }
        if(p.distance(center)<45.0)return when(site.kind){
            "pirate-outpost"->"Pirate Outpost · Deploy Crew from an adjacent Rover. Capture with three committed Crew."
            "mint"->"Mint · Produces 2 Credits per adjacent building"+((site.number?:tile.number)?.let{" on $it"}?:"")+"."
            "meteorite-field"->"Meteorite Field · "+(site.index?.let{"Search roll $it."}?:"Meteorite search site.")
            "research-station"->"Research Station · "+(benefitDescriptions[site.benefit]?:"Assign Crew for a benefit.")
            "mission-control"->"Mission Control · Deliver Meteorites and Prototypes from an eligible adjacent Rover."
            else->label(site.kind)
        }
    }
    for(site in s.view.discoveryGeometry?.surveySites.orEmpty())if(w.surveyPoint(site).distance(p)<45)return "Survey Site · ${site.number} produces Samples"
    for(b in s.view.discoveryGeometry?.surveyBasins.orEmpty())if(w.tile(b.id).distance(p)<35)return "Survey Basin · Samples on "+b.numbers.joinToString(", ")
    return null
}
