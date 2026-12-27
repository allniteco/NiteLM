package com.allniteco.nitelm.distribution

import kotlin.math.roundToLong
import org.json.JSONException
import org.json.JSONObject

internal const val STORAGE_RESERVE = 64L * 1024 * 1024
internal const val REFERENCE_SHA256 = "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517"

/** One downloadable GGUF file, pinned to an exact Hugging Face revision, size and SHA-256. */
internal data class ModelArtifact(
    val parameters: String,
    val revision: String,
    val bytes: Long,
    val sha256: String,
    val recommendedRamGiB: Int,
    /** Checked by AllNite Co. on a phone. The others are offered as untested. */
    val enabled: Boolean = false,
    val repository: String = "unsloth/Qwen3.5-$parameters-GGUF",
    /** The file's path in the repository. */
    val filename: String = "Qwen3.5-$parameters-Q4_K_M.gguf",
    val name: String = "Qwen3.5-$parameters",
    val publisher: String = "Qwen",
    val license: String = "Apache-2.0",
    val about: String = "",
) {
    /** How the weights were compressed, as its makers write it: "Q4_K_M". */
    val quant: String get() = quantIn(filename) ?: "GGUF"
    val label get() = "$name $quant"
    val brand: Brand? get() = Brand.of(name, publisher)
    val url get() = "https://huggingface.co/$repository/resolve/$revision/$filename"

    fun toJson(): String = JSONObject().put("parameters", parameters).put("revision", revision).put("bytes", bytes)
        .put("sha256", sha256).put("ram", recommendedRamGiB).put("repository", repository).put("filename", filename)
        .put("name", name).put("publisher", publisher).put("license", license).put("about", about).toString()

    companion object {
        private val hash = Regex("[0-9a-f]{64}")
        private val commit = Regex("[0-9a-f]{40}")
        private val repo = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,95}/[A-Za-z0-9][A-Za-z0-9._-]{0,95}")
        private val path = Regex("(?:[A-Za-z0-9][A-Za-z0-9._-]{0,95}/){0,2}[A-Za-z0-9][A-Za-z0-9._-]{0,200}\\.gguf", RegexOption.IGNORE_CASE)

        /** Only values that make a well-formed Hugging Face address and can be verified after the download. */
        fun valid(a: ModelArtifact) = hash.matches(a.sha256) && commit.matches(a.revision) && repo.matches(a.repository) &&
            path.matches(a.filename) && a.bytes in 1..MAX_MODEL_BYTES

        fun fromJson(text: String): ModelArtifact? = try {
            JSONObject(text).run {
                ModelArtifact(getString("parameters"), getString("revision"), getLong("bytes"), getString("sha256"), getInt("ram"),
                    repository = getString("repository"), filename = getString("filename"), name = getString("name"),
                    publisher = getString("publisher"), license = getString("license"), about = getString("about"))
            }.takeIf(::valid)
        } catch (_: JSONException) { null }
    }
}

internal const val MAX_MODEL_BYTES = 6L * 1024 * 1024 * 1024

private val quantName = Regex("""(?i)(?:^|[-._/])((?:UD-)?(?:I?Q\d(?:_[A-Z0-9]+)*|BF16|F16|F32))\.gguf$""")
internal fun quantIn(filename: String) = quantName.find(filename)?.groupValues?.get(1)?.uppercase()

/** "1.7B" or "362M". */
internal fun parameterLabel(count: Long): String {
    fun tenth(unit: Double) = ((count / unit * 10).roundToLong() / 10.0).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
    return when {
        count <= 0 -> ""
        count >= 995_000_000 -> tenth(1e9) + "B"
        count >= 995_000 -> (count / 1e6).roundToLong().toString() + "M"
        else -> (count / 1e3).roundToLong().toString() + "K"
    }
}

/** How a model file of some size gets on with a phone's memory. */
internal enum class Fit(val label: String) { Good("Runs well"), Tight("May be slow"), TooLarge("Too large for this phone") }

/** [ram] is what the phone reports, a little under what its maker advertises. The rest of the sum is NiteLM and Android. */
internal fun fit(bytes: Long, ram: Long) = when {
    ram >= (recommendedRam(bytes) - .5) * (1L shl 30) -> Fit.Good
    bytes * 1.1 + 900_000_000 <= ram * .75 -> Fit.Tight
    else -> Fit.TooLarge
}

/**
 * The version of a model to offer first on a phone with this much memory: Q4_K_M where it runs well, the best quality
 * when the model is tiny anyway, and otherwise the largest that still runs.
 */
internal fun List<ModelArtifact>.bestFor(ram: Long): ModelArtifact? {
    val plain = filter { !it.quant.endsWith("F16") && it.quant != "F32" }.ifEmpty { this }
    val good = plain.filter { fit(it.bytes, ram) == Fit.Good }
    return good.firstOrNull { it.quant.endsWith("Q8_0") && it.bytes < 450_000_000 }
        ?: good.firstOrNull { it.quant.endsWith("Q4_K_M") }
        ?: good.filter { it.bytes < 3_300_000_000 }.maxByOrNull { it.bytes }
        ?: plain.filter { fit(it.bytes, ram) == Fit.Tight }.minByOrNull { it.bytes }
        ?: plain.minByOrNull { it.bytes }
}

/** RAM that leaves room for Android beside a model file of this size. */
internal fun recommendedRam(bytes: Long) = when {
    bytes < 900_000_000 -> 4
    bytes < 1_600_000_000 -> 6
    bytes < 3_300_000_000 -> 8
    bytes < 6_500_000_000 -> 12
    else -> 16
}

internal object ModelCatalog {
    val artifacts = listOf(
        ModelArtifact("0.8B", "6ab461498e2023f6e3c1baea90a8f0fe38ab64d0",
            532_517_120, REFERENCE_SHA256, 4, enabled = true, about = "Light and quick. The best place to start."),
        ModelArtifact("2B", "f6d5376be1edb4d416d56da11e5397a961aca8ae",
            1_280_835_840, "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223", 6, enabled = true,
            about = "Balanced, for everyday conversations."),
        ModelArtifact("4B", "e87f176479d0855a907a41277aca2f8ee7a09523",
            2_740_937_888, "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4", 8, enabled = true,
            about = "More careful answers, a little slower."),
        ModelArtifact("9B", "3885219b6810b007914f3a7950a8d1b469d598a5",
            5_680_522_464, "03b74727a860a56338e042c4420bb3f04b2fec5734175f4cb9fa853daf52b7e8", 12,
            about = "For phones with a lot of memory."),
        ModelArtifact("0.6B", "50968a4468ef4233ed78cd7c3de230dd1d61a56b",
            396_705_472, "ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a", 4,
            repository = "unsloth/Qwen3-0.6B-GGUF", filename = "Qwen3-0.6B-Q4_K_M.gguf", name = "Qwen3 0.6B",
            publisher = "Qwen", license = "Apache-2.0", about = "Tiny and quick, and can think before it answers."),
        ModelArtifact("1.7B", "d7f544eead698dbd1f15126ef60b45a1e1933222",
            1_107_409_472, "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897", 6,
            repository = "unsloth/Qwen3-1.7B-GGUF", filename = "Qwen3-1.7B-Q4_K_M.gguf", name = "Qwen3 1.7B",
            publisher = "Qwen", license = "Apache-2.0", about = "Good answers for its size, with optional thinking."),
        ModelArtifact("4B", "a06e946bb6b655725eafa393f4a9745d460374c9",
            2_497_281_120, "3605803b982cb64aead44f6c1b2ae36e3acdb41d8e46c8a94c6533bc4c67e597", 8,
            repository = "unsloth/Qwen3-4B-Instruct-2507-GGUF", filename = "Qwen3-4B-Instruct-2507-Q4_K_M.gguf", name = "Qwen3 4B 2507",
            publisher = "Qwen", license = "Apache-2.0", about = "Strong all-rounder that answers straight away."),
        ModelArtifact("8B", "a6adef130ffb23ddaf1a62fec9dced968c9bc482",
            5_027_784_512, "120307ba529eb2439d6c430d94104dabd578497bc7bfe7e322b5d9933b449bd4", 12,
            repository = "unsloth/Qwen3-8B-GGUF", filename = "Qwen3-8B-Q4_K_M.gguf", name = "Qwen3 8B",
            publisher = "Qwen", license = "Apache-2.0", about = "For phones with a lot of memory."),
        ModelArtifact("0.5B", "9217f5db79a29953eb74d5343926648285ec7e67",
            491_400_032, "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db", 4,
            repository = "Qwen/Qwen2.5-0.5B-Instruct-GGUF", filename = "qwen2.5-0.5b-instruct-q4_k_m.gguf", name = "Qwen2.5 0.5B",
            publisher = "Qwen", license = "Apache-2.0", about = "Tiny and widely used."),
        ModelArtifact("1.5B", "91cad51170dc346986eccefdc2dd33a9da36ead9",
            1_117_320_736, "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e", 6,
            repository = "Qwen/Qwen2.5-1.5B-Instruct-GGUF", filename = "qwen2.5-1.5b-instruct-q4_k_m.gguf", name = "Qwen2.5 1.5B",
            publisher = "Qwen", license = "Apache-2.0", about = "A popular, dependable small model."),
        ModelArtifact("1.5B", "1af47f78b1f9b0c242fabe43f7a365d5a67f3207",
            986_048_800, "f530705d447660a4336c329981af164b471b60b974b1d808d57e8ec9fe23b239", 6,
            repository = "bartowski/Qwen2.5-Coder-1.5B-Instruct-GGUF", filename = "Qwen2.5-Coder-1.5B-Instruct-Q4_K_M.gguf", name = "Qwen2.5 Coder 1.5B",
            publisher = "Qwen", license = "Apache-2.0", about = "Writes and explains code."),
        ModelArtifact("1B", "b69aef112e9f895e6f98d7ae0949f72ff09aa401",
            807_694_368, "3f5a22426976ab26cfe84dba63c1d08391717abb1af893e10f1b2968d862dcc1", 4,
            repository = "unsloth/Llama-3.2-1B-Instruct-GGUF", filename = "Llama-3.2-1B-Instruct-Q4_K_M.gguf", name = "Llama 3.2 1B",
            publisher = "Meta", license = "Llama 3.2 Community License", about = "Light and friendly everyday chat."),
        ModelArtifact("3B", "e7d0997e49c9cb00d88b4c1a6a16aa894b0bbc31",
            2_019_377_600, "6c99cc00ae910f6a532a80022cb4bc1939094527a089c29294b841c0bd87f74d", 8,
            repository = "unsloth/Llama-3.2-3B-Instruct-GGUF", filename = "Llama-3.2-3B-Instruct-Q4_K_M.gguf", name = "Llama 3.2 3B",
            publisher = "Meta", license = "Llama 3.2 Community License", about = "Balanced writing, summaries and chat."),
        ModelArtifact("8B", "bf5b95e96dac0462e2a09145ec66cae9a3f12067",
            4_920_739_232, "7b064f5842bf9532c91456deda288a1b672397a54fa729aa665952863033557c", 12,
            repository = "bartowski/Meta-Llama-3.1-8B-Instruct-GGUF", filename = "Meta-Llama-3.1-8B-Instruct-Q4_K_M.gguf", name = "Llama 3.1 8B",
            publisher = "Meta", license = "Llama 3.1 Community License", about = "For phones with a lot of memory."),
        ModelArtifact("E2B", "0314792d7f1f7e229411f620751375812bb9faf2",
            3_106_738_272, "740185b21d22ceb83a11c3aa62ad5842ef32c70f6096d756bbee85a1e4ec34b8", 8,
            repository = "unsloth/gemma-4-E2B-it-GGUF", filename = "gemma-4-E2B-it-Q4_K_M.gguf", name = "Gemma 4 E2B",
            publisher = "Google", license = "Apache-2.0", about = "Google's newest small model, made for phones."),
        ModelArtifact("E4B", "bfc15c382204943c3a8fff0c750b94ae2364d7a3",
            4_977_171_584, "85a896a047553e842f25297ee5b031d64ff30147d9c4af17b1e4b394cd1fab87", 12,
            repository = "unsloth/gemma-4-E4B-it-GGUF", filename = "gemma-4-E4B-it-Q4_K_M.gguf", name = "Gemma 4 E4B",
            publisher = "Google", license = "Apache-2.0", about = "A larger, more capable Gemma 4."),
        ModelArtifact("270M", "c90975dbd40c0c7b275fefaae758c3415c906238",
            253_115_424, "b1baabd6b729e4041822220d3e648e00d99cac5df86b10dffb77bcccf0688e39", 4,
            repository = "unsloth/gemma-3-270m-it-GGUF", filename = "gemma-3-270m-it-Q4_K_M.gguf", name = "Gemma 3 270M",
            publisher = "Google", license = "Gemma Terms of Use", about = "Very small. Best for short, simple tasks."),
        ModelArtifact("1B", "f0b45be0aac41bd6a100a4b5734cad5f67255bfb",
            806_058_272, "8270790f3ab69fdfe860b7b64008d9a19986d8df7e407bb018184caa08798ebd", 4,
            repository = "unsloth/gemma-3-1b-it-GGUF", filename = "gemma-3-1b-it-Q4_K_M.gguf", name = "Gemma 3 1B",
            publisher = "Google", license = "Gemma Terms of Use", about = "Quick chat in many languages."),
        ModelArtifact("4B", "5a3566e716d80f709ed7b79817eaf7733d2a1fce",
            2_489_894_016, "04a43a22e8d2003deda5acc262f68ec1005fa76c735a9962a8c77042a74a7d19", 8,
            repository = "unsloth/gemma-3-4b-it-GGUF", filename = "gemma-3-4b-it-Q4_K_M.gguf", name = "Gemma 3 4B",
            publisher = "Google", license = "Gemma Terms of Use", about = "Careful writing in many languages."),
        ModelArtifact("3.8B", "78eb92a46fc37e6b524df991ed9aca9bc6aa7b80",
            2_491_874_272, "88c00229914083cd112853aab84ed51b87bdf6b9ce42f532d8c85c7c63b1730a", 8,
            repository = "unsloth/Phi-4-mini-instruct-GGUF", filename = "Phi-4-mini-instruct-Q4_K_M.gguf", name = "Phi-4 mini",
            publisher = "Microsoft", license = "MIT", about = "Good at maths, logic and code."),
        ModelArtifact("3B", "7564922f37fa5bbb62b87f09a55c12f1f91d7a6a",
            2_146_497_824, "fd46fc371ff0509bfa8657ac956b7de8534d7d9baaa4947975c0648c3aa397f4", 8,
            repository = "unsloth/Ministral-3-3B-Instruct-2512-GGUF", filename = "Ministral-3-3B-Instruct-2512-Q4_K_M.gguf", name = "Ministral 3 3B",
            publisher = "Mistral AI", license = "Apache-2.0", about = "Mistral's small model for devices."),
        ModelArtifact("8B", "3731507ec3e867db16d620f73e14d689125758f4",
            5_198_386_720, "5dbc3647eb563b9f8d3c70ec3d906cce84b86bb35c5e0b8a36e7df3937ab7174", 12,
            repository = "unsloth/Ministral-3-8B-Instruct-2512-GGUF", filename = "Ministral-3-8B-Instruct-2512-Q4_K_M.gguf", name = "Ministral 3 8B",
            publisher = "Mistral AI", license = "Apache-2.0", about = "For phones with a lot of memory."),
        ModelArtifact("7B", "61fd4167fff3ab01ee1cfe0da183fa27a944db48",
            4_372_812_000, "1270d22c0fbb3d092fb725d4d96c457b7b687a5f5a715abe1e818da303e562b6", 12,
            repository = "bartowski/Mistral-7B-Instruct-v0.3-GGUF", filename = "Mistral-7B-Instruct-v0.3-Q4_K_M.gguf", name = "Mistral 7B v0.3",
            publisher = "Mistral AI", license = "Apache-2.0", about = "A well-known classic. Needs a lot of memory."),
        ModelArtifact("1.5B", "3cb4d15544a2a5e07439592b9a0965b6445fbd34",
            1_117_321_312, "f3bdf9cf31dee4b57ae4e455a1cb0d01b5c2c1b50d72d3112141c195506c2840", 6,
            repository = "unsloth/DeepSeek-R1-Distill-Qwen-1.5B-GGUF", filename = "DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf", name = "DeepSeek R1 1.5B",
            publisher = "DeepSeek", license = "MIT", about = "Always thinks first. Suits maths and puzzles."),
        ModelArtifact("8B", "eb48357c179d34dbf515983f798dfb8752a0f261",
            5_027_785_216, "a86349a4180c4e6bb43f874c29c404fa2be3f90b15509bd6d86f697dba724ec1", 12,
            repository = "unsloth/DeepSeek-R1-0528-Qwen3-8B-GGUF", filename = "DeepSeek-R1-0528-Qwen3-8B-Q4_K_M.gguf", name = "DeepSeek R1 8B",
            publisher = "DeepSeek", license = "MIT", about = "Always thinks first. Needs a lot of memory."),
        ModelArtifact("135M", "9e6855bc4be717fca1ef21360a1db4b29d5c559a",
            105_454_144, "ed5fa30c487b282ec156c29062f1222e5c20875a944ac98289dbd242e947f747", 4,
            repository = "unsloth/SmolLM2-135M-Instruct-GGUF", filename = "SmolLM2-135M-Instruct-Q4_K_M.gguf", name = "SmolLM2 135M",
            publisher = "Hugging Face", license = "Apache-2.0", about = "The smallest here. For very basic phones."),
        ModelArtifact("360M", "7be6f65f1db715fe5dc5a4634c0d459b4eed42ec",
            270_590_880, "2fa3f013dcdd7b99f9b237717fa0b12d75bbb89984cc1274be1471a465bac9c2", 4,
            repository = "bartowski/SmolLM2-360M-Instruct-GGUF", filename = "SmolLM2-360M-Instruct-Q4_K_M.gguf", name = "SmolLM2 360M",
            publisher = "Hugging Face", license = "Apache-2.0", about = "Tiny, for older phones."),
        ModelArtifact("1.7B", "1f03464768bfcc0319fc50da8ff5fb20b6417ba2",
            1_055_609_824, "77665ea4815999596525c636fbeb56ba8b080b46ae85efef4f0d986a139834d7", 6,
            repository = "bartowski/SmolLM2-1.7B-Instruct-GGUF", filename = "SmolLM2-1.7B-Instruct-Q4_K_M.gguf", name = "SmolLM2 1.7B",
            publisher = "Hugging Face", license = "Apache-2.0", about = "Light writing and rewriting."),
        ModelArtifact("3B", "a7bc17204c8a326d6bd6e466e076959eddae2025",
            1_915_306_528, "4de907d2d388a5508fb7cb443a06effe14cce3518b0a78d3bdd9e74d9edce989", 8,
            repository = "unsloth/SmolLM3-3B-GGUF", filename = "SmolLM3-3B-Q4_K_M.gguf", name = "SmolLM3 3B",
            publisher = "Hugging Face", license = "Apache-2.0", about = "Fully open model with optional thinking."),
        ModelArtifact("1B", "638f3dd95f5183fadecdc7b57064b5f7eb6f8b87",
            1_023_645_440, "22ec0f9cc99a90185312de3c882c84e7bd6789bdd050389844380a01a831d7f1", 6,
            repository = "ibm-granite/granite-4.0-1b-GGUF", filename = "granite-4.0-1b-Q4_K_M.gguf", name = "Granite 4.0 1B",
            publisher = "IBM", license = "Apache-2.0", about = "Follows instructions closely."),
        ModelArtifact("3B", "c40945d71cd90f249a56985e8155551a9188dc30",
            2_244_011_552, "e0406663965846ae22a403456eb826ccce5f450840491f71952f18a7cb78e7d5", 8,
            repository = "ibm-granite/granite-4.2-3b-GGUF", filename = "granite-4.2-3b-Q4_K_M.gguf", name = "Granite 4.2 3B",
            publisher = "IBM", license = "Apache-2.0", about = "Suits summaries and business writing."),
        ModelArtifact("8B", "40810e10af3567962da08f06a982d795f4238bd5",
            5_347_917_952, "16a9369d0805f80b7377d25d87f937a90c05dc04ad79173a52001e42c9aab311", 12,
            repository = "ibm-granite/granite-4.2-8b-GGUF", filename = "granite-4.2-8b-Q4_K_M.gguf", name = "Granite 4.2 8B",
            publisher = "IBM", license = "Apache-2.0", about = "For phones with a lot of memory."),
        ModelArtifact("350M", "657e078c94084481950a2d555a941481f715536b",
            229_312_224, "7e6f72643caafc9a68256686638c4d7916f2cec76d1df478d4c3ddcd95a6aed4", 4,
            repository = "LiquidAI/LFM2.5-350M-GGUF", filename = "LFM2.5-350M-Q4_K_M.gguf", name = "LFM2.5 350M",
            publisher = "Liquid AI", license = "LFM Open License v1.0", about = "Very fast on phone processors."),
        ModelArtifact("1.2B", "8ed288026e23958ad9dfa92d53ed773a8eee7125",
            730_895_168, "b1b3de114215d9507409a662a501a631095a479a419584e8a2ded6304b19b4f5", 4,
            repository = "LiquidAI/LFM2.5-1.2B-Instruct-GGUF", filename = "LFM2.5-1.2B-Instruct-Q4_K_M.gguf", name = "LFM2.5 1.2B",
            publisher = "Liquid AI", license = "LFM Open License v1.0", about = "Fast and capable for its size."),
        ModelArtifact("1.7B", "cd0c74c575b5c416f3011b5b4c298077f26ca8c2",
            1_099_627_808, "3793e1e6e2266919d6e015287221b41100175a98eddaba92e111aed3b05c93c4", 6,
            repository = "LiquidAI/LFM3-1.7B-GGUF", filename = "LFM3-1.7B-Q4_K_M.gguf", name = "LFM3 1.7B",
            publisher = "Liquid AI", license = "LFM Open License v1.0", about = "Liquid AI's newest small model."),
        ModelArtifact("9B", "abdd624b12ebf020b767fff532ff44fe552b28c3",
            5_780_090_816, "70c112196e0b7023803c9762752e46d29e612a92c83f995bc3ba1ceb07e8fab6", 12,
            repository = "ornith-ai/Ornith-1.5-9B-GGUF", filename = "Ornith-1.5-9B-Q4_K_M.gguf", name = "Ornith 1.5 9B",
            publisher = "Ornith AI", license = "MIT", about = "Very popular. For phones with a lot of memory."),
        ModelArtifact("1.1B", "52e7645ba7c309695bec7ac98f4f005b139cf465",
            668_788_096, "9fecc3b3cd76bba89d504f29b616eedf7da85b96540e490ca5824d3f7d2776a0", 4,
            repository = "TheBloke/TinyLlama-1.1B-Chat-v1.0-GGUF", filename = "tinyllama-1.1b-chat-v1.0.Q4_K_M.gguf", name = "TinyLlama 1.1B",
            publisher = "TinyLlama", license = "Apache-2.0", about = "An early small chat model."),
    )
    /** What lets a model see pictures, by that model's SHA-256: a second file. In 8 bits, as phones read a picture at least twice as fast with it as with F16. */
    val eyes: Map<String, ModelArtifact> = listOf(
        artifacts[0].copy(repository = "ggml-org/Qwen3.5-0.8B-GGUF", revision = "1c0b5292de5ccd62235595d1557c0d70d46c3d9d", filename = "mmproj-Qwen3.5-0.8B-Q8_0.gguf",
            bytes = 115_923_616, sha256 = "6c956be1be0cedf25f0c0452c0ec3d084608a5207ffca064f28ced88ace4d84d"),
        artifacts[1].copy(repository = "mradermacher/Qwen3.5-2B-GGUF", revision = "064259e76b8b1f0ab1b0f5d948f58cf911507933", filename = "Qwen3.5-2B.mmproj-Q8_0.gguf",
            bytes = 364_664_384, sha256 = "526dbf85f350baf3a5107b1f14e629e94571c7cbab4277476fbdaaa8c4a31a64"),
        artifacts[2].copy(repository = "ggml-org/Qwen3.5-4B-GGUF", revision = "8d43d974efc48399cb58957ad49c8b26bf5a109c", filename = "mmproj-Qwen3.5-4B-Q8_0.gguf",
            bytes = 366_894_560, sha256 = "5a5ba634d46f9888599963bfc52194eadf099e1efdbee46d71957d911cf62654"),
    ).mapIndexed { i, part -> artifacts[i].sha256 to part.copy(name = "Picture reading for ${part.name}", about = "") }.toMap()
    val reference get() = artifacts.first()
    /** The makers above, in that order. */
    val brands = artifacts.mapNotNull { it.brand }.distinct()

    fun filter(query: String): List<ModelArtifact> = query.trim().split(' ').filter { it.isNotEmpty() }.let { words ->
        artifacts.filter { a -> words.all { word -> listOf(a.name, a.publisher, a.about, a.license).any { it.contains(word, true) } } }
    }
}
