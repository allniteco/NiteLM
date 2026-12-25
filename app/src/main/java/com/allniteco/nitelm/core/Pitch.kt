package com.allniteco.nitelm.core

/**
 * Voice pitch by YIN (de Cheveigné and Kawahara, 2002) over one short frame. It costs about (rate / [MIN_HZ])² multiply-adds,
 * roughly 50 k for a 32 ms microphone frame, so it runs on the audio threads without a measurable cost.
 */
internal object Pitch {
    const val MIN_HZ = 70f
    const val MAX_HZ = 450f
    /** YIN's dip threshold: below it a lag counts as a period. Higher accepts breathier voices but more octave errors. */
    private const val THRESHOLD = .15f

    /** The fundamental of `x[offset until offset + length]` in Hz, or 0 when the frame is silent or not voiced. */
    fun estimate(x: FloatArray, offset: Int, length: Int, rate: Int): Float {
        val tauMin = (rate / MAX_HZ).toInt()
        val tauMax = (rate / MIN_HZ).toInt()
        val w = length - tauMax
        if (w < tauMax / 2 || tauMin < 2) return 0f
        // Difference function, then its cumulative-mean normalisation (d'(0) = 1).
        val d = FloatArray(tauMax + 1)
        for (tau in 1..tauMax) {
            var s = 0f
            for (j in offset until offset + w) { val v = x[j] - x[j + tau]; s += v * v }
            d[tau] = s
        }
        d[0] = 1f
        var running = 0f
        for (tau in 1..tauMax) { running += d[tau]; d[tau] = if (running > 0f) d[tau] * tau / running else 1f }
        // The first dip under the threshold, followed to its bottom.
        var tau = tauMin
        while (tau <= tauMax && d[tau] >= THRESHOLD) tau++
        if (tau > tauMax) return 0f
        while (tau < tauMax && d[tau + 1] < d[tau]) tau++
        // Parabolic interpolation between neighbouring lags, for sub-sample accuracy.
        val period = if (tau < tauMax) {
            val a = d[tau - 1]; val b = d[tau]; val c = d[tau + 1]
            val den = a + c - 2f * b
            if (den != 0f) tau + (a - c) / (2f * den) else tau.toFloat()
        } else tau.toFloat()
        return rate / period
    }
}
