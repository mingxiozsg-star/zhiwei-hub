package com.zhiwei.hub.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhiwei.hub.core.DeviceInfo
import com.zhiwei.hub.core.DeviceInfoProbe
import com.zhiwei.hub.core.Fmt
import com.zhiwei.hub.core.Monitor
import com.zhiwei.hub.core.MonitorSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun DeviceContent(accent: Color, onBack: (() -> Unit)?) {
    val ctx = LocalContext.current
    val scroll = rememberScrollState()
    var info by remember { mutableStateOf<DeviceInfo?>(null) }

    // 实时采样（Scene 风格控制台）
    var sample by remember { mutableStateOf<MonitorSample?>(null) }
    var lastCpu by remember { mutableStateOf<LongArray?>(null) }

    LaunchedEffect(Unit) {
        info = runCatching { DeviceInfoProbe.collect(ctx) }.getOrNull()
        // 首帧采样建立 CPU 基线，之后每 2 秒刷新
        while (true) {
            val r = withContext(Dispatchers.IO) { Monitor.sample(ctx, lastCpu) }
            lastCpu = r.second
            sample = r.first
            delay(2000)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(scroll)
            .padding(start = 16.dp, end = 16.dp, bottom = 118.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
        ) {
            if (onBack != null) {
                CircleIcon(Glyph.BACK, accent, onBack)
                Spacer(Modifier.weight(1f))
            }
        }
        Text("设备信息", color = ZW.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
        Text("实时监控 · 内存 · 存储 · 进程", color = ZW.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))

        Spacer(Modifier.height(18.dp))

        // ── 实时监控仪表盘（Scene 风格） ──
        SectionLabel("实时监控")
        LiveMonitorCard(sample, accent)

        val d = info
        if (d == null) {
            Spacer(Modifier.height(40.dp))
            EmptyState(Glyph.INFO, "读取失败", "无法获取设备信息", accent)
            return@Column
        }

        Spacer(Modifier.height(14.dp))

        // ── 资源：内存 + 存储 ──
        SectionLabel("资源")
        GlassCard(accent = accent, corner = 22.dp, contentPadding = 16.dp) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("内存", color = ZW.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${Fmt.bytes(d.usedMem)} / ${Fmt.bytes(d.totalMem)}",
                            color = ZW.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Text(
                        Fmt.pct(d.usedMem.toInt(), d.totalMem.toInt()),
                        color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(8.dp))
                ThinBar(
                    if (d.totalMem > 0) d.usedMem.toFloat() / d.totalMem else 0f,
                    accent, height = 5.dp
                )
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("存储", color = ZW.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${Fmt.bytes(d.storageUsed)} / ${Fmt.bytes(d.storageTotal)}",
                            color = ZW.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Text(
                        Fmt.pct(d.storageUsed.toInt(), d.storageTotal.toInt()),
                        color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(8.dp))
                ThinBar(
                    if (d.storageTotal > 0) d.storageUsed.toFloat() / d.storageTotal else 0f,
                    ZW.Cyan, height = 5.dp
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        SectionLabel("系统")
        GlassCard(corner = 18.dp, contentPadding = 15.dp) {
            InfoLine("型号", d.model)
            InfoLine("品牌", "${d.manufacturer} ${d.brand}")
            InfoLine("系统", "Android ${d.androidVersion} (API ${d.sdkInt})")
            InfoLine("电量", if (d.batteryLevel >= 0) "${d.batteryLevel}%" else "—")
        }

        Spacer(Modifier.height(14.dp))
        SectionLabel("处理器")
        GlassCard(corner = 18.dp, contentPadding = 15.dp) {
            InfoLine("核心数", "${d.cpuCores} 核")
            InfoLine("架构", d.cpuAbi)
            InfoLine("主频", if (d.cpuMaxFreqKhz > 0) "${d.cpuMaxFreqKhz / 1000} MHz" else "—")
        }

        Spacer(Modifier.height(14.dp))
        SectionLabel("显示")
        GlassCard(corner = 18.dp, contentPadding = 15.dp) {
            InfoLine("分辨率", "${d.screenW} × ${d.screenH}")
            InfoLine("密度", "${d.densityDpi} dpi")
        }

        Spacer(Modifier.height(14.dp))
        SectionLabel("进程", "${d.processes.size} 个")
        if (d.processes.isEmpty()) {
            GlassCard(corner = 18.dp, contentPadding = 15.dp) {
                Text("当前无可见进程", color = ZW.TextDim, fontSize = 12.sp)
            }
        } else {
            GlassCard(corner = 18.dp, contentPadding = 6.dp) {
                Column {
                    d.processes.forEachIndexed { i, p ->
                        if (i > 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Color.White.copy(alpha = 0.05f))
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, color = ZW.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text("PID ${p.pid}", color = ZW.TextFaint, fontSize = 10.5.sp)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(p.importanceLabel, color = accent, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Text("知微中心 · 设备信息", color = ZW.TextFaint, fontSize = 10.5.sp)
        }
    }
}

/** Scene 风格实时监控卡：CPU 负载环 + 每核频率条 + 温度/功率 */
@Composable
private fun LiveMonitorCard(sample: MonitorSample?, accent: Color) {
    GlassCard(accent = accent, corner = 22.dp, contentPadding = 16.dp) {
        Column {
            if (sample == null) {
                Text("正在读取…", color = ZW.TextFaint, fontSize = 12.sp)
                return@Column
            }

            // 第一行：CPU 负载环 + 温度 + 功率
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoadRing(sample.cpuLoad, accent, 74)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("CPU 负载", color = ZW.TextFaint, fontSize = 11.sp)
                    Text("${(sample.cpuLoad * 100).roundToInt()}%", color = ZW.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)

                    Spacer(Modifier.height(8.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MetricChip(
                            "温度",
                            sample.temperatureC?.let { "${it.roundToInt()}°C" } ?: "—",
                            tempColor(sample.temperatureC)
                        )
                        Spacer(Modifier.width(8.dp))
                        MetricChip("功率", powerText(sample), powerColor(sample))
                    }
                }
            }

            // 第二行：每核频率条
            if (sample.cores.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("核心频率", color = ZW.TextFaint, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                sample.cores.forEachIndexed { i, c ->
                    CoreBar(i, c.mhz, sample.cores.maxOf { it.mhz }.coerceAtLeast(1), accent)
                    if (i != sample.cores.lastIndex) Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun LoadRing(load: Float, accent: Color, size: Int) {
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size.dp)) {
            val stroke = this.size.width * 0.09f
            val inset = stroke / 2
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(
                color = Color.White.copy(alpha = 0.08f),
                startAngle = -90f, sweepAngle = 360f, useCenter = false,
                topLeft = Offset(inset, inset), size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(accent.copy(alpha = 0.4f), accent, accent.copy(alpha = 0.4f))),
                startAngle = -90f, sweepAngle = 360f * load, useCenter = false,
                topLeft = Offset(inset, inset), size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
        }
        Text(
            "${(load * 100).roundToInt()}",
            color = ZW.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun CoreBar(index: Int, mhz: Int, maxMhz: Int, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("C${index}", color = ZW.TextFaint, fontSize = 10.sp, modifier = Modifier.width(22.dp))
        Box(
            Modifier
                .weight(1f)
                .height(7.dp)
                .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(4.dp))
        ) {
            Box(
                Modifier
                    .fillMaxWidth((mhz.toFloat() / maxMhz).coerceIn(0.02f, 1f))
                    .height(7.dp)
                    .background(
                        Brush.horizontalGradient(listOf(accent.copy(alpha = 0.7f), accent)),
                        RoundedCornerShape(4.dp)
                    )
            )
        }
        Spacer(Modifier.width(8.dp))
        Text("${mhz}", color = ZW.TextDim, fontSize = 10.5.sp, modifier = Modifier.width(40.dp))
    }
}

@Composable
private fun MetricChip(label: String, value: String, color: Color) {
    Column(
        Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, color = ZW.TextFaint, fontSize = 9.5.sp)
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

private fun tempColor(c: Float?): Color = when {
    c == null -> ZW.TextDim
    c < 40f -> ZW.Green
    c < 50f -> ZW.Amber
    else -> ZW.Red
}

private fun powerText(s: MonitorSample): String {
    val w = s.batteryPowerW
    return when {
        w != null -> String.format("%+.1fW", w)
        s.batteryCurrentMa != 0 -> String.format("%+dmA", s.batteryCurrentMa)
        else -> "—"
    }
}

private fun powerColor(s: MonitorSample): Color {
    val w = s.batteryPowerW ?: return if (s.batteryCurrentMa > 0) ZW.Green else ZW.TextDim
    return if (w >= 0) ZW.Green else ZW.Amber
}