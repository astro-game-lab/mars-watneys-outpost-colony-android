package com.astrogamelab.colony.android

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class MapPresentationTest {
    @Test fun discoveryBuildingCostsUseCanonicalResourceOrderWithoutChangingCounts(){
        val colonist=buildJsonObject{put("M",1);put("P",1);put("O",1);put("F",1)}
        assertEquals("PMOF",orderedResourceRecipe(colonist))
        val mixed=buildJsonObject{put("W",3);put("F",2);put("O",1);put("M",1);put("P",2)}
        assertEquals("PPMOFFWWW",orderedResourceRecipe(mixed))
        assertEquals("",orderedResourceRecipe(buildJsonObject{}))
        assertEquals(5000L,INSPECTION_DURATION_MS)
    }
}
