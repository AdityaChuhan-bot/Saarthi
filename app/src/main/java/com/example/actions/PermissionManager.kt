package com.example.actions

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.integrations.notifications.SaarthiNotificationListener

/**
 * Inspects real Android runtime permissions, special access (Notification Listener),
 * and Android system roles (Call Screening, Digital Assistant) with Android 16 compatibility.
 * Never fakes granted states and provides exact system Settings / RoleManager handoff intents.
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

    fun notificationListenerComponent(): ComponentName =
        ComponentName(context.packageName, SaarthiNotificationListener::class.java.name)

    /**
     * Authoritatively checks whether Android has granted Notification Access specifically to
     * [SaarthiNotificationListener]. Never assumes access was granted because a settings button was tapped.
     */
    fun isNotificationListenerEnabled(): Boolean {
        val component = notificationListenerComponent()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm != null) {
                return try {
                    nm.isNotificationListenerAccessGranted(component)
                } catch (_: Throwable) {
                    false
                }
            }
        }
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        )
        return isComponentEnabledInListenerString(
            enabledListeners = enabledListeners,
            packageName = context.packageName,
            serviceClassName = SaarthiNotificationListener::class.java.name
        )
    }

    /**
     * Opens Settings > Notifications > Special app access > Notification access > Saarthi directly
     * on Android 11+ (API 30+), falling back to the Notification Access list on older versions or OEMs.
     */
    fun createNotificationAccessSettingsIntent(): Intent {
        val component = notificationListenerComponent()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val detailIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    component.flattenToString()
                )
            }
            if (detailIntent.resolveActivity(context.packageManager) != null) {
                return detailIntent
            }
        }
        return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }

    /**
     * Opens Settings > Apps > Saarthi (from which Permissions is directly accessible).
     */
    fun createAppDetailsSettingsIntent(): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )

    /**
     * Opens device Location Services settings when runtime location permission is granted but GPS is off.
     */
    fun createLocationSettingsIntent(): Intent =
        Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)

    /**
     * Opens Settings > Apps > Default apps (fallback for Call Screening / Digital Assistant roles).
     */
    fun createDefaultAppsSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)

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

    fun createCallScreeningRoleIntent(): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            createRoleRequestIntent(RoleManager.ROLE_CALL_SCREENING)
        } else {
            null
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

        /**
         * Pure testable exact-component matcher for `enabled_notification_listeners` strings.
         * Matches full (`pkg/pkg.Class` or `pkg/com.example...Class`) or shortened (`pkg/.Class`)
         * entries for the exact package + class only.
         */
        fun isComponentEnabledInListenerString(
            enabledListeners: String?,
            packageName: String,
            serviceClassName: String
        ): Boolean {
            if (enabledListeners.isNullOrBlank()) return false
            val fullTarget = "$packageName/$serviceClassName"
            val shortTarget = if (serviceClassName.startsWith("$packageName.")) {
                "$packageName/${serviceClassName.removePrefix(packageName)}"
            } else {
                null
            }
            return enabledListeners.split(':').any { rawEntry ->
                val entry = rawEntry.trim()
                entry.equals(fullTarget, ignoreCase = false) ||
                    (shortTarget != null && entry.equals(shortTarget, ignoreCase = false))
            }
        }
    }
}
