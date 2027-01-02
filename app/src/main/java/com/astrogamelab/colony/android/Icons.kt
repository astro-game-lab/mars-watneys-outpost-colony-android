package com.astrogamelab.colony.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

@Composable internal fun OutlineIcon(kind:String,modifier:Modifier=Modifier,color:Color=Ink){
    Canvas(modifier){
        val u=size.width/24f
        fun point(x:Float,y:Float)=Offset(x*u,y*u)
        fun line(a:Float,b:Float,c:Float,d:Float){drawLine(color,point(a,b),point(c,d),1.7f*u,StrokeCap.Round)}
        when(kind){
            "menu"->{for(y in listOf(5f,12f,19f))line(3f,y,21f,y)}
            "close"->{line(5f,5f,19f,19f);line(5f,19f,19f,5f)}
            "leave-game","building-costs","mission","mission-progress","back","hauler"->{
                // Match the established Colony web button glyphs (24-unit viewBox).
                val path = when(kind){
                    "hauler"->"M2 7h12v11H2zM14 10h4l4 4v4h-8M17 10v4h5M6 18a2 2 0 1 0 4 0M16 18a2 2 0 1 0 4 0"
                    "leave-game"->"M10 3H3v18h7M8 12h13m-5-5 5 5-5 5"
                    "building-costs"->"M3 3h18v18H3zM7 8h1m4 0h5M7 12h1m4 0h5M7 16h1m4 0h5"
                    "mission-progress"->"M3 4v16H21M6 17l4-7 4 3 6-8M16 5h4v4"
                    "mission"->"M7 8a5 5 0 1 1 7.5 4.3Q12 14 12 16M12 20v.2"
                    else->"M10 4l-8 8 8 8M2 12h20"
                }
                withTransform({scale(u,u,pivot=Offset.Zero)}){
                    drawPath(PathParser().parsePathString(path).toPath(),color,style=Stroke(2f,cap=StrokeCap.Round,join=StrokeJoin.Round))
                }
            }
            "zoom-in","zoom-out"->{drawCircle(color,6.5f*u,point(10f,10f),style=Stroke(1.7f*u));line(15f,15f,21f,21f);line(7f,10f,13f,10f);if(kind=="zoom-in")line(10f,7f,10f,13f)}
            "pan"->{line(12f,2f,12f,22f);line(2f,12f,22f,12f);line(8f,6f,12f,2f);line(16f,6f,12f,2f);line(8f,18f,12f,22f);line(16f,18f,12f,22f);line(6f,8f,2f,12f);line(6f,16f,2f,12f);line(18f,8f,22f,12f);line(18f,16f,22f,12f)}
            "person"->{drawCircle(color,3.5f*u,point(12f,6f));drawRoundRect(color,topLeft=point(6f,11f),size=androidx.compose.ui.geometry.Size(12f*u,9f*u),cornerRadius=androidx.compose.ui.geometry.CornerRadius(4f*u))}
            "lock"->{drawRoundRect(color,topLeft=point(6f,10f),size=androidx.compose.ui.geometry.Size(12f*u,10f*u),cornerRadius=androidx.compose.ui.geometry.CornerRadius(2f*u),style=Stroke(1.7f*u));drawArc(color,180f,180f,false,topLeft=point(8f,3f),size=androidx.compose.ui.geometry.Size(8f*u,12f*u),style=Stroke(1.7f*u))}
            "trophy"->{line(7f,3f,17f,3f);line(7f,3f,9f,13f);line(17f,3f,15f,13f);line(9f,13f,15f,13f);line(12f,13f,12f,20f);line(7f,20f,17f,20f);line(7f,5f,3f,5f);line(3f,5f,5f,10f);line(17f,5f,21f,5f);line(21f,5f,19f,10f)}
        }
    }
}
@Composable internal fun IconButton(kind:String,label:String,onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,selected:Boolean=false,danger:Boolean=false,graphic:(@Composable ()->Unit)?=null){
    var focus by remember{mutableStateOf(false)}
    val shape=RoundedCornerShape(ui(9))
    Box(modifier.size(ui(44)).onFocusChanged{focus=it.isFocused}
        .alpha(if(enabled)1f else .45f)
        .background(if(selected)Accent else if(danger)Color(0xff8f352a) else Color(0xff2b3c4a),shape)
        .border(ui(if(focus)3 else 1),if(focus)Color.White else Border,shape)
        .semantics{contentDescription=label}.testTag(kind).clickable(enabled=enabled,role=Role.Button,onClick=onClick),contentAlignment=Alignment.Center){
        if(graphic!=null)graphic() else OutlineIcon(kind,Modifier.size(ui(26)),if(selected)Color(0xff251a14)else Ink)
    }
}
