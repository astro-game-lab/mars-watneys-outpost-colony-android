package com.astrogamelab.colony.android

import android.content.Context
import android.graphics.*
import com.astrogamelab.colony.protocol.*
import com.astrogamelab.colony.render.*
import com.astrogamelab.colony.render.Point
import com.astrogamelab.colony.render.Camera
import kotlin.math.*

internal val playerColors=listOf(0xff3385ed,0xffff961e,0xffee3947,0xffffffff,0xff54db80,0xffc197ff).map{it.toInt()}
internal fun ownerColor(v:PublicView,id:Int)=playerColors[(v.config.assignment?.colors?.getOrNull(id)?:id).coerceIn(0,5)]
private fun c(hex:String)=Color.parseColor(hex)
internal val resourceArt=mapOf("P" to "power.png","M" to "materials.png","O" to "oxygen.png","F" to "food.png","W" to "water.png","D" to "ac-data.png","C" to "ac-credentials.png")
private val terrain=mapOf("P" to "#bc722d","M" to "#a14c39","O" to "#7091ab","F" to "#58704c","W" to "#287982","B" to "#292929","barren" to "#292929","unknown" to "#ffffff","hub" to "#cd963e")
internal class Sprites(private val context:Context){
    private val cache=mutableMapOf<String,Bitmap?>()
    fun get(name:String):Bitmap?=cache.getOrPut(name){
        if(name.startsWith("track:")){
            val key=name.removePrefix("track:");val rows=listOf("research","commerce","security")
            val row=rows.indexOf(key.substringBefore('-'));val column=key.substringAfter('-',"0").toIntOrNull()?:0
            val atlas=get("track-icons.png")
            if(row>=0&&column in 0..5&&atlas!=null)Bitmap.createBitmap(atlas,column*128,row*128,128,128)else null
        }else runCatching{context.assets.open("colony/$name").use{BitmapFactory.decodeStream(it)}}.getOrNull()
    }
}
internal class BoardPainter(private val sprites:Sprites,private val snapshot:PublicSnapshot,val raid:RaidLayout?=marauderRoute(snapshot.view)){
    val v=snapshot.view
    val world=WorldGeometry(v)
    val raidPoints=raid?.stops?.map{world.coord(it.x.toDouble(),it.y.toDouble())}.orEmpty()
    val stations=world.stations(raid?.pads.orEmpty())
    val bounds=world.bounds(raidPoints,stations)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply{typeface=Typeface.create("sans-serif",Typeface.NORMAL)}
    private val grey=ColorMatrixColorFilter(ColorMatrix().apply{setSaturation(0f)})
    private val dark=c("#162330")
        private fun Canvas.line(a:Point,b:Point,color:Int,width:Float,dash:FloatArray?=null){
        paint.reset();paint.isAntiAlias=true;paint.color=color;paint.strokeWidth=width;paint.style=Paint.Style.STROKE;paint.strokeCap=Paint.Cap.ROUND;paint.pathEffect=dash?.let{DashPathEffect(it,0f)}
        drawLine(a.x.toFloat(),a.y.toFloat(),b.x.toFloat(),b.y.toFloat(),paint);paint.pathEffect=null
    }
    private fun Canvas.poly(points:List<Point>,fill:Int?,stroke:Int?=null,width:Float=2f){
        if(points.isEmpty())return
        val path=Path().apply{moveTo(points[0].x.toFloat(),points[0].y.toFloat());points.drop(1).forEach{lineTo(it.x.toFloat(),it.y.toFloat())};close()}
        paint.reset();paint.isAntiAlias=true
        if(fill!=null){paint.style=Paint.Style.FILL;paint.color=fill;drawPath(path,paint)}
        if(stroke!=null){paint.style=Paint.Style.STROKE;paint.strokeWidth=width;paint.color=stroke;drawPath(path,paint)}
    }
    private fun Canvas.disc(p:Point,r:Double,fill:Int?,stroke:Int?=null,w:Float=2f){
        paint.reset();paint.isAntiAlias=true
        if(fill!=null){paint.style=Paint.Style.FILL;paint.color=fill;drawCircle(p.x.toFloat(),p.y.toFloat(),r.toFloat(),paint)}
        if(stroke!=null){paint.style=Paint.Style.STROKE;paint.strokeWidth=w;paint.color=stroke;drawCircle(p.x.toFloat(),p.y.toFloat(),r.toFloat(),paint)}
    }
    private fun Canvas.text(s:String,p:Point,size:Float,color:Int=Color.WHITE,bold:Boolean=true){
        paint.reset();paint.isAntiAlias=true;paint.color=color;paint.textAlign=Paint.Align.CENTER;paint.textSize=size;paint.typeface=Typeface.create(Typeface.create("sans-serif",Typeface.NORMAL),if(bold)800 else 400,false)
        drawText(s,p.x.toFloat(),p.y.toFloat(),paint)
    }
    private fun Canvas.sprite(name:String?,p:Point,size:Double,alpha:Int=255,monochrome:Boolean=false){
        val b=name?.let(sprites::get)?:return
        paint.reset();paint.isAntiAlias=true;paint.isFilterBitmap=true;paint.alpha=alpha;paint.colorFilter=if(monochrome)grey else null
        val x=p.x.toFloat();val y=p.y.toFloat();val r=(size/2).toFloat()
        drawBitmap(b,null,RectF(x-r,y-r,x+r,y+r),paint);paint.colorFilter=null
    }
    private fun Canvas.sentinel(p:Point,r:Double,count:Int?){
        disc(p,r,c("#101a22"),c("#b7bec2"));sprite("sentinel.png",p,r*1.9)
        if(count!=null){val at=p+Point(r*.72,r*.72);disc(at,11.0,c("#0e1a24"),c("#ffc78c"),1.5f);text(count.toString(),at+Point(0.0,5.0),15f)}
    }
    private fun Canvas.pirate(p:Point,travel:Boolean){disc(p,24.0,Color.BLACK,c("#a6abb1"));sprite(if(travel)"travel.png" else "pirate-a-helmet.png",p,42.0)}
    fun draw(canvas:Canvas,camera:Camera,width:Float,height:Float){
        with(canvas){
            save();translate(width/2,height/2);scale(camera.scale.toFloat(),camera.scale.toFloat());translate(-camera.center.x.toFloat(),-camera.center.y.toFloat())
            // Terrain and triangle art sit below pathways and chits.
            for(t in world.graph.tiles){
                val tile=v.tiles.first{it.id==t.id}
                val col=terrain[tile.resource]?.let{c(it) and 0x00ffffff or 0x80000000.toInt()}
                poly(world.tileCorners(t),col)
            }
            val pg=v.prosperityGeometry
            pg?.canyonPaths?.forEach{path->
                val points=world.canyonTrack(path)
                points.zipWithNext().forEach{(a,b)->line(a,b,0x94684637.toInt(),11f)}
                points.zipWithNext().forEach{(a,b)->line(a,b,0xb3b58b6e.toInt(),5f)}
            }
            pg?.surveySites?.forEach{site->val at=world.surveyPoint(site)
                poly(world.surveyCorners(site),0x8c52605b.toInt(),c("#4c4c4c"),2f)
                sprite("prosperity/survey-site.png",at,108.0);disc(at,24.0,c("#fff1d0"),c("#362423"),2f)
                val dots=6-abs(7-site.number);val ink=if(dots==5)c("#a82216")else Color.BLACK
                text(site.number.toString(),at+Point(0.0,3.0),24f,ink)
                repeat(dots){j->disc(at+Point((j-(dots-1)/2.0)*7,11.0),2.4,ink)}
            }
            for(s in stations){
                poly(listOf(s.a,s.tip,s.b),c("#926144"),c("#ffcc92"))
                sprite("trading-cargo-packages.webp",s.cargo,if(s.inset)15.0 else if(world.frontier)25.0 else 36.0)
                if(!world.frontier)sprite("pad.png",s.pad,64.0)
                disc(s.chit,if(s.inset)12.0 else 17.0,c("#162635"),c("#ffbf7f"))
                if(s.resource=="any")text("3:1",s.chit+Point(0.0,5.0),if(s.inset)11f else 15f)
                else sprite(resourceArt[s.resource],s.chit,if(s.inset)19.0 else 28.0)
            }
            raid?.let { r->
                val end=raidPoints.last();val (a,b)=world.endPoints(world.graph.edges.getValue(r.edge))
                poly(listOf(a,end,b),c("#926144"),c("#ffcc92"))
                raidPoints.zipWithNext().forEach{(x,y)->line(x,y,c("#38292a"),6f,floatArrayOf(2f,8f));line(x,y,c("#ffd2a3"),3f,floatArrayOf(2f,8f))}
                raidPoints.forEach{disc(it,5.0,c("#ffd2a3"),c("#ffd2a3"),2.5f)}
                sprite("marauder.webp",(a+b+end)*(1.0/3),if(world.frontier)25.0 else 36.0,monochrome=true)
            }
            // Public resources and number discs, no hidden fog/art.
            for(t in v.tiles){
                val p=world.tile(t.id);val infected=v.outbreak?.occupied?.get(t.id)?:0
                val invaded=v.invasion?.occupation?.get(t.id)?:0
                val dry=v.pipeline?.let{!it.complete&&t.id in it.dry}?:false
                val blocked=v.pirate==t.id||v.travel==t.id
                val art=if(t.resource=="hub")"hub.png" else resourceArt[t.resource]
                if(t.number!=null || v.productionNumbers!=null&&art!=null)sprite(art,p,108.0,if(infected>0||invaded>=3||dry||t.number==null)122 else 255)
                if(blocked)pirate(p,v.fleet==null&&v.travel==t.id)
                else if(t.number!=null){
                    val number=t.number!!;val dots=6-abs(7-number);val color=if(dots==5)c("#a82216")else Color.BLACK
                    disc(p,24.0,c(if(invaded>=3)"#8e8174" else "#fff1d0"),c("#362423"));text(number.toString(),p+Point(0.0,3.0),24f,color)
                    for(j in 0 until dots)disc(p+Point((j-(dots-1)/2.0)*7,11.0),2.4,color)
                    val roll=v.lastRoll
                    if(roll!=null&&!roll.opening&&roll.actor==(v.primary?:v.active)&&roll.dice.sum()==number&&number!=7&&infected==0&&invaded<3&&!dry){
                        disc(p,24.0,c("#61ffcb"),c("#083b39"),4f);text(number.toString(),p+Point(0.0,3.0),24f,color);for(j in 0 until dots)disc(p+Point((j-(dots-1)/2.0)*7,11.0),2.4,color)}
                }
                val facility=pg?.facilitySites?.get(t.id)?.type ?: when {
                    pg?.logisticsHubs?.contains(t.id)==true -> "logistics"
                    pg?.guardianPosts?.contains(t.id)==true -> "guardian-post"
                    pg?.surveyBasins?.any{it.id==t.id}==true -> "survey-basin"
                    else -> null
                }
                if(facility!=null){
                    if(pg?.facilitySites?.containsKey(t.id)!=true)sprite("prosperity/$facility.png",p,108.0)
                    if(facility=="logistics")world.carrierOriginArrows(t.id).forEach{a->
                        // Fixed hub exit markings are below roads, vertices and their pieces.
                        val ink=0x8cfff1d0.toInt();val width=a.stroke.toFloat()
                        paint.reset();paint.isAntiAlias=true;paint.color=ink;paint.strokeWidth=width
                        paint.style=Paint.Style.STROKE;paint.strokeCap=Paint.Cap.ROUND;paint.strokeJoin=Paint.Join.ROUND
                        val chevron=Path().apply{
                            moveTo(a.left.x.toFloat(),a.left.y.toFloat())
                            lineTo(a.tip.x.toFloat(),a.tip.y.toFloat())
                            lineTo(a.right.x.toFloat(),a.right.y.toFloat())
                        }
                        drawPath(chevron,paint)
                    }
                    if(facility=="survey-basin")pg?.surveyBasins?.find{it.id==t.id}?.numbers?.let{numbers->
                        numbers.forEachIndexed{i,n->val at=p+Point((i-(numbers.size-1)/2.0)*27,-40.0);disc(at,12.0,c("#fff1d0"),c("#362423"),1.5f);text(n.toString(),at+Point(0.0,5.0),15f,c("#221e1b"))}
                    }
                }
                pg?.extraRolls?.get(t.id)?.firstOrNull()?.let{n->val at=p+Point(31.0,-26.0);disc(at,13.0,c("#fff1d0"),c("#362423"),1.5f);text(n.toString(),at+Point(0.0,5.0),16f,c("#221e1b"))}
                if(invaded>0){val at=p+Point(42.0,-31.0);disc(at,17.0,c("#142330"),c("#c8bab0"));sprite("marauder.webp",at,27.0);val count=at+Point(13.0,13.0);disc(count,9.0,c("#172632"),c("#eac4a0"),1f);text(invaded.toString(),count+Point(0.0,4.0),12f)}
                if(infected>0)sentinel(p,24.0,infected)
                if(dry)line(p+Point(-18.0,18.0),p+Point(18.0,-18.0),c("#40474a"),4f)
                v.pipeline?.let{pipe->if(t.id in pipe.sites){
                    val at=p+Point(41.0,-29.0);disc(at,16.0,c("#162636"),c("#cfdbdc"))
                    save();translate(at.x.toFloat(),at.y.toFloat());scale(.8f,.8f)
                    val drop=Path().apply{moveTo(0f,-10f);cubicTo(-4f,-3f,-9f,2f,-9f,7f);cubicTo(-9f,20f,9f,20f,9f,7f);cubicTo(9f,2f,4f,-3f,0f,-10f);close()}
                    paint.reset();paint.isAntiAlias=true
                    if(pipe.complete||pipe.sites[t.id]==true){paint.color=c(if(pipe.complete)"#4bc4ff" else "#919ca1");drawPath(drop,paint)}
                    paint.style=Paint.Style.STROKE;paint.strokeWidth=1.7f;paint.color=c("#c5e4eb");drawPath(drop,paint);restore()
                }}
                v.envoy?.takeIf{it.tile==t.id}?.let{envoy->val at=p+Point(41.0,-29.0);disc(at,16.0,c("#162636"),ownerColor(v,envoy.owner),3f);sprite("trading-cargo-packages.webp",at,26.0)}
            }
            if(v.fleet!=null){
                val stops=world.graph.markers.filter{it.type=="convoy"}.map{world.tile(it.at)}
                if(stops.size>1)(stops+stops.first()).zipWithNext().forEach{(a,b)->line(a,b,c("#14202b"),5f,floatArrayOf(.1f,9f));line(a,b,c("#fff1d0"),3f,floatArrayOf(.1f,9f))}
                stops.forEachIndexed{i,p->disc(p,if(i==0||i==stops.lastIndex)9.0 else 5.0,c("#fff1d0"),c("#14202b"))}
            }
            for(e in world.graph.edges.values){
                val (a,b)=world.endPoints(e);line(a,b,0xbff5c199.toInt(),1.4f)
                val p=(a+b)*.5;val owner=v.roads[e.id]?:v.rovers[e.id]
                if(owner!=null){val color=ownerColor(v,owner);line(a,b,if(v.outbreak?.blockedRoads?.contains(e.id)==true)color and 0xffffff or 0x59000000 else color,10f)}
                else disc(p,3.0,c(if(pg?.bridgeSites?.contains(e.id)==true)"#4c4c4c" else "#ffdaaa"))
                v.expedition?.rewards?.get(e.id)?.let{reward->
                    disc(p,20.0,c("#192e39"),c("#e6ae6c"),3f)
                    when{reward.kind=="point"->text("+1",p+Point(0.0,6.0),18f,c("#ffc887"));reward.kind=="card"->sprite("cache.png",p,36.0);reward.resource=="any"->text("3:1",p+Point(0.0,5.0),14f);else->sprite(resourceArt[reward.resource],p,29.0)}
                }
                v.bridges[e.id]?.let{id->disc(p,14.25,c("#152331"),ownerColor(v,id),3f);sprite("prosperity/bridge.png",p,27.0)}
                if(v.carriers?.pieces?.any{it.edge==e.id}==true){
                    disc(p,14.25,c("#28343c"),c("#e1cdb7"),3f)
                    // A Carrier is a neutral circular chit, not a direction-indicating route.
                    // Match other circular chits: keep its artwork upright at every edge.
                    sprite("prosperity/carrier.png",p,27.0)
                }
                v.invasion?.guardians?.get(e.id)?.let{unit->
                    disc(p,23*.82,c("#152432"),ownerColor(v,unit.owner),4f*.82f)
                    sprite("guardian-${unit.rank}-${if(unit.ready)"ready" else "standby"}.webp",p+Point(0.0,-3*.82),34*.82)
                    repeat(unit.rank){i->disc(p+Point((i-(unit.rank-1)/2.0)*8*.82,16*.82),2.6*.82,Color.WHITE)}
                }
                if(v.freight?.obstacles?.any{it.edge==e.id}==true){disc(p,14.25,c("#18232b"),c("#b9b3ad"));sprite("marauder.webp",p,26.0)}
                if(e.id in v.rovers && owner!=null){
                    val armour=v.fleet?.lanes?.getOrNull(owner)?.armour?.any{it.toString().trim('"')==e.id}==true
                    disc(p,if(armour)16.5 else 14.25,c("#152331"),ownerColor(v,owner),if(armour)3.75f else 3f)
                    sprite(if(armour)"armour.png" else "rover.png",p,if(armour)31.5 else 27.0)
                }
            }
            for(vertex in world.graph.vertices.keys){
                val p=world.vertex(vertex);val building=v.buildings[vertex];val unit=v.units[vertex]
                val color=building?.let{it.owner?.let{id->ownerColor(v,id)}?:playerColors[(it.color?:0).coerceIn(0,5)]}
                if(v.outbreak?.blockedBuildings?.contains(vertex)==true)saveLayerAlpha((p.x-55).toFloat(),(p.y-55).toFloat(),(p.x+55).toFloat(),(p.y+55).toFloat(),115)
                if(building!=null&&color!=null){
                    val r=if(building.baseTrack!=null)26.0 else if(building.kind=="base")24.0 else 21.0
                    disc(p,r,dark,color,4f)
                    val asset=building.baseTrack?.let{"ac-base-$it.webp"}?:if(building.kind=="base")"base.webp" else "habitat.png"
                    sprite(asset,p+Point(0.0,if(building.kind=="base"&&building.baseTrack==null)-3.0 else 0.0),if(building.baseTrack!=null)50.0 else if(building.kind=="base")52.0 else 43.0)
                    if(building.perimeter==true)disc(p,29.0,null,color,3f)
                }else if(unit!=null){
                    disc(p,23*.82,c("#152432"),ownerColor(v,unit.owner),4f*.82f)
                    sprite("guardian-${unit.rank}-${if(unit.ready)"ready" else "standby"}.webp",p+Point(0.0,-3*.82),34*.82)
                    repeat(unit.rank){i->disc(p+Point((i-(unit.rank-1)/2.0)*8*.82,16*.82),2.6*.82,Color.WHITE)}
                }else if(world.graph.vertices[vertex]?.facilityCenter!=true)disc(p,6.0,c("#322521"),c("#efc69a"))
                if(building==null)v.fleet?.lanes?.forEachIndexed{i,l->
                    if(l.beach==vertex||l.fort==vertex){
                        disc(p,23.0,c("#132231"),ownerColor(v,i),5f)
                        if(l.fort==vertex){sprite("outpost.png",p+Point(0.0,-4.0),32.0);disc(p+Point(0.0,13.0),10.0,c("#09121c"));text(l.lairs.toString(),p+Point(0.0,18.0),15f)}
                        else {disc(p,16.0,c("#354956"),c("#c8d4d5"));disc(p,9.0,null,Color.WHITE);disc(p,4.0,null,c("#c8d4d5"))}
                    }
                }
                if(v.projects!=null){
                    val mark=world.graph.markers.firstOrNull{it.at==vertex&&it.target=="vertex"}
                    val project=mapOf("wall" to 0,"bridge" to 1,"beacon" to 5)[mark?.type]
                    if(project!=null){
                        val at=if(building!=null)p+Point(25.0,-25.0)else p
                        if(building!=null)disc(at,13.0,c("#132231"),Color.WHITE,1.5f)
                        sprite("project-$project.png",at,if(building!=null)24.0 else 40.0)
                    }
                    if(building==null&&mark?.type=="excluded"&&v.phase.startsWith("initial")){
                        line(p+Point(-9.0,-9.0),p+Point(9.0,9.0),c("#ffdd99"),5f)
                        line(p+Point(-9.0,9.0),p+Point(9.0,-9.0),c("#ffdd99"),5f)
                    }
                }
                v.research?.sites?.find{it.at==vertex}?.let{site->
                    disc(p,24.0,c("#102a36"),c("#95d7df"),3f);sprite("research.png",p+Point(0.0,-2.0),58.0,97)
                    text(site.number.toString(),p+Point(0.0,3.0),22f);text("×${site.supply}",p+Point(0.0,17.0),13f)
                    site.linked.forEachIndexed{i,id->disc(p+Point((i-(site.linked.size-1)/2.0)*10,23.0),5.0,ownerColor(v,id),c("#132433"))}
                }
                if(v.supplyPods?.locations?.contains(vertex)==true){
                    val at=if(building!=null||unit!=null)p+Point(25.0,-25.0)else p
                    disc(at,18.0,dark,c("#f8d2a0"));sprite("supply-pod.png",at,35.0)
                }
                if(v.encounters?.locations?.any{it.vertex==vertex}==true){val used=building!=null||unit!=null;sentinel(if(used)p+Point(25.0,-25.0)else p,if(used)15.0 else 19.0,null)}
                if(v.outbreak?.blockedBuildings?.contains(vertex)==true)restore()
            }
            pg?.facilitySites?.values?.forEach{f->val at=world.vertex(f.center);disc(at,24.0,c("#182632"),c("#d4b9a5"),2f);sprite("prosperity/${f.type}.png",at,42.0)}
            v.freight?.haulers?.let{haulers->haulers.forEach{h->h.position?.let{position->
                val same=haulers.filter{it.position==position}
                val shift=if(same.size>1)Point((same.indexOf(h)-(same.size-1)/2.0)*17,-17.0)else if(position in v.buildings)Point(22.0,-19.0)else Point(0.0,0.0)
                val at=world.vertex(position)+shift
                disc(at,14.25,c("#182632"),ownerColor(v,h.owner),3f);sprite("prosperity/hauler.png",at,27.0)
            }}}
            v.geometry.frame.forEach{(key,xy)->if(xy.size==2&&(if(key=="travel")v.travel else v.pirate)=="frame")pirate(world.coord(xy[0],xy[1]*3),key=="travel")}
            v.raid?.let{r->raidPoints.getOrNull(r.position)?.let{p->disc(p,25.0,c("#152432"),c("#bcc0c5"),3f);sprite("marauder.webp",p,48.0)}}
            restore()
        }
    }
}
