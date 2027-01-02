package com.astrogamelab.colony.android

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int

// Economy rules are authoritative upstream; only presentation order changes.
internal fun orderedResourceRecipe(recipe:JsonObject)=listOf("P","M","O","F","W").joinToString(""){key->key.repeat(recipe[key]?.jsonPrimitive?.int?:0)}
internal const val INSPECTION_DURATION_MS=5000L
internal data class MapInspection(val text:String,val request:Long)
