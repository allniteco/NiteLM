package com.allniteco.nitelm.distribution

internal const val STORAGE_RESERVE = 64L * 1024 * 1024
internal const val REFERENCE_SHA256 = "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517"

internal data class ModelArtifact(
    val parameters: String,
    val revision: String,
    val bytes: Long,
    val sha256: String,
    val recommendedRamGiB: Int,
    val enabled: Boolean = false,
) {
    val filename get() = "Qwen3.5-$parameters-Q4_K_M.gguf"
    val label get() = "Qwen3.5 $parameters Q4_K_M"
    val url get() = "https://huggingface.co/unsloth/Qwen3.5-$parameters-GGUF/resolve/$revision/$filename"
    val license get() = "Apache-2.0"
}

internal object ModelCatalog {
    val artifacts = listOf(
        ModelArtifact("0.8B", "6ab461498e2023f6e3c1baea90a8f0fe38ab64d0",
            532_517_120, REFERENCE_SHA256, 4, enabled = true),
        ModelArtifact("2B", "f6d5376be1edb4d416d56da11e5397a961aca8ae",
            1_280_835_840, "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223", 6, enabled = true),
        ModelArtifact("4B", "e87f176479d0855a907a41277aca2f8ee7a09523",
            2_740_937_888, "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4", 8, enabled = true),
        ModelArtifact("9B", "3885219b6810b007914f3a7950a8d1b469d598a5",
            5_680_522_464, "03b74727a860a56338e042c4420bb3f04b2fec5734175f4cb9fa853daf52b7e8", 12),
    )
    val reference get() = artifacts.first()
}
