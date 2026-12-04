package moe.shizuku.manager.authorization

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhiwei.hub.ui.ZW
import com.zhiwei.hub.ui.ZhiweiTheme
import moe.shizuku.manager.utils.Logger.LOGGER
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuApiConstants.REQUEST_PERMISSION_REPLY_ALLOWED
import rikka.shizuku.ShizukuApiConstants.REQUEST_PERMISSION_REPLY_IS_ONETIME
import rikka.shizuku.server.ktx.workerHandler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * 授权弹窗（Compose 版）。
 *
 * 与原实现完全等价的三步逻辑一行未改：
 *   1. waitForBinder  —— 等待 Shizuku service 绑定，超时 5 秒即放弃
 *   2. 读取 uid / pid / requestCode / applicationInfo，任一缺失即结束
 *   3. checkSelfPermission → 通过后由用户选择「始终允许 / 仅本次 / 拒绝」，
 *      最终走 Shizuku.dispatchPermissionConfirmationResult 回传结果
 *
 * 仅界面由官方 MaterialAlertDialog + XML 布局替换为知微玻璃态 Compose，
 * 从而与主 UI 视觉统一。父类由 AppActivity 改为 ComponentActivity，
 * 顺便摆脱 appcompat 依赖（本模块已 exclude androidx.appcompat）。
 */
class RequestPermissionActivity : ComponentActivity() {

    private var finishedOnce = false

    private fun setResult(
        requestUid: Int,
        requestPid: Int,
        requestCode: Int,
        allowed: Boolean,
        onetime: Boolean
    ) {
        val data = Bundle()
        data.putBoolean(REQUEST_PERMISSION_REPLY_ALLOWED, allowed)
        data.putBoolean(REQUEST_PERMISSION_REPLY_IS_ONETIME, onetime)
        try {
            Shizuku.dispatchPermissionConfirmationResult(requestUid, requestPid, requestCode, data)
        } catch (e: Throwable) {
            LOGGER.e("dispatchPermissionConfirmationResult")
        }
    }

    private fun checkSelfPermission(): Boolean {
        return Shizuku.checkRemotePermission("android.permission.GRANT_RUNTIME_PERMISSIONS") ==
                PackageManager.PERMISSION_GRANTED
    }

    private fun waitForBinder(): Boolean {
        val countDownLatch = CountDownLatch(1)
        val listener = object : Shizuku.OnBinderReceivedListener {
            override fun onBinderReceived() {
                countDownLatch.countDown()
                Shizuku.removeBinderReceivedListener(this)
            }
        }
        Shizuku.addBinderReceivedListenerSticky(listener, workerHandler)
        return try {
            countDownLatch.await(5, TimeUnit.SECONDS)
            true
        } catch (e: TimeoutException) {
            LOGGER.e(e, "Binder not received in 5s")
            false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!waitForBinder()) {
            finish()
            return
        }

        val uid = intent.getIntExtra("uid", -1)
        val pid = intent.getIntExtra("pid", -1)
        val requestCode = intent.getIntExtra("requestCode", -1)
        @Suppress("DEPRECATION")
        val ai: ApplicationInfo? = intent.getParcelableExtra("applicationInfo")
        if (uid == -1 || pid == -1 || ai == null) {
            finish()
            return
        }

        // 没有 GRANT_RUNTIME_PERMISSIONS 能力时，按「仅本次、拒绝」回传，与原实现一致
        if (!checkSelfPermission()) {
            setResult(uid, pid, requestCode, allowed = false, onetime = true)
            finish()
            return
        }

        val label = try {
            ai.loadLabel(packageManager).toString()
        } catch (e: Exception) {
            ai.packageName
        }
        val pkg = ai.packageName

        enableEdgeToEdge()
        setContent {
            ZhiweiTheme {
                var decided by remember { mutableStateOf(false) }

                fun decide(allowed: Boolean, onetime: Boolean) {
                    if (decided) return
                    decided = true
                    setResult(uid, pid, requestCode, allowed, onetime)
                    if (!finishedOnce) {
                        finishedOnce = true
                        finish()
                    }
                }

                GrantDialog(
                    appLabel = label,
                    packageName = pkg,
                    onAllowAlways = { decide(true, false) },
                    onAllowOnce = { decide(true, true) },
                    onDeny = { decide(false, true) }
                )
            }
        }
    }
}

@Composable
private fun GrantDialog(
    appLabel: String,
    packageName: String,
    onAllowAlways: () -> Unit,
    onAllowOnce: () -> Unit,
    onDeny: () -> Unit
) {
    // 弹窗形态：半透明遮罩 + 中央玻璃卡
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xCC05070F)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .padding(horizontal = 26.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xF2161C2E),
                            Color(0xF20F1424)
                        )
                    )
                )
                .border(1.dp, ZW.Line, RoundedCornerShape(26.dp))
                .padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶部光点
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                ZW.Pink.copy(alpha = 0.55f),
                                ZW.Purple.copy(alpha = 0.12f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("授", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(18.dp))

            Text(
                "授权请求",
                color = ZW.Text,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold
            )

            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    appLabel,
                    color = ZW.Pink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(6.dp))
                Text("请求使用 Shizuku", color = ZW.TextDim, fontSize = 13.sp)
            }

            Spacer(Modifier.height(6.dp))

            Text(
                packageName,
                color = ZW.TextFaint,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(16.dp))

            Text(
                "授权后该应用可在无需 Root 的情况下调用系统级接口。请确认来源可信后再放行。",
                color = ZW.TextDim,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(22.dp))

            GrantButton(
                text = "始终允许",
                primary = true,
                onClick = onAllowAlways
            )
            Spacer(Modifier.height(10.dp))
            GrantButton(
                text = "仅本次允许",
                primary = false,
                onClick = onAllowOnce
            )
            Spacer(Modifier.height(10.dp))
            GrantButton(
                text = "拒绝",
                primary = false,
                danger = true,
                onClick = onDeny
            )
        }
    }
}

@Composable
private fun GrantButton(
    text: String,
    primary: Boolean,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        primary -> Brush.horizontalGradient(listOf(ZW.Pink, ZW.Purple))
        else -> Brush.horizontalGradient(
            listOf(Color(0x1AFFFFFF), Color(0x0DFFFFFF))
        )
    }
    val fg = when {
        primary -> Color.White
        danger -> ZW.Red
        else -> ZW.Text
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(
                1.dp,
                if (primary) Color.Transparent else ZW.Line,
                RoundedCornerShape(14.dp)
            )
            .clickableNoRipple(onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** 轻量点击：保留语义节点，供读屏识别；不使用 ripple 以贴合玻璃质感。 */
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.then(
        Modifier.clickable(
            interactionSource = MutableInteractionSource(),
            indication = null,
            onClick = onClick
        )
    )
