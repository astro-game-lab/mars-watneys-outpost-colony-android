package com.astrogamelab.colony.render

import com.astrogamelab.colony.protocol.*
import kotlin.math.*

/** Native port of Colony v1.5.0 decorative Marauder route (not game rules).
 * Each stop is one hex-edge apart; no need for hidden state or an engine.
 */
data class Lattice(val x:Int,val y:Int){
    operator fun plus(o:Lattice)=Lattice(x+o.x,y+o.y)
    fun xy()=Point(x*45*sqrt(3.0),y*45.0)
}
data class RaidLayout(val edge:String,val stops:List<Lattice>,val pads:Map<String,Point>)
private val offsets=listOf(Lattice(0,-2),Lattice(1,-1),Lattice(1,1),Lattice(0,2),Lattice(-1,1),Lattice(-1,-1))
private fun distance(a:Lattice,b:Lattice)=a.xy().distance(b.xy())
private fun lineDistance(q:Point,a:Point,b:Point):Double{
    val d=b-a;val t=(((q.x-a.x)*d.x+(q.y-a.y)*d.y)/(d.x*d.x+d.y*d.y)).coerceIn(0.0,1.0)
    return q.distance(a+d*t)
}
fun marauderRoute(v:PublicView):RaidLayout? {
    if(v.raid==null)return null
    return if(v.version in setOf(4,5,6))dominionRaidRoute(v.geometry,v.stations)else baseRaidRoute(v.geometry,v.stations)
}
private fun lattice(v:Vertex)=Lattice(v.x,v.y)
private fun lattice(v:GraphTile)=Lattice(v.x,v.y)
private fun links(graph:Geometry,rows:IntRange,xs:IntRange):Map<Lattice,Set<Lattice>>{
    val links=linkedMapOf<Lattice,MutableSet<Lattice>>()
    val tiles=graph.tiles.map(::lattice).toSet()
    val parity=(graph.tiles.first().x-graph.tiles.first().y/3) and 1
    for(r in rows)for(x in xs){
        val t=Lattice(x,3*r)
        if(((x-r) and 1)!=parity||t in tiles)continue
        val corners=offsets.map{t+it}
        for(i in corners.indices){
            val a=corners[i];val b=corners[(i+1)%6]
            links.getOrPut(a){linkedSetOf()}.add(b);links.getOrPut(b){linkedSetOf()}.add(a)
        }
    }
    return links
}
private fun dominionRaidRoute(g:Geometry,stations:List<Station>):RaidLayout?{
    val vertices=g.vertices.values.map(::lattice);val tiles=g.tiles.map(::lattice)
    val minX=vertices.minOf{it.x};val maxX=vertices.maxOf{it.x}
    val minY=vertices.minOf{it.y};val maxY=vertices.maxOf{it.y};val centerX=(minX+maxX)/2.0;val centerY=(minY+maxY)/2.0
    val tileById=g.tiles.associateBy{it.id}
    fun apex(e:Edge):Lattice{
        val a=lattice(g.vertices.getValue(e.ends[0]));val b=lattice(g.vertices.getValue(e.ends[1]));val ground=lattice(tileById.getValue(e.tiles[0]))
        return Lattice(a.x+b.x-ground.x,a.y+b.y-ground.y)
    }
    val ids=stations.map{it.edge}.toSet();val tips=stations.map{apex(g.edges.getValue(it.edge))}
    val links=links(g,(floor(minY/3.0).toInt()-4)..(ceil(maxY/3.0).toInt()+4),(minX-8)..ceil(centerX).toInt())
    fun clear(p:Lattice)=p.x<centerX&&vertices.all{distance(p,it)>=48}&&tiles.all{distance(p,it)>=80}&&tips.all{distance(p,it)>=52}
    var best:RaidLayout?=null;var score=Double.POSITIVE_INFINITY
    fun search(path:List<Lattice>,edge:Edge,cost:Double){
        if(cost>=score)return
        if(path.size==8){best=RaidLayout(edge.id,path,emptyMap());score=cost;return}
        val from=path.first()
        val choices=if(path.size==1)offsets.map{from+it}else links[from].orEmpty()
        for(p in choices){
            if(p !in links||!clear(p)||p in path)continue
            val height=maxOf(0,minY-p.y,p.y-maxY)
            val gap=abs(p.x-minX+1)
            search(listOf(p)+path,edge,cost+gap*.7+height*3+if(p.y>from.y)1.0 else 0.0)
        }
    }
    for(e in g.edges.values){
        if(e.tiles.size!=1||e.id in ids)continue
        val end=apex(e);if(end.x>=centerX||!clear(end))continue
        search(listOf(end),e,abs(end.x-minX)+abs(end.y-centerY-3)*.3)
    }
    return best
}
private data class StationOutside(val a:Point,val b:Point,val tip:Point,val pad:Point,val edge:String)
private fun baseRaidRoute(g:Geometry,stations:List<Station>):RaidLayout?{
    val large=g.tiles.size==30
    val preferred=listOf(Lattice(-6,-4),Lattice(-6,-2),Lattice(-7,-1),Lattice(-7,1),Lattice(-6,2),Lattice(-6,4),Lattice(-5,5),Lattice(-4,6)).map{Lattice(it.x-if(large)1 else 0,it.y)}
    fun round(p:Point)=Lattice(kotlin.math.floor(p.x/(45*sqrt(3.0))+.5).toInt(),kotlin.math.floor(p.y/45+.5).toInt())
    fun outward(e:Edge):StationOutside {
        val a=lattice(g.vertices.getValue(e.ends[0])).xy();val b=lattice(g.vertices.getValue(e.ends[1])).xy()
        val m=(a+b)*.5;val dx=b.x-a.x;val dy=b.y-a.y;val n=sign(m.x*dy-m.y*dx)
        val tip=Point(m.x+n*dy*sqrt(3.0)/2,m.y-n*dx*sqrt(3.0)/2)
        val pad=if(abs(m.x)>abs(m.y))Point(tip.x+sign(m.x)*72,tip.y-9) else Point(tip.x,tip.y+sign(m.y)*66-9)
        return StationOutside(a,b,tip,pad,e.id)
    }
    val ids=stations.map{it.edge}.toSet();val stationArt=stations.map{outward(g.edges.getValue(it.edge))}.sortedBy{it.edge}
    val real=g.vertices.values.map{lattice(it).xy()};val playable=g.vertices.values.map(::lattice).toSet()
    val links=links(g,-6..6,-13..0);val maxY=g.tiles.maxOf{abs(it.y)}+2
    fun clearStop(p:Lattice,margin:Int=28)=p.x<0&&abs(p.y)<=maxY&&p !in playable&&real.all{p.xy().distance(it)>=48}&&stationArt.all{p.xy().distance(it.tip)>=18+margin}
    fun clearLink(a:Lattice,b:Lattice)=stationArt.all{lineDistance(it.tip,a.xy(),b.xy())>=23}
    fun pads(path:List<Lattice>):Pair<Map<String,Point>,Double>?{
        val stops=path.map{it.xy()};val shifts=linkedMapOf<String,Point>();val placed=mutableListOf<Point>();var total=0.0
        for(s in stationArt){
            val d=Point(s.pad.x-s.tip.x,s.pad.y-s.tip.y+9);val norm=hypot(d.x,d.y);val axis=d*(1/norm)
            var chosen:Point?=null;var added=0
            for(n in 0..48 step 6){
                val at=s.pad+axis*n.toDouble()
                if(stops.any{it.distance(at)<50}||stops.zipWithNext().any{lineDistance(at,it.first,it.second)<30}||real.any{it.distance(at)<40}||stationArt.any{it.tip.distance(at)<43}||placed.any{it.distance(at)<45}||stationArt.any{it.edge!=s.edge&&it.pad.distance(at)<45})continue
                chosen=at;added=n;break
            }
            val p=chosen?:return null
            placed+=p;total+=added/90.0;if(added!=0)shifts[s.edge]=p
        }
        return shifts to total
    }
    var best:RaidLayout?=null;var score=Double.POSITIVE_INFINITY
    fun search(path:List<Lattice>,cost:Double,edge:Edge){
        if(cost>=score)return
        if(path.size==8){
            if(path.first().y<=path.last().y-3&&clearStop(path.first(),30)){
                val shifts=pads(path)
                if(shifts!=null&&cost+shifts.second<score){best=RaidLayout(edge.id,path,shifts.first);score=cost+shifts.second}
            }
            return
        }
        val i=7-path.size;val from=path.first()
        for(p in links[from].orEmpty()){
            if(p in path||!clearStop(p)||!clearLink(p,from))continue
            val d=distance(p,preferred[i])/90
            search(listOf(p)+path,cost+d*d+if(p.y>from.y)2.0 else 0.0,edge)
        }
    }
    for(e in g.edges.values){
        if(e.tiles.size!=1||e.id in ids)continue
        val o=outward(e);val end=round(o.tip)
        if(end.x>=-2||end.y<0||abs(end.y)>maxY||!clearStop(end))continue
        val delta=o.tip.distance(preferred[7].xy())/90
        for(offset in offsets){
            val p=end+offset
            if(p !in links||!clearStop(p)||!clearLink(p,end)||lineDistance(p.xy(),o.a,o.b)<30)continue
            val d=distance(p,preferred[6])/90
            search(listOf(p,end),4*delta*delta+d*d+if(p.y>end.y)3.0 else 0.0,e)
        }
    }
    return best
}
