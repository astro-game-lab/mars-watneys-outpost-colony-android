package com.astrogamelab.colony.android

import android.content.pm.PackageManager
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.astrogamelab.colony.protocol.*
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.*

@RunWith(AndroidJUnit4::class)
class QualificationTest {
    @get:Rule val compose=createComposeRule()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val tv=instrumentation.targetContext.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    @Test fun nativeAuthorizationAndHome(){
        var state by mutableStateOf<Screen>(Screen.Authorize(DeviceChallenge("12345678","a".repeat(64),600,5,"https://colony-tv-auth.astrogamelab.workers.dev/api/spectator/v1/device/pair","https://colony-tv-auth.astrogamelab.workers.dev/api/spectator/v1/device/pair?code=12345678&proof="+"b".repeat(64)),600))
        var watched:String?=null
        val game=WatchGame("synthetic", "Atlas472", GameConfig(3,"fixed"),live=true)
        compose.setContent{ColonyApp(state,tv,{watched=it},{},{},{})}
        compose.onNodeWithText("Authorize this device").assertIsDisplayed()
        compose.onNodeWithContentDescription("Scan to authorize Colony").assertIsDisplayed()
        compose.runOnIdle{state=Screen.Home(HomeState("Nova123",listOf(game),listOf(game.copy(id="invite",`private`=true,inviter="Atlas472"))))}
        compose.onNodeWithText("Multiplayer games").assertIsDisplayed()
        compose.onNodeWithText("Accept").performClick()
        compose.runOnIdle{assertEquals("invite",watched)}
        compose.onNodeWithText("Atlas472").performClick()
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
}
