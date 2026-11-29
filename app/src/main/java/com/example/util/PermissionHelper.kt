package com.example.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

data class PermissionStatusItem(
    val permission: String,
    val label: String,
    val purpose: String,
    val isGranted: Boolean,
    val isRequiredOnThisOs: Boolean = true
)

data class DeviceReadinessSnapshot(
    val permissions: List<PermissionStatusItem>,
    val hasTelephonyHardware: Boolean,
    val hasMicrophoneHardware: Boolean,
    val isWhatsAppInstalled: Boolean,
    val isWhatsAppBusinessInstalled: Boolean
) {
    val missingRuntimePermissions: List<String>
        get() = permissions.filter { it.isRequiredOnThisOs && !it.isGranted }.map { it.permission }

    val callReady: Boolean
        get() = hasTelephonyHardware &&
            isGranted(Manifest.permission.CALL_PHONE) &&
            isGranted(Manifest.permission.READ_PHONE_STATE) &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || isGranted(Manifest.permission.ANSWER_PHONE_CALLS))

    val smsReady: Boolean
        get() = hasTelephonyHardware && isGranted(Manifest.permission.SEND_SMS)

    val contactsReady: Boolean
        get() = isGranted(Manifest.permission.READ_CONTACTS)

    val micReady: Boolean
        get() = hasMicrophoneHardware && isGranted(Manifest.permission.RECORD_AUDIO)

    val whatsAppReady: Boolean
        get() = isWhatsAppInstalled || isWhatsAppBusinessInstalled

    private fun isGranted(perm: String): Boolean =
        permissions.firstOrNull { it.permission == perm }?.isGranted == true
}

object PermissionHelper {

    fun inspectReadiness(context: Context): DeviceReadinessSnapshot {
        val pm = context.packageManager
        val items = buildList {
            add(
                check(
                    context = context,
                    permission = Manifest.permission.CALL_PHONE,
                    label = "Place Phone Calls",
                    purpose = "Dial contacts sequentially via TelecomManager."
                )
            )
            add(
                check(
                    context = context,
                    permission = Manifest.permission.READ_PHONE_STATE,
                    label = "Read Call State",
                    purpose = "Observe RINGING, OFFHOOK, and IDLE transitions."
                )
            )
            add(
                check(
                    context = context,
                    permission = Manifest.permission.ANSWER_PHONE_CALLS,
                    label = "End Active Calls",
                    purpose = "Hang up calls automatically when audio finishes or timeout expires.",
                    requiredOnOs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                )
            )
            add(
                check(
                    context = context,
                    permission = Manifest.permission.SEND_SMS,
                    label = "Send SMS",
                    purpose = "Dispatch personalized SMS via SmsManager with delivery tracking."
                )
            )
            add(
                check(
                    context = context,
                    permission = Manifest.permission.READ_CONTACTS,
                    label = "Read Contacts",
                    purpose = "Import names and numbers from your device phone book."
                )
            )
            add(
                check(
                    context = context,
                    permission = Manifest.permission.RECORD_AUDIO,
                    label = "Record Audio",
                    purpose = "Capture voice outreach messages using MediaRecorder."
                )
            )
            add(
                check(
                    context = context,
                    permission = Manifest.permission.POST_NOTIFICATIONS,
                    label = "Post Notifications",
                    purpose = "Display live ForegroundService campaign controls.",
                    requiredOnOs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                )
            )
        }

        val hasTelephony = pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        val hasMic = pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
        val waInstalled = isPackageInstalled(pm, "com.whatsapp")
        val waBizInstalled = isPackageInstalled(pm, "com.whatsapp.w4b")

        return DeviceReadinessSnapshot(
            permissions = items,
            hasTelephonyHardware = hasTelephony,
            hasMicrophoneHardware = hasMic,
            isWhatsAppInstalled = waInstalled,
            isWhatsAppBusinessInstalled = waBizInstalled
        )
    }

    fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun check(
        context: Context,
        permission: String,
        label: String,
        purpose: String,
        requiredOnOs: Boolean = true
    ): PermissionStatusItem {
        val granted = if (!requiredOnOs) true else hasPermission(context, permission)
        return PermissionStatusItem(
            permission = permission,
            label = label,
            purpose = purpose,
            isGranted = granted,
            isRequiredOnThisOs = requiredOnOs
        )
    }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openAppSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
