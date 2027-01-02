package com.astrogamelab.colony.android

import android.content.pm.PackageManager
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.astrogamelab.colony.render.*
import androidx.compose.ui.geometry.Offset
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
    private val fixtureManifest by lazy{instrumentation.context.assets.open("manifest.json").bufferedReader().use{Json.parseToJsonElement(it.readText()).jsonObject.getValue("fixtures").jsonArray}}
    private val shardCount get()=(fixtureManifest.size+17)/18
    private fun fixtureShard(i:Int):JsonArray{
        val source=runCatching{instrumentation.context.assets.open("public-fixtures-$i.json")}.getOrElse{GZIPInputStream(instrumentation.context.assets.open("public-fixtures-$i.json.gz"))}
        return source.bufferedReader().use{Json.parseToJsonElement(it.readText()).jsonArray}
    }
    private fun fixture(id:String):JsonObject{
        for(i in 1..shardCount)for(case in fixtureShard(i))if(case.jsonObject.getValue("id").jsonPrimitive.content==id)return case.jsonObject
        error("Missing public fixture $id")
    }
    private fun captureImage(viewport:SemanticsNodeInteraction):androidx.compose.ui.graphics.ImageBitmap{
        // Compose's PixelCopy/window force-redraw can transiently time out on a freshly
        // attached emulator surface. Retry ONLY that capture failure once, never an
        // assertion, geometry mismatch or pixel comparison.
        return try{viewport.captureToImage()}catch(e:ComposeTimeoutException){
            if(e.stackTrace.none{it.className=="androidx.compose.ui.test.android.WindowCapture_androidKt"&&it.methodName=="forceRedraw"})throw e
            compose.waitForIdle()
            viewport.captureToImage()
        }
    }
    private fun renderedMapPixels(viewport:SemanticsNodeInteraction):IntArray{
        val bmp=captureImage(viewport).asAndroidBitmap()
        val x=bmp.width/4;val y=bmp.height/3;val width=bmp.width/2;val height=bmp.height/3
        return IntArray(width*height).also{bmp.getPixels(it,0,width,x,y,width,height)}
    }
    private fun capture(name:String){
        val dir=InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
            ?:instrumentation.targetContext.externalMediaDirs.firstOrNull()
            ?:requireNotNull(instrumentation.targetContext.getExternalFilesDir("qa"))
        dir.mkdirs()
        val img=captureImage(compose.onRoot()).asAndroidBitmap()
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
        // RC2: actual emulator screenshots and geometry checks of the web-style top panels.
        val title=compose.onNodeWithTag("game-title")
        title.assertIsDisplayed()
        val player=compose.onNodeWithTag("player-0").assertIsDisplayed()
        val playerBounds=player.fetchSemanticsNode().boundsInRoot
        if(tv)assertTrue(title.fetchSemanticsNode().boundsInRoot.height >
            compose.onNodeWithText(snapshot.names[0],useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.height)
        capture("rc2-title")
        compose.onNodeWithTag("menu").performClick()
        val menuPanel=compose.onNodeWithTag("menu-panel").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val root=compose.onRoot().fetchSemanticsNode().boundsInRoot
        val status=compose.onNodeWithTag("state-panel").fetchSemanticsNode().boundsInRoot
        assertEquals(root.width,menuPanel.width,1f)
        assertEquals(status.bottom,menuPanel.top,1f)
        compose.onNodeWithContentDescription("Leave game").assertIsDisplayed()
        compose.onNodeWithContentDescription("Hide Building costs").assertIsDisplayed()
        compose.onNodeWithContentDescription("Hide Mission").assertIsDisplayed()
        compose.onNodeWithText("Hide Building costs").assertDoesNotExist()
        capture("rc2-menu")
        compose.onNodeWithContentDescription("Hide Building costs").performClick()
        compose.onNodeWithTag("menu-panel").assertDoesNotExist()
        compose.onNodeWithTag("menu").performClick()
        compose.onNodeWithContentDescription("Show Building costs").performClick()
        compose.onNodeWithTag("menu-panel").assertDoesNotExist()
        player.performClick()
        val close=compose.onNodeWithContentDescription("Close player information").assertIsDisplayed()
        val selectedPanel=compose.onNodeWithTag("player-panel").fetchSemanticsNode().boundsInRoot
        val closeBounds=close.fetchSemanticsNode().boundsInRoot
        assertTrue(closeBounds.top>selectedPanel.top)
        assertTrue(closeBounds.bottom<selectedPanel.bottom)
        assertEquals(closeBounds.width,closeBounds.height,1f)
        assertEquals(playerBounds,player.fetchSemanticsNode().boundsInRoot)
        capture("rc2-player-information")
        close.performClick()
        compose.onNodeWithContentDescription("Close player information").assertDoesNotExist()
        compose.onNodeWithTag("menu").performClick()
        compose.onNodeWithContentDescription("Leave game").performClick()
        compose.onNodeWithText("Stop watching this game?").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        capture("rc2-leave-confirmation")
        compose.onNodeWithContentDescription("Leave game").performClick()
        compose.runOnIdle{assertTrue(left)}
    }
    @Test fun transientTopPanelsNeverMoveOrRescaleMap(){
        val snap=instrumentation.context.assets.open("base-snapshot.json").bufferedReader().use{Json{ignoreUnknownKeys=true}.decodeFromString<PublicSnapshot>(it.readText())}
        val frame=FrameState("overlay",3,snap,lastDice=snap.view.lastRoll)
        var state by mutableStateOf(Screen.Watching("overlay","Nova123",frame))
        compose.setContent{ColonyApp(state,tv,{},{},{},{})}
        val viewport=compose.onNodeWithTag("map-viewport").assertIsDisplayed()
        val canvas=compose.onNodeWithTag("map-canvas").assertIsDisplayed()
        val turnPanel=compose.onNodeWithTag("state-panel").assertIsDisplayed()
        val viewportBounds=viewport.fetchSemanticsNode().boundsInRoot
        val canvasBounds=canvas.fetchSemanticsNode().boundsInRoot
        val stateBounds=turnPanel.fetchSemanticsNode().boundsInRoot
        fun checkBounds(){
            assertEquals("viewport moved",viewportBounds,viewport.fetchSemanticsNode().boundsInRoot)
            assertEquals("canvas moved",canvasBounds,canvas.fetchSemanticsNode().boundsInRoot)
            assertEquals("persistent state row moved",stateBounds,turnPanel.fetchSemanticsNode().boundsInRoot)
        }
        // Below the transient panel, compare actual rendered pixels, not just layout.
        fun lowerMapPixels()=renderedMapPixels(viewport)
        fun activate(node:SemanticsNodeInteraction){
            if(tv){
                node.performSemanticsAction(SemanticsActions.RequestFocus)
                UiDevice.getInstance(instrumentation).pressDPadCenter()
            }else node.performTouchInput{click()}
        }
        for(zoomedOut in listOf(false,true)){
            if(zoomedOut)activate(compose.onNodeWithTag("zoom-out"))
            if(!zoomedOut&&tv){
                activate(compose.onNodeWithTag("pan"))
                val remote=UiDevice.getInstance(instrumentation)
                remote.pressDPadRight();remote.pressBack()
            }else if(!zoomedOut){
                canvas.performTouchInput{swipe(center,center.copy(x=center.x-width*.10f),250)}
            }
            // Start each zoom state from the exact same pan position before changing panels.
            val before=lowerMapPixels()
            fun sameMap(){checkBounds();assertArrayEquals("map changed beneath overlays at zoomedOut=$zoomedOut",before,lowerMapPixels())}
            // A persistent status message uses the same event/inspection overlay slot.
            compose.runOnIdle{state=state.copy(message="Test event notice")}
            val event=compose.onNodeWithTag("event-panel").assertIsDisplayed()
            val eventBounds=event.fetchSemanticsNode().boundsInRoot
            assertEquals(viewportBounds.top,eventBounds.top,1f)
            sameMap()
            activate(compose.onNodeWithTag("menu"))
            val menu=compose.onNodeWithTag("menu-panel").assertIsDisplayed()
            assertEquals(viewportBounds.top,menu.fetchSemanticsNode().boundsInRoot.top,1f)
            assertTrue(menu.fetchSemanticsNode().boundsInRoot.height>eventBounds.height)
            event.assertDoesNotExist()
            if(tv)compose.onNodeWithContentDescription("Leave game").assertIsFocused()
            sameMap()
            // Selecting a player while menu is open replaces it, not adds a second row.
            activate(compose.onNodeWithTag("player-0"))
            menu.assertDoesNotExist()
            val playerPanel=compose.onNodeWithTag("player-panel").assertIsDisplayed()
            assertEquals(viewportBounds.top,playerPanel.fetchSemanticsNode().boundsInRoot.top,1f)
            assertTrue(playerPanel.fetchSemanticsNode().boundsInRoot.height>eventBounds.height)
            event.assertDoesNotExist()
            sameMap()
            activate(compose.onNodeWithContentDescription("Close player information"))
            playerPanel.assertDoesNotExist()
            event.assertIsDisplayed()
            if(tv)compose.onNodeWithTag("player-0").assertIsFocused()
            sameMap()
            // Opening the menu again and confirming/backing out also cannot resize the map.
            activate(compose.onNodeWithTag("menu"))
            activate(compose.onNodeWithContentDescription("Leave game"))
            compose.onNodeWithText("Stop watching this game?").assertIsDisplayed()
            sameMap()
            activate(compose.onNodeWithContentDescription("Back"))
            menu.assertIsDisplayed()
            activate(compose.onNodeWithTag("menu"))
            event.assertIsDisplayed()
            compose.runOnIdle{state=state.copy(message=null)}
            event.assertDoesNotExist()
            sameMap()
        }
        // Exercise a real queued game event independently of the persistent status notice.
        val notice=PublicEvent(EventId(4,0),"structure",buildJsonObject{put("actor",0);put("kind","habitat")})
        val before=lowerMapPixels()
        compose.runOnIdle{state=state.copy(events=listOf(notice))}
        compose.waitUntil(5000){compose.onAllNodesWithTag("event-panel").fetchSemanticsNodes().isNotEmpty()}
        checkBounds()
        assertArrayEquals(before,lowerMapPixels())
        compose.waitUntil(5000){compose.onAllNodesWithTag("event-panel").fetchSemanticsNodes().isEmpty()}
        checkBounds()
        assertArrayEquals(before,lowerMapPixels())
    }
    @Test fun collapsedViewportRecoversWithoutLosingPanOrZoom(){
        val snap=instrumentation.context.assets.open("base-snapshot.json").bufferedReader().use{Json{ignoreUnknownKeys=true}.decodeFromString<PublicSnapshot>(it.readText())}
        val frame=FrameState("resize",3,snap,lastDice=snap.view.lastRoll)
        val state=Screen.Watching("resize","Nova123",frame)
        var collapsed by mutableStateOf(true)
        compose.setContent{
            Box(Modifier.fillMaxSize()){
                Box(if(collapsed)Modifier.fillMaxWidth().height(20.dp)else Modifier.fillMaxSize()){
                    ColonyApp(state,tv,{},{},{},{})
                }
            }
        }
        val canvas=compose.onNodeWithTag("map-canvas")
        canvas.assertDoesNotExist()
        compose.runOnIdle{collapsed=false}
        canvas.assertIsDisplayed()
        if(tv){
            compose.onNodeWithTag("pan").performClick()
            UiDevice.getInstance(instrumentation).apply{pressDPadRight();pressBack()}
        }else canvas.performTouchInput{swipe(center,center.copy(x=center.x-width*.18f),250)}
        val viewport=compose.onNodeWithTag("map-viewport").assertIsDisplayed()
        val before=renderedMapPixels(viewport)
        val bounds=canvas.fetchSemanticsNode().boundsInRoot
        compose.runOnIdle{collapsed=true}
        canvas.assertDoesNotExist()
        compose.runOnIdle{collapsed=false}
        canvas.assertIsDisplayed()
        assertEquals(bounds,canvas.fetchSemanticsNode().boundsInRoot)
        assertArrayEquals("Panned map must survive collapsed layout",before,renderedMapPixels(viewport))
        compose.onNodeWithTag("zoom-out").assertIsEnabled().performClick()
        val overview=renderedMapPixels(viewport)
        compose.runOnIdle{collapsed=true}
        canvas.assertDoesNotExist()
        compose.runOnIdle{collapsed=false}
        canvas.assertIsDisplayed()
        compose.onNodeWithTag("zoom-in").assertIsEnabled()
        assertArrayEquals("Overview camera must survive collapsed layout",overview,renderedMapPixels(viewport))
    }
    @Test fun publicVpAndFinishModalExitsPan(){
        val raw=instrumentation.context.assets.open("base-snapshot.json").bufferedReader().use{Json{ignoreUnknownKeys=true}.decodeFromString<PublicSnapshot>(it.readText())}
        val players=raw.view.players.map{if(it.id==0)it.copy(points=9,vpCards=3) else it.copy(vpCards=0)}
        val start=raw.copy(view=raw.view.copy(players=players,phase="action",winner=null))
        fun watching(s:PublicSnapshot,seq:Long)=Screen.Watching("vp-final","Nova123",FrameState("vp-final",seq,s,lastDice=s.view.lastRoll))
        var state by mutableStateOf<Screen>(watching(start,3))
        var left by mutableStateOf(false)
        compose.setContent{ColonyApp(state,tv,{},{},{left=true},{})}
        compose.onNodeWithTag("player-0").assertIsDisplayed()
        compose.onNodeWithTag("player-0").performClick()
        compose.onNodeWithText("9 VP",substring=true).assertIsDisplayed()
        compose.onNodeWithText("3 VP cards",substring=true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Close player information").performClick()
        if(tv){
            compose.onNodeWithTag("pan").performClick()
            compose.onNodeWithText("Pan map · Back to exit").assertIsDisplayed()
            UiDevice.getInstance(instrumentation).pressDPadRight()
        }
        val end=start.copy(view=start.view.copy(phase="finished",winner=0,
            players=players.map{if(it.id==0)it.copy(points=10,vpCards=4)else it}))
        compose.runOnIdle{state=watching(end,4)}
        compose.onNodeWithTag("finished-dialog").assertIsDisplayed()
        compose.onNodeWithText(start.names[0]+" won").assertIsDisplayed()
        compose.onNodeWithText("Pan map · Back to exit").assertDoesNotExist()
        val leave=compose.onNodeWithTag("finished-leave").assertIsDisplayed()
        if(tv){
            leave.assertIsFocused()
            val remote=UiDevice.getInstance(instrumentation)
            remote.pressDPadRight()
            leave.assertIsFocused()
            remote.pressDPadCenter()
        }else leave.performClick()
        compose.waitUntil(5000){left}
    }
    @Test fun publicPlayerPanelPluralizesCounts(){
        val raw=instrumentation.context.assets.open("base-snapshot.json").bufferedReader().use{Json{ignoreUnknownKeys=true}.decodeFromString<PublicSnapshot>(it.readText())}
        fun watching(n:Int):Screen.Watching{
            val players=raw.view.players.map{
                if(it.id==0)it.copy(vpCards=n,inventory=it.inventory.copy(road=15-n,habitat=5-n,base=4-n),played=List(n){"guardian"}) else it
            }
            val snap=raw.copy(view=raw.view.copy(players=players,phase="action"))
            return Screen.Watching("counts","Nova123",FrameState("counts",n.toLong()+1,snap))
        }
        var state by mutableStateOf<Screen>(watching(0))
        compose.setContent{ColonyApp(state,tv,{},{},{},{})}
        compose.onNodeWithTag("player-0").performClick()
        for(n in 0..2){
            compose.runOnIdle{state=watching(n)}
            val labels=if(n==1)"VP card · 1 Habitat · 1 Outpost · 1 Road · 1 Guardian" else "VP cards · $n Habitats · $n Outposts · $n Roads · $n Guardians"
            compose.onNodeWithText("$n $labels",substring=true).assertIsDisplayed()
        }
    }
    @Test fun carrierArtRemainsUprightAcrossEdgeDirections(){
        val raw=instrumentation.context.assets.open("base-snapshot.json").bufferedReader().use{Json{ignoreUnknownKeys=true}.decodeFromString<PublicSnapshot>(it.readText())}
        val v=raw.view.copy(stations=emptyList(),buildings=emptyMap(),roads=emptyMap(),rovers=emptyMap(),units=emptyMap())
        val geometry=WorldGeometry(v)
        fun angle(e:Edge):Int{
            val (a,b)=geometry.endPoints(e)
            return ((Math.round(Math.toDegrees(kotlin.math.atan2(b.y-a.y,b.x-a.x))).toInt()%180)+180)%180
        }
        val edges=geometry.graph.edges.values.filter{it.tiles.size==2}.distinctBy(::angle)
        assertEquals("Three hex edge orientations",3,edges.size)
        val sprites=Sprites(instrumentation.targetContext)
        val art=requireNotNull(sprites.get("prosperity/carrier.png"))
        // The center crop lies completely inside the opaque chit, so terrain and edges never
        // influence this comparison. Include reversed endpoint ordering to catch inverted art.
        val reference=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888)
        val upright=android.graphics.Canvas(reference)
        val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
        paint.color=android.graphics.Color.parseColor("#28343c")
        upright.drawCircle(32f,32f,14.25f,paint)
        upright.drawBitmap(art,null,android.graphics.RectF(18.5f,18.5f,45.5f,45.5f),paint)
        for(edge in edges)for(reverse in listOf(false,true)){
            val e=if(reverse)edge.copy(ends=edge.ends.reversed())else edge
            val graph=v.geometry.copy(edges=v.geometry.edges+(e.id to e))
            val snapshot=raw.copy(view=v.copy(geometry=graph,carriers=Carriers(0,listOf(CarrierPiece(e.id,e.ends[0],e.ends[1])))))
            val painter=BoardPainter(sprites,snapshot,raid=null)
            val bitmap=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888)
            painter.draw(android.graphics.Canvas(bitmap),com.astrogamelab.colony.render.Camera(painter.world.midpoint(e),1.0),64f,64f)
            var difference=0L
            for(y in 24 until 40)for(x in 24 until 40){
                val a=reference.getPixel(x,y);val b=bitmap.getPixel(x,y)
                for(shift in listOf(0,8,16))difference+=kotlin.math.abs((a shr shift and 255)-(b shr shift and 255)).toLong()
            }
            assertTrue("Carrier artwork rotated at edge ${e.id}, angle ${angle(e)}, reversed=$reverse (pixel error $difference)",difference<16*16*3L*2)
        }
    }
    @Test fun logisticsHubOriginsRenderOnlyAtTheThreeFixedCorners(){
        val json=Json{ignoreUnknownKeys=true}
        val sprites=Sprites(instrumentation.targetContext)
        val covered=mutableSetOf<Pair<String,Int>>()
        var hubCount=0
        for(i in 1..shardCount){
            val source=runCatching{instrumentation.context.assets.open("public-fixtures-$i.json")}.getOrElse{GZIPInputStream(instrumentation.context.assets.open("public-fixtures-$i.json.gz"))}
            val cases=source.bufferedReader().use{json.parseToJsonElement(it.readText()).jsonArray}
            for(case in cases){
                val snap=json.decodeFromJsonElement<PublicSnapshot>(case.jsonObject["expected"]!!)
                val v=snap.view;val pg=v.prosperityGeometry?:continue
                if(pg.logisticsHubs.isEmpty())continue
                covered+=v.config.scenarioId!! to v.config.seats
                val with=BoardPainter(sprites,snap)
                val without=BoardPainter(sprites,snap.copy(view=v.copy(prosperityGeometry=pg.copy(carrierOrigins=emptyList()))))
                for(hub in pg.logisticsHubs){
                    hubCount++
                    val center=with.world.tile(hub)
                    val camera=com.astrogamelab.colony.render.Camera(center,1.0)
                    fun render(p:BoardPainter):Bitmap=Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888).also{
                        p.draw(android.graphics.Canvas(it),camera,192f,192f)
                    }
                    val marked=render(with);val plain=render(without)
                    val arrows=with.world.carrierOriginArrows(hub)
                    assertEquals(3,arrows.size)
                    val boxes=arrows.map{arrow->
                        val points=listOf(arrow.tip,arrow.left,arrow.right).map{camera.screen(it,192.0,192.0)}
                        android.graphics.RectF((points.minOf{it.x}-3).toFloat(),(points.minOf{it.y}-3).toFloat(),
                            (points.maxOf{it.x}+3).toFloat(),(points.maxOf{it.y}+3).toFloat())
                    }
                    val changes=IntArray(3)
                    for(y in 0 until 192)for(x in 0 until 192){
                        val a=marked.getPixel(x,y);val b=plain.getPixel(x,y)
                        if(a==b)continue
                        val box=boxes.indexOfFirst{it.contains(x.toFloat()+.5f,y.toFloat()+.5f)}
                        assertTrue("Unexpected drawing outside origin arrow on $hub: $x,$y",box>=0)
                        changes[box]++
                    }
                    assertTrue("All three subtle chevrons must visibly render on $hub: ${changes.toList()}",changes.all{it>8})
                    marked.recycle();plain.recycle()
                }
            }
        }
        assertEquals(setOf("trade-routes","territorial-trade").flatMap{s->(3..6).map{s to it}}.toSet(),covered)
        assertEquals(12,hubCount)
    }
    @Test fun routeCostIconsShareFixedOrange(){
        compose.setContent{Row{CostRouteIcon(false);CostRouteIcon(true)}}
        for(tag in listOf("road-cost-icon","bridge-cost-icon")){
            val bitmap=compose.onNodeWithTag(tag).assertIsDisplayed().captureToImage().asAndroidBitmap()
            val matches=(0 until bitmap.height).sumOf{y->(0 until bitmap.width).count{x->
                val pixel=bitmap.getPixel(x,y)
                android.graphics.Color.red(pixel) in 240..250 &&
                android.graphics.Color.green(pixel) in 130..140 &&
                android.graphics.Color.blue(pixel) in 45..55
            }}
            assertTrue("$tag must use fixed Road orange",matches>0)
        }
        capture("rc3-route-cost-icons")
    }
    @Test fun publicGuideCostCardsHaveCommonGeometryAndClearArtwork(){
        val assets=listOf("power.png","materials.png","oxygen.png","food.png","water.png",
            "ac-data.png","ac-money.png","ac-credentials.png")
        val sprites=Sprites(instrumentation.targetContext)
        compose.setContent{Row{assets.forEach{CardCost(sprites,it)}}}
        val reference=compose.onNodeWithTag("cost-card-${assets.first()}",useUnmergedTree=true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        for(asset in assets){
            assertNotNull("missing asset $asset",sprites.get(asset))
            val card=compose.onNodeWithTag("cost-card-$asset",useUnmergedTree=true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val art=compose.onNodeWithTag("cost-art-$asset",useUnmergedTree=true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertEquals(reference.width,card.width,1f)
            assertEquals(reference.height,card.height,1f)
            // Three logical units from the outer edge: two frame strokes plus
            // one clear unit. Allow at most one physical pixel for DP rounding.
            val clearance=card.width*3f/23f-1f
            assertTrue("$asset left clearance",art.left-card.left>=clearance)
            assertTrue("$asset right clearance",card.right-art.right>=clearance)
            assertTrue("$asset top clearance",art.top-card.top>=clearance)
            assertTrue("$asset bottom clearance",card.bottom-art.bottom>=clearance)
        }
        capture("rc4-public-guide-cost-cards")
    }
    @Test fun rc3BuildingCostsAreCenteredWithoutAnnotationsOrFooters(){
        val f=fixture("discovery-grand-discovery-6-variable")
        val snapshot=Json{ignoreUnknownKeys=true}.decodeFromJsonElement<PublicSnapshot>(f.getValue("expected"))
        val sprites=Sprites(instrumentation.targetContext)
        // Independent native cost-guide composable at its actual 336-unit
        // width minus 14-unit guide padding on each side: avoid camera/viewport
        // clipping in this row-layout assertion.
        compose.setContent{Column(Modifier.width(308.dp)){BuildingCosts(snapshot.view,sprites)}}
        for(name in listOf("Road","Habitat","Depot","Rover","Colonist","Crew","Extra movement")){
            val row=hasAnyAncestor(hasTestTag("cost-row-$name"))
            val graphic=compose.onNode(row and hasTestTag("cost-icon-$name"),useUnmergedTree=true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val text=compose.onNode(row and hasText(name),useUnmergedTree=true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$name graphic-to-name clearance",text.left-graphic.right>=graphic.width*7f/35f-1f)
            assertEquals("$name vertically centered",(graphic.top+graphic.bottom)/2,(text.top+text.bottom)/2,1f)
        }
        compose.onNodeWithText("Colonist · Build Habitat").assertDoesNotExist()
        compose.onNodeWithText("Habitat · 1 VP").assertDoesNotExist()
        compose.onNodeWithText("Depot · 2 VP").assertDoesNotExist()
        compose.onNodeWithText("Extra movement · +2 points").assertDoesNotExist()
        compose.onNodeWithText("Supply exchange:",substring=true).assertDoesNotExist()
    }
    @Test fun opensAllPublicConfigurations(){
        val json=Json{ignoreUnknownKeys=true}
        var state by mutableStateOf<Screen>(Screen.Loading)
        compose.setContent{ColonyApp(state,tv,{},{},{},{})}
        var count=0
        for(i in 1..shardCount){
            // AAPT transparently expands .gz input assets and strips the extension.
            val source=runCatching{instrumentation.context.assets.open("public-fixtures-$i.json")}.getOrElse{GZIPInputStream(instrumentation.context.assets.open("public-fixtures-$i.json.gz"))}
            val cases=source.bufferedReader().use{json.parseToJsonElement(it.readText()).jsonArray}
            for(case in cases){
                val fixture=case.jsonObject
                val id=fixture["id"]!!.jsonPrimitive.content
                val snap=json.decodeFromJsonElement<PublicSnapshot>(fixture["expected"]!!)
                if(id=="prosperity-marauder-invasion-3-variable"){
                    val tile=snap.view.prosperityGeometry!!.occupationSites.first()
                    for(n in 1..3){
                        val invasion=snap.view.invasion!!.copy(occupation=mapOf(tile to n),captured=listOf(n,0,0))
                        val updated=snap.copy(view=snap.view.copy(invasion=invasion))
                        val world=WorldGeometry(updated.view)
                        val noun=if(n==1)"Marauder" else "Marauders"
                        assertEquals("$n $noun · "+if(n>=3)"Conquered; production is blocked" else "Produces normally",inspectPublic(updated,world,world.tile(tile)+Point(42.0,-31.0)))
                        assertTrue(playerDetails(updated,0).contains("$n Captured $noun"))
                        val event=PublicEvent(EventId(4,0),"capture",buildJsonObject{put("actor",0);put("change",n)})
                        assertEquals("${updated.names[0]} captured $n $noun",eventText(event,updated))
                    }
                    assertEquals("0 Marauders",marauderCount(0))
                }
                compose.runOnIdle{state=Screen.Watching(id,"Nova123",FrameState(id,3,snap,lastDice=snap.view.lastRoll))}
                compose.waitForIdle()
                compose.onNodeWithTag("zoom-out").assertIsDisplayed()
                val discoveryRepresentative=snap.view.version==6&&snap.view.config.seats in setOf(4,6)
                val representative=id in setOf("base-4-fixed","ascendancy-4-fixed")||id.startsWith("dominion-deep-frontier-4-")||id=="frontier-sentinel-outbreak-4-fixed"||discoveryRepresentative
                if(representative)capture("$id-zoom-in")
                if(id=="ascendancy-4-fixed"){
                    compose.onNodeWithTag("menu").performClick()
                    compose.onNodeWithContentDescription("Hide Development").assertIsDisplayed()
                    capture("rc2-advanced-menu")
                    compose.onNodeWithTag("menu").performClick()
                    compose.onNodeWithTag("player-0").performClick()
                    compose.onNodeWithContentDescription("Close player information").assertIsDisplayed()
                    capture("rc2-advanced-player-information")
                    compose.onNodeWithContentDescription("Close player information").performClick()
                }
                compose.onNodeWithTag("zoom-out").performClick()
                compose.waitForIdle()
                compose.onNodeWithTag("zoom-in").assertIsDisplayed()
                if(representative)capture("$id-zoom-out")
                if(discoveryRepresentative){
                    val d=requireNotNull(snap.view.discovery)
                    for((key,track) in d.missions){
                        compose.onNodeWithTag("mission-track-$key").assertExists()
                        track.positions.forEachIndexed{n,progress->
                            compose.onNodeWithTag("mission-lane-$key-$n").assertExists()
                            compose.onNodeWithTag("mission-lane-$key-$n").assertContentDescriptionEquals("$progress of ${track.steps} completed")
                        }
                    }
                }
                compose.onNodeWithTag("zoom-in").performClick()
                count++
            }
        }
        assertEquals(fixtureManifest.size,count)
        assertTrue(count>=174)
    }

    @Test fun discoveryPublicPanelsCameraAndEndGame(){
        val f=fixture("discovery-grand-discovery-6-variable")
        val snapshot=Json{ignoreUnknownKeys=true}.decodeFromJsonElement<PublicSnapshot>(f.getValue("expected"))
        assertEquals(6,snapshot.view.version)
        assertTrue(snapshot.view.actions.isEmpty())
        assertEquals(setOf("liberation","recovery","innovation"),snapshot.view.discovery!!.missions.keys)
        val id="discovery-grand-discovery-6-variable"
        var state by mutableStateOf<Screen>(Screen.Watching(id,"Nova123",FrameState(id,3,snapshot,lastDice=snapshot.view.lastRoll)))
        var left=false
        compose.setContent{ColonyApp(state,tv,{},{},{left=true},{})}
        compose.onNodeWithTag("zoom-out").performClick()
        compose.waitForIdle()
        val viewport=compose.onNodeWithTag("map-viewport")
        val before=viewport.fetchSemanticsNode().boundsInRoot
        val lane=compose.onNodeWithTag("mission-lane-innovation-0").assertIsDisplayed()
        val laneBounds=lane.fetchSemanticsNode().boundsInRoot
        val d=requireNotNull(snapshot.view.discovery)
        val parked=snapshot.copy(view=snapshot.view.copy(discovery=d.copy(pirate=DiscoveryPirate())))
        val moved=snapshot.copy(view=snapshot.view.copy(discovery=d.copy(pirate=DiscoveryPirate(owner=0,hex=snapshot.view.tiles.first{it.resource!="unknown"}.id))))
        compose.runOnIdle{state=Screen.Watching(id,"Nova123",FrameState(id,4,parked))}
        assertEquals(laneBounds,lane.fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle{state=Screen.Watching(id,"Nova123",FrameState(id,5,moved))}
        assertEquals(laneBounds,lane.fetchSemanticsNode().boundsInRoot)
        assertEquals(before,viewport.fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle{state=Screen.Watching(id,"Nova123",FrameState(id,6,snapshot,lastDice=snapshot.view.lastRoll))}
        val costRow=hasAnyAncestor(hasTestTag("cost-row-Colonist"))
        val x=listOf("power.png","materials.png","oxygen.png","food.png").map{asset->
            compose.onNode(costRow and hasTestTag("cost-card-$asset"),useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.left
        }
        assertTrue("Colonist resources are ordered P,M,O,F",x.zipWithNext().all{(a,b)->a<b})

        val pixels=renderedMapPixels(viewport)
        compose.onNodeWithTag("menu").performClick()
        compose.onNodeWithContentDescription("Hide Mission progress").assertIsDisplayed()
        assertEquals(before,viewport.fetchSemanticsNode().boundsInRoot)
        assertArrayEquals("Discovery menu changed map",pixels,renderedMapPixels(viewport))
        compose.onNodeWithTag("menu").performClick()
        compose.onNodeWithTag("player-0").performClick()
        val detail=playerDetails(snapshot,0)
        assertTrue(detail.contains("Liberation")&&detail.contains("Recovery")&&detail.contains("Innovation"))
        compose.onNodeWithTag("player-panel").assertIsDisplayed()
        assertEquals(before,viewport.fetchSemanticsNode().boundsInRoot)
        assertArrayEquals("Discovery player panel changed map",pixels,renderedMapPixels(viewport))
        capture("discovery-grand-discovery-6-player-information")
        compose.onNodeWithContentDescription("Close player information").performClick()
        compose.onNodeWithTag("zoom-in").performClick()
        if(tv){
            compose.onNodeWithTag("pan").performClick()
            UiDevice.getInstance(instrumentation).pressDPadRight()
        }
        val winner=snapshot.copy(view=snapshot.view.copy(phase="finished",winner=0,winners=listOf(0)),closed="finished")
        compose.runOnIdle{state=Screen.Watching(id,"Nova123",FrameState(id,7,winner,ended="finished"))}
        compose.onNodeWithTag("finished-dialog").assertIsDisplayed()
        if(tv){
            compose.onNodeWithTag("finished-leave").assertIsFocused()
            UiDevice.getInstance(instrumentation).pressDPadCenter()
        }else compose.onNodeWithTag("finished-leave").performClick()
        compose.waitUntil(5000){left}
    }

    @Test fun discoveryBadgeReadingIntervalSurvivesLiveFramesAndSameBadgeRetap(){
        val f=fixture("discovery-research-partnerships-4-variable")
        val candidates=listOf(f.getValue("expected"))+f["scenes"]?.jsonArray.orEmpty().map{it.jsonObject.getValue("expected")}
        val json=Json{ignoreUnknownKeys=true}
        val snapshot=candidates.map{json.decodeFromJsonElement<PublicSnapshot>(it)}.first{snap->snap.view.discovery?.sites?.values?.any{it.kind=="research-station"}==true}
        val v=snapshot.view;val world=WorldGeometry(v)
        val station=requireNotNull(v.discovery).sites.entries.first{it.value.kind=="research-station"}
        val badge=world.tile(station.key)+Point(54.0,-30.6)
        val label=requireNotNull(inspectDiscovery(snapshot,world,badge))
        val id="discovery-research-partnerships-4-variable"
        var state by mutableStateOf(Screen.Watching(id,"Nova123",FrameState(id,1,snapshot)))
        compose.setContent{ColonyApp(state,tv,{},{},{},{})}
        compose.onNodeWithTag("zoom-out").performClick()
        val canvas=compose.onNodeWithTag("map-canvas").assertIsDisplayed()
        val rect=canvas.fetchSemanticsNode().boundsInRoot
        val rootH=compose.onRoot().fetchSemanticsNode().boundsInRoot.height.toDouble()
        val density=instrumentation.targetContext.resources.displayMetrics.density.toDouble()
        val unit=(rootH/density/1080.0).coerceIn(.25,2.0)*density
        val layout=world.discoveryGuideLayout()
        val fitted=fitCamera(layout.scene,rect.width.toDouble(),rect.height.toDouble(),if(tv)0.75*unit else 0.4*unit,20*unit)
        val camera=Camera(layout.anchors.center,fitted.scale).pan(0.0,0.0,layout.scene,rect.width.toDouble(),rect.height.toDouble())
        val position=camera.screen(badge,rect.width.toDouble(),rect.height.toDouble())
        compose.mainClock.autoAdvance=false
        try{
            fun clickBadge(){canvas.performTouchInput{click(Offset(position.x.toFloat(),position.y.toFloat()))};compose.mainClock.advanceTimeByFrame();compose.waitForIdle()}
            fun visible(){compose.onNodeWithText(label).assertIsDisplayed()}
            fun advance(ms:Long){compose.mainClock.advanceTimeBy(ms);compose.waitForIdle()}
            clickBadge();visible()
            advance(1000)
            val newSnapshot=snapshot.copy(view=v.copy(revision=v.revision+1))
            val notice=PublicEvent(EventId(2,0),"credits",buildJsonObject{put("actor",0);put("change",1)})
            compose.runOnIdle{state=state.copy(frame=FrameState(id,2,newSnapshot),events=listOf(notice))}
            advance(500);visible()
            clickBadge();advance(3800);visible()
            advance(1400);compose.onNodeWithText(label).assertDoesNotExist()
        } finally {compose.mainClock.autoAdvance=true}
    }

}
