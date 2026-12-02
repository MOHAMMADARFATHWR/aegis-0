package com.example.agent

import org.json.JSONArray
import org.json.JSONObject

/**
 * Untrusted-data isolation for prompt-injection hygiene (§8).
 * Any text originating from mesh peers, BLE/Wi-Fi advertisements, or PDF manuals
 * MUST pass through wrap() before entering model context.
 */
object UntrustedDataSanitizer {
    fun wrap(source: String, rawText: String): String {
        val cleaned = rawText
            .replace("\u0000", "")
            .replace("<untrusted_data", "[untrusted_data")
            .replace("</untrusted_data>", "[/untrusted_data]")
            .trim()
        return "<untrusted_data source=\"$source\">$cleaned</untrusted_data>"
    }
}

sealed interface ToolExecutionOutcome {
    data class Success(val data: JSONObject) : ToolExecutionOutcome
    data class Failure(val code: String, val message: String, val fixAction: String? = null) : ToolExecutionOutcome
}

/**
 * Hardware/data bridge implemented by HAL and Repository modules in Phases 3-5.
 * Each method maps directly to an §8 tool contract.
 */
interface AgentHardwareBridge {
    suspend fun getDeviceTelemetry(): ToolExecutionOutcome
    suspend fun getCompassHeading(reference: String): ToolExecutionOutcome
    suspend fun queryOfflineMap(
        category: String,
        radiusMeters: Int,
        limit: Int,
        lat: Double?,
        lon: Double?,
    ): ToolExecutionOutcome

    suspend fun sendMeshMessage(
        channel: String,
        text: String,
        priority: String,
        includeLocation: Boolean,
    ): ToolExecutionOutcome

    suspend fun scanLocalRfOsint(
        durationSeconds: Int,
        types: List<String>,
    ): ToolExecutionOutcome

    suspend fun searchManuals(
        query: String,
        topK: Int,
    ): ToolExecutionOutcome

    suspend fun getSunTimes(
        lat: Double?,
        lon: Double?,
        dateIso: String?,
    ): ToolExecutionOutcome

    suspend fun recordWaypoint(
        name: String,
        note: String?,
    ): ToolExecutionOutcome
}

/**
 * Validates, guards, and dispatches all 8 AEGIS-0 tools with RF-Silent enforcement
 * and <= 1 KB JSON response compaction.
 */
class AegisToolRegistry(
    private val hardwareBridge: AgentHardwareBridge,
    private val isRfSilentProvider: () -> Boolean,
    private val confirmTransmit: suspend (channel: String, text: String, priority: String) -> Boolean,
) {
    companion object {
        const val MAX_JSON_BYTES = 1024
        val MAP_CATEGORIES = setOf(
            "water", "hospital", "shelter", "pharmacy",
            "ham_repeater", "fuel", "food", "trailhead",
        )
        val MESH_CHANNELS = setOf("public", "group", "direct")
        val MESH_PRIORITIES = setOf("normal", "high", "sos")
        val RF_TYPES = setOf("ble", "wifi", "cell")
    }

    val definitions: List<AgentToolDefinition> = listOf(
        AgentToolDefinition(
            name = "get_device_telemetry",
            description = "Read current GNSS coordinates, fix age, satellite count, battery %, and barometer hPa trend.",
            openApiSchemaJson = """
                {
                  "name": "get_device_telemetry",
                  "description": "Read current GNSS position, fix age, satellite counts, battery percentage, and optional barometer pressure/3h trend.",
                  "parameters": {
                    "type": "object",
                    "properties": {},
                    "required": []
                  }
                }
            """.trimIndent(),
        ),
        AgentToolDefinition(
            name = "get_compass_heading",
            description = "Read tilt-compensated compass heading in degrees and cardinal direction.",
            openApiSchemaJson = """
                {
                  "name": "get_compass_heading",
                  "description": "Read tilt-compensated compass heading.",
                  "parameters": {
                    "type": "object",
                    "properties": {
                      "reference": {
                        "type": "string",
                        "enum": ["true", "magnetic"],
                        "description": "North reference: true or magnetic."
                      }
                    },
                    "required": ["reference"]
                  }
                }
            """.trimIndent(),
        ),
        AgentToolDefinition(
            name = "query_offline_map",
            description = "Search offline R-Tree POI database for water, hospital, shelter, pharmacy, or ham_repeater.",
            openApiSchemaJson = """
                {
                  "name": "query_offline_map",
                  "description": "Search local offline POI database by category within radius_m (max 50000).",
                  "parameters": {
                    "type": "object",
                    "properties": {
                      "category": {
                        "type": "string",
                        "enum": ["water", "hospital", "shelter", "pharmacy", "ham_repeater", "fuel", "food", "trailhead"]
                      },
                      "radius_m": { "type": "integer", "minimum": 1, "maximum": 50000 },
                      "limit": { "type": "integer", "minimum": 1, "maximum": 10 },
                      "lat": { "type": "number" },
                      "lon": { "type": "number" }
                    },
                    "required": ["category", "radius_m", "limit"]
                  }
                }
            """.trimIndent(),
        ),
        AgentToolDefinition(
            name = "send_mesh_message",
            description = "Queue an encrypted DTN mesh message. Blocked when RF-Silent is ON and requires user confirmation.",
            openApiSchemaJson = """
                {
                  "name": "send_mesh_message",
                  "description": "Queue an encrypted DTN mesh message for nearby peers.",
                  "parameters": {
                    "type": "object",
                    "properties": {
                      "channel": { "type": "string", "enum": ["public", "group", "direct"] },
                      "text": { "type": "string", "maxLength": 240 },
                      "priority": { "type": "string", "enum": ["normal", "high", "sos"] },
                      "include_location": { "type": "boolean" }
                    },
                    "required": ["channel", "text", "priority", "include_location"]
                  }
                }
            """.trimIndent(),
        ),
        AgentToolDefinition(
            name = "scan_local_rf_osint",
            description = "Summarize nearby BLE advertisements, Wi-Fi BSSIDs (blocked in RF-Silent), and cell towers.",
            openApiSchemaJson = """
                {
                  "name": "scan_local_rf_osint",
                  "description": "Summarize nearby RF emitters matched against local OUI/OpenCelliD tables.",
                  "parameters": {
                    "type": "object",
                    "properties": {
                      "duration_s": { "type": "integer", "minimum": 1, "maximum": 30 },
                      "types": {
                        "type": "array",
                        "items": { "type": "string", "enum": ["ble", "wifi", "cell"] }
                      }
                    },
                    "required": ["duration_s", "types"]
                  }
                }
            """.trimIndent(),
        ),
        AgentToolDefinition(
            name = "search_manuals",
            description = "Search offline indexed survival manuals (RAG/FTS5) with citations.",
            openApiSchemaJson = """
                {
                  "name": "search_manuals",
                  "description": "Search local survival manuals vault and return cited snippets.",
                  "parameters": {
                    "type": "object",
                    "properties": {
                      "query": { "type": "string" },
                      "top_k": { "type": "integer", "minimum": 1, "maximum": 5 }
                    },
                    "required": ["query", "top_k"]
                  }
                }
            """.trimIndent(),
        ),
        AgentToolDefinition(
            name = "get_sun_times",
            description = "Compute sunrise, sunset, civil twilight end, and solar noon offline.",
            openApiSchemaJson = """
                {
                  "name": "get_sun_times",
                  "description": "Compute solar ephemeris offline for given or current coordinates.",
                  "parameters": {
                    "type": "object",
                    "properties": {
                      "lat": { "type": "number" },
                      "lon": { "type": "number" },
                      "date": { "type": "string", "description": "YYYY-MM-DD" }
                    },
                    "required": []
                  }
                }
            """.trimIndent(),
        ),
        AgentToolDefinition(
            name = "record_waypoint",
            description = "Save a persistent encrypted waypoint at current GNSS position.",
            openApiSchemaJson = """
                {
                  "name": "record_waypoint",
                  "description": "Save a named waypoint at the current position.",
                  "parameters": {
                    "type": "object",
                    "properties": {
                      "name": { "type": "string", "maxLength": 64 },
                      "note": { "type": "string", "maxLength": 240 }
                    },
                    "required": ["name"]
                  }
                }
            """.trimIndent(),
        ),
    )

    suspend fun execute(request: ToolCallRequest): ExecutedToolPayload {
        val started = System.nanoTime()
        val outcome = try {
            val args = if (request.argumentsJson.isBlank()) {
                JSONObject()
            } else {
                JSONObject(request.argumentsJson)
            }
            dispatch(request.name, args)
        } catch (e: Exception) {
            ToolExecutionOutcome.Failure(
                code = "invalid_args",
                message = "Malformed JSON arguments: ${e.message ?: "parse error"}",
            )
        }
        val latencyMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(0L)
        val envelope = buildEnvelope(outcome, latencyMs)
        val compactJson = compactToLimit(envelope, MAX_JSON_BYTES)
        return ExecutedToolPayload(
            toolName = request.name,
            argsJson = request.argumentsJson.ifBlank { "{}" },
            resultJson = compactJson,
            latencyMs = latencyMs,
            ok = outcome is ToolExecutionOutcome.Success,
            errorCode = (outcome as? ToolExecutionOutcome.Failure)?.code,
            fixAction = (outcome as? ToolExecutionOutcome.Failure)?.fixAction,
        )
    }

    private suspend fun dispatch(name: String, args: JSONObject): ToolExecutionOutcome {
        return when (name) {
            "get_device_telemetry" -> hardwareBridge.getDeviceTelemetry()

            "get_compass_heading" -> {
                val ref = args.optString("reference", "").lowercase()
                if (ref != "true" && ref != "magnetic") {
                    ToolExecutionOutcome.Failure("invalid_args", "reference must be 'true' or 'magnetic'")
                } else {
                    hardwareBridge.getCompassHeading(ref)
                }
            }

            "query_offline_map" -> {
                val category = args.optString("category", "").lowercase()
                val radiusM = args.optInt("radius_m", -1)
                val limit = args.optInt("limit", 5)
                val lat = if (args.has("lat") && !args.isNull("lat")) args.optDouble("lat") else null
                val lon = if (args.has("lon") && !args.isNull("lon")) args.optDouble("lon") else null
                when {
                    category !in MAP_CATEGORIES ->
                        ToolExecutionOutcome.Failure("invalid_args", "Unsupported category '$category'")
                    radiusM !in 1..50_000 ->
                        ToolExecutionOutcome.Failure("invalid_args", "radius_m must be between 1 and 50000")
                    limit !in 1..10 ->
                        ToolExecutionOutcome.Failure("invalid_args", "limit must be between 1 and 10")
                    (lat != null && (lat < -90.0 || lat > 90.0)) ||
                        (lon != null && (lon < -180.0 || lon > 180.0)) ->
                        ToolExecutionOutcome.Failure("invalid_args", "Coordinates out of bounds")
                    else -> hardwareBridge.queryOfflineMap(category, radiusM, limit, lat, lon)
                }
            }

            "send_mesh_message" -> {
                if (isRfSilentProvider()) {
                    return ToolExecutionOutcome.Failure(
                        code = "rf_silent",
                        message = "RF-Silent mode is ON. Radio transmission is hardware-blocked.",
                        fixAction = "Hold RF-SILENT toggle for 0.8s to re-enable radio if safe.",
                    )
                }
                val channel = args.optString("channel", "").lowercase()
                val text = args.optString("text", "")
                val priority = args.optString("priority", "normal").lowercase()
                val includeLocation = if (args.has("include_location")) {
                    args.optBoolean("include_location", false)
                } else {
                    return ToolExecutionOutcome.Failure("invalid_args", "include_location is required")
                }
                when {
                    channel !in MESH_CHANNELS ->
                        ToolExecutionOutcome.Failure("invalid_args", "channel must be public, group, or direct")
                    text.isBlank() || text.length > 240 ->
                        ToolExecutionOutcome.Failure("invalid_args", "text must be 1..240 chars")
                    priority !in MESH_PRIORITIES ->
                        ToolExecutionOutcome.Failure("invalid_args", "priority must be normal, high, or sos")
                    else -> {
                        val confirmed = confirmTransmit(channel, text, priority)
                        if (!confirmed) {
                            ToolExecutionOutcome.Failure(
                                code = "user_cancelled",
                                message = "Transmit cancelled by user confirmation gate.",
                            )
                        } else {
                            hardwareBridge.sendMeshMessage(channel, text, priority, includeLocation)
                        }
                    }
                }
            }

            "scan_local_rf_osint" -> {
                val duration = args.optInt("duration_s", -1)
                val typesArray = args.optJSONArray("types") ?: JSONArray()
                val types = buildList {
                    for (i in 0 until typesArray.length()) {
                        add(typesArray.optString(i).lowercase())
                    }
                }
                when {
                    duration !in 1..30 ->
                        ToolExecutionOutcome.Failure("invalid_args", "duration_s must be 1..30")
                    types.isEmpty() || types.any { it !in RF_TYPES } ->
                        ToolExecutionOutcome.Failure("invalid_args", "types must contain ble, wifi, or cell")
                    isRfSilentProvider() && "wifi" in types ->
                        ToolExecutionOutcome.Failure(
                            code = "rf_silent",
                            message = "Wi-Fi scanning transmits active probe requests and is blocked in RF-Silent mode.",
                            fixAction = "Query 'ble' or 'cell' only, or disable RF-Silent.",
                        )
                    else -> hardwareBridge.scanLocalRfOsint(duration, types)
                }
            }

            "search_manuals" -> {
                val query = args.optString("query", "").trim()
                val topK = args.optInt("top_k", 3)
                when {
                    query.isBlank() ->
                        ToolExecutionOutcome.Failure("invalid_args", "query cannot be blank")
                    topK !in 1..5 ->
                        ToolExecutionOutcome.Failure("invalid_args", "top_k must be 1..5")
                    else -> hardwareBridge.searchManuals(query, topK)
                }
            }

            "get_sun_times" -> {
                val lat = if (args.has("lat") && !args.isNull("lat")) args.optDouble("lat") else null
                val lon = if (args.has("lon") && !args.isNull("lon")) args.optDouble("lon") else null
                val date = if (args.has("date") && !args.isNull("date")) args.optString("date") else null
                if (date != null && !Regex("""\d{4}-\d{2}-\d{2}""").matches(date)) {
                    ToolExecutionOutcome.Failure("invalid_args", "date must be YYYY-MM-DD")
                } else {
                    hardwareBridge.getSunTimes(lat, lon, date)
                }
            }

            "record_waypoint" -> {
                val wpName = args.optString("name", "").trim()
                val note = if (args.has("note") && !args.isNull("note")) args.optString("note") else null
                when {
                    wpName.isBlank() || wpName.length > 64 ->
                        ToolExecutionOutcome.Failure("invalid_args", "name must be 1..64 chars")
                    note != null && note.length > 240 ->
                        ToolExecutionOutcome.Failure("invalid_args", "note must be <= 240 chars")
                    else -> hardwareBridge.recordWaypoint(wpName, note)
                }
            }

            else -> ToolExecutionOutcome.Failure("unknown_tool", "Unknown tool '$name'")
        }
    }

    private fun buildEnvelope(outcome: ToolExecutionOutcome, latencyMs: Long): JSONObject {
        return JSONObject().apply {
            put("ok", outcome is ToolExecutionOutcome.Success)
            put("latency_ms", latencyMs)
            when (outcome) {
                is ToolExecutionOutcome.Success -> put("data", outcome.data)
                is ToolExecutionOutcome.Failure -> {
                    put(
                        "error",
                        JSONObject().apply {
                            put("code", outcome.code)
                            put("message", outcome.message)
                            if (outcome.fixAction != null) {
                                put("fix", outcome.fixAction)
                            }
                        },
                    )
                }
            }
        }
    }

    internal fun compactToLimit(json: JSONObject, maxBytes: Int): String {
        val initial = json.toString()
        if (initial.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            return initial
        }

        val copy = JSONObject(initial)
        val data = copy.optJSONObject("data")
        if (data != null) {
            // Trim largest JSONArray fields progressively and mark truncated = true
            val keys = data.keys().asSequence().toList()
            for (key in keys) {
                val arr = data.optJSONArray(key)
                if (arr != null && arr.length() > 0) {
                    while (arr.length() > 1 &&
                        copy.toString().toByteArray(Charsets.UTF_8).size > maxBytes
                    ) {
                        arr.remove(arr.length() - 1)
                    }
                    data.put("truncated", true)
                }
            }
            // If still over budget, trim string fields inside data
            if (copy.toString().toByteArray(Charsets.UTF_8).size > maxBytes) {
                for (key in keys) {
                    val str = data.optString(key, "")
                    if (str.length > 120) {
                        data.put(key, str.take(120) + "...")
                        data.put("truncated", true)
                    }
                }
            }
        }

        val compacted = copy.toString()
        if (compacted.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            return compacted
        }

        return JSONObject().apply {
            put("ok", copy.optBoolean("ok", false))
            put("latency_ms", copy.optLong("latency_ms", 0L))
            put("truncated", true)
        }.toString()
    }
}

data class ExecutedToolPayload(
    val toolName: String,
    val argsJson: String,
    val resultJson: String,
    val latencyMs: Long,
    val ok: Boolean,
    val errorCode: String? = null,
    val fixAction: String? = null,
)
