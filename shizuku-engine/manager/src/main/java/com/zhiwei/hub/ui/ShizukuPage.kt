package com.zhiwei.hub.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhiwei.hub.core.ShizukuBridge
import com.zhiwei.hub.core.ShizukuState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shizuku 授权中心。
 * 展示本机内置特权服务的运行状态，并列出所有已向 Shizuku 申请过权限的第三方应用，
 * 支持逐个授权 / 撤销。
 */
@Composable
fun ShizukuContent(
    accent: Color,
    onBack: (() -> Unit)? = null,
    bridge: ShizukuBridge = remember { ShizukuBridge(LocalContext.current) }
) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(ShizukuState()) }
    var apps by remember { mutableStateOf(emptyList<ShizukuClientItem>()) }
    var busy by remember { mutableStateOf<String?>(null) }

    // state() / listClients() 会做 Binder 调用与全量包扫描，放到 IO 线程，避免卡顿主线程
    suspend fun reload() {
        val s = withContext(Dispatchers.IO) { bridge.state() }
        val a = withContext(Dispatchers.IO) { bridge.listClients() }
        state = s
        apps = a
    }

    LaunchedEffect(Unit) { reload() }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(scroll)
            .padding(start = 16.dp, end = 16.dp, bottom = 118.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
        ) {
            if (onBack != null) {
                CircleIcon(Glyph.BACK, accent, onBack)
                Spacer(Modifier.weight(1f))
            }
            CircleIcon(Glyph.REFRESH, accent) {
                scope.launch { reload() }
            }
        }

        Text("授权中心", color = ZW.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
        Text(
            "给其他应用发放本机特权，Shizuku 生态直接认账",
            color = ZW.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
        )

        Spacer(Modifier.height(18.dp))
        ServiceCard(state, accent, onStart = {
            scope.launch {
                busy = "start"
                withContext(Dispatchers.IO) { bridge.startService() }
                reload()
                busy = null
            }
        }, busy = busy == "start")

        Spacer(Modifier.height(14.dp))
        SectionLabel("已申请的应用", "${apps.count { it.granted }}/${apps.size} 已授权")

        if (apps.isEmpty()) {
            GlassCard(corner = 20.dp, contentPadding = 18.dp) {
                Text(
                    if (state.running) "暂无可授权的应用\n有应用调用 Shizuku 时会自动出现在这里"
                    else "服务未运行\n先启动服务，应用请求权限后才会出现在这里",
                    color = ZW.TextDim, fontSize = 12.5.sp, lineHeight = 20.sp
                )
            }
        } else {
            apps.forEach { item ->
                ClientRow(
                    item = item,
                    accent = accent,
                    busy = busy == item.packageName,
                    onToggle = {
                        scope.launch {
                            busy = item.packageName
                            withContext(Dispatchers.IO) {
                                if (item.granted) bridge.revoke(item) else bridge.grant(item)
                            }
                            reload()
                            busy = null
                        }
                    }
                )
                Spacer(Modifier.height(9.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("说明")
        GlassCard(corner = 18.dp, contentPadding = 15.dp) {
            Text(
                "· 本机内置特权服务，无需电脑激活 ADB\n" +
                    "· 对外完全兼容官方 Shizuku 协议与包名\n" +
                    "· 第三方应用（Scene、黑阈等）可直接识别并请求权限\n" +
                    "· 授权以 UID 为单位记录，卸载应用后自动失效",
                color = ZW.TextDim, fontSize = 12.sp, lineHeight = 21.sp
            )
        }
    }
}

@Composable
private fun ServiceCard(
    state: ShizukuState,
    accent: Color,
    onStart: () -> Unit,
    busy: Boolean
) {
    val tone = when {
        state.running -> ZW.Green
        else -> ZW.Amber
    }
    GlassCard(accent = tone, corner = 22.dp, contentPadding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(tone, state.running)
            Spacer(Modifier.width(8.dp))
            Text(
                if (state.running) "服务运行中" else "服务未运行",
                color = ZW.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.weight(1f))
            if (state.running) Badge("v${state.version}", tone)
        }
        Spacer(Modifier.height(12.dp))
        InfoLine("运行身份", state.identity)
        InfoLine("服务 UID", if (state.uid >= 0) state.uid.toString() else "—")
        InfoLine("已授权应用", "${state.grantedCount} 个")
        if (!state.running) {
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                if (busy) "启动中…" else "启动服务",
                accent,
                glyph = Glyph.PLAY,
                enabled = !busy,
                onClick = onStart
            )
        }
    }
}

@Composable
private fun ClientRow(
    item: ShizukuClientItem,
    accent: Color,
    busy: Boolean,
    onToggle: () -> Unit
) {
    GlassCard(
        accent = if (item.granted) accent.copy(alpha = 0.5f) else Color.Transparent,
        corner = 18.dp,
        contentPadding = 13.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.32f), accent.copy(alpha = 0.1f)))),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    item.label.take(1).ifBlank { "?" },
                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(item.label, color = ZW.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(item.packageName, color = ZW.TextFaint, fontSize = 10.5.sp)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (item.granted) accent.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.06f))
                    .border(
                        1.dp,
                        if (item.granted) accent.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.1f),
                        CircleShape
                    )
                    .clickable(enabled = !busy, onClick = onToggle)
                    .padding(horizontal = 13.dp, vertical = 6.dp)
            ) {
                Text(
                    if (busy) "处理中" else if (item.granted) "已授权" else "授权",
                    color = if (item.granted) accent else ZW.TextDim,
                    fontSize = 11.5.sp, fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/** 授权列表中用于 UI 的条目。 */
data class ShizukuClientItem(
    val packageName: String,
    val label: String,
    val uid: Int,
    val granted: Boolean
)