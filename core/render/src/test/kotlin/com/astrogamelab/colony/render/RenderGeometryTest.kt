package com.astrogamelab.colony.render

import com.astrogamelab.colony.protocol.*
import kotlinx.serialization.json.*
import java.util.zip.GZIPInputStream
import org.junit.Assert.*
import org.junit.Test

class RenderGeometryTest {
    private val json=Json{ignoreUnknownKeys=true}
    @Test fun exactRoutesAndCameraAcrossEveryConfiguration(){
        val refs=javaClass.getResourceAsStream("/render-reference.json")!!.bufferedReader().use{json.parseToJsonElement(it.readText()).jsonArray}.associateBy{it.jsonObject["id"]!!.jsonPrimitive.content}
        var count=0
        for(i in 1..9){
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
        assertEquals(146,count)
    }
}
