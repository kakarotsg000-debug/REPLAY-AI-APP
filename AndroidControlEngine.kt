package com.example.control

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.data.InstalledAppInfo
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale

data class ControlExecutionResult(
    val succeeded: Boolean,
    val message: String
)

class AndroidControlEngine(private val context: Context) {

    fun listInstalledApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, 0)
        return resolveInfos
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                if (label.isBlank()) return@mapNotNull null
                InstalledAppInfo(appName = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase(Locale.getDefault()) }
    }

    fun launchApp(query: String): ControlExecutionResult {
        val normalized = query.trim().lowercase(Locale.getDefault())
        if (normalized.isBlank()) {
            return ControlExecutionResult(false, "No application name was provided.")
        }

        val apps = listInstalledApps()
        val exact = apps.firstOrNull {
            it.appName.lowercase(Locale.getDefault()) == normalized ||
                it.packageName.lowercase(Locale.getDefault()) == normalized
        }
        val partial = exact ?: apps.firstOrNull {
            it.appName.lowercase(Locale.getDefault()).contains(normalized) ||
                normalized.contains(it.appName.lowercase(Locale.getDefault()))
        }

        if (partial == null) {
            return ControlExecutionResult(
                false,
                "Could not find an installed application matching '$query'."
            )
        }

        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(partial.packageName)
                ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            if (launchIntent != null) {
                context.startActivity(launchIntent)
                ControlExecutionResult(true, "Opened ${partial.appName}.")
            } else {
                ControlExecutionResult(false, "${partial.appName} does not expose a launchable screen.")
            }
        } catch (e: Exception) {
            ControlExecutionResult(false, "Unable to open ${partial.appName}: ${e.localizedMessage}")
        }
    }

    fun openSettingsScreen(target: String): ControlExecutionResult {
        val key = target.trim().lowercase(Locale.getDefault())
        val (action, label) = when {
            "wifi" in key || "wi-fi" in key -> Settings.ACTION_WIFI_SETTINGS to "Wi-Fi Settings"
            "bluetooth" in key -> Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth Settings"
            "display" in key || "brightness" in key || "screen" in key ->
                Settings.ACTION_DISPLAY_SETTINGS to "Display Settings"
            "sound" in key || "audio" in key || "volume" in key ->
                Settings.ACTION_SOUND_SETTINGS to "Sound Settings"
            "battery" in key || "power" in key ->
                Settings.ACTION_BATTERY_SAVER_SETTINGS to "Battery Settings"
            "location" in key || "gps" in key ->
                Settings.ACTION_LOCATION_SOURCE_SETTINGS to "Location Settings"
            "accessibility" in key ->
                Settings.ACTION_ACCESSIBILITY_SETTINGS to "Accessibility Settings"
            "notification" in key ->
                Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS to "Notification Access Settings"
            "app" in key ->
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS to "Replay AI App Settings"
            else -> Settings.ACTION_SETTINGS to "Device Settings"
        }

        return try {
            val intent = Intent(action).apply {
                if (action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS) {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ControlExecutionResult(true, "Opened $label.")
        } catch (e: Exception) {
            // Fallback to main settings if a vendor device lacks a specific panel
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                ControlExecutionResult(true, "Opened Device Settings (direct $label panel unavailable on this device).")
            } catch (ex: Exception) {
                ControlExecutionResult(false, "Unable to open $label: ${ex.localizedMessage}")
            }
        }
    }

    fun openWebsite(rawUrl: String): ControlExecutionResult {
        val cleaned = rawUrl.trim()
        val normalized = if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true)) {
            cleaned
        } else if (cleaned.contains(".") && !cleaned.contains(" ")) {
            "https://$cleaned"
        } else {
            val encoded = URLEncoder.encode(cleaned, "UTF-8")
            "https://www.google.com/search?q=$encoded"
        }

        val uri = Uri.parse(normalized)
        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme != "http" && scheme != "https") {
            return ControlExecutionResult(false, "Blocked unsafe URL scheme: $scheme")
        }

        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ControlExecutionResult(true, "Opened $normalized in browser.")
        } catch (e: Exception) {
            ControlExecutionResult(false, "No browser available to open URL: ${e.localizedMessage}")
        }
    }

    fun controlMedia(command: String, arg: String = ""): ControlExecutionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ControlExecutionResult(false, "Audio service unavailable.")
        val cmd = command.trim().lowercase(Locale.getDefault())

        return when {
            "youtube" in cmd -> {
                val query = arg.trim()
                if (query.isBlank()) {
                    launchApp("YouTube")
                } else {
                    val encoded = URLEncoder.encode(query, "UTF-8")
                    openWebsite("https://www.youtube.com/results?search_query=$encoded")
                }
            }
            "pause" in cmd || "stop" in cmd -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PAUSE)
                ControlExecutionResult(true, "Dispatched media pause command to active player.")
            }
            "resume" in cmd || "play" in cmd -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PLAY)
                ControlExecutionResult(true, "Dispatched media play command to active player.")
            }
            "next" in cmd || "skip" in cmd -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_NEXT)
                ControlExecutionResult(true, "Skipped to next track.")
            }
            "previous" in cmd || "prev" in cmd -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                ControlExecutionResult(true, "Returned to previous track.")
            }
            "volume_up" in cmd || "louder" in cmd || "increase" in cmd -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_RAISE,
                    AudioManager.FLAG_SHOW_UI
                )
                ControlExecutionResult(true, "Increased media volume.")
            }
            "volume_down" in cmd || "quieter" in cmd || "decrease" in cmd || "lower" in cmd -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI
                )
                ControlExecutionResult(true, "Decreased media volume.")
            }
            "mute" in cmd -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_MUTE,
                    AudioManager.FLAG_SHOW_UI
                )
                ControlExecutionResult(true, "Muted media volume.")
            }
            else -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                ControlExecutionResult(true, "Toggled media playback.")
            }
        }
    }

    private fun dispatchMediaKey(audioManager: AudioManager, keyCode: Int) {
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    fun setAlarm(timeSpec: String, label: String): ControlExecutionResult {
        val parsed = parseHourMinute(timeSpec)
            ?: return ControlExecutionResult(
                false,
                "Could not parse alarm time '$timeSpec'. Specify HH:MM (e.g. 07:30 or 19:00)."
            )
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, parsed.first)
                putExtra(AlarmClock.EXTRA_MINUTES, parsed.second)
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Replay AI Alarm" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ControlExecutionResult(
                true,
                String.format(Locale.US, "Opened Clock to set alarm for %02d:%02d.", parsed.first, parsed.second)
            )
        } catch (e: Exception) {
            ControlExecutionResult(false, "No Clock app handled set alarm: ${e.localizedMessage}")
        }
    }

    fun createCalendarEvent(title: String, description: String): ControlExecutionResult {
        return try {
            val startMillis = Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1) }.timeInMillis
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title.ifBlank { "Replay AI Event" })
                putExtra(CalendarContract.Events.DESCRIPTION, description)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMillis + 60 * 60 * 1000L)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ControlExecutionResult(true, "Opened Calendar draft for '${title.ifBlank { "Event" }}'.")
        } catch (e: Exception) {
            ControlExecutionResult(false, "No Calendar app handled event creation: ${e.localizedMessage}")
        }
    }

    fun prepareDial(contactOrNumber: String): ControlExecutionResult {
        val resolved = resolvePhoneNumber(contactOrNumber)
        val target = resolved ?: contactOrNumber.filter { it.isDigit() || it == '+' }
        if (target.isBlank()) {
            return ControlExecutionResult(
                false,
                "Could not resolve a phone number for '$contactOrNumber'. Grant Contacts permission or provide a number."
            )
        }
        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$target")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ControlExecutionResult(true, "Opened phone dialer with $target ready for your confirmation.")
        } catch (e: Exception) {
            ControlExecutionResult(false, "Unable to open phone dialer: ${e.localizedMessage}")
        }
    }

    fun prepareSms(contactOrNumber: String, messageBody: String): ControlExecutionResult {
        val resolved = resolvePhoneNumber(contactOrNumber)
        val target = resolved ?: contactOrNumber.filter { it.isDigit() || it == '+' }
        if (target.isBlank()) {
            return ControlExecutionResult(
                false,
                "Could not resolve a recipient number for '$contactOrNumber'."
            )
        }
        return try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$target")).apply {
                putExtra("sms_body", messageBody)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ControlExecutionResult(true, "Prepared SMS draft to $target for your final review.")
        } catch (e: Exception) {
            ControlExecutionResult(false, "Unable to open messaging app: ${e.localizedMessage}")
        }
    }

    fun openWhatsApp(contactOrNumber: String, messageBody: String): ControlExecutionResult {
        val resolved = resolvePhoneNumber(contactOrNumber)
        val digits = (resolved ?: contactOrNumber).filter { it.isDigit() }
        return try {
            if (digits.isNotBlank()) {
                val encoded = URLEncoder.encode(messageBody, "UTF-8")
                val uri = Uri.parse("https://wa.me/$digits?text=$encoded")
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                ControlExecutionResult(true, "Opened WhatsApp chat draft for +$digits.")
            } else {
                launchApp("WhatsApp")
            }
        } catch (e: Exception) {
            ControlExecutionResult(false, "Unable to open WhatsApp: ${e.localizedMessage}")
        }
    }

    fun resolvePhoneNumber(nameOrNumber: String): String? {
        val trimmed = nameOrNumber.trim()
        val digitsOnly = trimmed.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length >= 6 && trimmed.none { it.isLetter() }) {
            return digitsOnly
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null

        return try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$trimmed%"),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(1)?.replace(" ", "")
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun readClipboard(): ControlExecutionResult {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return ControlExecutionResult(false, "Clipboard service unavailable.")
        val clip = cm.primaryClip
        if (clip == null || clip.itemCount == 0) {
            return ControlExecutionResult(false, "Clipboard is currently empty.")
        }
        val text = clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
        return if (text.isBlank()) {
            ControlExecutionResult(false, "Clipboard contains no readable text.")
        } else {
            ControlExecutionResult(true, "Clipboard content: \"$text\"")
        }
    }

    fun performAccessibilityAction(actionName: String): ControlExecutionResult {
        return ReplayAccessibilityService.performGlobalUserAction(actionName)
    }

    fun evaluateCalculatorExpression(expression: String): ControlExecutionResult {
        return try {
            val result = SimpleMathEvaluator.evaluate(expression)
            val formatted = if (result % 1.0 == 0.0) {
                result.toLong().toString()
            } else {
                String.format(Locale.US, "%.6f", result).trimEnd('0').trimEnd('.')
            }
            ControlExecutionResult(true, "$expression = $formatted")
        } catch (e: Exception) {
            ControlExecutionResult(false, "Could not calculate '$expression': ${e.localizedMessage}")
        }
    }

    private fun parseHourMinute(raw: String): Pair<Int, Int>? {
        val cleaned = raw.trim().lowercase(Locale.US)
        val regex = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""")
        val match = regex.find(cleaned) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val meridiem = match.groupValues[3]
        if (meridiem == "pm" && hour in 1..11) hour += 12
        if (meridiem == "am" && hour == 12) hour = 0
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour to minute
    }
}

internal object SimpleMathEvaluator {
    fun evaluate(expr: String): Double {
        val tokens = expr.replace("×", "*").replace("÷", "/").replace(" ", "")
        var pos = -1
        var ch = 0

        fun nextChar() {
            ch = if (++pos < tokens.length) tokens[pos].code else -1
        }

        fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var x = 0.0
            fun parseTerm(): Double {
                fun parseFactor(): Double {
                    if (eat('+'.code)) return parseFactor()
                    if (eat('-'.code)) return -parseFactor()
                    var v: Double
                    val startPos = pos
                    if (eat('('.code)) {
                        v = parseExpression()
                        require(eat(')'.code)) { "Missing closing parenthesis" }
                    } else if (ch in '0'.code..'9'.code || ch == '.'.code) {
                        while (ch in '0'.code..'9'.code || ch == '.'.code) nextChar()
                        v = tokens.substring(startPos, pos).toDouble()
                    } else {
                        throw IllegalArgumentException("Unexpected character '${ch.toChar()}'")
                    }
                    if (eat('^'.code)) v = Math.pow(v, parseFactor())
                    return v
                }

                var v = parseFactor()
                while (true) {
                    when {
                        eat('*'.code) -> v *= parseFactor()
                        eat('/'.code) -> {
                            val d = parseFactor()
                            require(d != 0.0) { "Division by zero" }
                            v /= d
                        }
                        else -> return v
                    }
                }
            }

            x = parseTerm()
            while (true) {
                when {
                    eat('+'.code) -> x += parseTerm()
                    eat('-'.code) -> x -= parseTerm()
                    else -> return x
                }
            }
        }

        nextChar()
        val value = parseExpression()
        require(pos >= tokens.length) { "Invalid trailing expression" }
        return value
    }
}
