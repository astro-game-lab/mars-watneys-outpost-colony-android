package com.astrogamelab.colony.android

import android.content.pm.PackageManager
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import java.io.File
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.astrogamelab.colony.protocol.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.*
import java.util.zip.GZIPInputStream
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.*

@RunWith(AndroidJUnit4::class)
class QualificationTest {
    @get:Rule val compose=createAndroidComposeRule<FixtureActivity>()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val tv=instrumentation.targetContext.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    private fun capture(name:String){
        val dir=InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
            ?:instrumentation.targetContext.externalMediaDirs.firstOrNull()
            ?:requireNotNull(instrumentation.targetContext.getExternalFilesDir("qa"))
        dir.mkdirs()
        val img=compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir,"$name.png").outputStream().use{img.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun nativeAuthorizationAndHome(){
        var state by mutableStateOf<Screen>(Screen.Authorize(DeviceChallenge("12345678","a".repeat(64),600,5,"https://colony-tv-auth.astrogamelab.workers.dev/api/spectator/v1/device/pair","https://colony-tv-auth.astrogamelab.workers.dev/api/spectator/v1/device/pair?code=12345678&proof="+"b".repeat(64)),600))
        var watched:String?=null
        val game=WatchGame("synthetic", "Atlas472", GameConfig(3,"fixed"),live=true)
        compose.setContent{ColonyApp(state,tv,{watched=it},{},{},{})}
        compose.onNodeWithText("Authorize this device").assertIsDisplayed()
        compose.onNodeWithContentDescription("Scan to authorize Colony").assertIsDisplayed()
        capture("authorization")
        compose.runOnIdle{state=Screen.Home(HomeState("Nova123",
            listOf(game,WatchGame("game2","Rover163",GameConfig(3,"variable",gameType="frontier",scenarioId="into-the-unknown")),WatchGame("game3","Dust516",GameConfig(4,"fixed")),WatchGame("game4","Vega381",GameConfig(4,"variable",gameType="ascendancy"),`private`=true)),
            listOf(game.copy(id="invite",`private`=true,inviter="Atlas472"),game.copy(id="invite2",inviter="Rover163"),game.copy(id="invite3",inviter="Dust516"))))}
        compose.onNodeWithText("Multiplayer games").assertIsDisplayed()
        capture("home")
        compose.onNodeWithText("1 of 3").assertIsDisplayed()
        compose.onNodeWithText("›").performClick()
        compose.onNodeWithText("2 of 3").assertIsDisplayed()
        compose.onNodeWithText("‹").performClick()
        compose.onNodeWithText("Accept").performClick()
        compose.runOnIdle{assertEquals("invite",watched)}
        if(tv){
            compose.onNodeWithText("Atlas472").performSemanticsAction(SemanticsActions.RequestFocus)
            UiDevice.getInstance(instrumentation).pressDPadCenter()
        }else compose.onNodeWithText("Atlas472").performClick()
        compose.waitUntil(5000){watched=="synthetic"}
        compose.runOnIdle{assertEquals("synthetic",watched)}
    }
    @Test fun nativeGameAndControls(){
        val snapshot=instrumentation.context.assets.open("base-snapshot.json").bufferedReader().use{Json{ignoreUnknownKeys=true}.decodeFromString<PublicSnapshot>(it.readText())}
        var left=false
        val frame=FrameState("fixture",3,snapshot,lastDice=snapshot.view.lastRoll)
        compose.setContent{ColonyApp(Screen.Watching("fixture","Nova123",frame),tv,{},{},{left=true},{})}
        compose.onNodeWithTag("zoom-out").assertIsDisplayed().performClick()
        compose.onNodeWithTag("zoom-in").assertIsEnabled().performClick()
        compose.onNodeWithText("Nova123").assertIsDisplayed()
        if(tv){
            compose.onNodeWithTag("pan").performClick()
            val remote=UiDevice.getInstance(instrumentation)
            remote.pressDPadRight();remote.pressBack()
        }
        compose.onNodeWithTag("menu").performClick()
        compose.onNodeWithText("Leave game").performClick()
        compose.onNodeWithText("Stop watching this game?").assertIsDisplayed()
        compose.onNodeWithText("Leave game").performClick()
        compose.runOnIdle{assertTrue(left)}
    }
    @Test fun opensAllPublicConfigurations(){
        val json=Json{ignoreUnknownKeys=true}
        var state by mutableStateOf<Screen>(Screen.Loading)
        compose.setContent{ColonyApp(state,tv,{},{},{},{})}
        var count=0
        for(i in 1..6){
            // AAPT transparently expands .gz input assets and strips the extension.
            val source=runCatching{instrumentation.context.assets.open("public-fixtures-$i.json")}.getOrElse{GZIPInputStream(instrumentation.context.assets.open("public-fixtures-$i.json.gz"))}
            val cases=source.bufferedReader().use{json.parseToJsonElement(it.readText()).jsonArray}
            for(case in cases){
                val fixture=case.jsonObject
                val id=fixture["id"]!!.jsonPrimitive.content
                val snap=json.decodeFromJsonElement<PublicSnapshot>(fixture["expected"]!!)
                compose.runOnIdle{state=Screen.Watching(id,"Nova123",FrameState(id,3,snap,lastDice=snap.view.lastRoll))}
                compose.waitForIdle()
                compose.onNodeWithTag("zoom-out").assertIsDisplayed()
                val representative=id in setOf("base-4-fixed","ascendancy-4-fixed")||id.startsWith("dominion-deep-frontier-4-")||id=="frontier-sentinel-outbreak-4-fixed"
                if(representative)capture("$id-zoom-in")
                compose.onNodeWithTag("zoom-out").performClick()
                compose.waitForIdle()
                compose.onNodeWithTag("zoom-in").assertIsDisplayed()
                if(representative)capture("$id-zoom-out")
                compose.onNodeWithTag("zoom-in").performClick()
                count++
            }
        }
        assertEquals(106,count)
    }

}
