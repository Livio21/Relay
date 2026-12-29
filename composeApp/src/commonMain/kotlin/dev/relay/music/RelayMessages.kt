package dev.relay.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.buttonText
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlinx.coroutines.delay

/** What Relay says to the listener: one line at the bottom of the page, or a question in a sheet. */
@Stable
class RelayMessages {
    internal var line by mutableStateOf<RelayLine?>(null)
        private set
    internal val questions = mutableStateListOf<RelayQuestion>()

    /** Shows [text] for a moment. With [onAction] it also offers to take the thing back. */
    fun say(text: String, long: Boolean = false, action: String = "UNDO", onAction: (() -> Unit)? = null) {
        line = RelayLine(text, action, onAction, if (onAction != null) 7_000 else if (long) 4_500 else 2_500)
    }

    /** Asks before something is done. Questions wait for each other. */
    fun ask(question: RelayQuestion) {
        questions += question
    }

    internal fun hide(shown: RelayLine) {
        if (line === shown) line = null
    }
}

internal class RelayLine(val text: String, val action: String, val onAction: (() -> Unit)?, val staysMs: Long)

/** A question with a yes and a no. With [choices], all of them start ticked and [onYes] gets the places of those left ticked. */
class RelayQuestion(
    val title: String,
    val what: String,
    val yes: String,
    val no: String = "CANCEL",
    val danger: Boolean = false,
    val choices: List<String> = emptyList(),
    val onYes: (Set<Int>) -> Unit,
)

/** Shows what [messages] has to say. A line slides in at the bottom and leaves by itself. */
@Composable
internal fun MessageLine(messages: RelayMessages, modifier: Modifier = Modifier) {
    val line = messages.line
    var last by remember { mutableStateOf(line) }
    if (line != null) last = line
    val reading = LocalAccessibilityManager.current
    LaunchedEffect(line) {
        if (line != null) {
            // People who need longer to read or reach a message can ask their device for more time.
            delay(reading?.calculateRecommendedTimeoutMillis(line.staysMs, containsText = true, containsControls = line.onAction != null) ?: line.staysMs)
            messages.hide(line)
        }
    }
    val still = rememberRelayReduceMotion() || RelayPresentation.reducedMotion
    AnimatedVisibility(
        line != null,
        modifier,
        enter = if (still) EnterTransition.None else slideInVertically { it } + fadeIn(),
        exit = if (still) ExitTransition.None else slideOutVertically { it } + fadeOut(),
    ) {
        last?.let { shown ->
            MessageBar(shown.text, shown.action, shown.onAction?.let { act -> { messages.hide(shown); act() } })
        }
    }
}

/** The look of every line: what happened, and a button when something can be done about it. */
@Composable
internal fun MessageBar(text: String, action: String, onAction: (() -> Unit)?, modifier: Modifier = Modifier) = Row(
    modifier
        .widthIn(max = 560.dp)
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .background(RelayColors.Panel)
        .border(1.dp, RelayColors.Line)
        .padding(start = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    BasicText(
        text,
        style = RelayType.Metadata.copy(color = RelayColors.Paper),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(vertical = 10.dp).padding(end = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
    onAction?.let { TransportAction(action, "${buttonText(action)}: $text", true, it, Modifier.widthIn(min = 96.dp), kind = ActionKind.QUIET) }
}

/** The question that waits for an answer, over the whole app. */
@Composable
internal fun MessageQuestion(messages: RelayMessages) {
    val question = messages.questions.firstOrNull() ?: return
    androidx.compose.runtime.key(question) {
        var ticked by remember { mutableStateOf(question.choices.indices.toSet()) }
        RelaySheet(question.title, { messages.questions.remove(question) }) { close ->
            BasicText(question.what, style = RelayType.Metadata, modifier = Modifier.padding(horizontal = 16.dp))
            question.choices.forEachIndexed { index, choice ->
                SwitchRow(choice, index in ticked, "Include $choice") { ticked = if (it) ticked + index else ticked - index }
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransportAction(question.no, question.no.lowercase(), true, close, Modifier.weight(1f), kind = ActionKind.QUIET)
                TransportAction(
                    question.yes,
                    question.yes.lowercase(),
                    question.choices.isEmpty() || ticked.isNotEmpty(),
                    { question.onYes(ticked); close() },
                    Modifier.weight(1f),
                    kind = if (question.danger) ActionKind.DELETE else ActionKind.MAIN,
                )
            }
        }
    }
}

private val Track.shownTitle: String get() = resolveEffectiveMetadata().display.title

/**
 * The same actions, but what can be put back is said with an undo in place of a question before it.
 * Where the app has no way to put something back, it is only done.
 */
internal fun RelayAppActions.withUndo(state: () -> RelayAppState, messages: RelayMessages): RelayAppActions {
    val plain = this
    return copy(
        onRemoveQueueIndex = { index ->
            val before = state().playback
            val track = before.queue.getOrNull(index)
            plain.onRemoveQueueIndex(index)
            if (track != null) messages.say("${track.shownTitle} left the queue.") {
                if (before.queue.size == 1) plain.onRestoreQueue?.invoke(before.queue, 0, 0L, false)
                else plain.onInsertInQueue(listOf(track), index)
            }
        },
        onClearQueue = {
            val before = state().playback
            val at = state().songPositionMs
            plain.onClearQueue()
            plain.onRestoreQueue?.takeIf { before.queue.isNotEmpty() }?.let { restore ->
                messages.say("The queue is empty now.") { restore(before.queue, before.currentIndex, at, before.isPlaying) }
            }
        },
        onRemovePlaylistEntry = { id, index ->
            val track = state().playlistTracks[id]?.getOrNull(index)
            plain.onRemovePlaylistEntry(id, index)
            plain.onInsertPlaylistEntry?.takeIf { track != null }?.let { insert ->
                messages.say("${track!!.shownTitle} left the playlist.") { insert(id, index, track) }
            }
        },
        onTrackFlagsChange = { songs, change ->
            val before = songs.groupBy { state().trackFlags[trackKey(it)] ?: TrackFlags() }
            plain.onTrackFlagsChange(songs, change)
            // Only what makes songs disappear is worth a line.
            val gone = before.keys.any { old -> change(old).let { (it.hidden && !old.hidden) || (it.archived && !old.archived) } }
            if (gone) {
                val hidden = before.keys.any { change(it).hidden && !it.hidden }
                messages.say("${if (hidden) "Hidden" else "Archived"}: ${songs.singleOrNull()?.shownTitle ?: trackCountLabel(songs.size)}.") {
                    before.forEach { (old, these) -> plain.onTrackFlagsChange(these) { old } }
                }
            }
        },
        onLikedChange = { songs, liked ->
            val were = songs.filter { trackKey(it) in state().favoriteTrackKeys }
            plain.onLikedChange(songs, liked)
            if (!liked && were.size > 1) messages.say("${trackCountLabel(were.size)} left your liked songs.") { plain.onLikedChange(were, true) }
        },
    )
}
