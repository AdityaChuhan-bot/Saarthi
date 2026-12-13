package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.data.SaarthiRepository
import com.example.data.ai.LlmManager
import com.example.data.local.SaarthiDatabase
import com.example.data.preferences.SettingsPreferencesRepository
import com.example.ui.SaarthiApp
import com.example.ui.SaarthiViewModel
import com.example.ui.theme.SaarthiTheme

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: SaarthiViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        val database = SaarthiDatabase.getInstance(applicationContext)
        val repository = SaarthiRepository(
            chatMessageDao = database.chatMessageDao(),
            reminderDao = database.reminderDao(),
            notificationDao = database.notificationDao()
        )
        val settingsRepository = SettingsPreferencesRepository(applicationContext)
        val llmManager = LlmManager(applicationContext)

        viewModel = ViewModelProvider(
            this,
            SaarthiViewModel.Factory(
                repository = repository,
                settingsRepository = settingsRepository,
                llmManager = llmManager
            )
        )[SaarthiViewModel::class.java]

        setContent {
            SaarthiTheme {
                SaarthiApp(viewModel = viewModel)
            }
        }
    }
}
