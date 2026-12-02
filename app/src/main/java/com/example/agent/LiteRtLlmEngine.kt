package com.example.agent

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.tool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * LiteRT-LM backed implementation of [LlmEngine].
 *
 * Isolates every `com.google.ai.edge.litertlm` symbol into a single file and enforces:
 * 1. Dedicated single-thread executor ownership for all Engine/Conversation calls.
 * 2. Mutex-guarded state transitions: Unloaded -> Loading -> Ready -> Generating -> Closing -> Failed.
 * 3. Safe close: never double-close, never close after init failure, cancel-then-await before close,
 *    and application-scoped cleanup scope (independent of ViewModel lifecycle).
 * 4. Automatic GPU -> CPU fallback on OOM or GPU delegate failure.
 */
class LiteRtLlmEngine : LlmEngine {

    private val engineExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "aegis-litertlm-owner").apply { isDaemon = true }
    }
    private val engineDispatcher = engineExecutor.asCoroutineDispatcher()
    private val appCleanupScope = CoroutineScope(SupervisorJob() + engineDispatcher)
    private val stateMutex = Mutex()

    private val _state = MutableStateFlow<LlmEngineState>(LlmEngineState.Unloaded)
    override val state: StateFlow<LlmEngineState> = _state.asStateFlow()

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var engineInitialized: Boolean = false
    private var activeConfig: LlmLoadConfig? = null
    private var activeBackend: InferenceBackend = InferenceBackend.CPU
    private var activeGenerationJob: Job? = null

    override suspend fun initialize(config: LlmLoadConfig): Result<InferenceBackend> {
        return stateMutex.withLock {
            // Ensure any previous engine is safely torn down first
            closeInternalLocked()

            activeConfig = config
            _state.value = LlmEngineState.Loading(config.modelPath, config.preferredBackend)

            // Try preferred backend, falling back from GPU -> CPU on OOM/delegate error
            val firstAttempt = tryInitializeOnDispatcher(config, config.preferredBackend)
            if (firstAttempt.isSuccess) {
                activeBackend = config.preferredBackend
                createConversationLocked(
                    systemPrompt = config.systemPrompt,
                    tools = config.tools,
                    thinkingTokenBudget = config.thinkingTokenBudget,
                )
                _state.value = LlmEngineState.Ready(
                    modelPath = config.modelPath,
                    backend = config.preferredBackend,
                    fellBackToCpu = false,
                )
                return@withLock Result.success(config.preferredBackend)
            }

            val firstError = firstAttempt.exceptionOrNull()
            if (config.preferredBackend == InferenceBackend.GPU) {
                _state.value = LlmEngineState.Loading(config.modelPath, InferenceBackend.CPU)
                val cpuAttempt = tryInitializeOnDispatcher(config, InferenceBackend.CPU)
                if (cpuAttempt.isSuccess) {
                    activeBackend = InferenceBackend.CPU
                    createConversationLocked(
                        systemPrompt = config.systemPrompt,
                        tools = config.tools,
                        thinkingTokenBudget = config.thinkingTokenBudget,
                    )
                    _state.value = LlmEngineState.Ready(
                        modelPath = config.modelPath,
                        backend = InferenceBackend.CPU,
                        fellBackToCpu = true,
                    )
                    return@withLock Result.success(InferenceBackend.CPU)
                } else {
                    val cpuError = cpuAttempt.exceptionOrNull()
                    val reason = if (firstError is OutOfMemoryError || cpuError is OutOfMemoryError) {
                        LlmFailureReason.OOM_FALLBACK_FAILED
                    } else {
                        LlmFailureReason.INIT_ERROR
                    }
                    _state.value = LlmEngineState.Failed(
                        reason = reason,
                        message = "GPU & CPU init failed: ${cpuError?.message ?: firstError?.message ?: "unknown"}",
                    )
                    return@withLock Result.failure(cpuError ?: firstError ?: IllegalStateException("Init failed"))
                }
            }

            val reason = if (firstError is OutOfMemoryError) {
                LlmFailureReason.OOM_FALLBACK_FAILED
            } else {
                LlmFailureReason.INIT_ERROR
            }
            _state.value = LlmEngineState.Failed(
                reason = reason,
                message = "Engine init failed: ${firstError?.message ?: "unknown"}",
            )
            Result.failure(firstError ?: IllegalStateException("Init failed"))
        }
    }

    private suspend fun tryInitializeOnDispatcher(
        config: LlmLoadConfig,
        backend: InferenceBackend,
    ): Result<Unit> = withContext(engineDispatcher) {
        try {
            Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
            val litertBackend = when (backend) {
                InferenceBackend.GPU -> Backend.GPU()
                InferenceBackend.CPU -> Backend.CPU()
            }
            // TODO_VERIFY_API: Verify EngineConfig parameter names (`maxNumTokens`, `cacheDir`) in litertlm-android 0.18.0.
            val engineConfig = EngineConfig(
                modelPath = config.modelPath,
                backend = litertBackend,
                maxNumTokens = config.maxContextTokens,
                cacheDir = config.cacheDir,
            )
            val created = Engine(engineConfig)
            created.initialize()
            engine = created
            engineInitialized = true
            Result.success(Unit)
        } catch (oom: OutOfMemoryError) {
            engine = null
            engineInitialized = false
            Result.failure(oom)
        } catch (linkage: UnsatisfiedLinkError) {
            engine = null
            engineInitialized = false
            Result.failure(linkage)
        } catch (t: Throwable) {
            engine = null
            engineInitialized = false
            Result.failure(t)
        }
    }

    private suspend fun createConversationLocked(
        systemPrompt: String,
        tools: List<AgentToolDefinition>,
        thinkingTokenBudget: Int,
    ) = withContext(engineDispatcher) {
        val currentEngine = engine ?: throw IllegalStateException("Engine not initialized")
        conversation?.close()
        conversation = null

        val toolProviders = tools.map { def ->
            tool(SchemaOnlyOpenApiTool(def))
        }

        // TODO_VERIFY_API: Confirm `automaticToolCalling` and thinking budget parameter (`extraContext`/ThinkingConfig) in litertlm-android 0.18.0.
        val systemWithBudgetHint = "$systemPrompt\n[INTERNAL REASONING BUDGET: max $thinkingTokenBudget tokens]"
        val conversationConfig = ConversationConfig(
            systemInstruction = Contents.of(systemWithBudgetHint),
            tools = toolProviders,
            automaticToolCalling = false,
        )
        conversation = currentEngine.createConversation(conversationConfig)
    }

    override fun startUserTurn(
        userText: String,
        imageBytes: ByteArray?,
    ): Flow<LlmStreamEvent> = streamConversationCall { activeConversation ->
        val contents = if (imageBytes != null) {
            // TODO_VERIFY_API: Confirm Content.ImageBytes vs Content.ImageFile constructor in litertlm-android 0.18.0.
            Contents.of(
                Content.ImageBytes(imageBytes),
                Content.Text(userText),
            )
        } else {
            Contents.of(userText)
        }
        activeConversation.sendMessageAsync(contents)
    }

    override fun submitToolResults(
        results: List<ToolCallResultMessage>,
    ): Flow<LlmStreamEvent> = streamConversationCall { activeConversation ->
        // TODO_VERIFY_API: Confirm tool response formatting (`Contents.of` JSON vs dedicated ToolResponse Content type) in litertlm-android 0.18.0.
        val payload = JSONArray().apply {
            results.forEach { res ->
                put(
                    JSONObject().apply {
                        put("tool_call_id", res.toolCallId)
                        put("name", res.toolName)
                        put("response", res.resultJson)
                    },
                )
            }
        }
        activeConversation.sendMessageAsync(
            Contents.of("TOOL_RESULTS:\n$payload"),
        )
    }

    private fun streamConversationCall(
        invoke: (Conversation) -> Flow<Message>,
    ): Flow<LlmStreamEvent> = flow {
        val config = activeConfig
        val activeConv = stateMutex.withLock {
            if (_state.value !is LlmEngineState.Ready || !engineInitialized) {
                emit(
                    LlmStreamEvent.Error(
                        IllegalStateException("Engine is not Ready (state=${_state.value})"),
                        "Model is not ready.",
                    ),
                )
                return@flow
            }
            val conv = conversation
            if (conv == null) {
                emit(
                    LlmStreamEvent.Error(
                        IllegalStateException("Conversation not created"),
                        "No active conversation.",
                    ),
                )
                return@flow
            }
            _state.value = LlmEngineState.Generating(
                modelPath = config?.modelPath.orEmpty(),
                backend = activeBackend,
                startedAtMs = System.currentTimeMillis(),
            )
            conv
        }

        val startedMs = System.currentTimeMillis()
        var emittedChars = 0
        val job = Job()
        activeGenerationJob = job

        try {
            val stream = invoke(activeConv)
            stream.collect { message ->
                // TODO_VERIFY_API: Verify Message.toolCalls / Message.contents inspection in litertlm-android 0.18.0.
                val toolCalls = extractToolCalls(message)
                if (toolCalls.isNotEmpty()) {
                    emit(LlmStreamEvent.ToolCallsRequested(toolCalls))
                } else {
                    val textChunk = message.toString()
                    if (textChunk.isNotEmpty()) {
                        emittedChars += textChunk.length
                        emit(LlmStreamEvent.TextToken(textChunk))
                    }
                }
            }
            val elapsedSec = ((System.currentTimeMillis() - startedMs).coerceAtLeast(1L)) / 1000f
            val approxTokensPerSec = (emittedChars / 4f) / elapsedSec
            emit(LlmStreamEvent.Completed(finishReason = "stop", tokensPerSec = approxTokensPerSec))
        } catch (cancel: CancellationException) {
            emit(LlmStreamEvent.Completed(finishReason = "cancelled"))
            throw cancel
        } catch (t: Throwable) {
            emit(LlmStreamEvent.Error(t, t.message ?: "Inference failed"))
        } finally {
            job.complete()
            activeGenerationJob = null
            stateMutex.withLock {
                if (_state.value is LlmEngineState.Generating && engineInitialized && config != null) {
                    _state.value = LlmEngineState.Ready(
                        modelPath = config.modelPath,
                        backend = activeBackend,
                        fellBackToCpu = activeBackend != config.preferredBackend,
                    )
                }
            }
        }
    }.flowOn(engineDispatcher)

    private fun extractToolCalls(message: Message): List<ToolCallRequest> {
        // TODO_VERIFY_API: Confirm Message.toolCalls property name & ToolCall fields in litertlm-android 0.18.0.
        return runCatching {
            message.toolCalls.mapIndexed { idx, call ->
                val argsJson = JSONObject(call.arguments).toString()
                ToolCallRequest(
                    id = "tc_${System.nanoTime()}_$idx",
                    name = call.name,
                    argumentsJson = argsJson,
                )
            }
        }.getOrDefault(emptyList())
    }

    override suspend fun resetSession(
        systemPrompt: String,
        tools: List<AgentToolDefinition>,
        thinkingTokenBudget: Int,
    ): Result<Unit> = stateMutex.withLock {
        if (!engineInitialized || engine == null) {
            return@withLock Result.failure(IllegalStateException("Engine not initialized"))
        }
        return@withLock runCatching {
            createConversationLocked(systemPrompt, tools, thinkingTokenBudget)
        }
    }

    override suspend fun cancelGeneration() {
        withContext(engineDispatcher) {
            runCatching { conversation?.cancelProcess() }
        }
        activeGenerationJob?.let { job ->
            withTimeoutOrNull(3_000L) { job.join() }
        }
    }

    override suspend fun closeSafely() {
        // Launch cleanup on application-scoped dispatcher so ViewModel onCleared() cannot cancel it.
        val cleanupJob = appCleanupScope.launch {
            stateMutex.withLock {
                closeInternalLocked()
            }
        }
        cleanupJob.join()
    }

    private suspend fun closeInternalLocked() {
        val currentState = _state.value
        if (currentState is LlmEngineState.Unloaded || currentState is LlmEngineState.Closing) {
            return
        }

        val wasGenerating = currentState is LlmEngineState.Generating
        _state.value = LlmEngineState.Closing

        if (wasGenerating) {
            withContext(engineDispatcher) {
                runCatching { conversation?.cancelProcess() }
            }
            activeGenerationJob?.let { job ->
                withTimeoutOrNull(3_000L) { job.join() }
            }
        }

        withContext(engineDispatcher) {
            runCatching { conversation?.close() }
            conversation = null
            if (engineInitialized) {
                runCatching { engine?.close() }
            }
            engine = null
            engineInitialized = false
        }
        _state.value = LlmEngineState.Unloaded
    }

    /**
     * Schema-only OpenApiTool wrapper used when `automaticToolCalling = false`.
     * All real tool execution is intercepted and validated in [DoomsdayAgent].
     */
    private class SchemaOnlyOpenApiTool(
        private val definition: AgentToolDefinition,
    ) : OpenApiTool {
        override fun getToolDescriptionJsonString(): String = definition.openApiSchemaJson

        override fun execute(paramsJsonString: String): String {
            // Never executed directly because automaticToolCalling = false.
            return """{"ok":false,"error":{"code":"intercept_required","message":"Execute via DoomsdayAgent"}}"""
        }
    }
}
