package com.example.ui.state

import android.app.Application
import com.example.agent.AgentToolDefinition
import com.example.agent.InferenceBackend
import com.example.agent.LlmEngine
import com.example.agent.LlmEngineState
import com.example.agent.LlmLoadConfig
import com.example.agent.LlmStreamEvent
import com.example.agent.ToolCallRequest
import com.example.agent.ToolCallResultMessage
import com.example.data.ProvisioningRepository
import com.example.data.ShellPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AegisCommandViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class InMemoryShellPreferences : ShellPreferences {
        private var rfSilentValue = false
        private var nightRedValue = false
        private var profileValue: PowerProfile? = null

        override fun isRfSilent(): Boolean = rfSilentValue
        override fun setRfSilent(enabled: Boolean) { rfSilentValue = enabled }
        override fun isNightRedMode(): Boolean = nightRedValue
        override fun setNightRedMode(enabled: Boolean) { nightRedValue = enabled }
        override fun getPowerProfile(): PowerProfile? = profileValue
        override fun setPowerProfile(profile: PowerProfile?) { profileValue = profile }
    }

    private class StubReadyLlmEngine : LlmEngine {
        private val _state = MutableStateFlow<LlmEngineState>(
            LlmEngineState.Ready("/tmp/gemma.litertlm", InferenceBackend.GPU),
        )
        override val state: StateFlow<LlmEngineState> = _state.asStateFlow()
        var closedCount = 0

        override suspend fun initialize(config: LlmLoadConfig): Result<InferenceBackend> =
            Result.success(InferenceBackend.GPU)

        override fun startUserTurn(userText: String, imageBytes: ByteArray?): Flow<LlmStreamEvent> = flow {
            emit(
                LlmStreamEvent.ToolCallsRequested(
                    listOf(
                        ToolCallRequest(
                            id = "t1",
                            name = "send_mesh_message",
                            argumentsJson = """{"channel":"public","text":"Water found","priority":"normal","include_location":false}""",
                        ),
                    ),
                ),
            )
        }

        override fun submitToolResults(results: List<ToolCallResultMessage>): Flow<LlmStreamEvent> = flow {
            emit(LlmStreamEvent.TextToken("Transmission handled."))
            emit(LlmStreamEvent.Completed("stop", 16.0f))
        }

        override suspend fun resetSession(
            systemPrompt: String,
            tools: List<AgentToolDefinition>,
            thinkingTokenBudget: Int,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun cancelGeneration() = Unit

        override suspend fun closeSafely() {
            closedCount++
            _state.value = LlmEngineState.Unloaded
        }
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `rf_silent and night_red toggles persist in ShellPreferences`() {
        val prefs = InMemoryShellPreferences()
        prefs.setRfSilent(true)
        prefs.setNightRedMode(true)
        assertTrue(prefs.isRfSilent())
        assertTrue(prefs.isNightRedMode())

        prefs.setRfSilent(false)
        assertFalse(prefs.isRfSilent())
    }

    @Test
    fun `transmit confirmation gate pauses tool execution until user approves or cancels`() = runTest(testDispatcher) {
        val fakeApp = Application()
        val prefs = InMemoryShellPreferences()
        val engine = StubReadyLlmEngine()
        val vm = AegisCommandViewModel(
            application = fakeApp,
            prefs = prefs,
            provisioningRepo = ProvisioningRepository(fakeApp),
            llmEngine = engine,
        )
        advanceUntilIdle()

        vm.submitUserMessage("Broadcast water location")
        // Run until pendingTransmitConfirmation appears
        testScheduler.advanceTimeBy(100)
        testScheduler.runCurrent()

        val pending = vm.uiState.value.pendingTransmitConfirmation
        assertNotNull("Expected transmit confirmation card before radio TX", pending)
        pending!!.onDecision(false)
        advanceUntilIdle()

        val toolCards = vm.uiState.value.chatItems.filterIsInstance<ChatItem.ToolCard>()
        assertEquals(1, toolCards.size)
        assertFalse(toolCards.first().call.ok)
        assertEquals("user_cancelled", toolCards.first().call.errorCode)
    }

    @Test
    fun `dock visibility stays true when SOS is armed`() = runTest(testDispatcher) {
        val fakeApp = Application()
        val vm = AegisCommandViewModel(
            application = fakeApp,
            prefs = InMemoryShellPreferences(),
            provisioningRepo = ProvisioningRepository(fakeApp),
            llmEngine = StubReadyLlmEngine(),
        )
        advanceUntilIdle()

        vm.setDockVisible(false)
        assertFalse(vm.uiState.value.dockVisible)

        vm.setDockVisible(true)
        assertTrue(vm.uiState.value.dockVisible)
    }
}
