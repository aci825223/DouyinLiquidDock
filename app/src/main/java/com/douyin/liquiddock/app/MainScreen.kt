package com.douyin.liquiddock.app

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.douyin.liquiddock.status.ModuleCheckReport
import com.kyant.backdrop.backdrops.*
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MainScreen(
    light: Boolean,
    mode: ThemeMode,
    setMode: (ThemeMode) -> Unit,
    hwDecodeEnabled: Boolean,
    setHwDecodeEnabled: (Boolean) -> Unit,
    report: ModuleCheckReport,
    refresh: () -> Unit,
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val bgBackdrop = rememberLayerBackdrop()
    val pageBackdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop)) {
            Canvas(Modifier.matchParentSize().layerBackdrop(bgBackdrop).background(MiuixTheme.colorScheme.surface)) {
                fun orb(x: Float, y: Float, radius: Float, color: Color) {
                    val center = Offset(size.width * x, size.height * y)
                    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
                }
                orb(.1f, .2f, size.width * .82f, Color(if (light) 0x859DE6FF else 0x702883AB))
                orb(.96f, .34f, size.width * .86f, Color(if (light) 0x85CEBFFF else 0x704D479B))
                orb(.65f, .92f, size.width * .74f, Color(if (light) 0x7086C6FF else 0x6B3254A2))
            }
            Crossfade(page, label = "page") { index ->
                Column(Modifier.fillMaxSize()) {
                    TopAppBar(if (index == 0) "Liquid Dock" else "设置", expandable = false, color = Color.Transparent)
                    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp)) {
                        if (index == 0) HomePage(report, bgBackdrop, light, refresh)
                        else SettingsPage(mode, setMode, hwDecodeEnabled, setHwDecodeEnabled)
                    }
                }
            }
        }
        LiquidBottomTabs({ page }, { page = it }, pageBackdrop, light, 2,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp).width(168.dp)) {
            listOf("主页", "设置").forEachIndexed { index, title ->
                LiquidBottomTab({ page = index }) {
                    val ink = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                    Canvas(Modifier.size(18.dp)) {
                        val w = size.width
                        fun line(x: Float, y: Float, xx: Float, yy: Float) =
                            drawLine(ink, Offset(w * x, w * y), Offset(w * xx, w * yy), w * .095f, cap = StrokeCap.Round)
                        if (index == 0) {
                            line(.08f, .48f, .5f, .1f); line(.5f, .1f, .92f, .48f)
                            line(.2f, .42f, .2f, .88f); line(.2f, .88f, .8f, .88f); line(.8f, .88f, .8f, .42f)
                        } else {
                            line(.1f, .3f, .9f, .3f); line(.1f, .7f, .9f, .7f)
                            drawCircle(ink, w * .14f, Offset(w * .32f, w * .3f), style = Stroke(w * .1f))
                            drawCircle(ink, w * .14f, Offset(w * .7f, w * .7f), style = Stroke(w * .1f))
                        }
                    }
                    Text(title, color = ink, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
