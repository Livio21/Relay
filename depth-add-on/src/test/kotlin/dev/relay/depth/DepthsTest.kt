package dev.relay.depth

import kotlin.test.Test
import kotlin.test.assertEquals

class DepthsTest {
    @Test
    fun nearIsBrightAndFlatIsEmpty() {
        val depths = answer(FloatArray(MODEL_SIDE * MODEL_SIDE) { if (it % MODEL_SIDE < MODEL_SIDE / 2) 1f else 5f })
        assertEquals(ANSWER_SIDE * ANSWER_SIDE, depths.size)
        assertEquals(0, depths[10].toInt() and 255)
        assertEquals(255, depths[ANSWER_SIDE - 10].toInt() and 255)
        assertEquals(0, answer(FloatArray(MODEL_SIDE * MODEL_SIDE) { 3f }).size)
        assertEquals(0, answer(FloatArray(MODEL_SIDE * MODEL_SIDE) { Float.NaN }).size)
    }

    @Test
    fun theModelGetsColoursApart() {
        val input = modelInput(intArrayOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt()))
        assertEquals((1f - 0.485f) / 0.229f, input[0], 1e-4f)
        assertEquals((1f - 0.406f) / 0.225f, input[5], 1e-4f)
    }
}
