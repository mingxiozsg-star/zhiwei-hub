package com.zhiwei.hub.core

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.zhiwei.hub.ui.ShizukuClientItem

/** Shizuku 服务运行状态快照。 */
data class ShizukuState(
    val running: Boolean = false,
    val version: Int = 0,
    val patch: Int = 0,
    val uid: Int = -1,
    val identity: String = "—",
    val grantedCount: Int = 0
)

/**
 * Shizuku 桥接层。
 *
 * 设计原则：全部通过反射调用 Shizuku API，避免编译期硬依赖。
 * 这样无论 Shizuku 引擎代码是否已并入，主工程都能独立编译运行，
 * 引擎并入后自动获得完整能力。
 */
class ShizukuBridge(private val ctx: Context) {

    private val authority = "moe.shizuku.privileged.api"

    private fun shizukuClass(): Class<*>? = runCatching {
        Class.forName("rikka.shizuku.Shizuku")
    }.getOrNull()

    private fun callStatic(name: String, vararg args: Any?): Any? = runCatching {
        val cls = shizukuClass() ?: return null
        val method = cls.methods.firstOrNull {
            it.name == name && it.parameterCount == args.size
        } ?: return null
        method.invoke(null, *args)
    }.getOrNull()

    /** 调用无返回值（void）的静态方法，用异常是否抛出判断成功。 */
    private fun callStaticVoid(name: String, vararg args: Any?): Boolean = runCatching {
        val cls = shizukuClass() ?: return false
        val method = cls.methods.firstOrNull {
            it.name == name && it.parameterCount == args.size
        } ?: return false
        method.invoke(null, *args)
        true
    }.getOrElse { false }

    /** 是否已内置/安装 Shizuku 服务端（按 provider authority 探测）。 */
    fun isEnginePresent(): Boolean = runCatching {
        ctx.packageManager.resolveContentProvider("$authority.shizuku", 0) != null
    }.getOrElse { false }

    fun state(): ShizukuState {
        val pinging = callStatic("pingBinder") as? Boolean ?: false
        if (!pinging) {
            return ShizukuState(
                running = false,
                identity = if (isEnginePresent()) "待启动" else "未内置",
                grantedCount = listClients().count { it.granted }
            )
        }
        val version = (callStatic("getVersion") as? Int) ?: 0
        val patch = (callStatic("getServerPatchVersion") as? Int) ?: 0
        val uid = (callStatic("getUid") as? Int) ?: -1
        val identity = when (uid) {
            0 -> "root"
            1000 -> "shell"
            2000 -> "adb"
            -1 -> "未知"
            else -> "uid $uid"
        }
        return ShizukuState(
            running = true,
            version = version,
            patch = patch,
            uid = uid,
            identity = identity,
            grantedCount = listClients().count { it.granted }
        )
    }

    /** 启动服务（走官方 starter 链路）。 */
    fun startService(): Boolean {
        // 官方所有启动路径（StarterActivity / BootCompleteReceiver）都用 libsu 的
        // Shell.cmd(...)，即需要 root 授权的 shell。此处保持一致，否则 native
        // starter 会因为没有特权而无法把 server 拉起来。
        val command = internalCommand() ?: fallbackCommand()
        return runRootShell(command)
    }

    private fun internalCommand(): String? = runCatching {
        val cls = Class.forName("moe.shizuku.manager.starter.Starter")
        val field = cls.getDeclaredField("INSTANCE").apply { isAccessible = true }
        val instance = field.get(null)
        // Kotlin object 的 `val internalCommand` 编译后为 getInternalCommand()
        cls.getMethod("getInternalCommand").invoke(instance) as? String
    }.getOrNull()

    private fun fallbackCommand(): String {
        val nativeDir = ctx.applicationInfo.nativeLibraryDir
        return "$nativeDir/libshizuku.so --apk=${ctx.applicationInfo.sourceDir}"
    }

    /** 通过 libsu 在 root shell 中执行，与官方行为一致。 */
    private fun runRootShell(cmd: String): Boolean = runCatching {
        val result = com.topjohnwu.superuser.Shell.cmd(cmd).exec()
        result.isSuccess
    }.getOrElse { false }

    /** 列出所有声明了 Shizuku API 权限的应用。 */
    fun listClients(): List<ShizukuClientItem> {
        val pm = ctx.packageManager
        val result = ArrayList<ShizukuClientItem>()
        val packages: List<PackageInfo> = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            }
        }.getOrElse { emptyList() }

        for (pi in packages) {
            val perms = pi.requestedPermissions ?: continue
            if (!perms.contains(PERMISSION)) continue
            if (pi.packageName == ctx.packageName) continue
            val uid = runCatching { pi.applicationInfo?.uid ?: -1 }.getOrDefault(-1)
            if (uid < 0) continue
            val label = runCatching {
                pm.getApplicationLabel(pi.applicationInfo!!).toString()
            }.getOrElse { pi.packageName }
            result.add(
                ShizukuClientItem(
                    packageName = pi.packageName,
                    label = label,
                    uid = uid,
                    granted = isGranted(uid)
                )
            )
        }
        return result.sortedBy { it.label }
    }

    private fun isGranted(uid: Int): Boolean {
        val flags = (callStatic("getFlagsForUid", uid, MASK_PERMISSION) as? Int) ?: return false
        return (flags and FLAG_ALLOWED) == FLAG_ALLOWED
    }

    fun grant(item: ShizukuClientItem): Boolean = updateFlags(item.uid, FLAG_ALLOWED)

    fun revoke(item: ShizukuClientItem): Boolean = updateFlags(item.uid, 0)

    private fun updateFlags(uid: Int, target: Int): Boolean = runCatching {
        // updateFlagsForUid 是 void 方法，不能用返回值判断成败；
        // 先调用，再回读一次 flags 用实际值验证。
        if (!callStaticVoid("updateFlagsForUid", uid, MASK_PERMISSION, target)) {
            return@runCatching false
        }
        val flags = (callStatic("getFlagsForUid", uid, MASK_PERMISSION) as? Int)
            ?: return@runCatching false
        (flags and MASK_PERMISSION) == (target and MASK_PERMISSION)
    }.getOrElse { false }

    companion object {
        const val PERMISSION = "moe.shizuku.manager.permission.API_V23"
        private const val FLAG_ALLOWED = 1 shl 1
        private const val FLAG_DENIED = 1 shl 2
        private const val MASK_PERMISSION = FLAG_ALLOWED or FLAG_DENIED
    }
}