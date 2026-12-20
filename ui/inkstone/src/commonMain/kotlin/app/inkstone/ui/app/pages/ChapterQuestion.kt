package app.inkstone.ui.app.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkRow
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.feature.series.DuplicateChoice
import moe.boundless.feature.series.DuplicatePrompt

/**
 * Asks which chapter to open when a saved place no longer matches one: the source renamed its chapters, or several share a
 * name. The closest one is marked and scrolled to.
 */
@Composable
internal fun ChapterQuestion(
    question: ChapterChoices?,
    onChoose: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Ink.colors
    QuestionSheet(question, onDismiss) { q ->
        Column(Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 14.dp)) {
            InkKicker(q.seriesTitle)
            Spacer(Modifier.size(6.dp))
            BasicText("Which chapter?", style = InkText.title())
            Spacer(Modifier.size(6.dp))
            BasicText(
                if (q.ambiguous) {
                    "More than one chapter is called \u201c${q.savedLabel}\u201d. Pick the one you were reading."
                } else {
                    "The source no longer lists \u201c${q.savedLabel}\u201d. Pick where to carry on."
                },
                style = InkText.small(),
            )
        }
        val list = rememberLazyListState()
        val near = q.choices.indexOfFirst { it.chapterId == q.highlightChapterId }
        LaunchedEffect(q) { if (near > 2) list.scrollToItem(near - 2) }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp), state = list) {
            items(q.choices, key = { it.chapterId }) { choice ->
                val closest = choice.chapterId == q.highlightChapterId
                InkRow(
                    choice.title,
                    subtitle = if (closest) "Closest to where you were" else null,
                    onClick = { onChoose(choice.chapterId) },
                    leading =
                        if (closest) {
                            { Box(Modifier.size(7.dp).clip(CircleShape).background(c.seal)) }
                        } else {
                            null
                        },
                )
            }
        }
        InkButton(
            "Not now",
            onDismiss,
            Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter).padding(top = 12.dp),
            kind = InkButtonKind.Ghost,
        )
    }
}

/**
 * Asks what to do with a title already saved from another source: link this source to the saved one (one entry, two places to
 * read it), add it as a title of its own, or leave it.
 */
@Composable
internal fun DuplicateQuestion(
    question: DuplicatePrompt?,
    onChoose: (DuplicateChoice) -> Unit,
) {
    QuestionSheet(question, { onChoose(DuplicateChoice.Cancel) }) { q ->
        Column(Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 14.dp)) {
            InkKicker(q.title)
            Spacer(Modifier.size(6.dp))
            BasicText("Already in your library", style = InkText.title())
            Spacer(Modifier.size(6.dp))
            BasicText(
                "It is saved from ${q.ownerLabel}. Link this source to it to keep one entry you can read from either, or add this " +
                    "one as a title of its own.",
                style = InkText.small(),
            )
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InkButton("Link to the saved one", { onChoose(DuplicateChoice.LinkInstead) }, Modifier.fillMaxWidth())
            InkButton("Add separately", { onChoose(DuplicateChoice.AddSeparate) }, Modifier.fillMaxWidth(), kind = InkButtonKind.Ghost)
            InkButton("Not now", { onChoose(DuplicateChoice.Cancel) }, Modifier.fillMaxWidth(), kind = InkButtonKind.Quiet)
        }
    }
}

/** A sheet that rises from the foot over a dimmed page while [question] is set. A tap on the dim part is [onDismiss]. */
@Composable
private fun <Q : Any> QuestionSheet(
    question: Q?,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(Q) -> Unit,
) {
    // The last question stays drawn while the sheet slides away.
    var shown by remember { mutableStateOf(question) }
    if (question != null) shown = question
    val c = Ink.colors
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(question != null, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(c.scrim)
                    .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            question != null,
            Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            val q = shown ?: return@AnimatedVisibility
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .clip(SHEET)
                    .background(c.paper)
                    .border(1.dp, c.hairline, SHEET)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(top = 10.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(c.hairline))
                content(q)
            }
        }
    }
}

private val SHEET = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
