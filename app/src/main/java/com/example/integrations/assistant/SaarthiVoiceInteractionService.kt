package com.example.integrations.assistant

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import com.example.MainActivity
import com.example.actions.PermissionManager

/**
 * Supported Android VoiceInteractionService for ROLE_ASSISTANT eligibility.
 * Does NOT perform always-on microphone recording or hidden hotword listening.
 */
class SaarthiVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}

/**
 * Supported Android VoiceInteractionSessionService.
 * When invoked via Android's assistant gesture/shortcut, opens Saarthi's assistant UI cleanly.
 */
class SaarthiVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return SaarthiVoiceInteractionSession(this)
    }
}

class SaarthiVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            putExtra(EXTRA_FROM_ASSISTANT_INVOCATION, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { context.startActivity(launchIntent) }
        hide()
    }

    companion object {
        const val EXTRA_FROM_ASSISTANT_INVOCATION = "saarthi_from_assistant_invocation"
    }
}

/**
 * Helper for checking and requesting Android's Digital Assistant role (ROLE_ASSISTANT)
 * with honest fallback to Android's Voice Input / Default Assistant Settings.
 */
class AssistantRoleManager(
    private val context: Context,
    private val permissionManager: PermissionManager
) {
    fun isDefaultAssistant(): Boolean = permissionManager.isAssistantRoleHeld()

    fun isAssistantRoleAvailable(): Boolean = permissionManager.isAssistantRoleAvailable()

    fun createAssistantRoleIntent(): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            permissionManager.createRoleRequestIntent(RoleManager.ROLE_ASSISTANT)
        } else {
            null
        }
    }

    fun openDefaultAssistantSettings(): Boolean {
        val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) != null) {
            return runCatching { context.startActivity(intent); true }.getOrDefault(false)
        }
        val fallback = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (fallback.resolveActivity(context.packageManager) != null) {
            return runCatching { context.startActivity(fallback); true }.getOrDefault(false)
        }
        return false
    }
}
