package com.astrogamelab.colony.render

import com.astrogamelab.colony.protocol.*
import kotlinx.serialization.json.*
import java.util.zip.GZIPInputStream
import org.junit.Assert.*
import org.junit.Test

class RenderGeometryTest {
    private val json=Json{ignoreUnknownKeys=true}
    private val manifest by lazy{javaClass.getResourceAsStream("/manifest.json")!!.bufferedReader().use{json.parseToJsonElement(it.readText()).jsonObject.getValue("fixtures").jsonArray}}
    private val shardCount get()=(manifest.size+17)/18
    private fun assertPoint(p:Point,raw:JsonElement){
        val xy=raw.jsonArray
        assertEquals(xy[0].jsonPrimitive.double,p.x,1e-6)
        assertEquals(xy[1].jsonPrimitive.double,p.y,1e-6)
    }
    private fun discoveryReference(v:PublicView,ref:JsonObject){
        val world=WorldGeometry(v)
        val stops=marauderRoute(v)?.stops?.map{world.coord(it.x.toDouble(),it.y.toDouble())}.orEmpty()
        val anchors=world.discoveryGuideAnchors(stops)
        val envelope=ref.getValue("guideEnvelope").jsonObject
        assertEquals(envelope.getValue("left").jsonPrimitive.double,anchors.left-42,1e-6)
        assertEquals(envelope.getValue("right").jsonPrimitive.double,anchors.right+42,1e-6)
        val layout=world.discoveryPieces()
        val rr=ref.getValue("rovers").jsonArray
        val dd=ref.getValue("depots").jsonArray
        assertEquals(rr.size,layout.rovers.size);assertEquals(dd.size,layout.depots.size)
        fun verifyCargo(actual:List<VisibleCargo>,raw:JsonObject){
            val expected=raw.getValue("cargoLayout").jsonArray
            assertEquals(expected.size,actual.size)
            for((cargo,entry) in actual.zip(expected)){
                val c=entry.jsonObject
                assertEquals(c.getValue("id").jsonPrimitive.content,cargo.id)
                assertEquals(c.getValue("kind").jsonPrimitive.content,cargo.kind)
                assertEquals(c.getValue("quantity").jsonPrimitive.int,cargo.quantity)
                assertEquals(c.getValue("radius").jsonPrimitive.double,cargo.radius,1e-6)
                assertPoint(cargo.at,c.getValue("at"))
            }
        }
        for((rover,entry) in layout.rovers.zip(rr)){
            val r=entry.jsonObject;assertEquals(r.getValue("id").jsonPrimitive.content,rover.rover.id)
            assertPoint(rover.at,r.getValue("at"));verifyCargo(rover.cargo,r)
        }
        for((depot,entry) in layout.depots.zip(dd)){
            val d=entry.jsonObject;assertEquals(d.getValue("vertex").jsonPrimitive.content,depot.vertex)
            assertPoint(depot.at,d.getValue("at"));verifyCargo(depot.cargo,d)
        }
    }
    @Test fun cameraRequiresUsableViewportWithoutChangingValidFit(){
        for((w,h) in listOf(0.0 to 900.0,900.0 to 0.0,40.0 to 500.0,500.0 to 40.0,39.0 to 39.0,Double.NaN to 500.0,500.0 to Double.POSITIVE_INFINITY)){
            assertFalse("Transient viewport $w x $h",canFitCamera(w,h,20.0))
        }
        assertTrue(canFitCamera(41.0,41.0,20.0))
        assertTrue(canFitCamera(1920.0,966.0,20.0))
        val scene=Extents(-900.0,-450.0,900.0,450.0)
        val camera=fitCamera(scene,1920.0,966.0,1.1,20.0)
        assertEquals(scene.center,camera.center)
        assertEquals(minOf(1.1,1880.0/1800.0,926.0/900.0),camera.scale,1e-9)
    }
    @Test fun everyLogisticsHubArrowPointsToItsFixedCarrierOrigin(){
        val cases=(1..shardCount).flatMap{i->
            GZIPInputStream(javaClass.getResourceAsStream("/public-fixtures-$i.json.gz")!!).bufferedReader().use{json.parseToJsonElement(it.readText()).jsonArray}
        }
        val covered=mutableSetOf<Pair<String,Int>>()
        var hubCount=0
        for(item in cases){
            val snap=json.decodeFromJsonElement<PublicSnapshot>(item.jsonObject["expected"]!!)
            val v=snap.view;val world=WorldGeometry(v);val pg=v.prosperityGeometry?:continue
            val hubs=pg.logisticsHubs
            for(tile in world.graph.tiles.filter{it.id !in hubs})assertTrue(world.carrierOriginArrows(tile.id).isEmpty())
            if(hubs.isEmpty())continue
            covered+=v.config.scenarioId!! to v.config.seats
            assertEquals(if(v.config.seats<=4)1 else 2,hubs.size)
            for(hub in hubs){
                hubCount++
                val center=world.tile(hub);val arrows=world.carrierOriginArrows(hub)
                val tile=world.graph.tiles.single{it.id==hub}
                assertEquals(3,arrows.size)
                assertEquals(pg.carrierOrigins.filter{it.hub==hub}.toSet(),arrows.map{it.origin}.toSet())
                assertEquals(setOf(0,2,4),arrows.map{tile.corners.indexOf(it.origin.from)}.toSet())
                for(a in arrows){
                    val from=world.vertex(a.origin.from);val to=world.vertex(a.origin.to);val radius=from.distance(center)
                    val edge=world.graph.edges.getValue(a.origin.edge)
                    assertEquals(setOf(a.origin.from,a.origin.to),edge.ends.toSet())
                    assertFalse(edge.tiles.contains(hub))
                    val depth=radius*3.5/90.0
                    val headBase=(a.left+a.right)*.5
                    assertEquals(radius*.80,center.distance(a.tip),1e-6)
                    assertEquals(radius*.20,from.distance(a.tip),1e-6)
                    assertEquals(radius*.80-depth,center.distance(headBase),1e-6)
                    assertEquals(depth,headBase.distance(a.tip),1e-6)
                    assertEquals(2*kotlin.math.sqrt(3.0)*depth,a.left.distance(a.right),1e-6)
                    assertEquals(radius*1.8/90.0,a.stroke,1e-6)
                    // A shaftless, wide 120 degree tip; both sides are exactly 2*depth.
                    assertEquals(2*depth,a.left.distance(a.tip),1e-6)
                    assertEquals(2*depth,a.right.distance(a.tip),1e-6)
                    assertTrue(center.distance(to)>radius)
                    assertTrue(a.tip.distance(to)<headBase.distance(to))
                    for(point in listOf(a.tip,a.left,a.right))assertTrue(point.distance(center)<radius)
                }
            }
        }
        assertEquals(setOf("trade-routes","territorial-trade").flatMap{s->(3..6).map{s to it}}.toSet(),covered)
        assertEquals(12,hubCount)
    }
    @Test fun exactRoutesAndCameraAcrossEveryConfiguration(){
        val refs=javaClass.getResourceAsStream("/render-reference.json")!!.bufferedReader().use{json.parseToJsonElement(it.readText()).jsonArray}.associateBy{it.jsonObject["id"]!!.jsonPrimitive.content}
        var count=0
        for(i in 1..shardCount){
            val array=GZIPInputStream(javaClass.getResourceAsStream("/public-fixtures-$i.json.gz")!!).bufferedReader().use{json.parseToJsonElement(it.readText()).jsonArray}
            for(item in array){
                val fixture=item.jsonObject;val id=fixture["id"]!!.jsonPrimitive.content
                val snapshot=json.decodeFromJsonElement<PublicSnapshot>(fixture["expected"]!!)
                val v=snapshot.view;val ref=refs.getValue(id).jsonObject["route"]
                val route=marauderRoute(v)
                if(ref==JsonNull)assertNull(id,route)else {
                    assertNotNull(id,route)
                    val expected=ref!!.jsonObject
                    assertEquals(id,expected["edge"]!!.jsonPrimitive.content,route!!.edge)
                    val coords=expected["stops"]!!.jsonArray.map{it.jsonArray.let{xy->Lattice(xy[0].jsonPrimitive.int,xy[1].jsonPrimitive.int)}}
                    assertEquals(id,coords,route.stops)
                    route.stops.zipWithNext().forEach{(a,b)->assertEquals(90.0,a.xy().distance(b.xy()),0.0001)}
                    val pads=expected["pads"]?.jsonObject?:JsonObject(emptyMap())
                    assertEquals(id,pads.keys,route.pads.keys)
                    pads.forEach{(k,xy)->val p=route.pads.getValue(k);assertEquals(xy.jsonArray[0].jsonPrimitive.double,p.x,1e-5);assertEquals(xy.jsonArray[1].jsonPrimitive.double,p.y,1e-5)}
                }
                if(v.version==6){
                    val fullRef=refs.getValue(id).jsonObject
                    discoveryReference(v,fullRef.getValue("discovery").jsonObject)
                    // Static layout is invariant even when the Pirate is taken from its
                    // parked frame or cargo/rovers appear at the outer board edge.
                    val wg=WorldGeometry(v)
                    val stops=route?.stops?.map{wg.coord(it.x.toDouble(),it.y.toDouble())}.orEmpty()
                    val layout=wg.discoveryGuideLayout(stops)
                    val physical=wg.graph.vertices.keys.map(wg::vertex)+v.discoveryGeometry?.surveySites.orEmpty().flatMap(wg::surveyCorners)
                    val expectedRight=maxOf(physical.maxOf{it.x},stops.maxOfOrNull{it.x+28}?:Double.NEGATIVE_INFINITY)
                    assertEquals(id,expectedRight+42.0,layout.missionProgressLeft,1e-6)
                    val d=requireNotNull(v.discovery)
                    if(d.pirate!=null){
                        val parked=WorldGeometry(v.copy(discovery=d.copy(pirate=DiscoveryPirate())))
                        val atTile=v.tiles.first{it.resource!="unknown"}.id
                        val moved=WorldGeometry(v.copy(discovery=d.copy(pirate=DiscoveryPirate(owner=0,hex=atTile),rovers=emptyMap(),depots=emptyMap())))
                        assertEquals(id,layout,parked.discoveryGuideLayout(stops))
                        assertEquals(id,layout,moved.discoveryGuideLayout(stops))
                        parked.discoveryPiratePosition()?.let{p->
                            assertTrue(id,p.x-EXPEDITION_PIRATE_RADIUS>=layout.scene.left&&p.x+EXPEDITION_PIRATE_RADIUS<=layout.scene.right)
                            assertTrue(id,p.y-EXPEDITION_PIRATE_RADIUS>=layout.scene.top&&p.y+EXPEDITION_PIRATE_RADIUS<=layout.scene.bottom)
                        }
                    }
                    val scenes=fixture["scenes"]?.jsonArray.orEmpty();val expectedScenes=fullRef.getValue("scenes").jsonArray
                    assertEquals(expectedScenes.size,scenes.size)
                    for((scene,expected) in scenes.zip(expectedScenes)){
                        assertEquals(scene.jsonObject.getValue("features"),expected.jsonObject.getValue("features"))
                        val next=json.decodeFromJsonElement<PublicSnapshot>(scene.jsonObject.getValue("expected")).view
                        discoveryReference(next,expected.jsonObject.getValue("layout").jsonObject)
                        assertEquals(id,layout,WorldGeometry(next).discoveryGuideLayout(stops))
                    }
                }
                val world=WorldGeometry(v)
                val w=world.bounds(route?.stops?.map{world.coord(it.x.toDouble(),it.y.toDouble())}.orEmpty())
                val camera=fitCamera(w,1920.0,966.0,1.1)
                val a=camera.screen(Point(w.left,w.top),1920.0,966.0)
                val b=camera.screen(Point(w.right,w.bottom),1920.0,966.0)
                assertTrue(id,a.x>=31.99&&a.y>=31.99&&b.x<=1888.01&&b.y<=934.01)
                assertEquals(w.center.x,camera.world(Point(960.0,483.0),1920.0,966.0).x,1e-6)
                count++
            }
        }
        assertEquals(manifest.size,count)
        assertTrue(count>=174)
    }
}
