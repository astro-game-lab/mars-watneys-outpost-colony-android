package com.astrogamelab.colony.render

import org.junit.Assert.*
import com.astrogamelab.colony.protocol.DiscoveryCargo
import org.junit.Test

class DiscoveryGeometryTest {
    @Test fun lanesHaveNoProgressEndpointUnlessComplete(){
        for(steps in listOf(3,4,5,6,7,8,9,10))for(row in 0..5)for(progress in 0..steps){
            val lane=missionLane(progress,steps,row)
            assertEquals(242.0,lane.start.distance(lane.end),1e-9)
            assertEquals(steps,lane.ticks.size)
            assertEquals(progress==steps,lane.complete)
            assertEquals(242.0*progress/steps,lane.start.distance(lane.progress),1e-9)
            assertTrue(lane.ticks.all{it.x>lane.start.x&&it.x<=lane.end.x&&it.y==lane.start.y})
            assertEquals(7.5+row*15.0,lane.start.y,1e-9)
        }
    }
    @Test fun roverPositionsShareMidpointAndStaySeparated(){
        for(a in listOf(Point(-45.0,0.0),Point(34.0,52.0),Point(13.0,9.0))){
            val b=a+Point(77.94228634059948,45.0)
            val middle=(a+b)*.5
            assertEquals(listOf(middle),expeditionRoverPositions(a,b,1))
            val pair=expeditionRoverPositions(a,b,2)
            assertEquals(32.0,pair[0].distance(pair[1]),1e-9)
            assertEquals(middle.x,(pair[0].x+pair[1].x)*.5,1e-9)
            assertEquals(middle.y,(pair[0].y+pair[1].y)*.5,1e-9)
        }
    }
    @Test fun cargoUsesApprovedTouchAndDistinctStackGeometry(){
        val at=Point(120.0,60.0)
        val same=layoutDiscoveryCargo(at,EXPEDITION_ROVER_RADIUS,listOf(DiscoveryCargo("crew","b"),DiscoveryCargo("crew","a")),emptyList())
        assertEquals(listOf("a","b"),same.map{it.id})
        assertEquals(2,same[0].quantity)
        assertEquals(11.1,same[0].radius,1e-9)
        assertEquals(EXPEDITION_ROVER_RADIUS+11.1-.65,same[0].at.distance(at),1e-9)
        assertEquals(5.0,same[0].at.distance(same[1].at),1e-9)
        assertTrue(same[0].at.x>at.x&&same[0].at.y<at.y)
        val distinct=layoutDiscoveryCargo(at,EXPEDITION_DEPOT_RADIUS,listOf(DiscoveryCargo("prototype","c"),DiscoveryCargo("crew","b")),emptyList())
        assertEquals(listOf("crew","prototype"),distinct.map{it.kind})
        assertEquals(13.5,distinct[0].radius,1e-9)
        assertEquals(1,distinct[0].quantity)
        assertEquals(2*13.5+1.2,distinct[0].at.distance(distinct[1].at),1e-9)
        val blocked=layoutDiscoveryCargo(at,EXPEDITION_ROVER_RADIUS,listOf(DiscoveryCargo("crew","a")),listOf(CargoObstacle(same[0].at,20.0)))
        assertEquals(1,blocked.size)
        assertTrue("Alternative upper-left corner",blocked[0].at.x<at.x&&blocked[0].at.y<at.y)
        assertTrue(layoutDiscoveryCargo(at,EXPEDITION_ROVER_RADIUS,emptyList(),emptyList()).isEmpty())
    }
    @Test fun transientRoverAndDeliveryChevronHaveExactGeometry(){
        val a=Point(0.0,0.0);val b=Point(90.0,0.0)
        val pass=expeditionTransitPosition(a,b)
        assertEquals(Point(45.0,32.0),pass)
        val pair=expeditionRoverPositions(a,b,2)
        assertTrue(pair.all{it.distance(pass)>2*EXPEDITION_ROVER_RADIUS})
        val chevron=missionDeliveryChevron(Point(0.0,0.0),Point(0.0,-90.0))
        assertEquals(3,chevron.size)
        assertEquals(Point(0.0,-72.0),chevron[1])
        assertEquals(7.0,chevron[0].distance(chevron[1]),1e-6)
        assertEquals(7.0,chevron[2].distance(chevron[1]),1e-6)
        assertTrue(chevron.all{it.distance(Point(0.0,0.0))<90})
    }

    @Test fun rightAndLeftOuterCargoAndTransitStayOutsideFixedGuideGutter(){
        val envelope=HorizontalGuideEnvelope(-42.0,242.0)
        val cargo=listOf(DiscoveryCargo("crew","x"),DiscoveryCargo("prototype","y"))
        for(x in listOf(0.0,200.0)){
            val at=Point(x,0.0)
            val layout=layoutDiscoveryCargo(at,EXPEDITION_DEPOT_RADIUS,cargo,emptyList(),envelope)
            assertEquals(2,layout.size)
            assertTrue(layout.all{envelope.overflow(it.at,it.radius+.75)==0.0})
            val a=Point(x,-45.0);val b=Point(x,45.0)
            val p=expeditionTransitPosition(if(x==0.0)a else b,if(x==0.0)b else a,envelope)
            assertEquals(32.0,p.distance(at),1e-9)
            assertTrue(envelope.overflow(p,EXPEDITION_ROVER_RADIUS+5.0)==0.0)
            assertTrue(if(x==0.0)p.x>x else p.x<x)
        }
        val at=Point(200.0,0.0)
        val unconstrained=layoutDiscoveryCargo(at,EXPEDITION_DEPOT_RADIUS,cargo,emptyList())
        assertTrue(unconstrained.any{envelope.overflow(it.at,it.radius+.75)>0})
        assertEquals(layoutDiscoveryCargo(Point(100.0,0.0),EXPEDITION_DEPOT_RADIUS,cargo,emptyList()),layoutDiscoveryCargo(Point(100.0,0.0),EXPEDITION_DEPOT_RADIUS,cargo,emptyList(),envelope))
    }

}
