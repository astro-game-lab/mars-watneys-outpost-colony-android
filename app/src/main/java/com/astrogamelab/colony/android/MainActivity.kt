package com.astrogamelab.colony.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Stage 0 is deliberately a native input/build probe, not a spectator implementation. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { QualificationScreen() }
    }
}

@Composable
fun QualificationScreen() {
    var count by remember { mutableIntStateOf(0) }
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val background = Color(0xff182935)
    val ink = Color(0xfffcf3e4)
    Box(Modifier.fillMaxSize().background(background)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
            BasicText("Colony", style = TextStyle(color = ink, fontSize = 36.sp))
            BasicText("Native Android build qualification", style = TextStyle(color = ink, fontSize = 20.sp))
            Box(Modifier
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .border(2.dp, if (focused) Color.White else Color(0xff526575))
                .clickable { count++ }
                .testTag("qualification-button")
                .padding(24.dp), contentAlignment = Alignment.Center) {
                BasicText("Test remote or touch input", style = TextStyle(color = ink, fontSize = 18.sp))
            }
            BasicText("Activated: $count", Modifier.testTag("activation-count"), style = TextStyle(color = ink, fontSize = 20.sp))
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
