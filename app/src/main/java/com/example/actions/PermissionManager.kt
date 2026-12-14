package com.example.actions

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Inspects real Android runtime permissions, special access (Notification Listener),
 * and Android system roles (Call Screening, Digital Assistant) with Android 16 compatibility.
 * Never fakes granted states.
 */
class PermissionManager(private val context: Context) {

    fun hasPermission(permission: String): Boolean {
        if (permission == Manifest.permission.POST_NOTIFICATIONS && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun missingPermissions(required: List<String>): List<String> =
        required.filterNot { hasPermission(it) }

    fun hasAnyLocationPermission(): Boolean =
        hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
            hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)

    fun hasCalendarReadPermission(): Boolean =
        hasPermission(Manifest.permission.READ_CALENDAR)

    fun hasCalendarWritePermission(): Boolean =
        hasPermission(Manifest.permission.READ_CALENDAR) &&
            hasPermission(Manifest.permission.WRITE_CALENDAR)

    fun hasContactsPermission(): Boolean =
        hasPermission(Manifest.permission.READ_CONTACTS)

    fun hasMicrophonePermission(): Boolean =
        hasPermission(Manifest.permission.RECORD_AUDIO)

    fun hasPostNotificationsPermission(): Boolean =
        hasPermission(Manifest.permission.POST_NOTIFICATIONS)

    fun isLocationServiceEnabled(): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    fun isNotificationListenerEnabled(): Boolean {
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val targetComponent = ComponentName(
            context.packageName,
            "com.example.integrations.notifications.SaarthiNotificationListener"
        ).flattenToString()
        val shortComponent = "${context.packageName}/.integrations.notifications.SaarthiNotificationListener"
        return enabledListeners.split(':').any { entry ->
            entry.equals(targetComponent, ignoreCase = true) ||
                entry.equals(shortComponent, ignoreCase = true) ||
                entry.contains(context.packageName)
        }
    }

    fun isRoleAvailable(roleName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return false
        return try {
            roleManager.isRoleAvailable(roleName)
        } catch (_: Throwable) {
            false
        }
    }

    fun isRoleHeld(roleName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return false
        return try {
            roleManager.isRoleHeld(roleName)
        } catch (_: Throwable) {
            false
        }
    }

    fun createRoleRequestIntent(roleName: String): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return null
        return try {
            if (roleManager.isRoleAvailable(roleName)) {
                roleManager.createRequestRoleIntent(roleName)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun isCallScreeningRoleHeld(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isRoleHeld(RoleManager.ROLE_CALL_SCREENING)

    fun isCallScreeningRoleAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)

    fun isAssistantRoleHeld(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isRoleHeld(RoleManager.ROLE_ASSISTANT)

    fun isAssistantRoleAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isRoleAvailable(RoleManager.ROLE_ASSISTANT)

    fun hasSpecialAccess(accessType: String): Boolean = when (accessType) {
        ACCESS_NOTIFICATION_LISTENER -> isNotificationListenerEnabled()
        else -> false
    }

    companion object {
        const val ACCESS_NOTIFICATION_LISTENER = "NOTIFICATION_LISTENER"
    }
}
