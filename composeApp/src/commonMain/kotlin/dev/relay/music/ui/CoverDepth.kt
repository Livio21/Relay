package dev.relay.music.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RenderEffect
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** The cover is looked at this small. More tells nothing more about what stands in front. */
internal const val DEPTH_SIDE = 96

/**
 * What seems to stand in front on a cover, from 0 for the back to 1 for the front, [DEPTH_SIDE] by
 * [DEPTH_SIDE]. It is a guess from the colours: what differs from the colours along the edges and
 * stands near the middle is in front. It is soft on purpose, so that a wrong guess bends the picture
 * a little and never tears it. Straight lines, such as a frame, stay where they are. Null when nothing stands out.
 */
internal fun coverDepth(argb: IntArray): FloatArray? {
    val n = DEPTH_SIDE
    require(argb.size == n * n)
    val lab = labOf(argb)
    for (plane in lab) blur(plane, 1f)
    val far = differenceFromEdges(lab)
    for (y in 0 until n) for (x in 0 until n) {
        val across = x * 2f / (n - 1) - 1f
        val up = min(y * 2f / (n - 1) - 1f, 0f)
        far[y * n + x] *= exp(-1.1f * (across * across + up * up))
    }
    val limit = bestSplit(far) * 0.85f
    var front = BooleanArray(n * n) { far[it] > limit }
    front = grown(shrunk(front, 1), 1)
    front = shrunk(grown(front, 4), 4)
    keepLargest(front)
    val count = front.count { it }
    if (count < n * n / 40) return null
    var inside = 0f
    var outside = 0f
    far.forEachIndexed { at, value -> if (front[at]) inside += value else outside += value }
    if (inside / count - outside / max(1, n * n - count) < LEAST_DIFFERENCE) return null
    val depth = FloatArray(n * n) { if (front[it]) 1f else 0f }
    blur(depth, n * 0.055f)
    val hold = straightLines(lab[0])
    for (at in depth.indices) depth[at] *= hold[at]
    blur(depth, n * 0.02f)
    val most = max(depth.max(), 0.01f)
    for (y in 0 until n) for (x in 0 until n) {
        // The edges of the cover stay in place, so nothing from outside comes in.
        val edge = min(min(x, n - 1 - x), min(y, n - 1 - y)) / (n * 0.12f)
        depth[y * n + x] = depth[y * n + x] / most * smooth(edge)
    }
    return depth
}

/** How many depths a finder gives along each side. They are finer than Relay's own guess, because their outlines are true. */
internal const val FOUND_SIDE = 256

/** Finds what stands in front better than [coverDepth] does. */
fun interface DepthFinder {
    /**
     * Takes a cover as ARGB pixels. Answers [FOUND_SIDE] by [FOUND_SIDE] depths, from 0 for the back to
     * 255 for the front, none at all for a flat cover, or null when it can't tell.
     */
    suspend fun find(argb: IntArray, width: Int, height: Int): ByteArray?
}

/** The finder to use instead of the guess, or null for the guess. */
internal val LocalDepthFinder = compositionLocalOf<DepthFinder?> { null }

/**
 * Found depths, made ready to draw. The strip along the edges, where most titles are, stays in place as
 * a whole, and so do straight lines, so that words and frames don't lean. [small] is the cover from [squared].
 */
internal fun heldDepth(found: ByteArray, small: IntArray): FloatArray {
    val n = FOUND_SIDE
    require(found.size == n * n && small.size == DEPTH_SIDE * DEPTH_SIDE)
    val light = labOf(small)[0]
    blur(light, 1f)
    val hold = straightLines(light)
    val depth = FloatArray(n * n) { at ->
        val u = ((at % n + 0.5f) * DEPTH_SIDE / n - 0.5f).coerceIn(0f, DEPTH_SIDE - 1f)
        val v = ((at / n + 0.5f) * DEPTH_SIDE / n - 0.5f).coerceIn(0f, DEPTH_SIDE - 1f)
        val left = u.toInt()
        val top = v.toInt() * DEPTH_SIDE
        val right = min(left + 1, DEPTH_SIDE - 1)
        val bottom = min(top + DEPTH_SIDE, DEPTH_SIDE * (DEPTH_SIDE - 1))
        val a = u - left
        val b = v - v.toInt()
        val held = (hold[top + left] * (1 - a) + hold[top + right] * a) * (1 - b) + (hold[bottom + left] * (1 - a) + hold[bottom + right] * a) * b
        (found[at].toInt() and 255) / 255f * held
    }
    blur(depth, n * 0.016f)
    for (y in 0 until n) for (x in 0 until n) {
        val edge = min(min(x, n - 1 - x), min(y, n - 1 - y)) / n.toFloat()
        depth[y * n + x] *= smooth((edge - 0.07f) / 0.15f)
    }
    return depth
}

/** Below this the front looks like the back, and any split is a coincidence. */
private const val LEAST_DIFFERENCE = 0.045f

private fun smooth(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** Oklab with the colours stretched, because they tell more than light and shadow do. */
private fun labOf(argb: IntArray): Array<FloatArray> {
    val lab = Array(3) { FloatArray(argb.size) }
    val linear = FloatArray(256) { (it / 255f).pow(2.2f) }
    argb.forEachIndexed { at, pixel ->
        val r = linear[pixel shr 16 and 255]
        val g = linear[pixel shr 8 and 255]
        val b = linear[pixel and 255]
        val l = cbrt(0.4122f * r + 0.5363f * g + 0.0514f * b)
        val m = cbrt(0.2119f * r + 0.6807f * g + 0.1074f * b)
        val s = cbrt(0.0883f * r + 0.2817f * g + 0.6300f * b)
        lab[0][at] = 0.2105f * l + 0.7936f * m - 0.0041f * s
        lab[1][at] = 2.2f * (1.978f * l - 2.4286f * m + 0.4506f * s)
        lab[2][at] = 2.2f * (0.0259f * l + 0.7828f * m - 0.8087f * s)
    }
    return lab
}

/** How far every spot is from the nearest of the few colours that make up the left, right and top edges. */
private fun differenceFromEdges(lab: Array<FloatArray>): FloatArray {
    val n = DEPTH_SIDE
    val rim = n / 19
    val edge = (0 until n * n).filter { val y = it / n; val x = it % n; y < rim || y < n * 4 / 5 && (x < rim || x >= n - rim) }
    val groups = 4
    val middle = Array(groups) { group -> FloatArray(3) { lab[it][edge[group * (edge.size - 1) / (groups - 1)]] } }
    fun far(at: Int, to: FloatArray): Float {
        var sum = 0f
        for (i in 0..2) { val by = lab[i][at] - to[i]; sum += by * by }
        return sum
    }
    val members = IntArray(groups)
    repeat(12) {
        val sums = Array(groups) { FloatArray(3) }
        members.fill(0)
        for (at in edge) {
            val group = (0 until groups).minBy { far(at, middle[it]) }
            members[group]++
            for (i in 0..2) sums[group][i] += lab[i][at]
        }
        for (group in 0 until groups) if (members[group] > 0) for (i in 0..2) middle[group][i] = sums[group][i] / members[group]
    }
    // A colour that only a few spots at the edge have may well belong to what stands in front.
    val back = (0 until groups).filter { members[it] > edge.size * 0.06f }
    return FloatArray(n * n) { at -> sqrt(back.minOf { far(at, middle[it]) }) }
}

/** The value that parts the numbers best into two groups (Otsu's method). */
private fun bestSplit(values: FloatArray): Float {
    val most = max(values.max(), 1e-4f)
    val bins = IntArray(64)
    for (value in values) bins[(value / most * 63.99f).toInt().coerceIn(0, 63)]++
    val total = values.size.toFloat()
    val all = bins.indices.sumOf { it.toDouble() * bins[it] }
    var below = 0f
    var sum = 0.0
    var best = 0.0
    var at = 0
    for (i in 0 until 63) {
        below += bins[i]
        sum += i.toDouble() * bins[i]
        if (below == 0f || below == total) continue
        val apart = sum / below - (all - sum) / (total - below)
        val good = below * (total - below) * apart * apart
        if (good > best) { best = good; at = i + 1 }
    }
    return at / 64f * most
}

private fun grown(on: BooleanArray, by: Int): BooleanArray {
    val n = DEPTH_SIDE
    var from = on
    repeat(by) {
        val last = from
        from = BooleanArray(n * n) { at ->
            val x = at % n
            last[at] || x > 0 && last[at - 1] || x < n - 1 && last[at + 1] || at >= n && last[at - n] || at < n * n - n && last[at + n]
        }
    }
    return from
}

private fun shrunk(on: BooleanArray, by: Int): BooleanArray {
    val off = grown(BooleanArray(on.size) { !on[it] }, by)
    return BooleanArray(on.size) { !off[it] }
}

/** Drops the parts that are much smaller than the largest one. */
private fun keepLargest(on: BooleanArray) {
    val n = DEPTH_SIDE
    val part = IntArray(on.size)
    val sizes = mutableListOf(0)
    val open = IntArray(on.size)
    for (start in on.indices) {
        if (!on[start] || part[start] != 0) continue
        val name = sizes.size
        var size = 0
        var end = 1
        open[0] = start
        part[start] = name
        while (size < end) {
            val at = open[size++]
            fun step(to: Int) { if (on[to] && part[to] == 0) { part[to] = name; open[end++] = to } }
            if (at % n > 0) step(at - 1)
            if (at % n < n - 1) step(at + 1)
            if (at >= n) step(at - n)
            if (at < n * n - n) step(at + n)
        }
        sizes += size
    }
    val least = sizes.max() / 4
    for (at in on.indices) if (on[at] && sizes[part[at]] < least) on[at] = false
}

/** 0 on long straight lines and 1 away from them, because a frame or a table that bends is what the eye sees first. */
private fun straightLines(light: FloatArray): FloatArray {
    val n = DEPTH_SIDE
    val hold = FloatArray(n * n) { 1f }
    val reach = (n * 0.10f).toInt()
    /** [along] steps along the line, [across] to its other side. */
    fun look(along: Int, across: Int) {
        for (line in 2 until n - 2) {
            var from = -1
            var gap = 0
            for (at in 0..n) {
                val spot = line * across + at * along
                val step = at < n && abs(light[spot + across] - light[spot - across]) > 0.10f
                if (step) { if (from < 0) from = at; gap = 0 } else gap++
                if (from < 0 || gap <= 1 && at < n) continue
                val to = at - gap
                if (to - from >= n * 0.4f) for (on in from..to) for (off in -reach..reach) {
                    val beside = line + off
                    if (beside !in 0 until n) continue
                    val place = beside * across + on * along
                    hold[place] = min(hold[place], smooth(abs(off) / reach.toFloat()))
                }
                from = -1
            }
        }
    }
    look(along = 1, across = n)
    look(along = n, across = 1)
    return hold
}

/** Blurs a square in place; the outermost values carry on outside. */
private fun blur(values: FloatArray, by: Float) {
    val n = sqrt(values.size.toFloat()).toInt()
    val reach = max(1, (by * 2.6f).toInt())
    val weights = FloatArray(reach + 1) { exp(-it * it / (2f * by * by)) }
    val total = weights[0] + 2f * weights.drop(1).sum()
    val line = FloatArray(n)
    fun pass(start: Int, step: Int) {
        for (i in 0 until n) line[i] = values[start + i * step]
        for (i in 0 until n) {
            var sum = line[i] * weights[0]
            for (off in 1..reach) sum += weights[off] * (line[max(0, i - off)] + line[min(n - 1, i + off)])
            values[start + i * step] = sum / total
        }
    }
    for (i in 0 until n) { pass(i * n, 1); pass(i, n) }
}

/**
 * Moves the front of a picture by the first two numbers of `v`, in cover widths. The other two are its
 * size, and `side` is that of the depth picture. Where a spot comes from depends on the depth there, so it is found in a few steps.
 */
internal const val COVER_DEPTH_SHADER = """
uniform shader cover;
uniform shader depth;
uniform float v[4];
uniform float side;
half4 main(float2 at) {
    float2 size = float2(v[2], v[3]);
    // The effect is asked for more than the cover, where nothing belongs.
    if (at.x < 0.0 || at.y < 0.0 || at.x > size.x || at.y > size.y) return half4(0.0);
    float2 from = at;
    for (int i = 0; i < 4; i++) {
        float front = depth.eval(clamp(from / size, 0.0, 1.0) * side).r;
        from = at - float2(v[0], v[1]) * size * front;
    }
    return cover.eval(clamp(from, float2(0.5), size - 0.5));
}
"""

/** Draws a layer's picture through [COVER_DEPTH_SHADER]. Null where the platform can't, which is every Android version before 13. */
internal expect fun depthEffect(depth: ImageBitmap): ((FloatArray) -> RenderEffect)?

/** Whether covers can have depth here at all. */
internal expect val depthIsDrawn: Boolean

/** A grey picture of the depths, row by row. */
internal expect fun greyPicture(argb: IntArray, side: Int): ImageBitmap
