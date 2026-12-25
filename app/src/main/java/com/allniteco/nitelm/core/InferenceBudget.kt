package com.allniteco.nitelm.core

internal data class InferenceBudget(val context: Int, val output: Int, val threads: Int, val keepContext: Boolean)

internal data class InferenceHardware(
    val availableBytes: Long,
    val totalBytes: Long,
    val cores: Int,
    val lowMemory: Boolean,
    val lowRamDevice: Boolean,
    val powerSaver: Boolean,
    val warm: Boolean,
) {
    fun budget(requestedContext: Int, requestedOutput: Int, requestedThreads: Int, loadingBytes: Long = 0): InferenceBudget {
        val contextBlocks = (availableBytes - loadingBytes - BASE_RESERVE).coerceAtLeast(0) / CONTEXT_BLOCK_BYTES
        if (lowMemory || contextBlocks == 0L) throw InferenceRestricted(RuntimeState.ResourceLimited)
        val memoryBudget = contextBlocks.coerceAtMost(16).toInt() * CONTEXT_BLOCK_TOKENS
        val deviceBudget = when {
            lowRamDevice || totalBytes < 4 * GIB -> 2048
            totalBytes < 6 * GIB -> 4096
            else -> 8192
        }
        val context = minOf(requestedContext, memoryBudget, deviceBudget)
        val promptReserve = if (context < requestedContext) 128 else 1
        val output = minOf(requestedOutput, if (deviceBudget == 2048) 512 else 2048, context - promptReserve)
        val threadCap = if (powerSaver || warm || lowRamDevice) 2 else 4
        val threads = requestedThreads.coerceIn(1, minOf(threadCap, cores.coerceAtLeast(1)))
        // A kept context holds roughly 50-200 MB between turns and saves re-reading the whole conversation each turn.
        val keepContext = !lowRamDevice && !powerSaver && !warm && totalBytes >= 6 * GIB &&
            availableBytes >= GIB && context <= 4096
        return InferenceBudget(context, output, threads, keepContext)
    }

    private companion object {
        const val GIB = 1L shl 30
        const val BASE_RESERVE = 256L shl 20
        const val CONTEXT_BLOCK_BYTES = 64L shl 20
        const val CONTEXT_BLOCK_TOKENS = 512
    }
}
