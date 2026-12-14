package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.SaarthiRepository
import com.example.data.ai.LlmEngine
import com.example.data.ai.ModelLoadState
import com.example.data.ai.PromptFormatter
import com.example.data.local.ChatMessageEntity
import com.example.data.local.NotificationItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SaarthiDatabase
import com.example.data.preferences.PersonalizationSettings
import com.example.data.preferences.ResponseStyle
import com.example.data.preferences.SettingsPreferencesRepository
import com.example.data.preferences.UserProfile
import com.example.ui.SaarthiViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SaarthiPersonalizationAndChatTest {

    private lateinit var context: Context
    private lateinit var database: SaarthiDatabase
    private lateinit var repository: SaarthiRepository
    private lateinit var settingsRepository: SettingsPreferencesRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, SaarthiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = SaarthiRepository(
            chatMessageDao = database.chatMessageDao(),
            reminderDao = database.reminderDao(),
            notificationDao = database.notificationDao()
        )
        settingsRepository = SettingsPreferencesRepository(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `fresh database has zero fictional reminders notifications or chat messages`() = runBlocking {
        assertTrue(repository.reminders.first().isEmpty())
        assertTrue(repository.notifications.first().isEmpty())
        assertTrue(repository.messages.first().isEmpty())
    }

    @Test
    fun `legacy demo cleanup removes demo rows while preserving genuine user data`() = runBlocking {
        // Insert old demo rows + real user rows
        database.reminderDao().insert(
            ReminderEntity(title = "Compose blur sync", timeLabel = "2:30 PM")
        )
        database.reminderDao().insert(
            ReminderEntity(title = "Call dentist", timeLabel = "5:00 PM")
        )
        database.notificationDao().insertAll(
            listOf(
                NotificationItemEntity(
                    sender = "Priya",
                    title = "Compose blur benchmarks",
                    summary = "Demo",
                    timeLabel = "9:18 AM"
                ),
                NotificationItemEntity(
                    sender = "Bank",
                    title = "Statement ready",
                    summary = "Genuine alert",
                    timeLabel = "11:00 AM"
                )
            )
        )
        database.chatMessageDao().insert(
            ChatMessageEntity(
                isFromUser = true,
                body = "Catch me up on my morning notifications and check if I have time for a sync with Priya.",
                timestampLabel = "9:39 AM"
            )
        )
        database.chatMessageDao().insert(
            ChatMessageEntity(
                isFromUser = true,
                body = "Help me draft a project update.",
                timestampLabel = "10:15 AM"
            )
        )

        repository.removeLegacyDemoDataOnce()

        val reminders = repository.reminders.first()
        assertEquals(1, reminders.size)
        assertEquals("Call dentist", reminders.first().title)

        val notifications = repository.notifications.first()
        assertEquals(1, notifications.size)
        assertEquals("Bank", notifications.first().sender)

        val messages = repository.messages.first()
        assertEquals(1, messages.size)
        assertEquals("Help me draft a project update.", messages.first().body)
    }

    @Test
    fun `profile and personalization preferences persist and reset cleanly`() = runBlocking {
        settingsRepository.updateProfile(
            preferredName = "Aditya",
            fullName = "Aditya Chauhan",
            preferredFormOfAddress = "Dr."
        )
        settingsRepository.setAssistantDisplayName("Nova")
        settingsRepository.setResponseStyle(ResponseStyle.CONCISE)
        settingsRepository.setGreetingPersonalizationEnabled(true)
        settingsRepository.setIdentitySuggestionEnabled(true)

        val saved = settingsRepository.settingsFlow.first()
        assertEquals("Aditya", saved.profile.preferredName)
        assertEquals("Aditya Chauhan", saved.profile.fullName)
        assertEquals("Dr.", saved.profile.preferredFormOfAddress)
        assertEquals("Dr. Aditya", saved.profile.greetingDisplayName)
        assertEquals("Nova", saved.personalization.effectiveAssistantName)
        assertEquals(ResponseStyle.CONCISE, saved.personalization.responseStyle)
        assertTrue(saved.personalization.greetingPersonalizationEnabled)
        assertTrue(saved.personalization.identitySuggestionEnabled)

        settingsRepository.resetPersonalization()
        val reset = settingsRepository.settingsFlow.first()
        assertEquals("", reset.profile.preferredName)
        assertEquals("", reset.profile.greetingDisplayName)
        assertEquals("Saarthi", reset.personalization.effectiveAssistantName)
        assertEquals(ResponseStyle.BALANCED, reset.personalization.responseStyle)
    }

    @Test
    fun `prompt formatter applies response style and personalization without altering model`() {
        val profile = UserProfile(preferredName = "Aditya")
        val concise = PromptFormatter.buildPrompt(
            userMessage = "Explain coroutines",
            personalization = PersonalizationSettings(
                assistantDisplayName = "Saarthi",
                responseStyle = ResponseStyle.CONCISE
            ),
            profile = profile
        )
        val detailed = PromptFormatter.buildPrompt(
            userMessage = "Explain coroutines",
            personalization = PersonalizationSettings(
                assistantDisplayName = "Saarthi",
                responseStyle = ResponseStyle.DETAILED
            ),
            profile = profile
        )
        assertTrue(concise.contains("concise", ignoreCase = true))
        assertTrue(concise.contains("Aditya"))
        assertTrue(detailed.contains("detailed", ignoreCase = true))
    }

    @Test
    fun `edit and resend updates user message in place without duplicating messages`() = runBlocking {
        val fakeEngine = FakeLlmEngine(tokens = listOf("Hello ", "Aditya!"))
        val viewModel = SaarthiViewModel(repository, settingsRepository, fakeEngine)

        viewModel.submitPrompt("Original question")
        waitUntil { repository.getAllMessagesSnapshot().size == 2 }

        val firstSnapshot = repository.getAllMessagesSnapshot()
        val originalUserMsg = firstSnapshot.first()
        assertTrue(originalUserMsg.isFromUser)
        assertEquals("Original question", originalUserMsg.body)
        assertEquals("Hello Aditya!", firstSnapshot[1].body)

        // Edit and resend the user message
        fakeEngine.nextTokens = listOf("Updated ", "answer.")
        viewModel.startEditingMessage(originalUserMsg)
        viewModel.submitPrompt("Edited question")
        waitUntil {
            val msgs = repository.getAllMessagesSnapshot()
            msgs.size == 2 && msgs[1].body == "Updated answer."
        }

        val afterEdit = repository.getAllMessagesSnapshot()
        assertEquals(2, afterEdit.size)
        assertEquals(originalUserMsg.id, afterEdit[0].id)
        assertEquals("Edited question", afterEdit[0].body)
        assertEquals(originalUserMsg.timestampLabel, afterEdit[0].timestampLabel)
        assertEquals("Updated answer.", afterEdit[1].body)

        // Clear conversation leaves chat genuinely empty
        viewModel.clearConversation()
        waitUntil { repository.getAllMessagesSnapshot().isEmpty() }
        assertTrue(repository.getAllMessagesSnapshot().isEmpty())
    }

    @Test
    fun `regenerate replaces assistant reply without duplicating user prompt`() = runBlocking {
        val fakeEngine = FakeLlmEngine(tokens = listOf("First draft"))
        val viewModel = SaarthiViewModel(repository, settingsRepository, fakeEngine)

        viewModel.submitPrompt("Summarize notes")
        waitUntil { repository.getAllMessagesSnapshot().size == 2 }
        val assistantMsgId = repository.getAllMessagesSnapshot()[1].id

        fakeEngine.nextTokens = listOf("Second draft")
        viewModel.regenerateResponse(assistantMsgId)
        waitUntil {
            val msgs = repository.getAllMessagesSnapshot()
            msgs.size == 2 && msgs[1].body == "Second draft"
        }

        val finalMsgs = repository.getAllMessagesSnapshot()
        assertEquals(2, finalMsgs.size)
        assertEquals("Summarize notes", finalMsgs[0].body)
        assertEquals("Second draft", finalMsgs[1].body)
    }

    @Test
    fun `stop generation cancels active stream and preserves partial output`() = runBlocking {
        val fakeEngine = FakeLlmEngine(
            tokens = listOf("Part 1 ", "Part 2 ", "Part 3"),
            tokenDelayMs = 150L
        )
        val viewModel = SaarthiViewModel(repository, settingsRepository, fakeEngine)

        viewModel.submitPrompt("Write a long story")
        delay(220L)
        viewModel.stopGeneration()

        waitUntil { !viewModel.chatHeaderOrbState.value.isGenerating && repository.getAllMessagesSnapshot().size >= 1 }
        val msgs = repository.getAllMessagesSnapshot()
        assertTrue(msgs.size in 1..2)
        if (msgs.size == 2) {
            assertTrue(msgs[1].body.startsWith("Part 1"))
        }
    }

    private suspend fun waitUntil(timeoutMs: Long = 3_000L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            delay(25L)
        }
    }

    private class FakeLlmEngine(
        tokens: List<String>,
        private val tokenDelayMs: Long = 10L
    ) : LlmEngine {
        var nextTokens: List<String> = tokens
        private val _state = MutableStateFlow<ModelLoadState>(
            ModelLoadState.Loaded(path = "/internal/models/gemma-3n-E2B-it-int4.task", formattedSize = "2.9 GB")
        )
        override val modelState: StateFlow<ModelLoadState> = _state.asStateFlow()
        override val currentModelPath: String = "/internal/models/gemma-3n-E2B-it-int4.task"

        override suspend fun loadModel(modelPath: String): ModelLoadState = _state.value

        override fun generateResponseStream(prompt: String): Flow<String> = flow {
            for (token in nextTokens) {
                delay(tokenDelayMs)
                emit(token)
            }
        }

        override fun close() = Unit
    }
}
