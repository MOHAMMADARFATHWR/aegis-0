package com.example.data

import android.content.Context
import android.net.Uri
import com.example.agent.DeviceTier
import com.example.ui.state.AssetCheckStatus
import com.example.ui.state.ProvisioningAssetItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

class ProvisioningRepository(private val context: Context) {

    suspend fun verifyCatalogModelForInference(file: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val spec = listOf(GemmaModelCatalog.E2B, GemmaModelCatalog.E4B).firstOrNull { it.fileName == file.name }
                ?: error("This model is not in the pinned AEGIS catalog.")
            require(file.isFile && file.length() == spec.expectedBytes) { "Model file size does not match the pinned catalog." }
            require(file.inputStream().use { input ->
                val header = ByteArray(8)
                input.read(header) == header.size && String(header, Charsets.US_ASCII) == "LITERTLM"
            }) { "Model file is not a LiteRT-LM bundle." }
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(1024 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            require(actualHash.equals(spec.sha256, ignoreCase = true)) { "Model SHA-256 does not match the pinned catalog." }
        }
    }

    fun baseAssetDir(): File {
        return runCatching { context.getExternalFilesDir(null) ?: context.filesDir }
            .getOrElse { File(System.getProperty("java.io.tmpdir") ?: "/tmp", "aegis_test_assets") }
    }

    fun recommendedModelFileName(tier: DeviceTier): String {
        return when (tier) {
            DeviceTier.TIER_A_8GB_PLUS -> "gemma-4-E4B-it.litertlm"
            DeviceTier.TIER_B_6GB, DeviceTier.TIER_C_SUB_6GB -> "gemma-4-E2B-it.litertlm"
        }
    }

    fun modelDirectory(): File {
        val parent = runCatching { context.filesDir }.getOrNull() ?: baseAssetDir()
        return File(parent, "models").apply { mkdirs() }
    }

    fun resolveModelFile(tier: DeviceTier): File {
        val modelsDir = modelDirectory()
        val preferred = File(modelsDir, recommendedModelFileName(tier))
        if (preferred.exists()) return preferred
        val fallback = File(modelsDir, "gemma-4-E2B-it.litertlm")
        return if (fallback.exists()) fallback else preferred
    }

    suspend fun scanAssets(
        tier: DeviceTier,
        cachedHashes: Map<String, String> = emptyMap(),
    ): List<ProvisioningAssetItem> = withContext(Dispatchers.IO) {
        val base = baseAssetDir()
        val pkg = runCatching { context.packageName }.getOrDefault("com.aistudio.aegis0.k9xmqt")
        val adbBase = "/sdcard/Android/data/$pkg/files"

        val modelFile = resolveModelFile(tier)
        val modelFileName = modelFile.name
        val actualModelRel = "models/${modelFile.name}"
        val catalogModel = when (modelFile.name) {
            GemmaModelCatalog.E2B.fileName -> GemmaModelCatalog.E2B
            GemmaModelCatalog.E4B.fileName -> GemmaModelCatalog.E4B
            else -> null
        }
        val verifiedModelHash = cachedHashes[ASSET_LLM_MODEL] ?: runCatching {
            val marker = File(modelDirectory(), "${modelFile.name}.verified")
            catalogModel?.takeIf { marker.readText() == "${GemmaModelCatalog.VERSION}:${it.sha256}" }?.sha256
        }.getOrNull()

        val mapRel = "maps/region.pmtiles"
        val mapFile = File(base, mapRel)

        val intelRel = "intel/aegis_intel.db"
        val intelFile = File(base, intelRel)

        val manualsDir = File(base, "manuals")
        val manualFiles = manualsDir.listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".pdf", true) || it.name.endsWith(".zim", true) || it.name.endsWith(".txt", true)) }
            .orEmpty()
        val firstManual = manualFiles.firstOrNull()

        listOf(
            buildItem(
                id = ASSET_LLM_MODEL,
                title = "Gemma 4 Model ($modelFileName)",
                relativePath = actualModelRel,
                file = modelFile,
                adbPushCommand = "Use the in-app download or Pick File for a local .litertlm model",
                requiredForAiOnly = true,
                minValidBytes = 64L * 1024L * 1024L,
                cachedHash = verifiedModelHash,
            ),
            buildItem(
                id = ASSET_PMTILES_MAP,
                title = "Offline Vector Map (PMTiles)",
                relativePath = mapRel,
                file = mapFile,
                adbPushCommand = "adb push region.pmtiles $adbBase/$mapRel",
                requiredForAiOnly = false,
                minValidBytes = 1024L,
                cachedHash = cachedHashes[ASSET_PMTILES_MAP],
            ),
            buildItem(
                id = ASSET_INTEL_DB,
                title = "POI R-Tree + OUI / Cell DB",
                relativePath = intelRel,
                file = intelFile,
                adbPushCommand = "adb push aegis_intel.db $adbBase/$intelRel",
                requiredForAiOnly = false,
                minValidBytes = 4096L,
                cachedHash = cachedHashes[ASSET_INTEL_DB],
            ),
            ProvisioningAssetItem(
                id = ASSET_MANUALS,
                title = if (manualFiles.isEmpty()) {
                    "Survival Manuals (PDF / ZIM)"
                } else {
                    "Survival Manuals (${manualFiles.size} file${if (manualFiles.size == 1) "" else "s"})"
                },
                relativePath = "manuals/",
                absolutePath = manualsDir.absolutePath,
                adbPushCommand = "adb push FM21-76.pdf $adbBase/manuals/",
                requiredForAiOnly = false,
                status = if (manualFiles.isNotEmpty()) AssetCheckStatus.PRESENT_UNVERIFIED else AssetCheckStatus.MISSING,
                actualBytes = manualFiles.sumOf { it.length() },
                computedSha256 = firstManual?.let { cachedHashes[ASSET_MANUALS] },
            ),
        )
    }

    private fun buildItem(
        id: String,
        title: String,
        relativePath: String,
        file: File,
        adbPushCommand: String,
        requiredForAiOnly: Boolean,
        minValidBytes: Long,
        cachedHash: String?,
    ): ProvisioningAssetItem {
        val exists = file.exists() && file.isFile
        val bytes = if (exists) file.length() else 0L
        val status = when {
            !exists -> AssetCheckStatus.MISSING
            bytes < minValidBytes -> AssetCheckStatus.SIZE_INVALID
            cachedHash != null -> AssetCheckStatus.PRESENT_VERIFIED
            else -> AssetCheckStatus.PRESENT_UNVERIFIED
        }
        return ProvisioningAssetItem(
            id = id,
            title = title,
            relativePath = relativePath,
            absolutePath = file.absolutePath,
            adbPushCommand = adbPushCommand,
            requiredForAiOnly = requiredForAiOnly,
            status = status,
            actualBytes = bytes,
            computedSha256 = cachedHash,
        )
    }

    suspend fun computeSha256(assetId: String, tier: DeviceTier): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = targetFileForAsset(assetId, tier)
            require(file != null && file.exists() && file.isFile) { "Asset file not found" }
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            file.inputStream().use { input ->
                var read = input.read(buffer)
                while (read != -1) {
                    digest.update(buffer, 0, read)
                    read = input.read(buffer)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    }

    suspend fun importFromUri(
        assetId: String,
        uri: Uri,
        tier: DeviceTier,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val destination = targetFileForAsset(assetId, tier)
                ?: error("Unknown asset ID: $assetId")
            destination.parentFile?.mkdirs()
            val tempFile = File(destination.parentFile, "${destination.name}.part")
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: error("Unable to open selected document")
            if (destination.exists()) {
                destination.delete()
            }
            check(tempFile.renameTo(destination)) { "Failed to finalize imported file" }
            destination
        }
    }

    private fun targetFileForAsset(assetId: String, tier: DeviceTier): File? {
        val base = baseAssetDir()
        return when (assetId) {
            ASSET_LLM_MODEL -> File(modelDirectory(), recommendedModelFileName(tier))
            ASSET_PMTILES_MAP -> File(base, "maps/region.pmtiles")
            ASSET_INTEL_DB -> File(base, "intel/aegis_intel.db")
            ASSET_MANUALS -> {
                val dir = File(base, "manuals")
                dir.listFiles()?.firstOrNull { it.isFile } ?: File(dir, "manual_imported.pdf")
            }
            else -> null
        }
    }

    companion object {
        const val ASSET_LLM_MODEL = "llm_model"
        const val ASSET_PMTILES_MAP = "pmtiles_map"
        const val ASSET_INTEL_DB = "intel_db"
        const val ASSET_MANUALS = "manuals"
    }
}
