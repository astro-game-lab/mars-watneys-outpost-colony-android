package com.astrogamelab.colony.android

import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.astrogamelab.colony.android.auth.AndroidCredentials
import com.astrogamelab.colony.network.*
import com.astrogamelab.colony.protocol.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

class MainActivity : ComponentActivity() {
    private lateinit var controller: SpectatorController
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        WindowInsetsControllerCompat(window,window.decorView).apply{
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        controller=ViewModelProvider(this,object:ViewModelProvider.Factory{
            @Suppress("UNCHECKED_CAST")
            override fun <T:ViewModel> create(modelClass:Class<T>):T{
                val api=SpectatorApi()
                return SpectatorController(api,SessionManager(api,AndroidCredentials(applicationContext))) as T
            }
        })[SpectatorController::class.java]
        val tv=packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        setContent{
            val state by controller.screen.collectAsState()
            ColonyApp(state,tv,controller::watch,controller::reject,controller::leave,controller::restart)
        }
    }
    override fun onStart(){super.onStart();controller.resume()}
    override fun onStop(){controller.pause();super.onStop()}
}

internal val Ink=Color(0xfffcf3e4)
internal val Panel=Color(0xff1e2e39)
internal val Dialog=Color(0xed111c26)
internal val GuideColor=Color(0xff172835)
internal val Border=Color(0xff526575)
internal val Accent=Color(0xffffc78c)
internal val TitleBrush=Brush.verticalGradient(listOf(Color(0xff243341),Color(0xff111b25)))
internal const val GameTitle="Mars: Watney's Outpost - Colony"
internal val LocalUiScale=compositionLocalOf{1f}
@Composable internal fun ui(v:Int):Dp=(v*LocalUiScale.current).dp
@Composable internal fun font(v:Int):TextUnit=(v*LocalUiScale.current).sp
@Composable internal fun TextLine(s:String, size:Int=22, bold:Boolean=false,modifier:Modifier=Modifier,color:Color=Ink){
    BasicText(s,modifier,TextStyle(color=color,fontSize=font(size),fontWeight=if(bold)FontWeight.SemiBold else FontWeight.Normal))
}
@Composable internal fun ColonyButton(s:String, onClick:()->Unit, modifier:Modifier=Modifier, enabled:Boolean=true, selected:Boolean=false, tag:String?=null){
    var focus by remember{ mutableStateOf(false) }
    val shape=RoundedCornerShape(ui(9))
    Box(modifier.then(if(tag!=null)Modifier.testTag(tag)else Modifier)
        .onFocusChanged{focus=it.isFocused}
        .clip(shape).background(if(selected)Accent else Color(0xff2b3c4a))
        .border(ui(if(focus)3 else 1),if(focus)Color.White else Border,shape)
        .clickable(enabled=enabled,role=Role.Button,onClick=onClick).padding(horizontal=ui(12),vertical=ui(10)),contentAlignment=Alignment.Center){
        TextLine(s,15,true,color=if(!enabled)Color.LightGray else if(selected)Color(0xff252525)else Ink)
    }
}
@Composable internal fun ColonyBackground(game:Boolean){
    val ctx=LocalContext.current
    val image=remember{ctx.assets.open("colony/chryse.webp").use{BitmapFactory.decodeStream(it).asImageBitmap()}}
    val filter=remember(game){
        if(game)ColorFilter.colorMatrix(ColorMatrix().apply{setToSaturation(.64f)})else null
    }
    Image(image,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,colorFilter=filter)
    if(!game)Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xf2120f15),Color(0xaa211014),Color.Transparent))))
}
@Composable private fun Header(name:String,tv:Boolean, content:@Composable RowScope.()->Unit={}){
    Row(Modifier.fillMaxWidth().height(ui(58)).background(TitleBrush).padding(horizontal=ui(12)),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(14))){
        TextLine(GameTitle,if(tv)24 else 15,true)
        Spacer(Modifier.weight(1f));content()
        if(name.isNotEmpty()){OutlineIcon("person",Modifier.size(ui(18)));TextLine(name,15)}
    }
}
@Composable fun ColonyApp(screen:Screen,tv:Boolean,onWatch:(String)->Unit,onReject:(String)->Unit,onLeave:()->Unit,onRetry:()->Unit){
    val view=LocalView.current
    val watching=screen is Screen.Watching
    DisposableEffect(view,watching){val previous=view.keepScreenOn;view.keepScreenOn=watching;onDispose{view.keepScreenOn=previous}}
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xff59321c))){
        val scale=(maxHeight.value/1080f).coerceIn(.25f,2f)
        CompositionLocalProvider(LocalUiScale provides scale){
            ColonyBackground(screen is Screen.Watching)
            when(screen){
                Screen.Loading -> Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){TextLine("Connecting…",32)}
                is Screen.Error -> Column(Modifier.align(Alignment.Center).background(Panel).padding(ui(30)),horizontalAlignment=Alignment.CenterHorizontally){TextLine(screen.message);ColonyButton("Retry",onRetry)}
                is Screen.Authorize -> AuthorizationScreen(screen,tv)
                is Screen.Home -> HomeScreen(screen,tv,onWatch,onReject)
                is Screen.Watching -> key(screen.id){GameScreen(screen,tv,onLeave)}
            }
        }
    }
}
@Composable private fun AuthorizationScreen(state:Screen.Authorize,tv:Boolean){
    val context=LocalContext.current
    Column(Modifier.fillMaxSize()){
        Header("",tv)
        Box(Modifier.fillMaxSize().padding(horizontal=ui(115)),contentAlignment=Alignment.CenterStart){
            Row(Modifier.widthIn(max=ui(1080)).clip(RoundedCornerShape(ui(18))).background(Dialog).border(ui(1),Border,RoundedCornerShape(ui(18))).padding(ui(42)),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(42))){
                val qr=remember(state.challenge?.verificationUrlComplete){
                    state.challenge?.let {
                        val matrix=QRCodeWriter().encode(it.verificationUrlComplete,BarcodeFormat.QR_CODE,768,768)
                        Bitmap.createBitmap(768,768,Bitmap.Config.ARGB_8888).apply{
                            val pixels=IntArray(768*768){i->if(matrix[i%768,i/768])android.graphics.Color.BLACK else android.graphics.Color.WHITE}
                            setPixels(pixels,0,768,0,0,768,768)
                        }.asImageBitmap()
                    }
                }
                if(qr!=null)Image(qr,"Scan to authorize Colony",Modifier.size(ui(366))) else Box(Modifier.size(ui(366)).background(Color(0xff383838)),contentAlignment=Alignment.Center){TextLine("Connecting…")}
                Column(Modifier.width(ui(550)),verticalArrangement=Arrangement.spacedBy(ui(22))){
                    TextLine("Authorize this device",39,true)
                    TextLine("Scan the QR code with your phone or tablet. Enter your approved email address and verification code in the browser.",25)
                    TextLine("Waiting for authorization…",22,true,color=Accent)
                    state.message?.let{TextLine(it,22)}
                    if(!tv&&state.challenge!=null)ColonyButton("Open authorization",{
                        runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(state.challenge.verificationUrlComplete)))}
                    })
                }
            }
        }
    }
}
internal fun scenarioLabel(config:GameConfig):String {
    val name=config.gameType.replaceFirstChar{it.uppercase()}
    if(config.gameType=="prosperity"&&config.scenarioId=="marauder-invasion")return "$name · Occupation"
    return if(config.scenarioId==null)name else "$name · "+config.scenarioId.orEmpty().split("-").joinToString(" "){it.replaceFirstChar{c->c.uppercase()}}
}
@Composable private fun HomeScreen(screen:Screen.Home,tv:Boolean,watch:(String)->Unit,reject:(String)->Unit){
    val h=screen.state
    var inviteIndex by remember{mutableIntStateOf(0)}
    val invites=h.watchInvites
    val index=inviteIndex.coerceIn(0,(invites.size-1).coerceAtLeast(0))
    val focus=remember{FocusRequester()}
    Column(Modifier.fillMaxSize()){
        Header(h.name,tv)
        Box(Modifier.fillMaxSize().padding(horizontal=ui(115)),contentAlignment=Alignment.CenterStart){
            Column(Modifier.width(ui(900)).clip(RoundedCornerShape(ui(18))).background(Dialog).border(ui(1),Color(0xff445460),RoundedCornerShape(ui(18))).padding(ui(25)),verticalArrangement=Arrangement.spacedBy(ui(16))){
                TextLine("ASTRO GAME LAB · COLONY",14,true,color=Accent)
                TextLine("Multiplayer games",26,true)
                if(invites.isNotEmpty()){
                    val invite=invites[index]
                    Column(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(ui(12))).padding(ui(12)),verticalArrangement=Arrangement.spacedBy(ui(8))){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(8))){
                            TextLine("${invite.inviter?:invite.host} invited you to spectate · ${countLabel(invite.config.seats,"seat")} · "+scenarioLabel(invite.config)+" · "+(if(invite.config.mode=="fixed")"Standard layout" else "Random layout"),15,modifier=Modifier.weight(1f))
                            if(invites.size>1){
                                ColonyButton("‹",{inviteIndex=(index-1).coerceAtLeast(0)},enabled=index>0)
                                TextLine("${index+1} of ${invites.size}",14,color=Accent)
                                ColonyButton("›",{inviteIndex=(index+1).coerceAtMost(invites.lastIndex)},enabled=index<invites.lastIndex)
                            }
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(ui(6))){
                            ColonyButton("Accept",{watch(invite.id)},Modifier.weight(1f),enabled=!screen.busy)
                            ColonyButton("Reject",{reject(invite.id)},Modifier.weight(1f),enabled=!screen.busy)
                        }
                    }
                }
                if(h.watchable.isEmpty())Box(Modifier.fillMaxWidth().height(ui(150)),contentAlignment=Alignment.Center){TextLine("No games available",22)}
                else LazyColumn(Modifier.height(ui(minOf(4,h.watchable.size)*94+(minOf(4,h.watchable.size)-1)*16)).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(ui(16))){
                    items(h.watchable,key={it.id}){game->
                        var focused by remember{mutableStateOf(false)}
                        val shape=RoundedCornerShape(ui(9))
                        Row(Modifier.fillMaxWidth().height(ui(94))
                            .then(if(game.id==h.watchable.first().id)Modifier.focusRequester(focus)else Modifier)
                            .onFocusChanged{focused=it.isFocused}
                            .background(Color(0xff293b47),shape)
                            .border(ui(if(focused)3 else 1),if(focused)Color.White else Border,shape)
                            .clickable(enabled=!screen.busy,role=Role.Button){watch(game.id)}.padding(ui(12)),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(ui(4))){
                                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ui(4))){if(game.`private`)OutlineIcon("lock",Modifier.size(ui(15)),Accent);TextLine(game.host,15,true,color=Accent)}
                                TextLine(scenarioLabel(game.config),15,true)
                                TextLine("${countLabel(game.config.seats,"PLAYER","PLAYERS")} · "+(if(game.config.mode=="fixed")"STANDARD LAYOUT" else "RANDOM LAYOUT"),13)
                            }
                            TextLine(if(game.inviteStatus=="pending")"Invited" else "In progress",14,true,color=Accent)
                        }
                    }
                }
                screen.message?.let{TextLine(it,16,color=Accent)}
            }
        }
    }
    LaunchedEffect(h.watchable.isNotEmpty()){if(h.watchable.isNotEmpty())runCatching{focus.requestFocus()}}
}
