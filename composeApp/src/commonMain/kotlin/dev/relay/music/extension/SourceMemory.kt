package dev.relay.music.extension

import dev.relay.music.settings.AudioQuality

/** One thing asked of one extension. [pages] says how far each of its sources was when more was wanted. */
data class SourceQuestion(
    val extensionId: String,
    val version: String,
    val request: SourceBrowseRequest,
    val pages: Map<String, Int>,
    val settings: Map<String, String>,
    val quality: AudioQuality,
)

/**
 * What the sources answered in the last ten minutes, and which of them said they are asked too
 * often. Only in memory: an answer can hold addresses of streams, which are never written down.
 */
class SourceMemory<T : Any>(private val now: () -> Long) {
    private val answers = LinkedHashMap<SourceQuestion, Pair<Long, T>>()
    private val pauses = mutableMapOf<String, Long>()

    fun answerTo(question: SourceQuestion): T? = answers[question]?.takeIf { (at, _) -> now() - at < KEPT_MS }?.second

    fun keep(question: SourceQuestion, answer: T) {
        answers.remove(question)
        answers[question] = now() to answer
        while (answers.size > MOST_ANSWERS) answers.remove(answers.keys.first())
    }

    /** For when someone signs in or out, which can change what a source has. A pause goes on. */
    fun forget(extensionId: String) {
        answers.keys.filter { it.extensionId == extensionId }.forEach(answers::remove)
    }

    fun pause(extensionId: String, forMs: Long) {
        pauses[extensionId] = now() + forMs
    }

    /** How long to leave a source alone, or null when it can be asked. */
    fun pauseLeft(extensionId: String): Long? = pauses[extensionId]?.minus(now())?.takeIf { it > 0 }

    private companion object {
        const val KEPT_MS = 10 * 60_000L
        const val MOST_ANSWERS = 100
    }
}

/**
 * How long a source wants to be left alone, read from the reason it gave, or null when it didn't
 * say it is asked too often. Sources hand over words only, so one that names no time gets a minute.
 */
fun askedToWaitMs(reason: String?): Long? {
    if (reason == null || !TOO_MANY.containsMatchIn(reason)) return null
    val (number, unit) = WAIT.find(reason)?.destructured ?: return MINUTE_MS
    val each = when (unit.lowercase()) {
        "second" -> 1_000L
        "minute" -> MINUTE_MS
        else -> 60 * MINUTE_MS
    }
    return ((number.toLongOrNull() ?: 1L).coerceIn(1L, DAY_MS) * each).coerceAtMost(DAY_MS)
}

/** Said in place of asking, while a source is left alone. */
fun pauseMessage(name: String, leftMs: Long): String {
    val seconds = (leftMs + 999) / 1_000
    val (count, unit) = if (seconds < 60) seconds to "second" else (seconds + 59) / 60 to "minute"
    return "$name got too many requests. Relay can ask it again in $count $unit${if (count == 1L) "" else "s"}."
}

private val TOO_MANY = Regex("""HTTP 429|rate.?limit|too many requests|suspected abuse""", RegexOption.IGNORE_CASE)
private val WAIT = Regex("""(\d+) ?(second|minute|hour)""", RegexOption.IGNORE_CASE)
private const val MINUTE_MS = 60_000L
private const val DAY_MS = 24 * 60 * MINUTE_MS
