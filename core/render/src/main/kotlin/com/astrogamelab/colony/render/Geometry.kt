package com.astrogamelab.colony.render

import com.astrogamelab.colony.protocol.*
import kotlin.math.*

data class Point(val x:Double,val y:Double) {
    operator fun plus(o:Point)=Point(x+o.x,y+o.y)
    operator fun minus(o:Point)=Point(x-o.x,y-o.y)
    operator fun times(n:Double)=Point(x*n,y*n)
    fun distance(o:Point)=hypot(x-o.x,y-o.y)
}
data class Extents(val left:Double,val top:Double,val right:Double,val bottom:Double) {
    val width get()=right-left
    val height get()=bottom-top
    val center get()=Point((left+right)/2,(top+bottom)/2)
    fun include(p:Point,rx:Double=0.0,ry:Double=rx)=Extents(min(left,p.x-rx),min(top,p.y-ry),max(right,p.x+rx),max(bottom,p.y+ry))
    fun union(other:Extents)=include(Point(other.left,other.top)).include(Point(other.right,other.bottom))
}
data class Camera(val center:Point,val scale:Double) {
    fun screen(world:Point,width:Double,height:Double)=Point(width/2+(world.x-center.x)*scale,height/2+(world.y-center.y)*scale)
    fun world(screen:Point,width:Double,height:Double)=Point(center.x+(screen.x-width/2)/scale,center.y+(screen.y-height/2)/scale)
    fun pan(dx:Double,dy:Double,scene:Extents,width:Double,height:Double):Camera {
        val wanted=center+Point(dx/scale,dy/scale)
        fun clamp(v:Double,low:Double,high:Double,half:Double)=if(high-low<=half*2) (low+high)/2 else v.coerceIn(low+half,high-half)
        return copy(center=Point(clamp(wanted.x,scene.left,scene.right,width/2/scale),clamp(wanted.y,scene.top,scene.bottom,height/2/scale)))
    }
}
/** A transient Android measurement may not yet leave enough room for the fitted camera. */
fun canFitCamera(width:Double,height:Double,margin:Double):Boolean =
    width.isFinite()&&height.isFinite()&&margin.isFinite()&&margin>=0.0&&width>margin*2&&height>margin*2
fun fitCamera(scene:Extents,width:Double,height:Double,maxScale:Double,margin:Double=32.0):Camera {
    require(canFitCamera(width,height,margin)&&scene.width>0&&scene.height>0)
    return Camera(scene.center,min(maxScale,min((width-2*margin)/scene.width,(height-2*margin)/scene.height)))
}
class WorldGeometry(val view:PublicView) {
    val graph=view.geometry
    private val origin=graph.bounds?.let{Point((it.x[0]+it.x[1])/2.0,(it.y[0]+it.y[1])/2.0)}?:Point(0.0,0.0)
    val frontier=view.version in setOf(2,4,5,6)
    fun coord(x:Double,y:Double)=Point((x-origin.x)*45*sqrt(3.0),(y-origin.y)*45)
    fun vertex(id:String)=graph.vertices.getValue(id).let{coord(it.x.toDouble(),it.y.toDouble())}
    fun tile(id:String)=graph.tiles.first{it.id==id}.let{coord(it.x.toDouble(),it.y.toDouble())}
    fun endPoints(edge:Edge)=edge.ends.map(::vertex)
    fun midpoint(edge:Edge)=endPoints(edge).let{(it[0]+it[1])*0.5}
    fun tileCorners(t:GraphTile)=t.corners.map(::vertex)
    data class CarrierOriginArrow(val origin:CarrierOrigin,val tip:Point,val left:Point,val right:Point,val stroke:Double)
    /** Static neutral markers derived exclusively from the server's three origin edges per hub. */
    fun carrierOriginArrows(hub:String):List<CarrierOriginArrow>{
        val pg=view.prosperityGeometry?:return emptyList()
        if(hub !in pg.logisticsHubs)return emptyList()
        val center=tile(hub)
        return pg.carrierOrigins.filter{it.hub==hub}.mapNotNull{origin->
            val radial=vertex(origin.from)-center
            val radius=center.distance(vertex(origin.from))
            if(radius<=0.0)return@mapNotNull null
            val u=radial*(1.0/radius)
            val n=Point(-u.y,u.x)
            val tip=center+radial*.80
            val depth=radius*(3.5/90.0)
            val base=tip-u*depth
            val half=sqrt(3.0)*depth
            CarrierOriginArrow(origin,tip,base+n*half,base-n*half,radius*(1.8/90.0))
        }
    }
    data class StationArt(val a:Point,val b:Point,val tip:Point,val chit:Point,val cargo:Point,val pad:Point,val inset:Boolean,val resource:String)
    fun stations(padOverrides:Map<String,Point> = emptyMap()):List<StationArt> {
        val occupied=mutableListOf<Point>()
        val obstructed=graph.tiles.filter { it.id==view.travel||it.id==view.pirate||view.fleet!=null&&graph.markers.any{m->m.type=="convoy"&&m.at==it.id} }.map{tile(it.id)}
        return view.stations.map { s ->
            val e=graph.edges.getValue(s.edge);val (a,b)=endPoints(e);val m=(a+b)*0.5;val d=b-a
            val ground=if(frontier)graph.tiles.find{it.id in e.tiles&&view.tiles.find{v->v.id==it.id}?.resource !in setOf("open","unknown")}?.let{tile(it.id)} else null
            val g=ground?:Point(0.0,0.0)
            val side=a.distance(b);val sign=sign((m.x-g.x)*d.y-(m.y-g.y)*d.x)
            val normal=Point(sign*d.y/side,-sign*d.x/side)
            val altitude=side*sqrt(3.0)/2
            fun along(dist:Double)=m+normal*dist
            val apex=along(altitude);val inset=(obstructed+occupied).any{it.distance(apex)<44}
            val pos=if(inset)along(altitude-43)else apex;occupied+=apex
            val pad=padOverrides[s.edge]?.let{it+Point(0.0,9.0)}?:if(frontier)along(altitude+64)else if(abs(m.x)>abs(m.y))pos+Point(kotlin.math.sign(m.x)*72,0.0)else pos+Point(0.0,kotlin.math.sign(m.y)*66)
            StationArt(a,b,apex,pos,along(if(inset)14.0 else altitude/3),pad+Point(0.0,-9.0),inset,s.resource)
        }
    }
    fun surveyPoint(site:SurveySite):Point = coord(site.center[0].toDouble(),site.center[1].toDouble())
    fun surveyCorners(site:SurveySite):List<Point> {
        val (x,y)=site.center
        return listOf(0 to -2,1 to -1,1 to 1,0 to 2,-1 to 1,-1 to -1).map{(a,b)->coord((x+a).toDouble(),(y+b).toDouble())}
    }
    fun canyonTrack(path:List<String>):List<Point>{
        val points=path.map(::tile);val last=graph.tiles.first{it.id==path.last()}
        val exit=last.sides.firstOrNull{it in view.prosperityGeometry!!.bridgeSites&&graph.edges.getValue(it).tiles.size==1}
        return points + listOfNotNull(exit?.let{midpoint(graph.edges.getValue(it))})
    }
    fun bounds(stops:List<Point> = emptyList(), stationArt:List<StationArt> = stations()):Extents {
        var result=Extents(Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY)
        for(v in graph.vertices.values)result=result.include(coord(v.x.toDouble(),v.y.toDouble()),28.0)
        for(s in stationArt){result=result.include(s.chit,18.0);if(!frontier)result=result.include(s.pad,32.0)}
        view.prosperityGeometry?.surveySites?.forEach{result=result.include(surveyPoint(it),78.0,90.0)}
        view.discoveryGeometry?.surveySites?.forEach{result=result.include(surveyPoint(it),78.0,90.0)}
        if(view.discovery!=null){
            val pieces=discoveryPieces(stops)
            pieces.rovers.forEach{r->result=result.include(r.at,EXPEDITION_ROVER_RADIUS+4);r.cargo.forEach{result=result.include(it.at,it.radius)}}
            pieces.depots.forEach{d->d.cargo.forEach{result=result.include(it.at,it.radius)}}
            discoveryPiratePosition()?.let{result=result.include(it,EXPEDITION_PIRATE_RADIUS)}
        }
        for(s in stops)result=result.include(s,28.0)
        for((key,value) in graph.frame){if(value.size==2&&(if(key=="travel")view.travel else view.pirate)=="frame")result=result.include(coord(value[0],value[1]*3),28.0)}
        return result
    }
}
