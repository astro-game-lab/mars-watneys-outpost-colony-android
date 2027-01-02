package com.astrogamelab.colony.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.astrogamelab.colony.protocol.*
import com.astrogamelab.colony.render.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import kotlin.math.min

private val phases=mapOf("roll" to "Waiting to roll","action" to "Build, play cards or trade","initialHabitat" to "Placing starting Habitat","initialRoad" to "Placing starting route","start" to "Opening dice","discard" to "Resolving discard choices","trade" to "Trading","pirate" to "Moving the Space Pirate","finished" to "Game complete","movement" to "Move Rovers","discoveryPirate" to "Moving the Space Pirate","initialDepot" to "Placing starting Depot","initialRover" to "Placing starting Rover")
private val projects=listOf("Radiation Shield","Terrain Bridge","Crew Centre","Logistics Terminal","Command Centre","Navigation Beacon","Research Archive")
internal fun countLabel(n:Int,singular:String,plural:String=singular+"s")="$n "+if(n==1||n==-1)singular else plural
internal fun marauderCount(n:Int)=countLabel(n,"Marauder")
private fun pretty(s:String)=s.replace("-"," ").replaceFirstChar{it.uppercase()}
internal fun playerDetails(s:PublicSnapshot,id:Int):String{
    val v=s.view;val p=v.players[id];val i=p.inventory
    if(v.discovery!=null)return discoveryPlayerDetails(s,id)
    val parts=mutableListOf(s.names[id],"${p.points} VP",countLabel(5-(i.habitat?:5)-(if((v.fleet?.lanes?.getOrNull(id)?.lairs?:0)>0)1 else 0),"Habitat"),countLabel((if(v.config.scenarioId=="dwindling-reserves"&&v.config.gameType=="dominion")8 else 4)-(i.base?:4),"Outpost"),countLabel(15-(i.road?:15),"Road"))
    p.vpCards?.let{parts.add(2,countLabel(it,"VP card"))}
    if(v.version==2||v.version==4||v.config.scenarioId in setOf("badlands-cargo","territorial-trade"))parts+=countLabel(15-(i.rover?:15),"Rover")
    p.tracks?.let{parts+=listOf("Research ${it.research}","Commerce ${it.commerce}","Security ${it.security}","${p.defender?:0} defence VP",countLabel(v.units.values.count{u->u.owner==id},"Guardian"))}
    if(p.tracks==null)parts+=countLabel(p.played.size,"Guardian")
    v.progress?.getOrNull(id)?.awards?.takeIf{it.isNotEmpty()}?.let{parts+=it.joinToString(" "){a->pretty(a)}}
    v.projects?.getOrNull(id)?.let{parts+="${projects.getOrElse(it.id){"Project"}} level ${it.level}"}
    v.fleet?.lanes?.getOrNull(id)?.let{parts+="${it.armour.size} Armoured · "+countLabel(it.lairs,"defence","defences")}
    v.expedition?.let{parts+="${it.points[id]} reward VP"}
    v.research?.let{parts+="${it.data[id]} Research data"}
    v.supplyPods?.let{parts+=countLabel(it.secured[id],"secured Supply Pod")}
    v.encounters?.let{parts+=countLabel(it.counts[id],"Sentinel")+" cleared"}
    v.pipeline?.let{parts+="${it.credits[id]} pipeline VP"}
    v.creditStatus?.let{parts+=countLabel(it.balances[id],"Credit")+(it.wealth[id]?.let{status->" · $status"}?:"")}
    v.survey?.takeIf{it.contaminatedHolder==id}?.let{parts+="Contaminated Sample · target ${it.winTargets[id]} VP"}
    if(v.prosperityGeometry?.bridgeSites?.isNotEmpty()==true)parts+=countLabel(v.bridges.values.count{it==id},"Bridge")
    v.invasion?.let{parts+=countLabel(it.captured[id],"Captured Marauder");parts+=countLabel(it.guardians.values.count{u->u.owner==id},"deployed Guardian")}
    v.freight?.haulers?.getOrNull(id)?.let{parts+="Hauler level ${it.level} · "+countLabel(it.delivered,"delivery","deliveries")}
    if(v.route==id)parts+=if(v.version==1||v.version==3)"Longest Road" else "Longest route"
    if(v.army==id)parts+="Largest Army"
    return parts.joinToString(" · ")
}
private fun discoveryPlayerDetails(s:PublicSnapshot,id:Int):String{
    val v=s.view;val d=requireNotNull(v.discovery);val p=v.players[id]
    val owned=v.buildings.values.filter{it.owner==id}
    val rovers=d.rovers.values.filter{it.owner==id};val depots=d.depots.values.filter{it.owner==id}
    val parts=mutableListOf(s.names[id],"${p.points} VP",countLabel(owned.count{it.kind=="habitat"},"Habitat"),countLabel(depots.size,"Depot"),countLabel(v.roads.values.count{it==id},"Road"),countLabel(rovers.size,"Rover"),countLabel(d.credits[id],"Credit"))
    if(p.tracks!=null){
        parts+=countLabel(owned.count{it.kind=="base"},"Outpost")
        parts+=countLabel(v.units.values.count{it.owner==id},"Guardian")
        p.tracks?.let{parts+=listOf("Research ${it.research}","Commerce ${it.commerce}","Security ${it.security}","${p.defender?:0} defence VP")}
    }
    p.vpCards?.takeIf{it>0}?.let{parts+=countLabel(it,"VP card")}
    val cargo=rovers.flatMap{it.cargo}+depots.flatMap{it.cargo}
    for(kind in listOf("colonist","crew","meteorite","prototype")){
        val n=cargo.count{it.kind==kind}+if(kind=="crew")d.sites.values.sumOf{site->site.crews.count{it.owner==id}}else 0
        if(n>0)parts+=countLabel(n,pretty(kind),if(kind=="crew")"Crew" else pretty(kind)+"s")
    }
    for((index,key) in listOf("liberation","recovery","innovation").filter{it in p.missionVP.orEmpty()}.withIndex())p.missionVP?.get(key)?.let{parts.add(2+index,"${pretty(key)} $it VP")}
    d.benefits.getOrNull(id)?.let{b->
        if(b.drive>0)parts+=countLabel(b.drive,"Drive Upgrade")
        if(b.intelligence.isNotEmpty())parts+="Pirate Intelligence · "+b.intelligence.joinToString("/")
        if(b.exchange>0)parts+=countLabel(b.exchange,"Exchange License")
    }
    v.survey?.takeIf{it.contaminatedHolder==id}?.let{parts+="Contaminated Sample · target ${it.winTargets[id]} VP"}
    return parts.joinToString(" · ")
}
internal fun eventText(event:PublicEvent,s:PublicSnapshot):String{
    val p=event.payload
    fun str(k:String)=p[k]?.jsonPrimitive?.contentOrNull.orEmpty()
    fun n(k:String)=p[k]?.jsonPrimitive?.intOrNull
    fun name(i:Int?)=i?.let{s.names.getOrNull(it)}?:"Player"
    val actor=name(n("actor"))
    return when(event.type){
        "dice"->p["roll"]?.jsonObject?.let{r->
            val raid=r["raid"]?.takeUnless{it is JsonNull}?.jsonObject
            if(raid!=null){
                val forces=raid["force"]?.jsonArray?.map{it.jsonPrimitive.int}.orEmpty()
                val max=forces.maxOrNull()?:0;val leaders=forces.indices.filter{forces[it]==max&&max>0}
                "Marauders ${raid["attack"]} · Defence ${raid["defense"]} · ${if(raid["defended"]?.jsonPrimitive?.booleanOrNull==true)"Repelled" else "Breached"}"+if(raid["defended"]?.jsonPrimitive?.booleanOrNull==true&&leaders.size==1)" · ${name(leaders[0])} +1 VP" else ""
            }else name(r["actor"]?.jsonPrimitive?.intOrNull)+" rolled "+r["dice"]?.jsonArray?.joinToString(" + "){it.jsonPrimitive.content}+ (r["event"]?.jsonPrimitive?.contentOrNull?.let{" · "+pretty(it)}?:"")
        }.orEmpty()
        "award"->p["award"]?.jsonObject?.let{a->pretty(a["award"]?.jsonPrimitive?.content.orEmpty())+" · "+(a["holder"]?.jsonPrimitive?.intOrNull?.let{name(it)}?:"unclaimed")}.orEmpty()
        "outpostLost"->"$actor lost an Outpost"
        "structure"->"$actor built "+if(str("kind")=="base")"Outpost" else pretty(str("kind"))
        "route"->"$actor built a ${pretty(str("kind"))}"
        "trade"->"$actor traded"+(n("partner")?.let{" with "+name(it)}?:"")
        "project"->"$actor · ${projects.getOrElse(n("id")?:-1){"Project"}} · Level ${str("level")}"
        "research"->"$actor · Research data ${if((n("change")?:0)>0)"+" else ""}${str("change")}"
        "podSecured"->"$actor secured a Supply Pod"
        "pipelineCredit"->"$actor · Pipeline +${str("change")} VP"
        "pipelineComplete"->"Pipeline network complete · Food production restored"
        "encounterCleared"->"$actor cleared a Sentinel"
        "contamination"->"$actor received the Contaminated Sample"
        "credits"->"$actor · "+(if((n("change")?:0)>0)"+" else "")+countLabel(n("change")?:0,"Credit")
        "discoveryReveal"->"$actor discovered "+when(str("resource")){"P"->"Solar plains";"M"->"Mineral deposits";"O"->"Atmospheric processing zones";"F"->"Agricultural zones";"W"->"Ice fields";"B","barren"->"Barren ground";"open"->"Open terrain";"pirate-outpost"->"Pirate Outpost";"meteorite-field"->"Meteorite Field";"research-station"->"Research Station";"mission-control"->"Mission Control";else->pretty(str("resource")).ifBlank{"terrain"}}
        "discoveryCapture"->{
            val participants=p["participants"]?.jsonArray?.mapNotNull{it.jsonPrimitive.intOrNull}.orEmpty()
            val rolls=p["rolls"]?.jsonArray?.map{roll->val row=roll.jsonObject;"${name(row["actor"]?.jsonPrimitive?.intOrNull)} ${row["die"]?.jsonPrimitive?.intOrNull?:0} + ${row["crew"]?.jsonPrimitive?.intOrNull?:0} = ${row["total"]?.jsonPrimitive?.intOrNull?:0}"}.orEmpty()
            if(participants.size==1&&rolls.isEmpty()&&n("hero")==participants.single())
                "Pirate Outpost captured · ${name(participants.single())} is the automatic hero and earns the capture reward"
            else "Pirate Outpost captured"+(if(participants.isNotEmpty())" · "+participants.joinToString(", "){name(it)} else "")+(n("hero")?.let{" · ${name(it)} is the hero and earns the capture reward"}?:"")+(if(rolls.isNotEmpty())" · "+rolls.joinToString(" · ") else "")
        }
        "discoverySearch"->"$actor searched for Meteorites · Roll ${str("die")}"+if(str("tile").isNotBlank()&&str("tile")!="null")" · Meteorite found" else ""
        "discoveryChase"->"$actor chased the Space Pirate · Roll ${str("die")} · "+if(str("success")=="true")"Succeeded" else "Failed"
        "discoveryDelivery"->"$actor delivered cargo · ${pretty(str("mission"))}"
        "discoveryFound"->"$actor built a Habitat"
        "carrier"->"Carrier placed"
        "invasion"->"Marauders · "+countLabel(n("occupied")?:0,"occupied hex","occupied hexes")
        "capture"->"$actor captured "+marauderCount(n("change")?:0)
        "haulerUpgrade"->"$actor · Hauler level ${str("level")}"
        "cargoDelivery"->"$actor · Cargo delivered (${str("count")})"
        "outbreak"->countLabel(n("deployed")?:0,"Sentinel")+" deployed · "+countLabel(n("cleared")?:0,"Sentinel")+" cleared"
        "convoy"->"Pirate convoy · Power ${str("power")}"+if(str("safe")=="true")" · Safe stop" else ""
        "outpostBattle"->"${name(n("id"))} · Pirate Outpost encounter · "+if((n("lost")?:0)>0)countLabel(n("lost")?:0,"Rover")+" lost" else "Defence removed"
        else->""
    }
}
@Composable internal fun GameScreen(w:Screen.Watching,tv:Boolean,leave:()->Unit){
    val snap=w.frame?.publicSnapshot
    val finished=snap?.view?.phase=="finished"
    val latestSnapshot by rememberUpdatedState(snap)
    var menu by remember{mutableStateOf(false)}
    var confirm by remember{mutableStateOf(false)}
    var selectedPlayer by remember{mutableStateOf<Int?>(null)}
    var pan by remember{mutableStateOf(false)}
    var zoomIn by remember{mutableStateOf(true)}
    var costs by remember{mutableStateOf(true)}
    var mission by remember{mutableStateOf(true)}
    var missionProgress by remember{mutableStateOf(true)}
    var development by remember{mutableStateOf(true)}
    var haulerGuide by remember{mutableStateOf(true)}
    val panFocus=remember{FocusRequester()}
    val menuFocus=remember{FocusRequester()}
    val menuFirstFocus=remember{FocusRequester()}
    val finishedFocus=remember{FocusRequester()}
    val playerFocus=remember(snap?.view?.players?.map{it.id}){snap?.view?.players?.associate{it.id to FocusRequester()}.orEmpty()}
    LaunchedEffect(finished){if(finished){pan=false;menu=false;confirm=false;selectedPlayer=null}}
    val context=LocalContext.current
    val sprites=remember{Sprites(context.applicationContext)}
    LaunchedEffect(menu,confirm){if(tv&&(menu||confirm))runCatching{menuFirstFocus.requestFocus()}}
    fun dismissMenu(){menu=false;confirm=false;if(tv)runCatching{menuFocus.requestFocus()}}
    fun dismissPlayer(){
        val selected=selectedPlayer
        selectedPlayer=null
        if(tv&&selected!=null)runCatching{playerFocus[selected]?.requestFocus()}
    }
    var notice by remember{mutableStateOf("")}
    var inspection by remember{mutableStateOf<MapInspection?>(null)}
    var inspectionRequest by remember{mutableLongStateOf(0L)}
    // Key by the user interaction, not the frame, event queue or clicked text.
    // Repeated clicks on the same badge each receive the full reading interval.
    LaunchedEffect(inspection?.request){if(inspection!=null){delay(INSPECTION_DURATION_MS);inspection=null}}
    val queue=remember{mutableStateListOf<PublicEvent>()}
    var seen by remember{mutableStateOf<EventId?>(null)}
    LaunchedEffect(w.events){
        for(e in w.events){
            val previous=seen
            if(previous==null||e.id.seq>previous.seq||e.id.seq==previous.seq&&e.id.index>previous.index){if(queue.size>=256)queue.removeAt(0);queue.add(e);seen=e.id}
        }
    }
    LaunchedEffect(w.id){
        while(true){
            if(queue.isEmpty()){notice="";delay(100);continue}
            val e=queue.removeAt(0)
            notice=latestSnapshot?.let{runCatching{eventText(e,it)}.getOrDefault("")}.orEmpty()
            delay(if(e.type=="dice")1600 else 1000)
        }
        notice=""
    }
    fun back(){
        when{pan->{pan=false;runCatching{panFocus.requestFocus()}};confirm->{if(menu)confirm=false else dismissMenu()};menu->dismissMenu();selectedPlayer!=null->dismissPlayer();inspection!=null->inspection=null;else->confirm=true}
    }
    BackHandler{if(!finished)back()}
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().height(ui(60)).background(TitleBrush).padding(horizontal=ui(12)),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(6))){
            IconButton("menu","Menu",{if(menu||confirm)dismissMenu() else {selectedPlayer=null;pan=false;menu=true}},Modifier.focusRequester(menuFocus))
            TextLine(GameTitle,if(tv)24 else 15,true,modifier=Modifier.testTag("game-title"))
            Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd){
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(ui(6)),verticalAlignment=Alignment.CenterVertically){
            if(snap!=null)for(p in snap.view.players){
                val active=p.id==snap.view.active;val color=Color(ownerColor(snap.view,p.id))
                var focused by remember{mutableStateOf(false)}
                val shape=RoundedCornerShape(ui(9))
                Row(Modifier.height(ui(46)).testTag("player-${p.id}").focusRequester(playerFocus.getValue(p.id)).onFocusChanged{focused=it.isFocused}.background(Color(0xff0d1926),shape)
                    .border(ui(if(focused)3 else 1),if(focused)Color.White else Border,shape)
                    .clickable(role=Role.Button){selectedPlayer=if(selectedPlayer==p.id)null else p.id;menu=false;confirm=false;pan=false}
                    .padding(horizontal=ui(8)),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(5))){
                    Box(Modifier.size(ui(32)).then(if(active)Modifier.border(ui(1),color,RoundedCornerShape(ui(16)))else Modifier),contentAlignment=Alignment.Center){OutlineIcon("person",Modifier.size(ui(14)),color)}
                    TextLine(snap.names[p.id],15,true)
                    OutlineIcon("trophy",Modifier.size(ui(14)));TextLine(p.points.toString(),15,true)
                }
            }
            }}
            OutlineIcon("person",Modifier.size(ui(18)));TextLine(w.name,15)
        }
        // The permanent state row is always the same height. All transient panels overlay
        // the map; none participate in measuring the viewport or recomputing its camera.
        Row(Modifier.fillMaxWidth().height(ui(34)).background(Panel).testTag("state-panel")
            .padding(horizontal=ui(20)),verticalAlignment=Alignment.CenterVertically){
            val v=snap?.view
            if(snap!=null&&v!=null){
                Spacer(Modifier.weight(1f))
                Row(Modifier.weight(12f).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                    val actor=v.discovery?.movement?.actor?:v.prosperityPhase?.actor?:v.active
                    OutlineIcon("person",Modifier.size(ui(20)),Color(ownerColor(v,actor)))
                    Spacer(Modifier.width(ui(6)))
                    val label=when{
                        v.discovery!=null&&v.phase=="movement"->"Move Rovers"
                        v.discovery!=null&&v.phase=="initialHabitat"&&v.config.scenarioId=="martian-renaissance"->"Placing starting Outpost"
                        v.discovery!=null&&v.phase=="initialRoad"->"Placing starting Road"
                        else->v.prosperityPhase?.let{pretty(it.kind)}?:phases[v.phase]?:"Game in progress"
                    }
                    TextLine(snap.names[actor]+"’s turn · "+label,15)
                }
                Spacer(Modifier.weight(1f))
            } else TextLine(w.message?:"Connecting…")
        }
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().testTag("map-viewport")){
            if(snap!=null){
                val raid=remember(snap.view.geometry,snap.view.stations,snap.view.raid!=null){marauderRoute(snap.view)}
                val painter=remember(snap.view,snap.names,raid){BoardPainter(sprites,snap,raid)}
                val latestPainter by rememberUpdatedState(painter)
                val density=LocalDensity.current
                val width=with(density){maxWidth.toPx()}.toDouble()
                val height=with(density){maxHeight.toPx()}.toDouble()
                val unit=LocalUiScale.current*density.density.toDouble()
                val discoveryGuides=if(snap.view.discovery!=null)painter.world.discoveryGuideLayout(painter.raidPoints) else null
                val board=discoveryGuides?.anchors?:painter.bounds
                // Android may briefly report a collapsed viewport during rotation, inset
                // changes or activity transitions. Do not fit an invalid camera, and keep
                // the pan center in composition so it survives that transient measurement.
                var center by remember(w.id){mutableStateOf(board.center)}
                if(!canFitCamera(width,height,20*unit))return@BoxWithConstraints
                val hasTracks=snap.view.players.any{it.tracks!=null}
                val hasHauler=snap.view.freight!=null
                val hasMissions=snap.view.discovery?.missions?.isNotEmpty()==true
                val guideW=336.0;val gap=42.0
                val guideHalfHeight=if(snap.view.discovery!=null)650.0 else 430.0
                val scene=discoveryGuides?.scene?:board.copy(left=board.left-guideW-gap-(if(hasTracks)guideW+gap else 0.0)-(if(hasHauler)guideW+gap else 0.0),right=board.right+guideW+gap+(if(hasMissions)guideW+gap else 0.0),top=minOf(board.top,-guideHalfHeight),bottom=maxOf(board.bottom,guideHalfHeight))
                val zoomOut=fitCamera(scene,width,height,maxScale=if(tv)0.75*unit else .4*unit,margin=20*unit)
                val zoom=if(zoomIn)if(tv)1.1*unit else 1.0*unit else zoomOut.scale
                val camera=Camera(center,zoom).pan(0.0,0.0,scene,width,height)
                fun move(dx:Double,dy:Double){center=camera.pan(dx,dy,scene,width,height).center}
                val controls=Modifier.onPreviewKeyEvent{e->
                    if(finished||!pan||e.type!=KeyEventType.KeyDown)false else when(e.key){
                        Key.DirectionLeft->{move(-85*unit,0.0);true}
                        Key.DirectionRight->{move(85*unit,0.0);true}
                        Key.DirectionUp->{move(0.0,-85*unit);true}
                        Key.DirectionDown->{move(0.0,85*unit);true}
                        else->false
                    }
                }
                Box(Modifier.fillMaxSize().then(controls).pointerInput(camera,width,height){
                    detectTapGestures{tap->
                        val at=camera.world(Point(tap.x.toDouble(),tap.y.toDouble()),width,height)
                        inspection=latestSnapshot?.let{inspectPublic(it,latestPainter.world,at)}?.let{MapInspection(it,++inspectionRequest)}
                    }
                }.pointerInput(zoomIn,scene,finished){
                    var accumulated=1f
                    detectTransformGestures{_,offset,magnification,_->
                        if(finished)return@detectTransformGestures
                        center=Camera(center,zoom).pan(-offset.x.toDouble(),-offset.y.toDouble(),scene,width,height).center
                        if(!tv){accumulated*=magnification;if(accumulated>1.15f){zoomIn=true;accumulated=1f}else if(accumulated<.87f){zoomIn=false;accumulated=1f}}
                    }
                }){
                    Canvas(Modifier.fillMaxSize().testTag("map-canvas")){painter.draw(drawContext.canvas.nativeCanvas,camera,size.width,size.height)}
                    @Composable fun guidePosition(x:Double,content:@Composable ()->Unit){
                        val middle=camera.screen(Point(x,0.0),width,height)
                        val scaleDp=(zoom/density.density).toFloat()
                        var guideHeight by remember{mutableIntStateOf(0)}
                        if(middle.x+guideW*zoom>0&&middle.x<width){
                            Box(Modifier.offset{IntOffset(middle.x.toInt(),middle.y.toInt()-guideHeight/2)}.width((guideW*scaleDp).dp).onSizeChanged{guideHeight=it.height}){
                                CompositionLocalProvider(LocalUiScale provides scaleDp){content()}
                            }
                        }
                    }
                    guidePosition(board.left-gap-guideW-(if(hasTracks)guideW+gap else 0.0)-(if(hasHauler)guideW+gap else 0.0)){if(costs)Guide("Building costs",{costs=false}){BuildingCosts(snap.view,sprites)}else ColonyButton("Building costs",{costs=true})}
                    if(hasTracks)guidePosition(board.left-gap-guideW){if(development)Guide("Development · "+snap.names[selectedPlayer?:snap.view.active],{development=false}){Development(snap.view,selectedPlayer?:snap.view.active,sprites)}else ColonyButton("Development",{development=true})}
                    if(hasHauler)guidePosition(board.left-gap-guideW-(if(hasTracks)guideW+gap else 0.0)){if(haulerGuide)Guide("Hauler · "+snap.names[selectedPlayer?:snap.view.active],{haulerGuide=false}){HaulerGuide(snap.view,selectedPlayer?:snap.view.active,sprites)}else ColonyButton("Hauler",{haulerGuide=true})}
                    if(hasMissions)guidePosition(discoveryGuides?.missionProgressLeft?:board.right+gap){
                        if(missionProgress)Guide("Mission progress",{missionProgress=false}){DiscoveryMissionTracks(snap.view,sprites)}else ColonyButton("Mission progress",{missionProgress=true})
                    }
                    guidePosition(discoveryGuides?.missionLeft?:board.right+gap+(if(hasMissions)guideW+gap else 0.0)){if(mission)Guide("Mission",{mission=false}){Mission(snap.view)}else ColonyButton("Mission",{mission=true})}
                    Column(Modifier.align(Alignment.BottomStart).padding(start=ui(18),bottom=ui(16)),verticalArrangement=Arrangement.spacedBy(ui(7))){
                        IconButton("zoom-in","Zoom in",{zoomIn=true},enabled=!zoomIn)
                        IconButton("zoom-out","Zoom out",{zoomIn=false},enabled=zoomIn)
                        if(tv)IconButton("pan","Pan map",{pan=true},Modifier.focusRequester(panFocus),enabled=!finished,selected=pan&&!finished)
                    }
                    if(pan&&!finished)Box(Modifier.align(Alignment.BottomStart).padding(start=ui(72),bottom=ui(16)).background(Panel).padding(ui(8))){TextLine("Pan map · Back to exit",15)}
                    val roll=w.frame.lastDice?:snap.view.lastRoll
                    if(roll!=null&&snap.view.phase!="finished"&&!(snap.view.discovery!=null&&(snap.view.phase=="movement"||snap.view.discovery?.movement!=null)))Row(Modifier.align(Alignment.BottomEnd).padding(ui(20)),horizontalArrangement=Arrangement.spacedBy(ui(6))){
                        roll.dice.forEachIndexed{i,n->Die(n,snap.view.players.any{it.tracks!=null}&&i==1)}
                        roll.event?.let{ev->Box(Modifier.size(ui(44)).background(Color(0xff263f4f),RoundedCornerShape(ui(5))),contentAlignment=Alignment.Center){Sprite(sprites,if(ev in setOf("research","commerce","security"))"track:$ev" else "marauder.webp",38)}}
                    }
                }
                if(finished){
                    val winners=snap.view.winners?:listOfNotNull(snap.view.winner)
                    // A modal focus scope blocks both the board and its D-pad
                    // handlers. The remote's next OK leaves without an extra Back.
                    Dialog(onDismissRequest={},properties=DialogProperties(
                        dismissOnBackPress=false,dismissOnClickOutside=false,usePlatformDefaultWidth=false)){
                        Column(Modifier.background(Panel).padding(ui(35)).testTag("finished-dialog"),horizontalAlignment=Alignment.CenterHorizontally){
                            TextLine("Game complete",34,true)
                            TextLine(winners.joinToString(" & "){snap.names.getOrElse(it){"Player"}}+" won",27)
                            ColonyButton("Leave game",leave,Modifier.focusRequester(finishedFocus),tag="finished-leave")
                            LaunchedEffect(Unit){if(tv){withFrameNanos{};finishedFocus.requestFocus()}}
                        }
                    }
                }
            }else Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){TextLine(w.message?:"Connecting…",30)}
            // Shared overlay slot: interactive controls take precedence, while the event
            // queue continues independently. Keeping these siblings out of the Column also
            // prevents them from changing the map's world-to-screen transform.
            val selected=selectedPlayer
            when{
                menu||confirm->Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(ui(56)).background(Panel).testTag("menu-panel")
                    .pointerInput(Unit){detectTapGestures{}}
                    .padding(horizontal=ui(12),vertical=ui(6)),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(ui(6),Alignment.CenterHorizontally)){
                    if(confirm){
                        TextLine("Stop watching this game?",15)
                        IconButton("leave-game","Leave game",leave,Modifier.focusRequester(menuFirstFocus),danger=true)
                        IconButton("back","Back",{if(menu)confirm=false else dismissMenu()})
                    }else{
                        IconButton("leave-game","Leave game",{confirm=true},Modifier.focusRequester(menuFirstFocus))
                        IconButton("building-costs",if(costs)"Hide Building costs" else "Show Building costs",{costs=!costs;dismissMenu()})
                        IconButton("mission",if(mission)"Hide Mission" else "Show Mission",{mission=!mission;dismissMenu()})
                        if(snap?.view?.discovery?.missions?.isNotEmpty()==true)IconButton("mission-progress",if(missionProgress)"Hide Mission progress" else "Show Mission progress",{missionProgress=!missionProgress;dismissMenu()})
                        if(snap?.view?.players?.any{it.tracks!=null}==true)
                            IconButton("development",if(development)"Hide Development" else "Show Development",{development=!development;dismissMenu()},
                                graphic={Sprite(sprites,"track:research",26)})
                        if(snap?.view?.freight!=null)IconButton("hauler",if(haulerGuide)"Hide Hauler" else "Show Hauler",{haulerGuide=!haulerGuide;dismissMenu()})
                    }
                }
                selected!=null&&snap!=null->Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(ui(56)).background(Panel).testTag("player-panel")
                    .pointerInput(Unit){detectTapGestures{}}
                    .padding(horizontal=ui(20),vertical=ui(6)),verticalAlignment=Alignment.CenterVertically){
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.weight(12f).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                        OutlineIcon("person",Modifier.size(ui(20)),Color(ownerColor(snap.view,selected)))
                        Spacer(Modifier.width(ui(6)))
                        TextLine(playerDetails(snap,selected),15)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton("close","Close player information",::dismissPlayer)
                }
                notice.isNotBlank()||w.message!=null||inspection!=null->Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0xff15232c)).testTag("event-panel").padding(horizontal=ui(8),vertical=ui(5)),contentAlignment=Alignment.Center){TextLine(inspection?.text?:w.message?:notice,15,true,color=Accent)}
                else->Unit
            }

        }
    }
}
@Composable private fun Die(n:Int,red:Boolean){
    val dots=when(n){1->listOf(4);2->listOf(0,8);3->listOf(0,4,8);4->listOf(0,2,6,8);5->listOf(0,2,4,6,8);else->listOf(0,2,3,5,6,8)}
    Canvas(Modifier.size(ui(44))){
        val u=size.width/24f
        if(red)drawRoundRect(Color(0xffb12828),cornerRadius=androidx.compose.ui.geometry.CornerRadius(4*u))
        drawRoundRect(Color.White,topLeft=androidx.compose.ui.geometry.Offset(.75f*u,.75f*u),size=androidx.compose.ui.geometry.Size(22.5f*u,22.5f*u),cornerRadius=androidx.compose.ui.geometry.CornerRadius(4*u),style=androidx.compose.ui.graphics.drawscope.Stroke(1.5f*u))
        dots.forEach{d->drawCircle(Color.White,2.35f*u,androidx.compose.ui.geometry.Offset((5f+(d%3)*7f)*u,(5f+(d/3)*7f)*u))}
    }
}
@Composable private fun Guide(title:String,hide:()->Unit,body:@Composable ColumnScope.()->Unit){
    Column(Modifier.fillMaxWidth().background(GuideColor,RoundedCornerShape(ui(14))).border(ui(1),Color(0xff607184),RoundedCornerShape(ui(14))).padding(horizontal=ui(14),vertical=ui(10)),verticalArrangement=Arrangement.spacedBy(ui(8))){
        Row(verticalAlignment=Alignment.CenterVertically){TextLine(title,19,true,Modifier.weight(1f));IconButton("close","Close $title",hide)}
        body()
    }
}
@Composable private fun Sprite(s:Sprites,name:String,size:Int){
    val bitmap=remember(name){s.get(name)?.asImageBitmap()}
    if(bitmap!=null)Image(bitmap,null,Modifier.size(ui(size)))else Spacer(Modifier.size(ui(size)))
}
// Public recipe illustrations only. The spectator never receives or renders the
// player's hand; retain the compact guide size while matching the card palette
// and keeping artwork clear of both the outline and inset frame.
@Composable internal fun CardCost(s:Sprites,asset:String){
    val palette=when(asset){
        "power.png"->Color(0xffe9bd68) to Color(0xfffff2c6)
        "materials.png"->Color(0xffd68f78) to Color(0xffffe1d7)
        "oxygen.png"->Color(0xff8eb6e7) to Color(0xffedf6ff)
        "food.png"->Color(0xff9aca88) to Color(0xffedf8d5)
        "water.png"->Color(0xff72d7d8) to Color(0xffe3ffff)
        else->null
    }
    val colors=if(palette!=null)listOf(Color(0xfffff8e8),palette.first)else listOf(Color(0xff646e77),Color(0xff343c44))
    val frame=palette?.second?:Color(0xffe7e9eb)
    Box(Modifier.width(ui(23)).height(ui(32)).testTag("cost-card-$asset")
        .background(Brush.linearGradient(colors),RoundedCornerShape(ui(5)))
        .border(ui(1),Color(0xff142331),RoundedCornerShape(ui(5)))
        .padding(ui(1)),contentAlignment=Alignment.Center){
        Box(Modifier.fillMaxSize().border(ui(1),frame,RoundedCornerShape(ui(4))),contentAlignment=Alignment.Center){
            // 23 - 16 = 7; centered artwork leaves 3.5 units each side,
            // including two frame strokes and more than one clear unit.
            Box(Modifier.size(ui(16)).testTag("cost-art-$asset"),contentAlignment=Alignment.Center){Sprite(s,asset,16)}
        }
    }
}
// The cost-card illustration is neutral; board route colors remain player-owned.
@Composable internal fun CostRouteIcon(bridge:Boolean){
    val orange=Color(0xfff58732)
    Canvas(Modifier.size(ui(35)).testTag(if(bridge)"bridge-cost-icon" else "road-cost-icon")){
        rotate(-22f){
            if(bridge){
                val l=size.width*.1f;val r=size.width*.9f;val t=size.height*.38f;val b=size.height*.62f
                drawLine(orange,Offset(l,t),Offset(r,t),strokeWidth=size.width*.075f,cap=StrokeCap.Round)
                drawLine(orange,Offset(l,b),Offset(r,b),strokeWidth=size.width*.075f,cap=StrokeCap.Round)
                repeat(4){i->val x=l+(r-l)*i/3;drawLine(orange,Offset(x,t),Offset(x,b),strokeWidth=size.width*.075f,cap=StrokeCap.Round)}
            }else{
                val at=Offset(size.width*.0625f,size.height*.40625f);val dim=Size(size.width*.875f,size.height*.1875f);val corners=CornerRadius(size.width*.0625f)
                drawRoundRect(orange,at,dim,corners)
                drawRoundRect(Color(0xffffd6a0),at,dim,corners,style=Stroke(size.width*.03125f))
            }
        }
    }
}
@Composable private fun BuildingCosts(v:PublicView,s:Sprites){
    val advanced=v.players.any{it.tracks!=null}
    data class Cost(val name:String,val asset:String,val recipe:String)
    val rows=mutableListOf<Cost>()
    var discoveryEconomy:String?=null
    if(v.discovery!=null){
        val context=LocalContext.current
        val reference=remember{context.assets.open("colony/discovery/costs.json").bufferedReader().use{Json.parseToJsonElement(it.readText()).jsonObject}}
        val prices=reference.getValue("build").jsonObject
        val kinds=listOf("road","habitat","depot","rover","colonist","crew","base","boost").filter{
            (it!="crew"||v.discovery?.pirate!=null)&&(it!="base"||advanced)
        }
        fun number(section:String,key:String)=reference.getValue(section).jsonObject.getValue(key).jsonPrimitive.int
        for(kind in kinds){
            val recipe=orderedResourceRecipe(prices.getValue(kind).jsonObject)
            val name=when(kind){
                "habitat"->"Habitat · 1 VP";"depot"->"Depot · 2 VP";"base"->"Outpost · 2 VP"
                "colonist"->"Colonist · Build Habitat";"boost"->"Extra movement · +${number("movement","oxygen")} points";else->pretty(kind)
            }
            val asset=when(kind){"road"->"road";"habitat"->"habitat.png";"base"->"base.webp";"rover","boost"->"rover.png";else->"discovery/$kind.png"}
            rows+=Cost(name,asset,recipe)
        }
        discoveryEconomy="Supply exchange: ${countLabel(number("credits","rate"),"identical resource")} → 1 resource or Credit. ${countLabel(number("credits","buy"),"Credit")} → 1 resource · ${countLabel(number("credits","buyLimit"),"time")} per turn"+if(v.discovery?.missions?.containsKey("innovation")==true)" (Exchange License permits additional eligible sales for Credits)" else ""
    }else{
        rows+=listOf(Cost("Road","road","PM"),Cost("Habitat · 1 VP","habitat.png","PMOF"),Cost("Outpost · 2 VP","base.webp","FFWWW"))
    }
    if(v.version==2||v.version==4||v.config.scenarioId in setOf("badlands-cargo","territorial-trade"))rows+=Cost("Rover","rover.png","PO")
    if(v.prosperityGeometry?.bridgeSites?.isNotEmpty()==true)rows+=Cost("Bridge","prosperity/bridge.png","PMM")
    // Standalone Occupation Guardians are deployed by development cards, not bought directly.
    if(advanced)rows+=listOf(Cost("Deploy / Promote Guardian","guardian-1-standby.webp","OW"),Cost("Ready Guardian","guardian-1-ready.webp","F"),Cost("Build Perimeter","base.webp","MM"))
    else if(v.discovery==null)rows+=Cost("Development card","cache.png","OFW")
    for(r in rows){
        Row(Modifier.fillMaxWidth().heightIn(min=ui(46)).testTag("cost-row-${r.name.substringBefore(" · ")}"),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(5))){
            if(r.asset=="road"||r.name=="Bridge")CostRouteIcon(r.name=="Bridge")
            else if(r.name=="Build Perimeter"){
                Box(Modifier.size(ui(35)).border(ui(2),Color.White,RoundedCornerShape(ui(18))),contentAlignment=Alignment.Center){
                    Box(Modifier.size(ui(28)).background(Color(0xff132333),RoundedCornerShape(ui(14))).border(ui(2),Color.White,RoundedCornerShape(ui(14))),contentAlignment=Alignment.Center){Sprite(s,r.asset,26)}
                }
            }else if(r.asset.startsWith("guardian"))Box(Modifier.size(ui(35)).background(Color(0xff152432),RoundedCornerShape(ui(18))).border(ui(2),Color.White,RoundedCornerShape(ui(18))),contentAlignment=Alignment.Center){Sprite(s,r.asset,27)}
            else Sprite(s,r.asset,35)
            TextLine(r.name,13,modifier=Modifier.weight(1f))
            Row(horizontalArrangement=Arrangement.spacedBy(ui(2))){r.recipe.forEach{resourceArt[it.toString()]?.let{a->CardCost(s,a)}}}
        }
    }
    discoveryEconomy?.let{TextLine(it,15)}
    if(!advanced&&v.discovery==null)TextLine("An Outpost replaces a Habitat. Play one development card per turn, starting the turn after purchase. VP cards count automatically.",15)
}
@Composable private fun Development(v:PublicView,id:Int,s:Sprites){
    val tracks=v.players[id].tracks?:return
    val names=listOf(listOf("Research Lab","Data Center","Resource Network","Science Institute","Discovery Institute"),listOf("Supply Depot","Trade Center","Trade Network","Trade Reserve","Trade Exchange"),listOf("Security Office","Command Post","Guardian Corps","Operations Center","Planetary Command"))
    val benefits=listOf("Basic supply on a missed productive roll","Commodity trades at 2:1","Rank 3 promotion")
    val amounts=listOf(tracks.research,tracks.commerce,tracks.security)
    val labels=listOf("Research","Commerce","Security");val keys=listOf("research","commerce","security")
    val commodities=listOf("Data","Money","Credentials");val assets=listOf("ac-data.png","ac-money.png","ac-credentials.png")
    val colors=listOf(Color(0xff85d5b0),Color(0xfff6cc80),Color(0xff8dbef1))
    val sites=v.buildings.values.filter{it.kind=="base"&&it.owner==id}
    for(i in 0..2){
        val level=amounts[i];val k=keys[i];val claim=v.claimsByTrack[k]
        val status=when{
            claim?.owner==id -> if(claim.secured==true)"Secured Base" else "Base held"
            claim?.secured==true -> "Rival Base secured"
            sites.isEmpty() -> "Requires an Outpost"
            level>=3&&sites.none{it.baseTrack==null}->"No free Outpost"
            claim!=null->"Rival holds Base"
            else->"Base unclaimed"
        }
        Column(Modifier.fillMaxWidth().background(Color(0xff182a35),RoundedCornerShape(ui(9))).border(ui(1),Color(0xff9b815f),RoundedCornerShape(ui(9))).padding(ui(8)),verticalArrangement=Arrangement.spacedBy(ui(4))){
            Row(verticalAlignment=Alignment.CenterVertically){Sprite(s,"track:$k",20);Spacer(Modifier.width(ui(5)));TextLine(labels[i],14,true,Modifier.weight(1f),colors[i]);TextLine("Level $level/5",14,true,color=colors[i])}
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(5))){
                Sprite(s,"track:"+if(level==0)k else "$k-$level",25)
                Column(Modifier.weight(1f)){TextLine("CURRENT DEVELOPMENT",8,color=Color(0xff9eb1c4));TextLine(names[i].getOrNull(level-1)?:"Not developed",12,true,color=Accent)}
                Column(horizontalAlignment=Alignment.End){TextLine("Progress cards",10);TextLine(if(level>0)"Red die 1–${level+1}" else "No draw",10,color=Color(0xffe7a8a5))}
            }
            TextLine("ACTIVE BENEFITS",9,color=Color(0xff9eb1c4));TextLine((if(level>=3)benefits[i] else "No special ability unlocked.")+" · "+status,11)
            Box(Modifier.fillMaxWidth().height(ui(1)).background(Border))
            if(level<5){
                Row(verticalAlignment=Alignment.CenterVertically){
                    TextLine("NEXT UPGRADE",9,modifier=Modifier.weight(1f),color=Color(0xff9eb1c4))
                    Sprite(s,"track:$k-${level+1}",25);TextLine(names[i][level],12,true,color=Accent)
                }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(2))){
                    repeat(level+1){CardCost(s,assets[i])};Spacer(Modifier.weight(1f));TextLine(countLabel(level+1,if(i==2)"Credential" else commodities[i],commodities[i]),11)
                }
                TextLine(when(level){2->"Unlocks special ability";3->"Claim a Base if eligible";4->"Secure or claim the Base if eligible";else->"Requires an Outpost"},9,color=colors[i])
            }else TextLine("Maximum level",12,true,color=Accent)
        }
    }
}
@Composable private fun HaulerGuide(v:PublicView,id:Int,s:Sprites){
    val h=v.freight?.haulers?.getOrNull(id)?:return
    Row(verticalAlignment=Alignment.CenterVertically){Sprite(s,"prosperity/hauler.png",44);TextLine("Level ${h.level} / 5",18,true)}
    TextLine("Movement: "+countLabel(h.movement,"point"),15)
    TextLine("Delivery reward: "+countLabel(h.deliveryReward,"Credit"),15)
    TextLine(countLabel(h.delivered,"delivery","deliveries"),15)
    val cargo=h.cargo
    if(cargo!=null)Row(verticalAlignment=Alignment.CenterVertically){Sprite(s,"prosperity/${cargo.lowercase()}.png",40);Column {TextLine(pretty(cargo),15,true);TextLine("To "+pretty(h.destination?:""),13)}}
    else TextLine("No cargo",15)
    val cost=h.nextUpgrade
    if(cost!=null){TextLine("Next upgrade",15,true);Row{cost.forEach{(k,n)->repeat(n){resourceArt[k]?.let{CardCost(s,it)}}}}}
    else TextLine("Maximum level",15,true)
}
@Composable private fun Mission(v:PublicView){
    val context=LocalContext.current
    val ref=remember(v.version){context.assets.open(if(v.version==6)"colony/discovery/instructions.json" else "colony/mission-reference.json").bufferedReader().use{Json.parseToJsonElement(it.readText()).jsonObject}}
    val key=listOfNotNull(v.config.gameType,v.config.scenarioId,v.config.seats.toString(),v.config.mode).joinToString("-")
    val index=ref["index"]?.jsonObject?.get(key)?.jsonPrimitive?.intOrNull
    val mission=index?.let{ref["content"]?.jsonArray?.getOrNull(it)?.jsonObject}
    TextLine("Mars: Watney’s Outpost - Colony",17,true)
    TextLine(mission?.get("title")?.jsonPrimitive?.content?:scenarioLabel(v.config),18,true)
    TextLine("Objective",19,true)
    TextLine(mission?.get("objective")?.jsonPrimitive?.content?:"Reach ${v.goal?:10} VP on your turn.",17,true)
    TextLine(if(v.discovery!=null)if(v.players.any{it.tracks!=null})"Habitat 1 VP · Depot 2 VP · Outpost 2 VP" else "Habitat 1 VP · Depot 2 VP" else "Habitat 1 VP · Outpost 2 VP",15)
    mission?.get("rows")?.jsonArray?.forEach{row->val pair=row.jsonArray;TextLine(pair[0].jsonPrimitive.content,15,true,color=Accent);TextLine(pair[1].jsonPrimitive.content,14,color=Color(0xffd6dfe7))}
}

internal fun inspectPublic(s:PublicSnapshot,w:WorldGeometry,p:Point):String?{
    val v=s.view
    if(v.discovery!=null)inspectDiscovery(s,w,p)?.let{return it}
    v.prosperityGeometry?.let{pg->
        for(site in pg.surveySites)if(w.surveyPoint(site).distance(p)<45)return "Survey Site · ${site.number} produces Samples"
        for((id,f) in pg.facilitySites)if(w.vertex(f.center).distance(p)<35)return (if(f.type=="assembly")"Assembly Plant" else pretty(f.type))+" · Hauler cargo pickup or delivery"
        for(id in pg.logisticsHubs)if(w.tile(id).distance(p)<35)return "Logistics Hub · Carrier route origin"
        for(id in pg.guardianPosts)if(w.tile(id).distance(p)<35)return "Guardian Post · Guardian deployment"
        for(b in pg.surveyBasins)if(w.tile(b.id).distance(p)<35)return "Survey Basin · Samples on "+b.numbers.joinToString(", ")
    }
    for((id,n) in v.invasion?.occupation.orEmpty())if((w.tile(id)+Point(42.0,-31.0)).distance(p)<24)return marauderCount(n)+" · "+if(n>=3)"Conquered; production is blocked" else "Produces normally"
    for((id,u) in v.invasion?.guardians.orEmpty())if(w.midpoint(w.graph.edges.getValue(id)).distance(p)<24)return s.names[u.owner]+" · Guardian ${u.rank}"
    v.envoy?.let{if((w.tile(it.tile)+Point(41.0,-29.0)).distance(p)<22)return "Trade Envoy · "+s.names[it.owner]}
    v.pipeline?.let{pipe->for((id,built) in pipe.sites)if((w.tile(id)+Point(41.0,-29.0)).distance(p)<22)return "Pipeline · "+if(pipe.complete)"Water flowing" else if(built)"Built, awaiting network completion" else "Ready two Guardians at this site to build."}
    for(id in v.supplyPods?.locations.orEmpty())if(w.vertex(id).distance(p)<24)return "Supply Pod · Reach this location by a route to discover its reward."
    for(site in v.research?.sites.orEmpty())if(w.vertex(site.at).distance(p)<26)return "Research Station · Roll ${site.number} · ${site.supply} data remaining."
    for(e in v.encounters?.locations.orEmpty())if(w.vertex(e.vertex).distance(p)<22)return "Rogue Sentinel · Rank concealed until confrontation."
    for((id,u) in v.units)if(w.vertex(id).distance(p)<24)return "${s.names[u.owner]} · Guardian ${u.rank} · "+if(u.ready)"Ready" else "Standby"
    for((id,b) in v.buildings)if(w.vertex(id).distance(p)<30)return (b.owner?.let{s.names[it]}?:"Neutral")+" · "+(b.baseTrack?.let{pretty(it)+" Base"}?:if(b.kind=="base")"Outpost" else "Habitat")+(if(b.perimeter==true)" · Perimeter" else "")
    for((id,e) in v.expedition?.rewards.orEmpty())if(w.midpoint(w.graph.edges.getValue(id)).distance(p)<24)return "Expedition reward · "+pretty(e.kind)
    val t=v.tiles.minByOrNull{w.tile(it.id).distance(p)}?:return null
    if(w.tile(t.id).distance(p)>75)return null
    v.outbreak?.occupied?.get(t.id)?.let{return countLabel(it,"Sentinel")+" on this hex. Production is blocked."}
    val names=mapOf("P" to "Solar plains","M" to "Mineral deposits","O" to "Atmospheric processing zones","F" to "Agricultural zones","W" to "Ice fields","B" to "Barren ground","unknown" to "Unknown terrain","open" to "Open terrain","hub" to "Resource hub")
    return (names[t.resource]?:pretty(t.resource))+(t.number?.let{" · $it"}?:"")
}
