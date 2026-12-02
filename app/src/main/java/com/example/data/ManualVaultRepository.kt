package com.example.data

import android.content.Context
import com.example.data.db.AegisDatabase
import com.example.data.db.DocChunkEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.sqrt

data class ManualSearchHit(
    val source: String,
    val section: String,
    val page: Int,
    val snippet: String,
    val score: Double,
)

data class VaultFileStatus(
    val fileName: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val indexedChunkCount: Int,
    val sha256Short: String? = null,
)

data class VaultIndexProgress(
    val isIndexing: Boolean = false,
    val currentFile: String? = null,
    val processedFiles: Int = 0,
    val totalFiles: Int = 0,
    val totalChunks: Int = 0,
)

data class FirstAidProtocolCard(
    val id: String,
    val title: String,
    val urgency: String,
    val steps: List<String>,
    val sourceTag: String,
)

object SurvivalProtocols {
    val cards: List<FirstAidProtocolCard> = listOf(
        FirstAidProtocolCard(
            id = "bleeding",
            title = "Severe Bleeding Control",
            urgency = "IMMEDIATE",
            steps = listOf(
                "Call emergency services first if cellular/radio access exists.",
                "Apply firm, continuous direct pressure with clean cloth/gauze for 10+ min.",
                "For life-threatening limb hemorrhage, apply commercial or improvised windlass tourniquet 5–7 cm above wound (never over joint); note exact application time.",
                "Treat for shock: keep casualty warm and lying flat unless airway compromised.",
            ),
            sourceTag = "Static Protocol • Review Only",
        ),
        FirstAidProtocolCard(
            id = "hypothermia",
            title = "Hypothermia Field Care",
            urgency = "URGENT",
            steps = listOf(
                "Move casualty out of wind/wet and insulate from ground (sleeping pad, pine boughs).",
                "Replace wet clothing with dry layers; cover head and neck.",
                "Handle gently (avoid rough limb massage); rewarm core first using warm packs at armpits/groin.",
                "Give warm sweet fluids only if casualty is fully alert and able to swallow.",
            ),
            sourceTag = "Static Protocol • Review Only",
        ),
        FirstAidProtocolCard(
            id = "burns",
            title = "Thermal Burn Field Care",
            urgency = "URGENT",
            steps = listOf(
                "Cool burn gently with clean cool (not icy) water for 10–20 min.",
                "Remove rings/watches/loose clothing before swelling unless stuck to skin.",
                "Cover loosely with sterile non-stick dressing or clean plastic wrap; do NOT pop blisters or apply butter/oils.",
                "Monitor airway closely if facial burns or soot around mouth/nose.",
            ),
            sourceTag = "Static Protocol • Review Only",
        ),
        FirstAidProtocolCard(
            id = "fracture",
            title = "Suspected Fracture / Splinting",
            urgency = "STABILIZE",
            steps = listOf(
                "Immobilize the joint above and below the injury site in the position found.",
                "Check distal pulse, capillary refill, and sensation before and after splinting.",
                "Pad bony prominences; secure splint snugly without cutting circulation.",
                "Keep casualty still if spine/neck pain or numbness is suspected.",
            ),
            sourceTag = "Static Protocol • Review Only",
        ),
    )

    fun computeRations(headcount: Int, days: Int): Pair<Double, Int> {
        val people = headcount.coerceIn(1, 500)
        val d = days.coerceIn(1, 365)
        val waterLiters = people * d * 4.0 // 4 L/person/day baseline (drinking + minimal hygiene)
        val foodKcal = people * d * 2_000
        return waterLiters to foodKcal
    }
}

object VectorMath {
    fun encodeFloatArray(vec: FloatArray): ByteArray {
        val buf = ByteBuffer.allocate(vec.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        vec.forEach { buf.putFloat(it) }
        return buf.array()
    }

    fun decodeFloatArray(blob: ByteArray): FloatArray {
        val buf = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(blob.size / 4) { buf.float }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom < 1e-9) 0.0 else dot / denom
    }
}

object ManualTextChunker {
    data class RawChunk(
        val section: String,
        val page: Int,
        val content: String,
    )

    /**
     * Splits raw manual text into ~400-token (~1600-char) windows with ~200-char overlap (§5.5).
     */
    fun chunkText(
        sourceText: String,
        chunkSizeChars: Int = 1600,
        overlapChars: Int = 200,
    ): List<RawChunk> {
        val clean = sourceText.replace("\r\n", "\n").trim()
        if (clean.isEmpty()) return emptyList()

        val safeChunk = chunkSizeChars.coerceAtLeast(200)
        val safeOverlap = overlapChars.coerceIn(0, safeChunk / 2)
        val step = (safeChunk - safeOverlap).coerceAtLeast(100)

        var currentSection = "General"
        val headingRegex = Regex("""^(#{1,3}\s+.+|§\s*[\d.]+.*|CHAPTER\s+\d+.*|SECTION\s+[\d.]+.*)$""", RegexOption.MULTILINE)
        val headings = headingRegex.findAll(clean).map { it.range.first to it.value.trim('#', ' ') }.toList()

        val result = mutableListOf<RawChunk>()
        var start = 0
        var chunkIdx = 0
        while (start < clean.length) {
            val end = (start + safeChunk).coerceAtMost(clean.length)
            val slice = clean.substring(start, end).trim()
            val latestHeading = headings.lastOrNull { it.first <= start }?.second
            if (latestHeading != null) {
                currentSection = latestHeading.take(48)
            }
            if (slice.isNotEmpty()) {
                result.add(
                    RawChunk(
                        section = currentSection,
                        page = (start / 2400) + 1,
                        content = slice,
                    ),
                )
            }
            if (end >= clean.length) break
            start += step
            chunkIdx++
            if (chunkIdx > 10_000) break
        }
        return result
    }

    /**
     * Best-effort offline extractor for .txt/.md and uncompressed PDF/ZIM text runs.
     * // TODO_VERIFY_API: Integrate native Pdfium/MuPDF or libzim JNI if FlateDecode-compressed PDFs/ZIMs are required offline.
     */
    fun extractReadableText(file: File): String {
        val ext = file.extension.lowercase(Locale.US)
        if (ext in setOf("txt", "md", "csv", "log")) {
            return file.readText(Charsets.UTF_8)
        }
        // Extract contiguous UTF-8/ASCII printable text spans from binary containers (.pdf/.zim)
        val raw = file.readBytes()
        val sb = StringBuilder()
        val run = StringBuilder()
        for (b in raw) {
            val c = b.toInt() and 0xFF
            if (c in 0x20..0x7E || c == 0x0A || c == 0x09) {
                run.append(c.toChar())
            } else {
                if (run.length >= 24) {
                    sb.append(run).append('\n')
                }
                run.clear()
            }
        }
        if (run.length >= 24) sb.append(run)
        return sb.toString()
    }
}

class ManualVaultRepository(
    private val context: Context,
    private val db: AegisDatabase?,
    private val provisioningRepo: ProvisioningRepository,
) {
    private val _progress = MutableStateFlow(VaultIndexProgress())
    val progress: StateFlow<VaultIndexProgress> = _progress.asStateFlow()

    private val _fallbackChunks = MutableStateFlow<List<DocChunkEntity>>(emptyList())

    fun manualsDir(): File = File(provisioningRepo.baseAssetDir(), "manuals").apply {
        runCatching { mkdirs() }
    }

    suspend fun listManualFiles(): List<VaultFileStatus> = withContext(Dispatchers.IO) {
        val dir = manualsDir()
        val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
        files.map { file ->
            val count = countChunksForSource(file.name)
            VaultFileStatus(
                fileName = file.name,
                absolutePath = file.absolutePath,
                sizeBytes = file.length(),
                indexedChunkCount = count,
            )
        }
    }

    suspend fun computeFileSha256Short(fileName: String): String? = withContext(Dispatchers.IO) {
        val f = File(manualsDir(), fileName)
        if (!f.exists() || !f.isFile) return@withContext null
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    digest.update(buf, 0, r)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }.take(16)
        }.getOrNull()
    }

    suspend fun deleteManual(fileName: String) = withContext(Dispatchers.IO) {
        val target = File(manualsDir(), fileName)
        runCatching { target.delete() }
        runCatching { db?.docChunkDao()?.deleteBySource(fileName) }
        runCatching {
            db?.openHelper?.writableDatabase?.execSQL(
                "DELETE FROM doc_chunk_fts WHERE sourceName = ?",
                arrayOf<Any>(fileName),
            )
        }
        _fallbackChunks.value = _fallbackChunks.value.filterNot { it.sourceName == fileName }
    }

    suspend fun indexAllManuals(): VaultIndexProgress = withContext(Dispatchers.IO) {
        val dir = manualsDir()
        val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
        if (files.isEmpty()) {
            val done = VaultIndexProgress(isIndexing = false, totalFiles = 0, totalChunks = 0)
            _progress.value = done
            return@withContext done
        }

        var totalChunksIndexed = 0
        files.forEachIndexed { idx, file ->
            _progress.value = VaultIndexProgress(
                isIndexing = true,
                currentFile = file.name,
                processedFiles = idx,
                totalFiles = files.size,
                totalChunks = totalChunksIndexed,
            )

            val text = runCatching { ManualTextChunker.extractReadableText(file) }.getOrDefault("")
            val chunks = ManualTextChunker.chunkText(text)

            runCatching { db?.docChunkDao()?.deleteBySource(file.name) }
            runCatching {
                db?.openHelper?.writableDatabase?.execSQL(
                    "DELETE FROM doc_chunk_fts WHERE sourceName = ?",
                    arrayOf<Any>(file.name),
                )
            }
            _fallbackChunks.value = _fallbackChunks.value.filterNot { it.sourceName == file.name }

            val newEntities = mutableListOf<DocChunkEntity>()
            chunks.forEach { raw ->
                val entity = DocChunkEntity(
                    sourceName = file.name,
                    section = raw.section,
                    page = raw.page,
                    content = raw.content,
                )
                val insertedId = runCatching { db?.docChunkDao()?.insertChunk(entity) }.getOrNull()
                if (insertedId != null) {
                    runCatching {
                        db?.openHelper?.writableDatabase?.execSQL(
                            "INSERT INTO doc_chunk_fts(rowid, sourceName, section, content) VALUES (?, ?, ?, ?)",
                            arrayOf<Any>(insertedId, file.name, raw.section, raw.content),
                        )
                    }
                    newEntities.add(entity.copy(id = insertedId))
                } else {
                    newEntities.add(entity)
                }
                totalChunksIndexed++
            }
            _fallbackChunks.value = _fallbackChunks.value + newEntities
        }

        val finalState = VaultIndexProgress(
            isIndexing = false,
            currentFile = null,
            processedFiles = files.size,
            totalFiles = files.size,
            totalChunks = totalChunksIndexed,
        )
        _progress.value = finalState
        finalState
    }

    /**
     * Direct in-memory/test indexing helper for deterministic FTS5/keyword tests.
     */
    suspend fun ingestPlaintextForTest(sourceName: String, rawText: String): Int = withContext(Dispatchers.IO) {
        val chunks = ManualTextChunker.chunkText(rawText)
        val entities = chunks.mapIndexed { idx, c ->
            DocChunkEntity(
                id = (idx + 1).toLong(),
                sourceName = sourceName,
                section = c.section,
                page = c.page,
                content = c.content,
            )
        }
        _fallbackChunks.value = _fallbackChunks.value.filterNot { it.sourceName == sourceName } + entities
        entities.size
    }

    /**
     * Searches SQLite FTS5 (`doc_chunk_fts`) first, falling back to token-overlap keyword scoring
     * over loaded chunks so keyword search always works offline even without an LLM loaded (§5.5).
     */
    suspend fun searchManuals(
        query: String,
        topK: Int = 3,
        queryEmbedding: FloatArray? = null,
    ): Result<List<ManualSearchHit>> = withContext(Dispatchers.IO) {
        val clampedK = topK.coerceIn(1, 5)
        val cleanTerms = query.lowercase(Locale.US)
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.length >= 2 }
            .distinct()

        if (cleanTerms.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        // 1. Try SQLite FTS5 BM25 search when Room DB is populated
        val ftsHits = runCatching {
            val writable = db?.openHelper?.readableDatabase ?: return@runCatching emptyList()
            val matchExpr = cleanTerms.joinToString(" OR ") { "\"$it\"" }
            val sql = """
                SELECT c.sourceName, c.section, c.page, c.content, -bm25(doc_chunk_fts) AS score
                FROM doc_chunk_fts f
                JOIN doc_chunk c ON c.id = f.rowid
                WHERE doc_chunk_fts MATCH ?
                ORDER BY score DESC
                LIMIT ?
            """.trimIndent()
            val out = mutableListOf<ManualSearchHit>()
            writable.query(sql, arrayOf<Any>(matchExpr, clampedK)).use { c ->
                while (c.moveToNext()) {
                    val content = c.getString(3)
                    out.add(
                        ManualSearchHit(
                            source = c.getString(0),
                            section = c.getString(1),
                            page = c.getInt(2),
                            snippet = content.take(300),
                            score = c.getDouble(4),
                        ),
                    )
                }
            }
            out
        }.getOrDefault(emptyList())

        if (ftsHits.isNotEmpty()) {
            return@withContext Result.success(ftsHits)
        }

        // 2. Fallback keyword + optional brute-force cosine scoring over in-memory chunks
        val pool = _fallbackChunks.value
        if (pool.isEmpty()) {
            val filesExist = manualsDir().listFiles()?.any { it.isFile } == true
            return@withContext if (filesExist) {
                Result.success(emptyList())
            } else {
                Result.failure(IllegalStateException("vault_empty"))
            }
        }

        val scored = pool.mapNotNull { chunk ->
            val lower = chunk.content.lowercase(Locale.US)
            val termScore = cleanTerms.sumOf { term ->
                if (term in lower) {
                    1.0 + (lower.split(term).size - 1) * 0.25
                } else {
                    0.0
                }
            }
            val vecScore = if (queryEmbedding != null && chunk.embeddingBlob != null) {
                VectorMath.cosineSimilarity(
                    queryEmbedding,
                    VectorMath.decodeFloatArray(chunk.embeddingBlob),
                ).coerceAtLeast(0.0) * 3.0
            } else {
                0.0
            }
            val total = termScore + vecScore
            if (total <= 0.0) {
                null
            } else {
                ManualSearchHit(
                    source = chunk.sourceName,
                    section = chunk.section,
                    page = chunk.page,
                    snippet = chunk.content.take(300),
                    score = total,
                )
            }
        }.sortedByDescending { it.score }.take(clampedK)

        Result.success(scored)
    }

    private fun countChunksForSource(fileName: String): Int {
        val dbCount = runCatching {
            val readable = db?.openHelper?.readableDatabase ?: return@runCatching null
            readable.query(
                "SELECT COUNT(*) FROM doc_chunk WHERE sourceName = ?",
                arrayOf<Any>(fileName),
            ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        }.getOrNull()
        return dbCount ?: _fallbackChunks.value.count { it.sourceName == fileName }
    }

    companion object {
        @Volatile
        private var instance: ManualVaultRepository? = null

        fun getOrCreate(context: Context, provisioningRepo: ProvisioningRepository): ManualVaultRepository {
            return instance ?: synchronized(this) {
                instance ?: run {
                    val appCtx = context.applicationContext
                    val db = runCatching { AegisDatabase.getInstance(appCtx) }.getOrNull()
                    ManualVaultRepository(appCtx, db, provisioningRepo).also { instance = it }
                }
            }
        }

        fun resetForWipe() {
            synchronized(this) { instance = null }
        }
    }
}
