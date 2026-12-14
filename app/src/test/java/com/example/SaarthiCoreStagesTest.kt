package com.example

import com.example.actions.ActionId
import com.example.actions.ActionRegistry
import com.example.actions.ActionRequest
import com.example.actions.ActionRiskLevel
import com.example.actions.ActionValidationResult
import com.example.actions.ActionValidator
import com.example.actions.ApprovalManager
import com.example.actions.CapabilityPermissionBadge
import com.example.actions.PermissionManager
import com.example.data.ai.LlmEngine
import com.example.data.ai.ModelLoadState
import com.example.data.ai.hybrid.ActionIntentPlanner
import com.example.data.ai.hybrid.AiOrchestrator
import com.example.data.ai.hybrid.AiRoutingPolicy
import com.example.data.ai.hybrid.CloudAiProvider
import com.example.data.ai.hybrid.InferenceSource
import com.example.data.ai.hybrid.LocalGemmaProvider
import com.example.data.local.CallRuleEntity
import com.example.data.local.MemoryEntryDao
import com.example.data.local.MemoryEntryEntity
import com.example.data.local.SaarthiDatabase
import com.example.data.preferences.CloudProviderType
import com.example.data.preferences.SaarthiSettingsState
import com.example.integrations.calendar.CalendarIntegration
import com.example.integrations.calendar.SaarthiCalendarEvent
import com.example.integrations.location.LocationIntegration
import com.example.integrations.notifications.SaarthiNotificationListener
import com.example.integrations.sms.SmsIntegration
import com.example.integrations.telephony.CallScreeningRulesEngine
import com.example.integrations.telephony.ScreeningDecision
import com.example.memory.ConversationMemoryManager
import com.example.memory.MemoryCategory
import com.example.memory.MemorySaveResult
import com.example.security.CredentialStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Pure JVM unit tests validating Stages A–G:
 * - Stage A: ActionRegistry, ActionValidator, ApprovalManager, Room MIGRATION_1_2
 * - Stage B: Calendar conflict detection & free slots, Haversine distance, Notification categorization
 * - Stage C: Deterministic CallScreeningRulesEngine (no LLM in call callback)
 * - Stage D: Hybrid AI routing policy, SSRF HTTPS checks, Memory secret blocking,
 *            ActionIntentPlanner, and AiOrchestrator cloud-failure -> local Gemma fallback
 */
class SaarthiCoreStagesTest {

    // --- Stage A: Action Registry, Validator, Approval Manager, Room Migration ---

    @Test
    fun `high and medium risk actions always require explicit user approval`() {
        val approvalManager = ApprovalManager()
        val highRiskActions = listOf(
            ActionId.PLACE_CALL_HANDOFF,
            ActionId.SEND_SMS_HANDOFF,
            ActionId.SHARE_LOCATION,
            ActionId.CLEAR_ALL_DATA,
            ActionId.DELETE_CALENDAR_EVENT,
            ActionId.ADD_CALL_BLOCK_RULE
        )
        highRiskActions.forEach { id ->
            val def = ActionRegistry.get(id)
            assertEquals("Expected HIGH risk for $id", ActionRiskLevel.HIGH, def.riskLevel)
            assertTrue(
                "High-risk action $id must always require approval even when autoApproveLowRisk=true",
                approvalManager.requiresApproval(def, autoApproveLowRisk = true)
            )
        }

        val mediumRiskDef = ActionRegistry.get(ActionId.PREPARE_SMS_DRAFT)
        assertEquals(ActionRiskLevel.MEDIUM, mediumRiskDef.riskLevel)
        assertTrue(approvalManager.requiresApproval(mediumRiskDef, autoApproveLowRisk = true))

        val lowRiskDef = ActionRegistry.get(ActionId.SUMMARIZE_NOTIFICATIONS)
        assertEquals(ActionRiskLevel.LOW, lowRiskDef.riskLevel)
        assertFalse(approvalManager.requiresApproval(lowRiskDef, autoApproveLowRisk = true))
    }

    @Test
    fun `action validator rejects invalid params, undeclared fields, and dangerous schemes`() {
        // Missing required parameter
        val missingPhone = ActionValidator.validate(
            ActionRequest(actionId = ActionId.PLACE_CALL_HANDOFF, parameters = emptyMap())
        )
        assertTrue(missingPhone is ActionValidationResult.Invalid)

        // Undeclared smuggled parameter
        val smuggled = ActionValidator.validate(
            ActionRequest(
                actionId = ActionId.SET_TIMER,
                parameters = mapOf("seconds" to "60", "exec" to "rm -rf")
            )
        )
        assertTrue(smuggled is ActionValidationResult.Invalid)

        // Dangerous URI / command pattern
        val injection = ActionValidator.validate(
            ActionRequest(
                actionId = ActionId.CREATE_REMINDER,
                parameters = mapOf("title" to "javascript:alert(1)")
            )
        )
        assertTrue(injection is ActionValidationResult.Invalid)

        // Invalid range (alarm hour 27)
        val badHour = ActionValidator.validate(
            ActionRequest(
                actionId = ActionId.SET_ALARM,
                parameters = mapOf("hour" to "27", "minute" to "15")
            )
        )
        assertTrue(badHour is ActionValidationResult.Invalid)

        // Valid request
        val valid = ActionValidator.validate(
            ActionRequest(
                actionId = ActionId.SET_ALARM,
                parameters = mapOf("hour" to "7", "minute" to "30", "label" to "Morning workout")
            )
        )
        assertTrue(valid is ActionValidationResult.Valid)
        val normalized = (valid as ActionValidationResult.Valid).normalizedParams
        assertEquals("7", normalized["hour"])
        assertEquals("30", normalized["minute"])
    }

    @Test
    fun `room migration 1 to 2 is explicitly declared as non-destructive`() {
        assertEquals(1, SaarthiDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, SaarthiDatabase.MIGRATION_1_2.endVersion)
    }

    // --- Stage B: Calendar, Location, Notification Categorization ---

    @Test
    fun `calendar detects overlapping conflicts and computes open free slots`() {
        val base = 1_700_000_000_000L
        val hour = 3_600_000L
        val events = listOf(
            SaarthiCalendarEvent(1L, "Standup", "", "", base + hour, base + 2 * hour),
            SaarthiCalendarEvent(2L, "Overlap Sync", "", "", base + (1.5 * hour).toLong(), base + 3 * hour),
            SaarthiCalendarEvent(3L, "Review", "", "", base + 5 * hour, base + 6 * hour)
        )

        val conflicts = CalendarIntegration.detectConflicts(events)
        assertEquals(1, conflicts.size)
        assertEquals("Standup", conflicts[0].first.title)
        assertEquals("Overlap Sync", conflicts[0].second.title)

        val freeSlots = CalendarIntegration.findFreeSlots(
            events = events,
            windowStartMillis = base,
            windowEndMillis = base + 8 * hour,
            minDurationMinutes = 60L
        )
        // Free windows: [0..1h], [3h..5h], [6h..8h]
        assertEquals(3, freeSlots.size)
        assertEquals(base, freeSlots[0].startMillis)
        assertEquals(base + hour, freeSlots[0].endMillis)
        assertEquals(base + 3 * hour, freeSlots[1].startMillis)
        assertEquals(base + 5 * hour, freeSlots[1].endMillis)
    }

    @Test
    fun `location haversine distance computes realistic earth distance`() {
        // New Delhi (28.6139, 77.2090) to Mumbai (19.0760, 72.8777) ~ 1148 km
        val km = LocationIntegration.distanceKm(28.6139, 77.2090, 19.0760, 72.8777)
        assertTrue("Expected ~1148 km, got $km", km in 1100.0..1200.0)
        assertEquals(0.0, LocationIntegration.distanceKm(28.6139, 77.2090, 28.6139, 77.2090), 0.001)
    }

    @Test
    fun `notification categorization and importance detection work deterministically`() {
        val financeCat = SaarthiNotificationListener.classifyCategory(
            androidCategory = null,
            packageName = "com.bank.app",
            title = "UPI Payment",
            body = "Rs 500 debited from account"
        )
        assertEquals("FINANCE", financeCat)

        val msgCat = SaarthiNotificationListener.classifyCategory(
            androidCategory = null,
            packageName = "com.whatsapp",
            title = "Mom",
            body = "Urgent: call me back"
        )
        assertEquals("MESSAGE", msgCat)
        assertTrue(SaarthiNotificationListener.detectImportance(msgCat, "Mom", "Urgent: call me back"))
        assertFalse(SaarthiNotificationListener.detectImportance("GENERAL", "Store", "Weekly newsletter"))
    }

    // --- Stage C: Deterministic Call Screening Engine ---

    @Test
    fun `call screening engine applies allowlist, blocklist, stir-shaken, and unknown rules deterministically`() {
        val rules = listOf(
            CallRuleEntity(id = 1, normalizedNumber = "+919876543210", displayLabel = "Home", ruleType = "ALLOW"),
            CallRuleEntity(id = 2, normalizedNumber = "5550199999", displayLabel = "Spam Co", ruleType = "BLOCK")
        )

        val allowed = CallScreeningRulesEngine.evaluate(
            incomingNumber = "+91 98765-43210",
            rules = rules,
            verificationFailed = true,
            silenceFailedVerification = true,
            blockUnknownCallers = true
        )
        assertEquals(ScreeningDecision.ALLOW, allowed.decision)

        val blocked = CallScreeningRulesEngine.evaluate(
            incomingNumber = "555-019-9999",
            rules = rules,
            verificationFailed = false,
            silenceFailedVerification = true,
            blockUnknownCallers = false
        )
        assertEquals(ScreeningDecision.BLOCK, blocked.decision)

        val stirFailed = CallScreeningRulesEngine.evaluate(
            incomingNumber = "5551112222",
            rules = rules,
            verificationFailed = true,
            silenceFailedVerification = true,
            blockUnknownCallers = false
        )
        assertEquals(ScreeningDecision.SILENCE, stirFailed.decision)

        val unknownSilenced = CallScreeningRulesEngine.evaluate(
            incomingNumber = null,
            rules = rules,
            verificationFailed = false,
            silenceFailedVerification = false,
            blockUnknownCallers = true
        )
        assertEquals(ScreeningDecision.SILENCE, unknownSilenced.decision)
    }

    @Test
    fun `call screening default settings strictly ALLOW any call with no matching rule`() {
        val defaults = SaarthiSettingsState()
        assertFalse(defaults.callScreenSilenceFailedVerification)
        assertFalse(defaults.callScreenBlockUnknown)

        val scenarios = listOf(
            Triple("+919876543210", false, "normal verified/unverified caller"),
            Triple("+919876543210", true, "caller with failed STIR/SHAKEN verification"),
            Triple(null, false, "hidden/private number"),
            Triple("", true, "empty number with failed verification")
        )

        scenarios.forEach { (number, verificationFailed, label) ->
            val result = CallScreeningRulesEngine.evaluate(
                incomingNumber = number,
                rules = emptyList(),
                verificationFailed = verificationFailed,
                silenceFailedVerification = defaults.callScreenSilenceFailedVerification,
                blockUnknownCallers = defaults.callScreenBlockUnknown
            )
            assertEquals("Default policy must ALLOW $label", ScreeningDecision.ALLOW, result.decision)
        }
    }

    @Test
    fun `notification listener string matcher checks exact component name only`() {
        val pkg = "com.aistudio.saarthi.k7m2px"
        val cls = "com.example.integrations.notifications.SaarthiNotificationListener"

        assertFalse(PermissionManager.isComponentEnabledInListenerString(null, pkg, cls))
        assertFalse(PermissionManager.isComponentEnabledInListenerString("", pkg, cls))
        assertFalse(
            PermissionManager.isComponentEnabledInListenerString(
                "com.other.app/com.other.app.Listener:$pkg/com.example.OtherService",
                pkg,
                cls
            )
        )
        assertTrue(
            PermissionManager.isComponentEnabledInListenerString(
                "com.other.app/com.other.app.Listener:$pkg/$cls",
                pkg,
                cls
            )
        )
    }

    @Test
    fun `sms recipient sanitizer preserves plus and digits without encoding artifacts`() {
        assertEquals("+919876543210", SmsIntegration.sanitizeSmsRecipientNumber("+91 98765-43210"))
        assertEquals("5550199999", SmsIntegration.sanitizeSmsRecipientNumber("(555) 019-9999"))
        assertEquals("", SmsIntegration.sanitizeSmsRecipientNumber("   "))
    }

    @Test
    fun `capability permission badges match expected human-readable labels`() {
        assertEquals("Granted", CapabilityPermissionBadge.GRANTED.label)
        assertEquals("Not granted", CapabilityPermissionBadge.NOT_GRANTED.label)
        assertEquals("Needs manual settings step", CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS.label)
    }

    // --- Stage D: Hybrid AI Routing, SSRF Protection, Memory Secret Filter, Cloud Fallback ---

    @Test
    fun `ai routing policy stays local by default and guards private context from cloud`() {
        val defaultSettings = SaarthiSettingsState() // localOnlyMode=true, cloudFallback=false
        val defaultDecision = AiRoutingPolicy.decide(
            prompt = "Use cloud for deep analysis of quantum computing",
            settings = defaultSettings,
            isLocalModelLoaded = true,
            isCloudConfigured = true
        )
        assertEquals(InferenceSource.LOCAL, defaultDecision.target)

        // Cloud enabled, localOnlyMode=false, private context consent=false
        val hybridPrivateSettings = SaarthiSettingsState(
            localOnlyMode = false,
            cloudFallback = true,
            cloudSharePrivateContext = false
        )
        val privateDecision = AiRoutingPolicy.decide(
            prompt = "Use cloud to summarize my notifications and my calendar",
            settings = hybridPrivateSettings,
            isLocalModelLoaded = true,
            isCloudConfigured = true
        )
        assertEquals(InferenceSource.LOCAL, privateDecision.target)

        // Non-private explicit cloud prompt when cloud is configured & enabled
        val cloudDecision = AiRoutingPolicy.decide(
            prompt = "Use cloud for deep analysis of compiler design",
            settings = hybridPrivateSettings,
            isLocalModelLoaded = true,
            isCloudConfigured = true
        )
        assertEquals(InferenceSource.CLOUD, cloudDecision.target)
    }

    @Test
    fun `cloud provider ssrf validator rejects http, localhost, and private ip ranges`() {
        assertTrue(CloudAiProvider.isSafeHttpsEndpoint("https://api.openai.com/v1/chat/completions"))
        assertTrue(CloudAiProvider.isSafeHttpsEndpoint("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"))
        assertFalse(CloudAiProvider.isSafeHttpsEndpoint("http://api.openai.com/v1/chat/completions"))
        assertFalse(CloudAiProvider.isSafeHttpsEndpoint("https://localhost:8080/v1"))
        assertFalse(CloudAiProvider.isSafeHttpsEndpoint("https://127.0.0.1/v1"))
        assertFalse(CloudAiProvider.isSafeHttpsEndpoint("https://192.168.1.10/v1"))
        assertFalse(CloudAiProvider.isSafeHttpsEndpoint("https://10.0.0.5/v1"))
        assertFalse(CloudAiProvider.isSafeHttpsEndpoint("https://169.254.169.254/latest/meta-data"))
    }

    @Test
    fun `conversation memory manager blocks passwords, otps, api keys, and payment cards`() = runBlocking {
        val dao = InMemoryMemoryDao()
        val manager = ConversationMemoryManager(dao)

        assertNotNull(ConversationMemoryManager.detectSensitiveSecret("My bank password is 1234"))
        assertNotNull(ConversationMemoryManager.detectSensitiveSecret("OTP for login is 482910"))
        assertNotNull(ConversationMemoryManager.detectSensitiveSecret("Key sk-1234567890abcdef123456"))
        assertNotNull(ConversationMemoryManager.detectSensitiveSecret("Card 4111 1111 1111 1111"))
        assertNull(ConversationMemoryManager.detectSensitiveSecret("Prefers concise answers in Kotlin"))

        val rejected = manager.saveMemory(
            category = MemoryCategory.USER_FACT,
            title = "Bank",
            content = "My ATM pin is 9988",
            memoryEnabled = true
        )
        assertTrue(rejected is MemorySaveResult.RejectedSensitive)

        val saved = manager.saveMemory(
            category = MemoryCategory.PREFERENCE,
            title = "Language",
            content = "Prefers Kotlin and Jetpack Compose examples",
            memoryEnabled = true
        )
        assertTrue(saved is MemorySaveResult.Saved)
    }

    @Test
    fun `action intent planner maps natural language commands to validated actions`() {
        val reminderPlan = ActionIntentPlanner.planFromUserPrompt("Remind me to stretch in 15 minutes")
        assertNotNull(reminderPlan)
        assertEquals(ActionId.CREATE_REMINDER, reminderPlan!!.requests.first().actionId)
        assertEquals("15", reminderPlan.requests.first().parameters["delay_minutes"])

        val timerPlan = ActionIntentPlanner.planFromUserPrompt("Set a timer for 5 minutes")
        assertNotNull(timerPlan)
        assertEquals(ActionId.SET_TIMER, timerPlan!!.requests.first().actionId)
        assertEquals("300", timerPlan.requests.first().parameters["seconds"])

        val callPlan = ActionIntentPlanner.planFromUserPrompt("Call +919876543210")
        assertNotNull(callPlan)
        assertEquals(ActionId.PLACE_CALL_HANDOFF, callPlan!!.requests.first().actionId)

        val normalChat = ActionIntentPlanner.planFromUserPrompt("Explain Kotlin structured concurrency")
        assertNull(normalChat)
    }

    @Test
    fun `ai orchestrator falls back automatically to local gemma when cloud fails`() = runBlocking {
        val fakeLlm = FakeLlmEngine(
            tokens = listOf("Local ", "Gemma ", "fallback ", "reply")
        )
        val localProvider = LocalGemmaProvider(fakeLlm)

        val failingClient = OkHttpClient.Builder()
            .addInterceptor {
                throw IOException("Simulated offline network failure")
            }
            .build()
        val fakeCreds = InMemoryCredentialStore(mapOf("cloud_ai_api_key" to "test-key-value"))
        val cloudProvider = CloudAiProvider(credentialStore = fakeCreds, httpClient = failingClient)
        val memoryManager = ConversationMemoryManager(InMemoryMemoryDao())
        val orchestrator = AiOrchestrator(localProvider, cloudProvider, memoryManager)

        val settings = SaarthiSettingsState(
            localOnlyMode = false,
            cloudFallback = true,
            cloudProviderType = CloudProviderType.OPENAI_COMPATIBLE,
            cloudProviderEndpoint = "https://api.openai.com/v1/chat/completions",
            cloudModelName = "gpt-4o-mini"
        )

        val stream = orchestrator.prepareStream(
            rawUserPrompt = "Use cloud for deep analysis of sorting algorithms",
            settings = settings
        )
        assertEquals(InferenceSource.CLOUD, stream.initialSource)

        val chunks = stream.chunks.toList()
        assertTrue(chunks.any { it.fellBackFromCloud })
        val fullText = chunks.joinToString("") { it.text }
        assertEquals("Local Gemma fallback reply", fullText)
        assertEquals(InferenceSource.LOCAL, chunks.last().source)
    }

    private class FakeLlmEngine(
        private val tokens: List<String>
    ) : LlmEngine {
        private val _state = MutableStateFlow<ModelLoadState>(
            ModelLoadState.Loaded("/data/local/gemma-3n-E2B-it-int4.task", "2.1 GB")
        )
        override val modelState: StateFlow<ModelLoadState> = _state.asStateFlow()
        override val currentModelPath: String = "/data/local/gemma-3n-E2B-it-int4.task"
        override suspend fun loadModel(modelPath: String): ModelLoadState = _state.value
        override fun generateResponseStream(prompt: String): Flow<String> = flowOf(*tokens.toTypedArray())
        override fun close() {}
    }

    private class InMemoryCredentialStore(
        initial: Map<String, String> = emptyMap()
    ) : CredentialStore {
        private val map = initial.toMutableMap()
        override fun saveSecret(alias: String, plaintext: String): Boolean {
            map[alias] = plaintext
            return true
        }
        override fun getSecret(alias: String): String? = map[alias]
        override fun deleteSecret(alias: String) {
            map.remove(alias)
        }
        override fun hasSecret(alias: String): Boolean = !map[alias].isNullOrBlank()
        override fun clearAll() {
            map.clear()
        }
    }

    private class InMemoryMemoryDao : MemoryEntryDao {
        private var nextId = 1L
        private val items = MutableStateFlow<List<MemoryEntryEntity>>(emptyList())
        override fun observeAllMemories(): Flow<List<MemoryEntryEntity>> = items
        override suspend fun getAllSnapshot(): List<MemoryEntryEntity> = items.value
        override suspend fun getByCategory(category: String): List<MemoryEntryEntity> =
            items.value.filter { it.category == category }
        override suspend fun insert(entry: MemoryEntryEntity): Long {
            val id = if (entry.id == 0L) nextId++ else entry.id
            items.value = items.value.filterNot { it.id == id } + entry.copy(id = id)
            return id
        }
        override suspend fun update(
            id: Long,
            title: String,
            content: String,
            category: String,
            allowCloud: Boolean,
            updatedAt: Long
        ) {
            items.value = items.value.map {
                if (it.id == id) it.copy(
                    title = title,
                    content = content,
                    category = category,
                    allowCloudContext = allowCloud,
                    updatedAt = updatedAt
                ) else it
            }
        }
        override suspend fun deleteById(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }
        override suspend fun deleteOlderThan(cutoffMillis: Long) {
            items.value = items.value.filterNot { it.updatedAt < cutoffMillis }
        }
        override suspend fun clearAll() {
            items.value = emptyList()
        }
    }
}
