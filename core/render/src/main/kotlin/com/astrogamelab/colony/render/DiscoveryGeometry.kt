package com.astrogamelab.colony.render

import com.astrogamelab.colony.protocol.*
import kotlin.math.*

/** Discovery presentation geometry shared with the SVG renderer.
 * It consumes public pieces, never reconstructs concealed terrain or rules. */
data class MissionLaneGeometry(val start:Point,val end:Point,val progress:Point,val ticks:List<Point>,val complete:Boolean)
fun missionLane(position:Int,steps:Int,row:Int=0):MissionLaneGeometry {
    require(steps>0&&position in 0..steps&&row>=0)
    val y=7.5+row*15.0
    val a=Point(5.0,y);val b=Point(247.0,y)
    fun at(n:Int)=a+(b-a)*(n.toDouble()/steps)
    return MissionLaneGeometry(a,b,at(position),(1..steps).map(::at),position==steps)
}

const val EXPEDITION_ROVER_RADIUS=14.25
const val EXPEDITION_DEPOT_RADIUS=24.0
const val EXPEDITION_PIRATE_RADIUS=24.0

/** Two upright settled Rovers share the edge midpoint; a forced transit Rover
 * appears beside, rather than overwriting, the two permanently settled chits. */
fun expeditionRoverPositions(a:Point,b:Point,count:Int):List<Point>{
    require(count in 0..2)
    val center=(a+b)*.5
    if(count<=1)return if(count==1)listOf(center)else emptyList()
    val distance=a.distance(b);require(distance>0)
    val u=(b-a)*(1.0/distance)
    return listOf(center-u*16.0,center+u*16.0)
}
data class HorizontalGuideEnvelope(val left:Double,val right:Double){
    fun overflow(at:Point,radius:Double)=max(0.0,left-(at.x-radius))+max(0.0,at.x+radius-right)
}
fun expeditionTransitPosition(a:Point,b:Point,envelope:HorizontalGuideEnvelope?=null):Point {
    val delta=b-a;val distance=a.distance(b);require(distance>0)
    val center=(a+b)*.5
    val offset=Point(-delta.y,delta.x)*(32.0/distance)
    val normal=center+offset
    // Include the radius+4 dashed transit ring and its 2-unit stroke.
    val outer=EXPEDITION_ROVER_RADIUS+5.0
    val opposite=center-offset
    return if(envelope!=null&&envelope.overflow(opposite,outer)<envelope.overflow(normal,outer)-1e-9)opposite else normal
}
data class CargoObstacle(val at:Point,val radius:Double,val vertex:String?=null,val rover:String?=null)
data class VisibleCargo(val at:Point,val radius:Double,val kind:String,val id:String,val quantity:Int)
data class MobileRoverArt(val rover:DiscoveryRover,val at:Point,val cargo:List<VisibleCargo> = emptyList())
data class DepotArt(val vertex:String,val depot:DiscoveryDepot,val at:Point,val cargo:List<VisibleCargo> = emptyList())
data class DiscoveryPieceLayout(val rovers:List<MobileRoverArt>,val depots:List<DepotArt>)
private val corners=listOf(Point(1.0,-1.0),Point(-1.0,-1.0),Point(1.0,1.0),Point(-1.0,1.0))

/** Exact collision scoring/candidate order from discovery-render.js. Chits
 * of the same type stack; distinct types prefer an adjacent superscript. */
fun layoutDiscoveryCargo(at:Point,parentRadius:Double,items:List<DiscoveryCargo>,obstacles:List<CargoObstacle>,envelope:HorizontalGuideEnvelope?=null):List<VisibleCargo>{
    if(items.isEmpty()||items.size>2)return emptyList()
    val cargo=items.sortedWith(compareBy<DiscoveryCargo>{it.kind}.thenBy{it.id})
    val r=if(parentRadius<=EXPEDITION_ROVER_RADIUS)11.1 else 13.5
    val same=cargo.size==2&&cargo[0].kind==cargo[1].kind
    val offset=(parentRadius+r-.65)/sqrt(2.0)
    fun anchor(c:Point)=at+c*offset
    val candidates=corners.map{c->
        val first=anchor(c)
        if(cargo.size==1)listOf(first)else listOf(first,first+Point(c.x*(if(same)5.0 else 2*r+1.2),0.0))
    }.toMutableList()
    if(cargo.size==2&&!same)for(a in corners)for(b in corners)if(a!=b)candidates+=listOf(anchor(a),anchor(b))
    var best=candidates.first();var score=Double.POSITIVE_INFINITY;var bestOverflow=Double.POSITIVE_INFINITY
    for(points in candidates){
        val overflow=points.sumOf{p->envelope?.overflow(p,r+.75)?:0.0}
        var n=points.sumOf{p->obstacles.sumOf{o->max(0.0,r+o.radius+1-p.distance(o.at)).pow(2)}}
        if(points.size==2&&!same)n+=max(0.0,r*2+1.2-points[0].distance(points[1])).pow(2)
        if(overflow<bestOverflow-1e-9||abs(overflow-bestOverflow)<=1e-9&&n<score-1e-9){bestOverflow=overflow;score=n;best=points}
        if(overflow==0.0&&n==0.0)break
    }
    return cargo.mapIndexed{i,c->VisibleCargo(best[i],r,c.kind,c.id,if(same)2 else 1)}
}

fun WorldGeometry.discoverySite(id:String):DiscoverySite? {
    val tile=view.tiles.firstOrNull{it.id==id&&it.resource!="unknown"}?:return null
    view.discovery?.sites?.get(id)?.let{
        return if(it.kind=="pirate-outpost"&&it.captured==true)it.copy(kind="mint")else it
    }
    val dg=view.discoveryGeometry
    if(dg?.missionControl?.tile==id)return DiscoverySite("mission-control")
    dg?.pirateOutposts?.firstOrNull{it.tile==id}?.let{return DiscoverySite("pirate-outpost",number=it.number)}
    dg?.meteoriteFields?.firstOrNull{it.tile==id}?.let{return DiscoverySite("meteorite-field",index=it.index)}
    dg?.researchStations?.firstOrNull{it.tile==id}?.let{return DiscoverySite("research-station",benefit=it.benefit)}
    return if(tile.resource in setOf("mint","pirate-outpost","research-station","mission-control","meteorite-field")) DiscoverySite(tile.resource,number=tile.number) else null
}
fun WorldGeometry.discoveryPiratePosition():Point?{
    val pirate=view.discovery?.pirate?:return null
    val frame=view.discoveryGeometry?.pirateFrame.orEmpty()
    if(pirate.hex==null||pirate.hex=="frame")return if(frame.size==2)coord(frame[0],frame[1])else null
    return view.tiles.firstOrNull{it.id==pirate.hex&&it.resource!="unknown"}?.let{tile(it.id)}
}
fun WorldGeometry.discoveryPieces(stops:List<Point> = marauderRoute(view)?.stops?.map{coord(it.x.toDouble(),it.y.toDouble())}.orEmpty()):DiscoveryPieceLayout{
    val d=view.discovery?:return DiscoveryPieceLayout(emptyList(),emptyList())
    val anchors=discoveryGuideAnchors(stops)
    val envelope=HorizontalGuideEnvelope(anchors.left-42.0,anchors.right+42.0)
    val rovers=d.rovers.values.groupBy{it.edge}.toSortedMap().flatMap{(edge,group)->
        val (a,b)=endPoints(graph.edges.getValue(edge))
        val settled=group.filter{it.inTransit!=true}.sortedBy{it.id}
        val at=expeditionRoverPositions(a,b,settled.size)
        settled.mapIndexed{i,r->MobileRoverArt(r,at[i])}+group.filter{it.inTransit==true}.sortedBy{it.id}.map{MobileRoverArt(it,expeditionTransitPosition(a,b,envelope))}
    }
    val depots=d.depots.toSortedMap().map{(vertex,depot)->DepotArt(vertex,depot,vertex(vertex))}
    val obstacles=graph.vertices.values.map{v->
        CargoObstacle(vertex(v.id),if(v.id in d.depots||v.id in view.buildings)24.0 else if(v.id in view.units)22.0 else 6.0,vertex=v.id)
    }.toMutableList()
    for(tile in view.tiles.filter{it.resource!="unknown"}){
        if(discoverySite(tile.id)!=null)obstacles+=CargoObstacle(tile(tile.id),45.0)
        else if(tile.number!=null)obstacles+=CargoObstacle(tile(tile.id),24.0)
    }
    if(d.pirate?.hex?.let{it!="frame"}==true)discoveryPiratePosition()?.let{obstacles+=CargoObstacle(it,EXPEDITION_PIRATE_RADIUS)}
    rovers.forEach{obstacles+=CargoObstacle(it.at,EXPEDITION_ROVER_RADIUS,rover=it.rover.id)}
    val r=rovers.map{r->
        val cargo=layoutDiscoveryCargo(r.at,EXPEDITION_ROVER_RADIUS,r.rover.cargo,obstacles.filter{it.rover!=r.rover.id},envelope)
        cargo.forEach{obstacles+=CargoObstacle(it.at,it.radius)}
        r.copy(cargo=cargo)
    }
    val dp=depots.map{depot->
        val cargo=layoutDiscoveryCargo(depot.at,EXPEDITION_DEPOT_RADIUS,depot.depot.cargo,obstacles.filter{it.vertex!=depot.vertex},envelope)
        cargo.forEach{obstacles+=CargoObstacle(it.at,it.radius)}
        depot.copy(cargo=cargo)
    }
    return DiscoveryPieceLayout(r,dp)
}
fun WorldGeometry.discoverySiteCrewPositions(id:String,site:DiscoverySite):List<Pair<DiscoveryCrew,Point>> {
    val center=tile(id);val crews=site.crews.sortedWith(compareBy<DiscoveryCrew>{it.owner}.thenBy{it.id})
    return crews.mapIndexed{i,crew->
        val row=i/3;val n=min(3,crews.size-row*3);val col=i%3
        crew to (center+Point((col-(n-1)/2.0)*27,if(crews.size>3)32.0+row*26 else 43.0))
    }
}
/** Same subtle shaftless 120° chevron style as the accepted Logistics Hub. */
fun missionDeliveryChevron(center:Point,vertex:Point):List<Point> {
    val radial=vertex-center;val r=center.distance(vertex);if(r<=0)return emptyList()
    val u=radial*(1/r);val n=Point(-u.y,u.x)
    val tip=center+radial*.8;val depth=r*3.5/90
    val base=tip-u*depth;val half=sqrt(3.0)*depth
    return listOf(base+n*half,tip,base-n*half)
}

/** Fixed guide anchors use true terrain/survey polygon edges, plus the
 * decorative raid route's existing envelope, never current mobile chits.
 * The static camera scene separately allows all mobile pieces and the
 * parked Pirate frame so a live update cannot move or rescale the guides. */
fun WorldGeometry.discoveryGuideAnchors(stops:List<Point> = emptyList()):Extents {
    var result=Extents(Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY)
    for(v in graph.vertices.values)result=result.include(vertex(v.id))
    for(site in view.discoveryGeometry?.surveySites.orEmpty())for(corner in surveyCorners(site))result=result.include(corner)
    for(stop in stops)result=result.include(stop,28.0)
    return result
}
data class DiscoveryGuideLayout(val anchors:Extents,val scene:Extents,val missionProgressLeft:Double,val missionLeft:Double)
fun WorldGeometry.discoveryGuideLayout(stops:List<Point> = emptyList(),guideWidth:Double=336.0,gap:Double=42.0):DiscoveryGuideLayout {
    val board=discoveryGuideAnchors(stops)
    val hasTracks=view.players.any{it.tracks!=null}
    val hasMissions=view.discovery?.missions?.isNotEmpty()==true
    val missionProgressLeft=board.right+gap
    val missionLeft=missionProgressLeft+if(hasMissions)guideWidth+gap else 0.0
    val guideScene=Extents(board.left-guideWidth-gap-(if(hasTracks)guideWidth+gap else 0.0),min(board.top,-650.0),missionLeft+guideWidth,max(board.bottom,650.0))
    // Conservative 90-unit static clearance covers every possible Rover,
    // transit and adjacent two-cargo stack without depending on its owner or turn.
    var safety=Extents(board.left-90,board.top-90,board.right+90,board.bottom+90)
    val frame=view.discoveryGeometry?.pirateFrame.orEmpty()
    if(frame.size==2)safety=safety.include(coord(frame[0],frame[1]),EXPEDITION_PIRATE_RADIUS)
    return DiscoveryGuideLayout(board,guideScene.union(safety),missionProgressLeft,missionLeft)
}
