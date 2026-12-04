package com.example.data

import com.example.agent.DeviceTier

data class GemmaModelSpec(
    val id: String,
    val displayName: String,
    val fileName: String,
    val downloadUrl: String,
    val expectedBytes: Long,
    val sha256: String,
    val minimumRamMb: Long,
) {
    val sizeLabel: String get() = "%.2f GB".format(java.util.Locale.US, expectedBytes / 1_073_741_824.0)
}

/** Versioned, immutable model artifacts verified against their upstream Hugging Face LFS metadata. */
object GemmaModelCatalog {
    const val VERSION = 1

    val E2B = GemmaModelSpec(
        id = "gemma4_e2b",
        displayName = "Gemma 4 E2B",
        fileName = "gemma-4-E2B-it.litertlm",
        downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/068a1bccf497c9be8c7f03c89d2be9dae44857e2/gemma-4-E2B-it.litertlm",
        expectedBytes = 2_583_082_648L,
        sha256 = "ab7838cdfc8f77e54d8ca45eadceb20452d9f01e4bfade03e5dce27911b27e42",
        minimumRamMb = 5_500L,
    )

    val E4B = GemmaModelSpec(
        id = "gemma4_e4b",
        displayName = "Gemma 4 E4B",
        fileName = "gemma-4-E4B-it.litertlm",
        downloadUrl = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/e79300008823ca2174e612d698f8795cc8a014b6/gemma-4-E4B-it.litertlm",
        expectedBytes = 3_659_530_240L,
        sha256 = "0b2a8980ce155fd97673d8e820b4d29d9c7d99b8fa6806f425d969b145bd52e0",
        minimumRamMb = 10_000L,
    )

    fun byId(id: String): GemmaModelSpec? = when (id) {
        E2B.id -> E2B
        E4B.id -> E4B
        else -> null
    }

    fun recommended(tier: DeviceTier, totalRamMb: Long, availableRamMb: Long, thermalStatus: Int): GemmaModelSpec? = when {
        !tier.llmSupported -> null
        totalRamMb >= E4B.minimumRamMb && availableRamMb >= 5_500L && thermalStatus < 2 -> E4B
        else -> E2B
    }
}
