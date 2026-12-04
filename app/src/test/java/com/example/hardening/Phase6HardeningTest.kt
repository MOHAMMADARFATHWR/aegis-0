package com.example.hardening

import android.app.Application
import android.content.ContextWrapper
import android.content.Intent
import com.example.agent.AegisToolRegistry
import com.example.agent.AgentHardwareBridge
import com.example.agent.ToolCallRequest
import com.example.agent.ToolExecutionOutcome
import com.example.data.GpxCodec
import com.example.data.PinUnlockOutcome
import com.example.data.ProvisioningRepository
import com.example.data.SecurityHardeningManager
import com.example.data.ShellPreferences
import com.example.data.db.TrackPointEntity
import com.example.data.db.WaypointEntity
import com.example.hal.MorseEncoder
import com.example.ui.state.PowerProfile
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Phase6HardeningTest {

    private class InMemoryHardeningPrefs : ShellPreferences {
        var rfSilentFlag = false
        var nightRedFlag = false
        var profileVal: PowerProfile? = null
        var checkInDeadlineVal: Long? = null
        var checkInIntervalVal = 30
        var rfRetentionVal = 24
        var strideVal = 0.72f
        var trackRecFlag = false
        var sosNoteVal: String? = null
        var flagSecureFlag = false
        var normalPinHashVal: String? = null
        var duressPinHashVal: String? = null
        var duressActiveFlag = false
        var pinFailedAttemptsVal = 0
        var pinLockoutUntil = 0L

        override fun isRfSilent() = rfSilentFlag
        override fun setRfSilent(enabled: Boolean) { rfSilentFlag = enabled }
        override fun isNightRedMode() = nightRedFlag
        override fun setNightRedMode(enabled: Boolean) { nightRedFlag = enabled }
        override fun getPowerProfile() = profileVal
        override fun setPowerProfile(profile: PowerProfile?) { profileVal = profile }
        override fun getCheckInDeadlineMs() = checkInDeadlineVal
        override fun setCheckInDeadlineMs(deadlineMs: Long?) { checkInDeadlineVal = deadlineMs }
        override fun getCheckInIntervalMinutes() = checkInIntervalVal
        override fun setCheckInIntervalMinutes(minutes: Int) { checkInIntervalVal = minutes }
        override fun getRfRetentionHours() = rfRetentionVal
        override fun setRfRetentionHours(hours: Int) { rfRetentionVal = hours }
        override fun getStrideMeters() = strideVal
        override fun setStrideMeters(meters: Float) { strideVal = meters }
        override fun isActiveTrackRecording() = trackRecFlag
        override fun setActiveTrackRecording(active: Boolean) { trackRecFlag = active }
        override fun getPersistedSosNote() = sosNoteVal
        override fun setPersistedSosNote(note: String?) { sosNoteVal = note }
        override fun isFlagSecureEnabled() = flagSecureFlag
        override fun setFlagSecureEnabled(enabled: Boolean) { flagSecureFlag = enabled }
        override fun getNormalPinHash() = normalPinHashVal
        override fun setNormalPinHash(hash: String?) { normalPinHashVal = hash }
        override fun getDuressPinHash() = duressPinHashVal
        override fun setDuressPinHash(hash: String?) { duressPinHashVal = hash }
        override fun isDuressVaultActive() = duressActiveFlag
        override fun setDuressVaultActive(active: Boolean) { duressActiveFlag = active }
        override fun getPinFailedAttempts() = pinFailedAttemptsVal
        override fun setPinFailedAttempts(count: Int) { pinFailedAttemptsVal = count }
        override fun getPinLockoutUntilMs() = pinLockoutUntil
        override fun setPinLockoutUntilMs(timestampMs: Long) { pinLockoutUntil = timestampMs }

        override fun clearAll() {
            rfSilentFlag = false
            nightRedFlag = false
            profileVal = null
            checkInDeadlineVal = null
            checkInIntervalVal = 30
            rfRetentionVal = 24
            strideVal = 0.72f
            trackRecFlag = false
            sosNoteVal = null
            flagSecureFlag = false
            normalPinHashVal = null
            duressPinHashVal = null
            duressActiveFlag = false
        }
    }

    private class TempStorageContext(private val rootDir: File) : ContextWrapper(Application()) {
        private val cache = File(rootDir, "cache").apply { mkdirs() }
        private val files = File(rootDir, "files").apply { mkdirs() }
        private val noBackup = File(rootDir, "no_backup").apply { mkdirs() }
        private val extFiles = File(rootDir, "ext_files").apply { mkdirs() }

        override fun getCacheDir(): File = cache
        override fun getFilesDir(): File = files
        override fun getNoBackupFilesDir(): File = noBackup
        override fun getExternalFilesDir(type: String?): File =
            if (type.isNullOrBlank()) extFiles else File(extFiles, type).apply { mkdirs() }

        override fun getPackageName(): String = "com.aistudio.aegis0.k9xmqt"
        override fun stopService(name: Intent?): Boolean = true
        override fun deleteDatabase(name: String?): Boolean = true
    }

    @Test
    fun `SecurityHardeningManager supports Normal PIN, Duress PIN, mismatch rejection, and clearPins`() {
        val prefs = InMemoryHardeningPrefs()
        SecurityHardeningManager.configurePins(prefs, normalPin = "4821", duressPin = "9911")

        assertNotNull(prefs.getNormalPinHash())
        assertNotNull(prefs.getDuressPinHash())
        assertFalse(prefs.isDuressVaultActive())

        // Invalid PIN
        assertEquals(PinUnlockOutcome.INVALID, SecurityHardeningManager.evaluateUnlock(prefs, "0000"))
        assertEquals(1, prefs.pinFailedAttemptsVal)
        assertEquals(PinUnlockOutcome.LOCKED_OUT, SecurityHardeningManager.evaluateUnlock(prefs, "9911"))
        prefs.setPinLockoutUntilMs(0L)

        // Duress PIN unlocks into decoy vault state
        assertEquals(PinUnlockOutcome.DURESS, SecurityHardeningManager.evaluateUnlock(prefs, "9911"))
        assertTrue(prefs.isDuressVaultActive())
        assertTrue(prefs.getDuressPinHash()!!.startsWith("pbkdf2-sha256\$"))

        // Normal PIN restores normal vault state
        assertEquals(PinUnlockOutcome.NORMAL, SecurityHardeningManager.evaluateUnlock(prefs, "4821"))
        assertFalse(prefs.isDuressVaultActive())

        // Identical Duress & Normal PINs must be rejected
        var rejectedEqualPins = false
        try {
            SecurityHardeningManager.configurePins(prefs, normalPin = "1234", duressPin = "1234")
        } catch (_: IllegalArgumentException) {
            rejectedEqualPins = true
        }
        assertTrue("Expected equal normal/duress PIN to be rejected", rejectedEqualPins)

        SecurityHardeningManager.clearPins(prefs)
        assertNull(prefs.getNormalPinHash())
        assertNull(prefs.getDuressPinHash())
        assertFalse(prefs.isDuressVaultActive())
    }

    @Test
    fun `executePanicWipe purges prefs, caches, identity, and optionally models and maps`() = runTest {
        val tempRoot = Files.createTempDirectory("aegis_wipe_test").toFile()
        try {
            val ctx = TempStorageContext(tempRoot)
            val provRepo = ProvisioningRepository(ctx)
            val prefs = InMemoryHardeningPrefs().apply {
                rfSilentFlag = true
                sosNoteVal = "INJURED HIKER"
                flagSecureFlag = true
                trackRecFlag = true
                checkInDeadlineVal = 999_999L
            }

            // Populate dummy files in cache, datastore, and external asset folders
            File(ctx.cacheDir, "llm_cache.bin").writeText("cache")
            File(ctx.filesDir, "datastore/user.pb").apply { parentFile?.mkdirs(); writeText("pref") }
            val modelFile = File(provRepo.baseAssetDir(), "models/gemma-4-E2B-it.litertlm").apply {
                parentFile?.mkdirs()
                writeText("model_stub")
            }
            val mapFile = File(provRepo.baseAssetDir(), "maps/region.pmtiles").apply {
                parentFile?.mkdirs()
                writeText("map_stub")
            }

            var hookCalled = false
            // First wipe with wipeProvisionedModelsAndMaps = false -> preserves model/map packs
            SecurityHardeningManager.executePanicWipe(
                context = ctx,
                prefs = prefs,
                provisioningRepo = provRepo,
                wipeProvisionedModelsAndMaps = false,
                beforeDeleteHook = { hookCalled = true },
            )

            assertTrue(hookCalled)
            assertFalse(prefs.isRfSilent())
            assertNull(prefs.getPersistedSosNote())
            assertFalse(prefs.isFlagSecureEnabled())
            assertFalse(prefs.isActiveTrackRecording())
            assertNull(prefs.getCheckInDeadlineMs())
            assertFalse(File(ctx.cacheDir, "llm_cache.bin").exists())
            assertFalse(File(ctx.filesDir, "datastore/user.pb").exists())
            assertTrue("Expected models preserved when wipeProvisionedModelsAndMaps=false", modelFile.exists())
            assertTrue("Expected maps preserved when wipeProvisionedModelsAndMaps=false", mapFile.exists())

            // Second wipe with wipeProvisionedModelsAndMaps = true -> wipes asset directories too
            SecurityHardeningManager.executePanicWipe(
                context = ctx,
                prefs = prefs,
                provisioningRepo = provRepo,
                wipeProvisionedModelsAndMaps = true,
            )
            assertFalse("Expected models removed on full panic wipe", modelFile.exists())
            assertFalse("Expected maps removed on full panic wipe", mapFile.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `GpxCodec exports valid GPX 1_1 and round-trips waypoints with coordinate validation`() {
        val waypoints = listOf(
            WaypointEntity(id = 1L, name = "Spring & Creek", note = "Clean flow <east>", lat = 12.971600, lon = 77.594600, createdAtMs = 1_700_000_000_000L),
            WaypointEntity(id = 2L, name = "Ridge Camp", note = null, lat = 12.985000, lon = 77.610000, createdAtMs = 1_700_000_600_000L),
        )
        val trackPoints = listOf(
            TrackPointEntity(id = 1L, trackId = "t1", seq = 1, lat = 12.9700, lon = 77.5900, altM = 920.0, bearingDeg = 45.0, recordedAtMs = 1_700_000_000_000L),
            TrackPointEntity(id = 2L, trackId = "t1", seq = 2, lat = 12.9710, lon = 77.5920, altM = 925.5, bearingDeg = 47.0, recordedAtMs = 1_700_000_120_000L),
        )

        val gpx = GpxCodec.exportGpx(waypoints, trackPoints)
        assertTrue(gpx.contains("version=\"1.1\""))
        assertTrue(gpx.contains("<name>Spring &amp; Creek</name>"))
        assertTrue(gpx.contains("<trkseg>"))

        val importedRes = GpxCodec.importWaypoints(gpx)
        assertTrue("GPX import failed: ${importedRes.exceptionOrNull()}", importedRes.isSuccess)
        val imported = importedRes.getOrThrow()
        assertEquals(2, imported.size)
        assertEquals("Spring & Creek", imported[0].name)
        assertEquals("Clean flow <east>", imported[0].note)
        assertEquals(12.9716, imported[0].lat, 1e-5)
        assertEquals(77.5946, imported[0].lon, 1e-5)
        assertEquals("Ridge Camp", imported[1].name)

        // Bounds check filters invalid coordinates cleanly
        val mixedXml = """
            <gpx version="1.1">
              <wpt lat="95.5" lon="10.0"><name>BadLat</name></wpt>
              <wpt lat="45.0" lon="-195.0"><name>BadLon</name></wpt>
              <wpt lat="45.1234" lon="10.5678"><name>ValidWP</name></wpt>
            </gpx>
        """.trimIndent()
        val filtered = GpxCodec.importWaypoints(mixedXml).getOrThrow()
        assertEquals(1, filtered.size)
        assertEquals("ValidWP", filtered.first().name)

        // Malformed XML fails safely
        assertTrue(GpxCodec.importWaypoints("<gpx><wpt broken").isFailure)
    }

    @Test
    fun `MorseEncoder generates ITU 1_3_7 timing schedule cleanly`() {
        assertEquals("... --- ...", MorseEncoder.encodeToSymbols("SOS"))
        assertEquals("--- -.- / ----.", MorseEncoder.encodeToSymbols("OK 9"))
        assertEquals("", MorseEncoder.encodeToSymbols("   "))

        val schedule = MorseEncoder.buildPulseSchedule("SOS", unitMs = 100L)
        // S (...) = 3 on(100) + 2 off(100); letter gap off(300); O (---) = 3 on(300) + 2 off(100); letter gap off(300); S (...) = 3 on(100) + 2 off(100)
        assertTrue(schedule.isNotEmpty())
        val onDurations = schedule.filter { it.on }.map { it.durationMs }
        assertEquals(listOf(100L, 100L, 100L, 300L, 300L, 300L, 100L, 100L, 100L), onDurations)
        val letterGaps = schedule.filter { !it.on && it.durationMs == 300L }
        assertEquals(2, letterGaps.size)
        assertTrue(MorseEncoder.buildPulseSchedule("!!!").isEmpty())
    }

    @Test
    fun `All 8 agent tools enforce JSON 1KB limit, input validation, and RF-Silent transmit gates`() = runTest {
        var rfSilent = false
        val bridge = object : AgentHardwareBridge {
            override suspend fun getDeviceTelemetry() = ToolExecutionOutcome.Success(
                JSONObject().put("mode", "GNSS").put("sats_used", 11).put("battery_pct", 76),
            )

            override suspend fun getCompassHeading(reference: String) = ToolExecutionOutcome.Success(
                JSONObject().put("heading_deg", 142).put("cardinal", "SE").put("reference", reference),
            )

            override suspend fun queryOfflineMap(
                category: String,
                radiusMeters: Int,
                limit: Int,
                lat: Double?,
                lon: Double?,
            ) = ToolExecutionOutcome.Success(
                JSONObject().put("category", category).put("results", org.json.JSONArray()),
            )

            override suspend fun sendMeshMessage(
                channel: String,
                text: String,
                priority: String,
                includeLocation: Boolean,
            ) = ToolExecutionOutcome.Success(
                JSONObject().put("channel", channel).put("queued", true).put("msg_id", "m_1"),
            )

            override suspend fun scanLocalRfOsint(durationSeconds: Int, types: List<String>) =
                ToolExecutionOutcome.Success(
                    JSONObject().put("count", 1).put("summary", "a".repeat(2000)),
                )

            override suspend fun searchManuals(query: String, topK: Int) = ToolExecutionOutcome.Success(
                JSONObject().put("query", query).put("citations", org.json.JSONArray()),
            )

            override suspend fun getSunTimes(lat: Double?, lon: Double?, dateIso: String?) =
                ToolExecutionOutcome.Success(
                    JSONObject().put("sunrise_local", "06:12").put("sunset_local", "18:24"),
                )

            override suspend fun recordWaypoint(name: String, note: String?) =
                ToolExecutionOutcome.Success(
                    JSONObject().put("name", name).put("saved", true),
                )
        }

        val registry = AegisToolRegistry(
            hardwareBridge = bridge,
            isRfSilentProvider = { rfSilent },
            confirmTransmit = { _, _, _ -> true },
        )

        assertEquals(8, registry.definitions.size)

        val validCalls = listOf(
            ToolCallRequest("1", "get_device_telemetry", "{}"),
            ToolCallRequest("2", "get_compass_heading", """{"reference":"true"}"""),
            ToolCallRequest("3", "query_offline_map", """{"category":"water","radius_m":5000,"limit":3}"""),
            ToolCallRequest("4", "send_mesh_message", """{"channel":"public","text":"All clear","priority":"normal","include_location":false}"""),
            ToolCallRequest("5", "scan_local_rf_osint", """{"duration_s":3,"types":["ble","cell"]}"""),
            ToolCallRequest("6", "search_manuals", """{"query":"tourniquet","top_k":2}"""),
            ToolCallRequest("7", "get_sun_times", """{"lat":12.97,"lon":77.59,"date":"2026-03-21"}"""),
            ToolCallRequest("8", "record_waypoint", """{"name":"Camp Alpha","note":"Flat ridge"}"""),
        )

        validCalls.forEach { call ->
            val res = registry.execute(call)
            assertTrue("Tool ${call.name} failed unexpectedly: ${res.resultJson}", res.ok)
            assertTrue(
                "Tool ${call.name} exceeded 1KB envelope (${res.resultJson.toByteArray(Charsets.UTF_8).size} bytes)",
                res.resultJson.toByteArray(Charsets.UTF_8).size <= AegisToolRegistry.MAX_JSON_BYTES,
            )
        }

        // Invalid radius returns invalid_args
        val badMap = registry.execute(ToolCallRequest("b1", "query_offline_map", """{"category":"water","radius_m":999999,"limit":3}"""))
        assertFalse(badMap.ok)
        assertEquals("invalid_args", badMap.errorCode)

        // RF-Silent strictly blocks mesh transmit
        rfSilent = true
        val blockedMesh = registry.execute(
            ToolCallRequest("b2", "send_mesh_message", """{"channel":"public","text":"Help","priority":"sos","include_location":true}"""),
        )
        assertFalse(blockedMesh.ok)
        assertEquals("rf_silent", blockedMesh.errorCode)
    }
}
