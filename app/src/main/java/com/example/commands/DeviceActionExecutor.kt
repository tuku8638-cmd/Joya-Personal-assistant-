package com.example.commands

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.model.ContactMatch
import com.example.model.DeviceCapabilitiesStatus
import com.example.service.JoyaOverlayService
import com.example.service.JoyaScreenReaderService

sealed class ContactLookupResult {
    data class Found(val matches: List<ContactMatch>) : ContactLookupResult()
    data object PermissionDenied : ContactLookupResult()
    data object Empty : ContactLookupResult()
}

data class ActionExecutionReport(
    val success: Boolean,
    val exactOutcome: String
)

class DeviceActionExecutor(context: Context) {
    private val appContext = context.applicationContext

    fun inspectCapabilities(): DeviceCapabilitiesStatus {
        val hasMic = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true

        val hasOverlay = Settings.canDrawOverlays(appContext)
        val hasContacts = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        val hasAnswerCalls = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ANSWER_PHONE_CALLS
        ) == PackageManager.PERMISSION_GRANTED

        val roleStatus = inspectCallRoleStatus()

        return DeviceCapabilitiesStatus(
            hasMicPermission = hasMic,
            hasNotificationPermission = hasNotif,
            hasOverlayPermission = hasOverlay,
            hasContactsPermission = hasContacts,
            hasAnswerCallsPermission = hasAnswerCalls,
            isAccessibilityEnabled = JoyaScreenReaderService.isServiceRunning(),
            isCallScreeningRoleHeld = roleStatus.first,
            isCallScreeningRoleSupported = roleStatus.second,
            callControlSupportSummary = roleStatus.third
        )
    }

    private fun inspectCallRoleStatus(): Triple<Boolean, Boolean, String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return Triple(
                false,
                false,
                "Call screening role requires Android 10+ (API 29). Basic call answer requires ANSWER_PHONE_CALLS permission on API 26+."
            )
        }
        val roleManager = appContext.getSystemService(RoleManager::class.java)
            ?: return Triple(false, false, "RoleManager unavailable on this device.")
        val available = runCatching { roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) }.getOrDefault(false)
        val held = if (available) {
            runCatching { roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) }.getOrDefault(false)
        } else false

        val summary = when {
            !available -> "This device/ROM does not expose Android's Call Screening role (ROLE_CALL_SCREENING)."
            held -> "Call Screening role is active. Incoming calls can be screened/declined via CallScreeningService; answering requires ANSWER_PHONE_CALLS."
            else -> "Device supports Call Screening role (not yet granted). Grant it in Settings → Permissions & Call Role to enable incoming call decline."
        }
        return Triple(held, available, summary)
    }

    fun createCallScreeningRoleIntent(): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val roleManager = appContext.getSystemService(RoleManager::class.java) ?: return null
        if (!roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) return null
        return roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
    }

    @Suppress("DEPRECATION")
    fun answerIncomingCallIfSupported(): ActionExecutionReport {
        val hasPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ANSWER_PHONE_CALLS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            return ActionExecutionReport(false, "Cannot answer incoming call: ANSWER_PHONE_CALLS permission not granted.")
        }
        val telecom = appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            ?: return ActionExecutionReport(false, "TelecomManager unavailable on this device.")
        return runCatching {
            telecom.acceptRingingCall()
            ActionExecutionReport(true, "Sent acceptRingingCall() request to TelecomManager.")
        }.getOrElse {
            ActionExecutionReport(false, "Device refused acceptRingingCall(): ${it.message}")
        }
    }

    @Suppress("DEPRECATION")
    fun declineIncomingCallIfSupported(): ActionExecutionReport {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val hasPerm = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ANSWER_PHONE_CALLS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPerm) {
                return ActionExecutionReport(
                    false,
                    "Cannot decline incoming call: ANSWER_PHONE_CALLS permission or Call Screening role is required."
                )
            }
            val telecom = appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                ?: return ActionExecutionReport(false, "TelecomManager unavailable.")
            return runCatching {
                val ended = telecom.endCall()
                if (ended) {
                    ActionExecutionReport(true, "Sent endCall() request to TelecomManager.")
                } else {
                    ActionExecutionReport(false, "TelecomManager.endCall() returned false (no active/ringing call or OS restricted).")
                }
            }.getOrElse {
                ActionExecutionReport(false, "Device restricted endCall(): ${it.message}")
            }
        }
        return ActionExecutionReport(false, "Declining calls via TelecomManager requires Android 9+ (API 28).")
    }

    fun openYouTube(): ActionExecutionReport {
        val pm = appContext.packageManager
        val launchIntent = pm.getLaunchIntentForPackage("com.google.android.youtube")
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                appContext.startActivity(launchIntent)
                ActionExecutionReport(true, "Opened YouTube app.")
            }.getOrElse {
                ActionExecutionReport(false, "Failed to open YouTube: ${it.message}")
            }
        }
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            appContext.startActivity(webIntent)
            ActionExecutionReport(true, "YouTube app not installed; opened YouTube in browser.")
        }.getOrElse {
            ActionExecutionReport(false, "Could not find YouTube or a web browser on this device.")
        }
    }

    fun searchYouTube(query: String): ActionExecutionReport {
        val encoded = Uri.encode(query.trim())
        val searchUri = Uri.parse("https://www.youtube.com/results?search_query=$encoded")
        val ytAppIntent = Intent(Intent.ACTION_VIEW, searchUri).apply {
            setPackage("com.google.android.youtube")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val startedYt = runCatching {
            appContext.startActivity(ytAppIntent)
            true
        }.getOrDefault(false)
        if (startedYt) {
            return ActionExecutionReport(true, "Opened YouTube search for \"$query\".")
        }

        val webIntent = Intent(Intent.ACTION_VIEW, searchUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            appContext.startActivity(webIntent)
            ActionExecutionReport(true, "Opened browser YouTube search for \"$query\".")
        }.getOrElse {
            ActionExecutionReport(false, "Unable to launch YouTube search: ${it.message}")
        }
    }

    fun executeMediaControl(command: MediaCommandType): ActionExecutionReport {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ActionExecutionReport(false, "AudioManager unavailable on this device.")

        return when (command) {
            MediaCommandType.PAUSE -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PAUSE)
                ActionExecutionReport(true, "Sent media pause playback request to active media session.")
            }
            MediaCommandType.PLAY -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PLAY)
                ActionExecutionReport(true, "Sent media play playback request to active media session.")
            }
            MediaCommandType.VOLUME_DOWN -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI
                )
                val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                ActionExecutionReport(true, "Lowered media volume ($current / $max).")
            }
            MediaCommandType.VOLUME_UP -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_RAISE,
                    AudioManager.FLAG_SHOW_UI
                )
                val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                ActionExecutionReport(true, "Raised media volume ($current / $max).")
            }
        }
    }

    private fun dispatchMediaKey(audioManager: AudioManager, keyCode: Int) {
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    fun lookupContacts(queryName: String): ContactLookupResult {
        val hasPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return ContactLookupResult.PermissionDenied

        val normalizedQuery = queryName.trim().lowercase()
        if (normalizedQuery.isEmpty()) return ContactLookupResult.Empty

        val matches = mutableListOf<ContactMatch>()
        val seenNumbers = HashSet<String>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE
        )

        runCatching {
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$normalizedQuery%"),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val typeCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)

                while (cursor.moveToNext() && matches.size < 10) {
                    val id = if (idCol >= 0) cursor.getString(idCol) else ""
                    val name = if (nameCol >= 0) cursor.getString(nameCol) ?: "" else ""
                    val number = if (numCol >= 0) cursor.getString(numCol) ?: "" else ""
                    val typeInt = if (typeCol >= 0) cursor.getInt(typeCol) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        appContext.resources,
                        typeInt,
                        "Phone"
                    ).toString()
                    val cleanKey = "$name|${number.filter { it.isDigit() || it == '+' }}"
                    if (name.isNotBlank() && number.isNotBlank() && seenNumbers.add(cleanKey)) {
                        matches.add(
                            ContactMatch(
                                id = id,
                                displayName = name,
                                phoneNumber = number,
                                label = label
                            )
                        )
                    }
                }
            }
        }
        return if (matches.isEmpty()) ContactLookupResult.Empty else ContactLookupResult.Found(matches)
    }

    fun openWhatsAppDraft(recipientName: String, phoneNumber: String?, messageBody: String): ActionExecutionReport {
        val cleanDigits = phoneNumber?.filter { it.isDigit() }.orEmpty()
        if (cleanDigits.isNotEmpty()) {
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$cleanDigits&text=${Uri.encode(messageBody)}")
            for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val launched = runCatching {
                    appContext.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (launched) {
                    return ActionExecutionReport(
                        true,
                        "Opened WhatsApp draft for $recipientName ($phoneNumber). Review and tap Send inside WhatsApp."
                    )
                }
            }
        }

        // Fallback to ACTION_SEND text draft into WhatsApp
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, messageBody)
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launched = runCatching {
                appContext.startActivity(sendIntent)
                true
            }.getOrDefault(false)
            if (launched) {
                return ActionExecutionReport(
                    true,
                    "Opened WhatsApp text draft for $recipientName. Select the chat and tap Send inside WhatsApp."
                )
            }
        }

        return ActionExecutionReport(
            false,
            "WhatsApp is not installed on this device. Draft was not opened."
        )
    }

    fun openDialer(recipientName: String, phoneNumber: String): ActionExecutionReport {
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phoneNumber)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            appContext.startActivity(dialIntent)
            ActionExecutionReport(true, "Opened phone dialer for $recipientName ($phoneNumber).")
        }.getOrElse {
            ActionExecutionReport(false, "No dialer app available on this device: ${it.message}")
        }
    }

    fun startFloatingOrbService(wakeWordEnabled: Boolean): ActionExecutionReport {
        if (!Settings.canDrawOverlays(appContext)) {
            return ActionExecutionReport(false, "Overlay permission (Display over other apps) is required first.")
        }
        val intent = Intent(appContext, JoyaOverlayService::class.java).apply {
            action = JoyaOverlayService.ACTION_START
            putExtra(JoyaOverlayService.EXTRA_WAKE_WORD, wakeWordEnabled)
        }
        return runCatching {
            ContextCompat.startForegroundService(appContext, intent)
            ActionExecutionReport(true, "Started floating JOYA orb foreground session.")
        }.getOrElse {
            ActionExecutionReport(false, "Failed to start floating session: ${it.message}")
        }
    }

    fun stopFloatingOrbService() {
        val intent = Intent(appContext, JoyaOverlayService::class.java).apply {
            action = JoyaOverlayService.ACTION_STOP
        }
        runCatching { appContext.startService(intent) }
    }

    fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${appContext.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        runCatching { appContext.startActivity(intent) }
    }

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }
}
