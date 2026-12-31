package com.astrogamelab.colony.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import com.astrogamelab.colony.protocol.*
import com.astrogamelab.colony.render.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import kotlin.math.min

private val phases=mapOf("roll" to "Waiting to roll","action" to "Build, play cards or trade","initialHabitat" to "Placing starting Habitat","initialRoad" to "Placing starting route","start" to "Opening dice","discard" to "Resolving discard choices","trade" to "Trading","pirate" to "Moving the Space Pirate","finished" to "Game complete")
private val projects=listOf("Radiation Shield","Terrain Bridge","Crew Centre","Logistics Terminal","Command Centre","Navigation Beacon","Research Archive")
private fun pretty(s:String)=s.replace("-"," ").replaceFirstChar{it.uppercase()}
private fun playerDetails(s:PublicSnapshot,id:Int):String{
    val v=s.view;val p=v.players[id];val i=p.inventory
    val parts=mutableListOf(s.names[id],"${p.points} VP","${5-(i.habitat?:5)-(if((v.fleet?.lanes?.getOrNull(id)?.lairs?:0)>0)1 else 0)} Habitats","${(if(v.config.scenarioId=="dwindling-reserves"&&v.config.gameType=="dominion")8 else 4)-(i.base?:4)} Outposts","${15-(i.road?:15)} Roads")
    if(v.version==2||v.version==4)parts+="${15-(i.rover?:15)} Rovers"
    p.tracks?.let{parts+=listOf("Research ${it.research}","Commerce ${it.commerce}","Security ${it.security}","${p.defender?:0} defence VP","${v.units.values.count{u->u.owner==id}} Guardians")}
    if(p.tracks==null)parts+="${p.played.size} Guardians"
    v.progress?.getOrNull(id)?.awards?.takeIf{it.isNotEmpty()}?.let{parts+=it.joinToString(" "){a->pretty(a)}}
    v.projects?.getOrNull(id)?.let{parts+="${projects.getOrElse(it.id){"Project"}} level ${it.level}"}
    v.fleet?.lanes?.getOrNull(id)?.let{parts+="${it.armour.size} Armoured · ${it.lairs} defences"}
    v.expedition?.let{parts+="${it.points[id]} reward VP"}
    v.research?.let{parts+="${it.data[id]} Research data"}
    v.supplyPods?.let{parts+="${it.secured[id]} secured Supply Pods"}
    v.encounters?.let{parts+="${it.counts[id]} Sentinels cleared"}
    v.pipeline?.let{parts+="${it.credits[id]} pipeline VP"}
    if(v.route==id)parts+=if(v.version==1||v.version==3)"Longest Road" else "Longest route"
    if(v.army==id)parts+="Largest Army"
    return parts.joinToString(" · ")
}
private fun eventText(event:PublicEvent,s:PublicSnapshot):String{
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
        "outbreak"->"Sentinels · ${str("deployed")} deployed · ${str("cleared")} cleared"
        "convoy"->"Pirate convoy · Power ${str("power")}"+if(str("safe")=="true")" · Safe stop" else ""
        "outpostBattle"->"${name(n("id"))} · Pirate Outpost encounter · "+if((n("lost")?:0)>0)"Rovers lost: ${str("lost")}" else "Defence removed"
        else->""
    }
}
@Composable internal fun GameScreen(w:Screen.Watching,tv:Boolean,leave:()->Unit){
    val snap=w.frame?.publicSnapshot
    val latestSnapshot by rememberUpdatedState(snap)
    var menu by remember{mutableStateOf(false)}
    var confirm by remember{mutableStateOf(false)}
    var selectedPlayer by remember{mutableStateOf<Int?>(null)}
    var pan by remember{mutableStateOf(false)}
    var zoomIn by remember{mutableStateOf(true)}
    var costs by remember{mutableStateOf(true)}
    var mission by remember{mutableStateOf(true)}
    var development by remember{mutableStateOf(true)}
    val panFocus=remember{FocusRequester()}
    var notice by remember{mutableStateOf("")}
    val queue=remember{mutableStateListOf<PublicEvent>()}
    var seen by remember{mutableStateOf<EventId?>(null)}
    LaunchedEffect(w.events){
        for(e in w.events){
            val previous=seen
            if(previous==null||e.id.seq>previous.seq||e.id.seq==previous.seq&&e.id.index>previous.index){queue.add(e);seen=e.id}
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
        when{pan->{pan=false;runCatching{panFocus.requestFocus()}};confirm->confirm=false;menu->menu=false;selectedPlayer!=null->selectedPlayer=null;else->confirm=true}
    }
    BackHandler{back()}
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().height(ui(60)).background(TitleBrush).padding(horizontal=ui(12)),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(6))){
            IconButton("menu","Menu",{menu=!menu;confirm=false})
            TextLine(GameTitle,15,true)
            Spacer(Modifier.weight(1f))
            if(snap!=null)for(p in snap.view.players){
                val active=p.id==snap.view.active;val color=Color(ownerColor(snap.view,p.id))
                var focused by remember{mutableStateOf(false)}
                val shape=RoundedCornerShape(ui(9))
                Row(Modifier.height(ui(46)).onFocusChanged{focused=it.isFocused}.background(Color(0xff0d1926),shape)
                    .border(ui(if(focused)3 else 1),if(focused)Color.White else Border,shape)
                    .clickable(role=Role.Button){selectedPlayer=if(selectedPlayer==p.id)null else p.id;menu=false}
                    .padding(horizontal=ui(8)),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(5))){
                    Box(Modifier.size(ui(32)).then(if(active)Modifier.border(ui(1),color,RoundedCornerShape(ui(16)))else Modifier),contentAlignment=Alignment.Center){OutlineIcon("person",Modifier.size(ui(14)),color)}
                    TextLine(snap.names[p.id],15,true)
                    OutlineIcon("trophy",Modifier.size(ui(14)));TextLine(p.points.toString(),15,true)
                }
            }
            OutlineIcon("person",Modifier.size(ui(18)));TextLine(w.name,15)
        }
        Row(Modifier.fillMaxWidth().height(ui(34)).background(Panel).padding(horizontal=ui(20)),verticalAlignment=Alignment.CenterVertically){
            val v=snap?.view
            if(snap!=null&&v!=null){
                val selected=selectedPlayer
                Spacer(Modifier.weight(1f))
                Row(Modifier.weight(12f),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                    OutlineIcon("person",Modifier.size(ui(20)),Color(ownerColor(v,selected?:v.active)))
                    Spacer(Modifier.width(ui(6)))
                    TextLine(if(selected!=null)playerDetails(snap,selected)else snap.names[v.active]+"’s turn · "+(phases[v.phase]?:"Game in progress"),15)
                }
                Spacer(Modifier.weight(1f))
                if(selected!=null)ColonyButton("×",{selectedPlayer=null})
            } else TextLine(w.message?:"Connecting…")
        }
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()){
            if(snap!=null){
                val context=LocalContext.current
                val sprites=remember{Sprites(context.applicationContext)}
                val painter=remember(snap.view.revision,snap.view.config){BoardPainter(sprites,snap)}
                val density=LocalDensity.current
                val width=with(density){maxWidth.toPx()}.toDouble()
                val height=with(density){maxHeight.toPx()}.toDouble()
                val unit=LocalUiScale.current*density.density.toDouble()
                val board=painter.bounds
                val hasTracks=snap.view.players.any{it.tracks!=null}
                val guideW=336.0;val gap=42.0
                val scene=board.copy(left=board.left-guideW-gap-(if(hasTracks)guideW+gap else 0.0),right=board.right+guideW+gap,top=minOf(board.top,-430.0),bottom=maxOf(board.bottom,430.0))
                val zoomOut=fitCamera(scene,width,height,maxScale=if(tv)0.75*unit else .4*unit,margin=20*unit)
                val zoom=if(zoomIn)if(tv)1.1*unit else 1.0*unit else zoomOut.scale
                var center by remember(w.id){mutableStateOf(board.center)}
                val camera=Camera(center,zoom).pan(0.0,0.0,scene,width,height)
                fun move(dx:Double,dy:Double){center=camera.pan(dx,dy,scene,width,height).center}
                val controls=Modifier.onPreviewKeyEvent{e->
                    if(!pan||e.type!=KeyEventType.KeyDown)false else when(e.key){
                        Key.DirectionLeft->{move(-85*unit,0.0);true}
                        Key.DirectionRight->{move(85*unit,0.0);true}
                        Key.DirectionUp->{move(0.0,-85*unit);true}
                        Key.DirectionDown->{move(0.0,85*unit);true}
                        else->false
                    }
                }
                Box(Modifier.fillMaxSize().then(controls).pointerInput(zoomIn,scene){
                    var accumulated=1f
                    detectTransformGestures{_,offset,magnification,_->
                        center=Camera(center,zoom).pan(-offset.x.toDouble(),-offset.y.toDouble(),scene,width,height).center
                        if(!tv){accumulated*=magnification;if(accumulated>1.15f){zoomIn=true;accumulated=1f}else if(accumulated<.87f){zoomIn=false;accumulated=1f}}
                    }
                }){
                    Canvas(Modifier.fillMaxSize()){painter.draw(drawContext.canvas.nativeCanvas,camera,size.width,size.height)}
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
                    guidePosition(board.left-gap-guideW-(if(hasTracks)guideW+gap else 0.0)){if(costs)Guide("Building costs",{costs=false}){BuildingCosts(snap.view,sprites)}else ColonyButton("Building costs",{costs=true})}
                    if(hasTracks)guidePosition(board.left-gap-guideW){if(development)Guide("Development · "+snap.names[selectedPlayer?:snap.view.active],{development=false}){Development(snap.view,selectedPlayer?:snap.view.active,sprites)}else ColonyButton("Development",{development=true})}
                    guidePosition(board.right+gap){if(mission)Guide("Mission",{mission=false}){Mission(snap.view)}else ColonyButton("Mission",{mission=true})}
                    Column(Modifier.align(Alignment.BottomStart).padding(start=ui(18),bottom=ui(16)),verticalArrangement=Arrangement.spacedBy(ui(7))){
                        IconButton("zoom-in","Zoom in",{zoomIn=true},enabled=!zoomIn)
                        IconButton("zoom-out","Zoom out",{zoomIn=false},enabled=zoomIn)
                        if(tv)IconButton("pan","Pan map",{pan=true},Modifier.focusRequester(panFocus),selected=pan)
                    }
                    if(pan)Box(Modifier.align(Alignment.BottomStart).padding(start=ui(72),bottom=ui(16)).background(Panel).padding(ui(8))){TextLine("Pan map · Back to exit",15)}
                    val roll=w.frame.lastDice?:snap.view.lastRoll
                    if(roll!=null&&snap.view.phase!="finished")Row(Modifier.align(Alignment.BottomEnd).padding(ui(20)),horizontalArrangement=Arrangement.spacedBy(ui(6))){
                        roll.dice.forEachIndexed{i,n->Die(n,snap.view.version in setOf(3,4)&&i==1)}
                        roll.event?.let{ev->Box(Modifier.size(ui(44)).background(Panel),contentAlignment=Alignment.Center){TextLine(when(ev){"research"->"⚗";"commerce"->"●";"security"->"⛨";else->"☠"},34,true)}}
                    }
                }
                if(snap.view.phase=="finished"){
                    val winners=snap.view.winners?:listOfNotNull(snap.view.winner)
                    Column(Modifier.align(Alignment.Center).background(Panel).padding(ui(35)),horizontalAlignment=Alignment.CenterHorizontally){
                        TextLine("Game complete",34,true)
                        TextLine(winners.joinToString(" & "){snap.names.getOrElse(it){"Player"}}+" won",27)
                        ColonyButton("Leave game",leave)
                    }
                }
            }else Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){TextLine(w.message?:"Connecting…",30)}
            if(notice.isNotBlank()||w.message!=null)Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0xff15232c)).padding(horizontal=ui(8),vertical=ui(5)),contentAlignment=Alignment.Center){TextLine(w.message?:notice,15,true,color=Accent)}
            if(menu||confirm)Column(Modifier.align(Alignment.TopStart).padding(ui(10)).background(Panel).padding(ui(16)),verticalArrangement=Arrangement.spacedBy(ui(8))){
                if(confirm){TextLine("Stop watching this game?",24);ColonyButton("Leave game",leave);ColonyButton("Back",{confirm=false})}
                else{ColonyButton(if(costs)"Hide Building costs" else "Show Building costs",{costs=!costs;menu=false})
                    if(snap?.view?.players?.any{it.tracks!=null}==true)ColonyButton(if(development)"Hide Development" else "Show Development",{development=!development;menu=false})
                    ColonyButton(if(mission)"Hide Mission" else "Show Mission",{mission=!mission;menu=false})
                    ColonyButton("Leave game",{confirm=true});ColonyButton("Back",{menu=false})}
            }
        }
    }
}
@Composable private fun Die(n:Int,red:Boolean){
    val dots=when(n){1->listOf(4);2->listOf(0,8);3->listOf(0,4,8);4->listOf(0,2,6,8);5->listOf(0,2,4,6,8);else->listOf(0,2,3,5,6,8)}
    Canvas(Modifier.size(ui(44))){
        drawRoundRect(if(red)Color(0xffa62218)else Color(0xfffff2d8),cornerRadius=androidx.compose.ui.geometry.CornerRadius(size.width*.13f))
        dots.forEach{d->drawCircle(if(red)Color.White else Color.Black,size.width*.068f,androidx.compose.ui.geometry.Offset(size.width*(.23f+(d%3)*.27f),size.height*(.23f+(d/3)*.27f)))}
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
@Composable private fun CardCost(s:Sprites,asset:String){
    val paper=mapOf("power.png" to Color(0xffcda36b),"materials.png" to Color(0xffc6a79a),"oxygen.png" to Color(0xffb4cbd6),"food.png" to Color(0xffa6bf89),"water.png" to Color(0xff8ac9ca))[asset]
    val colors=if(paper!=null)listOf(Color(0xfffff8e8),paper)else listOf(Color(0xff646e77),Color(0xff343c44))
    Box(Modifier.width(ui(23)).height(ui(32)).background(Brush.verticalGradient(colors),RoundedCornerShape(ui(5))).border(ui(1),Color.White,RoundedCornerShape(ui(5))),contentAlignment=Alignment.Center){Sprite(s,asset,20)}
}
@Composable private fun BuildingCosts(v:PublicView,s:Sprites){
    val advanced=v.players.any{it.tracks!=null}
    data class Cost(val name:String,val asset:String,val recipe:String)
    val rows=mutableListOf(Cost("Road","road","PM"),Cost("Habitat · 1 VP","habitat.png","PMOF"),Cost("Outpost · 2 VP","base.webp","FFWWW"))
    if(v.version==2||v.version==4)rows+=Cost("Rover","rover.png","PO")
    if(advanced)rows+=listOf(Cost("Deploy / Promote Guardian","guardian-1-standby.webp","OW"),Cost("Ready Guardian","guardian-1-ready.webp","F"),Cost("Build Perimeter","base.webp","MM"))
    else rows+=Cost("Development card","cache.png","OFW")
    for(r in rows){
        Row(Modifier.fillMaxWidth().heightIn(min=ui(46)),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(5))){
            if(r.asset=="road")Box(Modifier.size(ui(35)),contentAlignment=Alignment.Center){Box(Modifier.width(ui(28)).height(ui(6)).background(Accent))}
            else Sprite(s,r.asset,35)
            TextLine(r.name,13,modifier=Modifier.weight(1f))
            Row(horizontalArrangement=Arrangement.spacedBy(ui(2))){r.recipe.forEach{resourceArt[it.toString()]?.let{a->CardCost(s,a)}}}
        }
    }
    if(!advanced)TextLine("An Outpost replaces a Habitat. Play one development card per turn, starting the turn after purchase. VP cards count automatically.",15)
}
@Composable private fun Development(v:PublicView,id:Int,s:Sprites){
    val tracks=v.players[id].tracks?:return
    val names=listOf(listOf("Research Lab","Data Center","Resource Network","Science Institute","Discovery Institute"),listOf("Supply Depot","Trade Center","Trade Network","Trade Reserve","Trade Exchange"),listOf("Security Office","Command Post","Guardian Corps","Operations Center","Planetary Command"))
    val benefits=listOf("Basic supply on a missed productive roll","Commodity trades at 2:1","Rank 3 promotion")
    val amounts=listOf(tracks.research,tracks.commerce,tracks.security)
    val labels=listOf("Research","Commerce","Security");val assets=listOf("ac-data.png","ac-money.png","ac-credentials.png")
    for(i in 0..2){
        val level=amounts[i]
        Column(Modifier.fillMaxWidth().border(ui(1),Border).padding(ui(8)),verticalArrangement=Arrangement.spacedBy(ui(5))){
            Row(verticalAlignment=Alignment.CenterVertically){Sprite(s,assets[i],25);TextLine(labels[i],18,true,Modifier.weight(1f));TextLine("Level $level/5",16,true)}
            TextLine("CURRENT DEVELOPMENT",12);TextLine(names[i].getOrNull(level-1)?:"Not developed",17,true)
            TextLine("Progress cards · "+if(level>0)"Red die 1–${level+1}" else "No draw",15)
            TextLine("ACTIVE BENEFITS",12);TextLine(if(level>=3)benefits[i] else "No special ability unlocked.",15)
            if(level<5){TextLine("NEXT UPGRADE · "+names[i][level],15,true);Row(horizontalArrangement=Arrangement.spacedBy(ui(3))){repeat(level+1){CardCost(s,assets[i])}}}
            else TextLine("Maximum level",16,true)
        }
    }
}
@Composable private fun Mission(v:PublicView){
    val context=LocalContext.current
    val ref=remember{context.assets.open("colony/mission-reference.json").bufferedReader().use{Json.parseToJsonElement(it.readText()).jsonObject}}
    val key=listOfNotNull(v.config.gameType,v.config.scenarioId,v.config.seats.toString(),v.config.mode).joinToString("-")
    val index=ref["index"]?.jsonObject?.get(key)?.jsonPrimitive?.intOrNull
    val mission=index?.let{ref["content"]?.jsonArray?.getOrNull(it)?.jsonObject}
    TextLine("Mars: Watney’s Outpost - Colony",17,true)
    TextLine(mission?.get("title")?.jsonPrimitive?.content?:scenarioLabel(v.config),18,true)
    TextLine("Objective",19,true)
    TextLine(mission?.get("objective")?.jsonPrimitive?.content?:"Reach ${v.goal?:10} VP on your turn.",17,true)
    TextLine("Habitat 1 VP · Outpost 2 VP",15)
    mission?.get("rows")?.jsonArray?.forEach{row->val pair=row.jsonArray;TextLine(pair[0].jsonPrimitive.content,15,true,color=Accent);TextLine(pair[1].jsonPrimitive.content,14,color=Color(0xffd6dfe7))}
}
