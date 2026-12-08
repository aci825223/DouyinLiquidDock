package com.douyin.liquiddock.app

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.douyin.liquiddock.BuildConfig
import com.douyin.liquiddock.status.ModuleCheckReport
import com.douyin.liquiddock.status.StatusChecker
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.DateFormat
import java.util.Date

@Composable
fun HomePage(report: ModuleCheckReport, backdrop: Backdrop, light: Boolean, refresh: () -> Unit) {
    val context = LocalContext.current
    val ready = report.lsposedActivated && report.anyDouyinInstalled && report.agslSupported
    val mounted = ready && report.lastDouyinActiveMs > 0 &&
        report.lastDouyinVersion in listOfNotNull(report.douyinVersionName, report.douyinLiteVersionName, report.cloneVersionName)
    val headline = when {
        mounted -> "抖音液态玻璃已生效"
        ready -> "抖音液态玻璃已就绪"
        !report.lsposedActivated -> "模块未激活"
        !report.anyDouyinInstalled -> "未检测到抖音"
        else -> "系统版本暂不支持"
    }
    val installedSummary = buildList {
        if (report.douyinInstalled) add("抖音 v${report.douyinVersionName}")
        if (report.douyinLiteInstalled) add("抖音极速版 v${report.douyinLiteVersionName}")
        if (report.cloneInstalled) add("YYDS")
    }.joinToString(" · ").ifEmpty { "未安装抖音或抖音极速版" }
    val statusColor = when {
        mounted -> if (light) Color(0xFF059669) else Color(0xFF34D399)
        ready -> if (light) Color(0xFF0284C7) else Color(0xFF38BDF8)
        else -> if (light) Color(0xFFD97706) else Color(0xFFFBBF24)
    }
    val primaryInk = MiuixTheme.colorScheme.onSurface
    val secondaryInk = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val last = if (report.lastDouyinActiveMs > 0) {
        "最近挂载：${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(report.lastDouyinActiveMs))} · v${report.lastDouyinVersion ?: "?"}"
    } else null

    LiquidGlassCard(backdrop, light, accentTint = statusColor) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).background(statusColor, Capsule()))
                Text(
                    text = if (report.lsposedActivated) "LSPosed 已连接 · API ${report.xposedApiVersion}" else "LSPosed 未连接",
                    color = statusColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = headline,
                color = primaryInk,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = when {
                    mounted -> last.orEmpty()
                    ready -> "模块已就绪，打开或重启抖音即可自动挂载液态玻璃"
                    !report.lsposedActivated -> "请在 LSPosed 管理器中启用本模块并勾选抖音"
                    else -> "请查看下方检测项详情"
                },
                color = secondaryInk,
                fontSize = 13.5.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Liquid Dock  ·  v${BuildConfig.VERSION_NAME}",
                modifier = Modifier
                    .background(primaryInk.copy(alpha = if (light) 0.08f else 0.14f), Capsule())
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                color = primaryInk.copy(alpha = 0.85f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }

    SmallTitle("状态检测")
    Card {
        BasicComponent(
            title = "LSPosed 模块连接",
            summary = if (report.lsposedActivated) "已连接 (Xposed API ${report.xposedApiVersion})" else "未激活（请在 LSPosed 中启用并勾选抖音）",
            endActions = {
                StatusPill(
                    label = if (report.lsposedActivated) "已连接" else "未激活",
                    color = if (report.lsposedActivated) Color(0xFF22C55E) else Color(0xFFF59E0B),
                    light = light
                )
            }
        )
        BasicComponent(
            title = "抖音客户端",
            summary = installedSummary,
            endActions = {
                StatusPill(
                    label = if (report.anyDouyinInstalled) "已安装" else "缺失",
                    color = if (report.anyDouyinInstalled) Color(0xFF22C55E) else Color(0xFFEF4444),
                    light = light
                )
            }
        )
        BasicComponent(
            title = "液态玻璃渲染",
            summary = if (report.agslSupported) "支持 AGSL 实时折射 · Android ${Build.VERSION.RELEASE}" else "需要 Android 13+ (API 33+)",
            endActions = {
                StatusPill(
                    label = if (report.agslSupported) "支持" else "不支持",
                    color = if (report.agslSupported) Color(0xFF22C55E) else Color(0xFFEF4444),
                    light = light
                )
            }
        )
        BasicComponent(
            title = "抖音生效状态",
            summary = when {
                mounted -> last ?: "已挂载液态玻璃导航栏"
                ready -> "已就绪 · 打开或重启抖音后自动生效"
                else -> "等待上述条件满足"
            },
            endActions = {
                StatusPill(
                    label = when {
                        mounted -> "已生效"
                        ready -> "就绪"
                        else -> "未就绪"
                    },
                    color = when {
                        mounted -> Color(0xFF22C55E)
                        ready -> Color(0xFF38BDF8)
                        else -> Color(0xFFF59E0B)
                    },
                    light = light
                )
            }
        )
    }

    Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LiquidButton(
            onClick = { if (!StatusChecker.launchDouyin(context)) Toast.makeText(context, "未安装抖音或无法启动", Toast.LENGTH_SHORT).show() },
            backdrop = backdrop,
            isLightTheme = light,
            modifier = Modifier.weight(1f),
            tint = Color(0xFF0088FF),
            surfaceColor = Color.Unspecified
        ) {
            Text("打开抖音", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        LiquidButton(
            onClick = refresh,
            backdrop = backdrop,
            isLightTheme = light,
            modifier = Modifier.weight(1f)
        ) {
            Text("重新检测", color = primaryInk, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun StatusPill(label: String, color: Color, light: Boolean) {
    val fg = if (light) color.copy(alpha = 0.95f) else color
    Text(
        text = label,
        modifier = Modifier
            .background(color.copy(alpha = if (light) 0.14f else 0.18f), Capsule())
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = fg,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold
    )
}
