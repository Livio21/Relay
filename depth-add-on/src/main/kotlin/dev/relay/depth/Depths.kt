package dev.relay.depth

/** The size that Depth Anything works on. */
internal const val MODEL_SIDE = 518

/** What Relay gets back. */
internal const val ANSWER_SIDE = 256

private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
private val SPREAD = floatArrayOf(0.229f, 0.224f, 0.225f)

/** What the model takes in: all red values, then green, then blue. */
internal fun modelInput(argb: IntArray): FloatArray {
    val n = argb.size
    val input = FloatArray(n * 3)
    for (at in 0 until n) for (i in 0..2) input[i * n + at] = ((argb[at] shr (16 - 8 * i) and 255) / 255f - MEAN[i]) / SPREAD[i]
    return input
}

/** The model's numbers, where bigger is nearer, as bytes from 0 for the back to 255 for the front. Empty when the cover is as good as flat. */
internal fun answer(raw: FloatArray): ByteArray {
    val small = FloatArray(ANSWER_SIDE * ANSWER_SIDE) { at ->
        val x = ((at % ANSWER_SIDE + 0.5f) * MODEL_SIDE / ANSWER_SIDE - 0.5f).coerceIn(0f, MODEL_SIDE - 1.001f)
        val y = ((at / ANSWER_SIDE + 0.5f) * MODEL_SIDE / ANSWER_SIDE - 0.5f).coerceIn(0f, MODEL_SIDE - 1.001f)
        val spot = y.toInt() * MODEL_SIDE + x.toInt()
        val a = x - x.toInt()
        val b = y - y.toInt()
        (raw[spot] * (1 - a) + raw[spot + 1] * a) * (1 - b) + (raw[spot + MODEL_SIDE] * (1 - a) + raw[spot + MODEL_SIDE + 1] * a) * b
    }
    // A few stray numbers at either end don't decide where the back and the front are.
    val sorted = small.sortedArray()
    val back = sorted[sorted.size / 50]
    val front = sorted[sorted.size - 1 - sorted.size / 100]
    if (!(front - back >= 1e-3f)) return ByteArray(0)
    return ByteArray(small.size) { ((small[it] - back) / (front - back) * 255f).toInt().coerceIn(0, 255).toByte() }
}
