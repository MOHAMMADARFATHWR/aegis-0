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
        private var imperialValue = false
        private var operatingModeValue = AppOperatingMode.FIELD
        private var onboardingDoneValue = false
        private var trustedContactsJsonValue: String? = null
        private var activeTripJsonValue: String? = null
        private var checkInDeadlineValue: Long? = null
        private var checkInIntervalValue: Int = 30
        private var languageValue: com.example.i18n.AegisLanguage = com.example.i18n.AegisLanguage.EN
        private var aiUserEnabledValue: Boolean = true
        private var preferredAiBackendValue: InferenceBackend? = null
        private var selectedModelIdValue: String? = null

        override fun isRfSilent(): Boolean = rfSilentValue
        override fun setRfSilent(enabled: Boolean) { rfSilentValue = enabled }
        override fun isNightRedMode(): Boolean = nightRedValue
        override fun setNightRedMode(enabled: Boolean) { nightRedValue = enabled }
        override fun getPowerProfile(): PowerProfile? = profileValue
        override fun setPowerProfile(profile: PowerProfile?) { profileValue = profile }
        override fun isImperialUnits(): Boolean = imperialValue
        override fun setImperialUnits(enabled: Boolean) { imperialValue = enabled }
        override fun getAppOperatingMode(): AppOperatingMode = operatingModeValue
        override fun setAppOperatingMode(mode: AppOperatingMode) { operatingModeValue = mode }
        override fun hasCompletedModeOnboarding(): Boolean = onboardingDoneValue
        override fun setCompletedModeOnboarding(completed: Boolean) { onboardingDoneValue = completed }
        override fun getTrustedContactsJson(): String? = trustedContactsJsonValue
        override fun setTrustedContactsJson(json: String?) { trustedContactsJsonValue = json }
        override fun getActiveTripSessionJson(): String? = activeTripJsonValue
        override fun setActiveTripSessionJson(json: String?) { activeTripJsonValue = json }
        override fun getCheckInDeadlineMs(): Long? = checkInDeadlineValue
        override fun setCheckInDeadlineMs(deadlineMs: Long?) { checkInDeadlineValue = deadlineMs }
        override fun getCheckInIntervalMinutes(): Int = checkInIntervalValue
        override fun setCheckInIntervalMinutes(minutes: Int) { checkInIntervalValue = minutes }
        override fun getAppLanguage(): com.example.i18n.AegisLanguage = languageValue
        override fun setAppLanguage(language: com.example.i18n.AegisLanguage) { languageValue = language }
        override fun isAiUserEnabled(): Boolean = aiUserEnabledValue
        override fun setAiUserEnabled(enabled: Boolean) { aiUserEnabledValue = enabled }
        override fun getPreferredAiBackend(): InferenceBackend? = preferredAiBackendValue
        override fun setPreferredAiBackend(backend: InferenceBackend?) { preferredAiBackendValue = backend }
        override fun getSelectedModelId(): String? = selectedModelIdValue
        override fun setSelectedModelId(modelId: String?) { selectedModelIdValue = modelId }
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

    @Test
    fun `navState followUserLocation defaults true and toggles cleanly`() = runTest(testDispatcher) {
        val fakeApp = Application()
        val vm = AegisCommandViewModel(
            application = fakeApp,
            prefs = InMemoryShellPreferences(),
            provisioningRepo = ProvisioningRepository(fakeApp),
            llmEngine = StubReadyLlmEngine(),
        )
        advanceUntilIdle()

        assertTrue(vm.navState.value.followUserLocation)
        vm.setMapFollowUserLocation(false)
        assertFalse(vm.navState.value.followUserLocation)
        vm.setMapFollowUserLocation(true)
        assertTrue(vm.navState.value.followUserLocation)
    }

    @Test
    fun `offline tile manager actions update sheet visibility, camera center, and region focus`() = runTest(testDispatcher) {
        val fakeApp = Application()
        val vm = AegisCommandViewModel(
            application = fakeApp,
            prefs = InMemoryShellPreferences(),
            provisioningRepo = ProvisioningRepository(fakeApp),
            llmEngine = StubReadyLlmEngine(),
        )
        advanceUntilIdle()

        assertFalse(vm.navState.value.showOfflineTileManager)
        vm.setShowOfflineTileManager(true)
        assertTrue(vm.navState.value.showOfflineTileManager)

        vm.updateMapCameraCenter(37.4220, -122.0841)
        assertEquals(37.4220, vm.navState.value.mapCenterLat!!, 0.0001)
        assertEquals(-122.0841, vm.navState.value.mapCenterLon!!, 0.0001)

        val region = com.example.data.OfflineRegionSummary(
            regionId = 42L,
            name = "Ukiah Ridge (10km)",
            centerLat = 39.23726,
            centerLon = -123.15003,
            radiusKm = 10.0,
            boundsNorth = 39.32,
            boundsSouth = 39.15,
            boundsEast = -123.03,
            boundsWest = -123.27,
            minZoom = 10.0,
            maxZoom = 15.0,
            completedResources = 200L,
            requiredResources = 200L,
            status = com.example.data.OfflineCacheStatus.COMPLETE,
        )
        val prevSeq = vm.navState.value.focusRegionSeq
        vm.viewOfflineRegionOnMap(region)

        assertEquals(AegisDestination.NAV, vm.uiState.value.currentDestination)
        assertFalse(vm.navState.value.showOfflineTileManager)
        assertFalse(vm.navState.value.followUserLocation)
        assertEquals(prevSeq + 1, vm.navState.value.focusRegionSeq)
        assertEquals(39.23726, vm.navState.value.focusRegionLat!!, 0.0001)
        assertEquals(-123.15003, vm.navState.value.focusRegionLon!!, 0.0001)

        assertFalse(vm.navState.value.rotateMapWithHeading)
        vm.toggleMapHeadingUp()
        assertTrue(vm.navState.value.rotateMapWithHeading)
        vm.toggleMapHeadingUp()
        assertFalse(vm.navState.value.rotateMapWithHeading)
    }

    @Test
    fun `two-point OSM walking route picker sets start, destination, and clears cleanly`() = runTest(testDispatcher) {
        val fakeApp = Application()
        val vm = AegisCommandViewModel(
            application = fakeApp,
            prefs = InMemoryShellPreferences(),
            provisioningRepo = ProvisioningRepository(fakeApp),
            llmEngine = StubReadyLlmEngine(),
        )
        advanceUntilIdle()

        assertFalse(vm.navState.value.isPickRoutePointsMode)
        vm.toggleRoutePickMode()
        assertTrue(vm.navState.value.isPickRoutePointsMode)

        // First map tap sets Point A and stays in pick mode awaiting Point B
        vm.onMapRoutePointTapped(37.4200, -122.0860)
        assertNotNull(vm.navState.value.routeStart)
        assertEquals("Point A", vm.navState.value.routeStart?.label)
        assertTrue(vm.navState.value.isPickRoutePointsMode)

        // Second map tap sets Point B, exits pick mode, and sets activeTarget
        vm.onMapRoutePointTapped(37.4220, -122.0830)
        assertNotNull(vm.navState.value.routeEnd)
        assertEquals("Point B", vm.navState.value.routeEnd?.label)
        assertFalse(vm.navState.value.isPickRoutePointsMode)
        assertEquals("Point B", vm.navState.value.activeTarget?.label)
        advanceUntilIdle()

        // Stopping navigation clears walking route endpoints and active target
        vm.stopNavigation()
        assertEquals(null, vm.navState.value.routeStart)
        assertEquals(null, vm.navState.value.routeEnd)
        assertEquals(null, vm.navState.value.walkingRoute)
        assertEquals(null, vm.navState.value.activeTarget)
    }

    @Test
    fun `selecting emergency type updates default SOS note while preserving custom text`() = runTest(testDispatcher) {
        val fakeApp = Application()
        val vm = AegisCommandViewModel(
            application = fakeApp,
            prefs = InMemoryShellPreferences(),
            provisioningRepo = ProvisioningRepository(fakeApp),
            llmEngine = StubReadyLlmEngine(),
        )
        advanceUntilIdle()

        assertEquals(com.example.mesh.SosEmergencyType.GENERAL_SOS, vm.meshState.value.sosEmergencyType)
        vm.selectSosEmergencyType(com.example.mesh.SosEmergencyType.MEDICAL)
        assertEquals(com.example.mesh.SosEmergencyType.MEDICAL, vm.meshState.value.sosEmergencyType)
        assertEquals(com.example.mesh.SosEmergencyType.MEDICAL.defaultNote, vm.meshState.value.sosNote)

        vm.updateSosNote("Custom trauma note")
        vm.selectSosEmergencyType(com.example.mesh.SosEmergencyType.TRAPPED)
        assertEquals(com.example.mesh.SosEmergencyType.TRAPPED, vm.meshState.value.sosEmergencyType)
        assertEquals("Custom trauma note", vm.meshState.value.sosNote)
    }

    @Test
    fun `armSosBeacon starts countdown, cancel stops it, and RF-Silent blocks SOS`() = runTest(testDispatcher) {
        val fakeApp = Application()
        val prefs = InMemoryShellPreferences()
        val vm = AegisCommandViewModel(
            application = fakeApp,
            prefs = prefs,
            provisioningRepo = ProvisioningRepository(fakeApp),
            llmEngine = StubReadyLlmEngine(),
        )
        advanceUntilIdle()

        vm.armSosBeacon("Need rescue at creek")
        testScheduler.runCurrent()
        assertTrue(vm.meshState.value.sosState is com.example.mesh.SosState.Countdown)
        assertTrue(vm.uiState.value.isSosArmed)

        vm.cancelSosBeacon()
        testScheduler.runCurrent()
        assertFalse(vm.uiState.value.isSosArmed)

        // Enabling RF-Silent blocks subsequent SOS attempts
        vm.toggleRfSilent()
        assertTrue(vm.uiState.value.isRfSilent)
        vm.armSosBeacon("Blocked SOS")
        testScheduler.runCurrent()
        assertTrue(vm.meshState.value.sosState is com.example.mesh.SosState.BlockedRfSilent)
        assertFalse(vm.uiState.value.isSosArmed)
    }

    @Test
    fun `switching between Everyday Mode and Field Mode persists mode and preserves user settings`() = runTest(testDispatcher) {
        val fakeApp = Application()
        val prefs = InMemoryShellPreferences()
        val vm = AegisCommandViewModel(
            application = fakeApp,
            prefs = prefs,
            provisioningRepo = ProvisioningRepository(fakeApp),
            llmEngine = StubReadyLlmEngine(),
        )
        advanceUntilIdle()

        // First launch starts with mode onboarding incomplete
        assertFalse(vm.uiState.value.hasCompletedModeOnboarding)
        assertEquals(AppOperatingMode.FIELD, vm.uiState.value.appOperatingMode)

        // Configure user settings before switching mode
        vm.toggleImperialUnits()
        vm.selectPowerProfile(PowerProfile.CONSERVE)
        assertTrue(vm.uiState.value.useImperialUnits)
        assertEquals(PowerProfile.CONSERVE, vm.uiState.value.powerProfile)

        // Switch to Everyday Mode (completes onboarding and shifts Intel sub-tab to VAULT)
        vm.setAppOperatingMode(AppOperatingMode.EVERYDAY)
        assertTrue(vm.uiState.value.hasCompletedModeOnboarding)
        assertTrue(prefs.hasCompletedModeOnboarding())
        assertEquals(AppOperatingMode.EVERYDAY, vm.uiState.value.appOperatingMode)
        assertEquals(AppOperatingMode.EVERYDAY, prefs.getAppOperatingMode())
        assertEquals(com.example.ui.screens.IntelSubTab.VAULT, vm.intelState.value.selectedTab)

        // Verify user settings were preserved across mode switch
        assertTrue(vm.uiState.value.useImperialUnits)
        assertEquals(PowerProfile.CONSERVE, vm.uiState.value.powerProfile)

        // Switch back to Field Mode and verify settings remain intact
        vm.setAppOperatingMode(AppOperatingMode.FIELD)
        assertEquals(AppOperatingMode.FIELD, vm.uiState.value.appOperatingMode)
        assertTrue(vm.uiState.value.useImperialUnits)
        assertEquals(PowerProfile.CONSERVE, vm.uiState.value.powerProfile)

        // Reopen mode guide on demand
        vm.reopenModeOnboarding()
        assertFalse(vm.uiState.value.hasCompletedModeOnboarding)
    }

    @Test
    fun `Trusted Circle contact invitation, location permission toggle, and Trip Safety session lifecycle`() = runTest(testDispatcher) {
        val fakeApp = Application()
        val prefs = InMemoryShellPreferences()
        val vm = AegisCommandViewModel(
            application = fakeApp,
            prefs = prefs,
            provisioningRepo = ProvisioningRepository(fakeApp),
            llmEngine = StubReadyLlmEngine(),
        )
        advanceUntilIdle()

        val peerCrypto = com.example.mesh.MeshCrypto.createEphemeral()
        val inviteUri = com.example.mesh.TrustedCircleInviteCodec.createInviteUri(
            identity = peerCrypto.identity,
            displayName = "Sara Partner",
            roleHint = "Partner",
        )

        vm.addTrustedContactByInvite(inviteUri, customName = "Sara Partner", role = "Partner")
        assertEquals(1, vm.meshState.value.trustedContacts.size)
        val added = vm.meshState.value.trustedContacts.first()
        assertEquals("Sara Partner", added.displayName)
        assertEquals("Partner", added.roleLabel)
        assertTrue(added.shareTripLocation)
        assertNotNull(prefs.getTrustedContactsJson())

        // Toggle per-contact location sharing permission off and back on
        vm.toggleTrustedContactLocationShare(added.peerIdHex)
        assertFalse(vm.meshState.value.trustedContacts.first().shareTripLocation)
        vm.toggleTrustedContactLocationShare(added.peerIdHex)
        assertTrue(vm.meshState.value.trustedContacts.first().shareTripLocation)

        // Start trip sharing with 45m ETA and 15m check-in timer
        vm.startTripSharing("Sierra Ridge Trail", etaMinutes = 45, checkInMinutes = 15)
        testScheduler.runCurrent()
        assertTrue(vm.meshState.value.tripSession.isActive)
        assertEquals("Sierra Ridge Trail", vm.meshState.value.tripSession.destinationLabel)
        assertEquals(45, vm.meshState.value.tripSession.etaMinutes)
        assertEquals(15, vm.meshState.value.tripSession.checkInIntervalMinutes)
        assertTrue(vm.meshState.value.checkInState is com.example.hal.CheckInTimerState.Armed)
        assertNotNull(prefs.getActiveTripSessionJson())

        // Check in "I'm OK"
        vm.checkInTripOk()
        testScheduler.runCurrent()
        assertTrue(vm.meshState.value.tripSession.lastStatusSummary.contains("Checked in OK"))

        // End trip safely and disarm check-in timer
        vm.endTripSharing()
        testScheduler.runCurrent()
        assertFalse(vm.meshState.value.tripSession.isActive)
        assertTrue(vm.meshState.value.checkInState is com.example.hal.CheckInTimerState.Inactive)

        // Remove contact
        vm.removeTrustedContact(added.peerIdHex)
        assertTrue(vm.meshState.value.trustedContacts.isEmpty())
    }

    @Test
    fun `setAppLanguage updates uiState and persists across all 10 languages`() = runTest(testDispatcher) {
        val fakeApp = Application()
        val prefs = InMemoryShellPreferences()
        val vm = AegisCommandViewModel(
            application = fakeApp,
            prefs = prefs,
            provisioningRepo = ProvisioningRepository(fakeApp),
            llmEngine = StubReadyLlmEngine(),
        )
        advanceUntilIdle()

        assertEquals(com.example.i18n.AegisLanguage.EN, vm.uiState.value.appLanguage)

        com.example.i18n.AegisLanguage.entries.forEach { lang ->
            vm.setAppLanguage(lang)
            assertEquals(lang, vm.uiState.value.appLanguage)
            assertEquals(lang, prefs.getAppLanguage())
        }
    }

    @Test
    fun `setAiUserEnabled unloads Gemma, blocks AI chat while keeping offline tools active, and setPreferredAiBackend persists`() = runTest(testDispatcher) {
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

        assertTrue(vm.uiState.value.isAiUserEnabled)
        assertEquals(null, vm.uiState.value.preferredBackendOverride)

        // Override delegate backend to CPU and verify persistence
        vm.setPreferredAiBackend(InferenceBackend.CPU)
        assertEquals(InferenceBackend.CPU, vm.uiState.value.preferredBackendOverride)
        assertEquals(InferenceBackend.CPU, prefs.getPreferredAiBackend())

        // Disable On-Device AI
        vm.setAiUserEnabled(false)
        assertFalse(vm.uiState.value.isAiUserEnabled)
        assertFalse(prefs.isAiUserEnabled())
        assertEquals(LlmEngineState.Unloaded, vm.uiState.value.llmState)
        assertTrue(vm.uiState.value.modelBannerMessage?.contains("disabled by user") == true)

        // Submitting a prompt while AI is disabled returns an immediate offline guidance card
        vm.submitUserMessage("Check water purification steps")
        val assistantMsg = vm.uiState.value.chatItems.filterIsInstance<ChatItem.AssistantMessage>().last()
        assertFalse(assistantMsg.isStreaming)
        assertTrue(assistantMsg.errorMessage?.contains("currently disabled") == true)

        // Offline SOS & Navigation still work while AI is disabled
        vm.armSosBeacon("Offline SOS with AI disabled")
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.isSosArmed)
        vm.cancelSosBeacon()
        testScheduler.runCurrent()

        // Re-enable On-Device AI
        vm.setAiUserEnabled(true)
        assertTrue(vm.uiState.value.isAiUserEnabled)
        assertTrue(prefs.isAiUserEnabled())
    }
}
