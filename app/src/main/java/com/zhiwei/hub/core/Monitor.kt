package com.zhiwei.hub.core

import android.content.Context
import android.os.BatteryManager
import java.io.File

/** 单核实时频率（MHz） */
data class CoreFreq(val index: Int, val mhz: Int)

/** 一次实时采样：参考 Scene 控制台，全部走公开 API + sysfs，免 Root。 */
data class MonitorSample(
    val cores: List<CoreFreq>,
    val cpuLoad: Float,           // 0f..1f，两次采样差值估算
    val temperatureC: Float?,     // 摄氏度，读不到为 null
    val batteryCurrentMa: Int,    // 正=充电，负=放电
    val batteryVoltageMv: Int,
    val batteryPowerW: Float?,    // 电压×电流，单位 W
    val uptimeSec: Long
)

/**
 * 实时监控采样器。
 * CPU 频率/温度来自 sysfs（多数设备非 root 可读），电池电流来自 BatteryManager。
 * 读不到的部分静默回退，UI 显示为「—」。
 */
object Monitor {

    fun sample(ctx: Context, lastCpu: LongArray? = null): Pair<MonitorSample, LongArray> {
        val cores = readCores()
        val cpu = readCpuTimes()
        val load = if (lastCpu != null) calcLoad(lastCpu, cpu) else 0f

        val temp = readTemp()
        var currentMa = 0
        var voltageMv = 0
        runCatching {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            if (bm != null) {
                currentMa = (bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) / 1000)
                voltageMv = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_VOLTAGE_NOW)
            }
        }
        val power = if (voltageMv > 0) {
            voltageMv / 1000f * currentMa / 1000f
        } else null

        val s = MonitorSample(
            cores = cores,
            cpuLoad = load.coerceIn(0f, 1f),
            temperatureC = temp,
            batteryCurrentMa = currentMa,
            batteryVoltageMv = voltageMv,
            batteryPowerW = power,
            uptimeSec = System.currentTimeMillis()
        )
        return s to cpu
    }

    /** 读取每核当前频率；策略路径多级尝试。 */
    private fun readCores(): List<CoreFreq> {
        val count = Runtime.getRuntime().availableProcessors()
        val out = mutableListOf<CoreFreq>()
        for (i in 0 until count) {
            val mhz = readFirstMhz(
                "/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq",
                "/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_cur_freq"
            )
            if (mhz > 0) out.add(CoreFreq(i, mhz))
        }
        return out
    }

    private fun readFirstMhz(vararg paths: String): Int {
        for (p in paths) {
            val v = runCatching { File(p).readText().trim().toLongOrNull() }.getOrNull()
            if (v != null && v > 0) return (v / 1000).toInt()
        }
        return 0
    }

    /** 读 /proc/stat 首行，返回 (user+nice+system+idle+iowait+irq+softirq+steal, idle+iowait) */
    private fun readCpuTimes(): LongArray {
        return try {
            val line = File("/proc/stat").readLines().firstOrNull { it.startsWith("cpu ") } ?: return LongArray(8)
            val parts = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (parts.size < 8) LongArray(8)
            else LongArray(8) { parts.getOrElse(it) { 0L } }
        } catch (t: Throwable) {
            LongArray(8)
        }
    }

    private fun calcLoad(prev: LongArray, cur: LongArray): Float {
        fun total(a: LongArray) = a.sum()
        fun idle(a: LongArray) = a[3] + a[4]
        val dt = total(cur) - total(prev)
        if (dt <= 0) return 0f
        val di = idle(cur) - idle(prev)
        return 1f - (di.toFloat() / dt.toFloat())
    }

    /** 读温度：优先电池热敏，否则所有热区取最大值。 */
    private fun readTemp(): Float? {
        val zones = File("/sys/class/thermal").listFiles() ?: return null
        var battery: Float? = null
        var max: Float? = null
        for (z in zones) {
            val type = runCatching { File(z, "type").readText().trim().lowercase() }.getOrDefault("")
            val raw = runCatching { File(z, "temp").readText().trim().toLongOrNull() }.getOrNull() ?: continue
            if (raw == 0L) continue
            // 单位可能是 m°C（千分）或 0.1°C（十分）
            val c = if (raw > 1000) raw / 1000f else if (raw > 200) raw / 10f else raw.toFloat()
            if (type.contains("battery") || type.contains("mtktsbattery") || type.contains("batt")) {
                battery = c
            }
            if (max == null || c > max) max = c
        }
        return battery ?: max
    }
}
