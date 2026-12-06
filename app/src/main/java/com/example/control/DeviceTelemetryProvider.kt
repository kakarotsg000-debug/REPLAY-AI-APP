package com.example.control

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.example.data.DeviceTelemetry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceTelemetryProvider(private val context: Context) {

    fun snapshot(): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPercent = if (level >= 0 && scale > 0) (level * 100 / scale) else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val stat = StatFs(Environment.getDataDirectory().path)
        val availBytes = stat.availableBlocksLong * stat.blockSizeLong
        val totalBytes = stat.blockCountLong * stat.blockSizeLong
        val availGb = availBytes / (1024.0 * 1024.0 * 1024.0)
        val totalGb = totalBytes / (1024.0 * 1024.0 * 1024.0)

        val actMgr = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actMgr?.getMemoryInfo(memInfo)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(network)
        val isOnline = caps != null && (
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            )
        val transport = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> if (isOnline) "Connected" else "Offline"
        }

        val formatter = SimpleDateFormat("EEE, MMM d, yyyy • h:mm a", Locale.getDefault())
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }

        return DeviceTelemetry(
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            deviceModel = "$manufacturer ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            availableStorageGb = availGb,
            totalStorageGb = totalGb,
            availableRamMb = availRamMb,
            totalRamMb = totalRamMb,
            isOnline = isOnline,
            networkTransport = transport,
            dateTimeFormatted = formatter.format(Date())
        )
    }

    fun formatTelemetrySummary(): String {
        val t = snapshot()
        val chargingLabel = if (t.isCharging) " (Charging)" else ""
        return buildString {
            appendLine("Device: ${t.deviceModel} • ${t.androidVersion}")
            appendLine("Battery: ${t.batteryPercent}%$chargingLabel")
            appendLine("Network: ${t.networkTransport} (${if (t.isOnline) "Online" else "Offline"})")
            appendLine(
                "Storage: ${String.format(Locale.US, "%.1f", t.availableStorageGb)} GB free / " +
                    "${String.format(Locale.US, "%.1f", t.totalStorageGb)} GB total"
            )
            appendLine("Memory: ${t.availableRamMb} MB available / ${t.totalRamMb} MB total")
            append("Local Time: ${t.dateTimeFormatted}")
        }
    }
}
