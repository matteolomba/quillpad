package org.qosp.notes.ui.compose

import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.decode.VideoFrameDecoder
import coil.load
import coil.request.ImageRequest
import io.noties.markwon.Markwon
import org.qosp.notes.R
import org.qosp.notes.data.model.Attachment
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.model.NoteColor
import org.qosp.notes.data.model.NoteTask
import org.qosp.notes.preferences.LayoutMode
import org.qosp.notes.ui.attachments.uri
import org.qosp.notes.ui.editor.markdown.applyTo
import org.qosp.notes.ui.utils.resId

/**
 * Notes list in Compose, replacing the RecyclerView body of the notes screens.
 *
 * Behaviour parity with the XML implementation is deliberate and narrow:
 * hidden notes are filtered by the adapter's `showHiddenNotes` rule, task
 * previews cap at 8 rows with the same "more items" line, attachment previews
 * cap at 4, and markdown uses the same Markwon options. Data and selection
 * actions stay with the caller (the fragment), which also owns navigation
 * and the shared-element element.
 */

@Composable
fun NotesList(
    notes: List<Note>,
    layoutMode: LayoutMode,
    selectedIds: Set<Long>,
    showHiddenNotes: Boolean,
    markwon: Markwon,
    onClick: (note: Note, root: android.view.View?) -> Unit,
    onLongClick: (note: Note, root: android.view.View?) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val visible = rememberFiltered(notes, showHiddenNotes)
    if (layoutMode == LayoutMode.GRID) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(count = visible.size, key = { visible[it].id }) { index ->
                val note = visible[index]
                NoteCard(
                    note = note,
                    selected = note.id in selectedIds,
                    markwon = markwon,
                    onClick = { root -> onClick(note, root) },
                    onLongClick = { root -> onLongClick(note, root) },
                )
            }
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(visible, key = { it.id }) { note ->
                NoteCard(
                    note = note,
                    selected = note.id in selectedIds,
                    markwon = markwon,
                    onClick = { root -> onClick(note, root) },
                    onLongClick = { root -> onLongClick(note, root) },
                )
            }
        }
    }
}

@Composable
private fun rememberFiltered(notes: List<Note>, showHiddenNotes: Boolean): List<Note> =
    androidx.compose.runtime.remember(notes, showHiddenNotes) {
        if (showHiddenNotes) notes else notes.filter { !it.isHidden || it.isPinned }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteCard(
    note: Note,
    selected: Boolean,
    markwon: Markwon,
    onClick: (android.view.View?) -> Unit,
    onLongClick: (android.view.View?) -> Boolean,
) {
    val context = LocalContext.current
    val cardColor = noteCardColor(note.color)
    val border = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val rootView: android.view.View? = null
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(if (selected) 2.dp else 1.dp, border, RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = { onClick(rootView) },
                onLongClick = { rootView?.let { onLongClick(it) } },
            ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            AttachmentPreview(note.attachments, note.isCompactPreview)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (note.title.isNotEmpty()) {
                    Text(
                        text = note.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                NoteIndicators(note)
            }
            if (!note.isList && note.content.isNotEmpty() && !note.isCompactPreview) {
                TextContent(note, markwon)
            }
            if (note.isList && note.taskList.isNotEmpty() && !note.isCompactPreview) {
                TaskPreview(note.taskList)
            }
            TagRow(note)
        }
    }
}

@Composable
private fun NoteIndicators(note: Note) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier = Modifier.padding(start = 4.dp)) {
        if (note.isHidden) {
            Indicator(R.drawable.ic_hidden, tint)
        }
        if (note.isPinned) {
            Indicator(R.drawable.ic_pin, tint)
        }
        if (note.reminders.isNotEmpty()) {
            Indicator(R.drawable.ic_bell, tint)
        }
        if (note.isDeleted) {
            Indicator(R.drawable.ic_bin, tint)
        }
        if (note.isArchived) {
            Indicator(R.drawable.ic_archive, tint)
        }
    }
}

@Composable
private fun Indicator(resId: Int, tint: Color) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        tint = tint,
        modifier = Modifier
            .padding(start = 4.dp)
            .size(18.dp),
    )
}

@Composable
private fun TextContent(note: Note, markwon: Markwon) {
    val context = LocalContext.current
    if (note.isMarkdownEnabled && note.content.isNotBlank()) {
        AndroidView(
            factory = { ctx ->
                android.widget.TextView(ctx).apply {
                    maxLines = 12
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextAppearance(android.R.style.TextAppearance_Small)
                    try {
                        markwon.applyTo(this, note.content) {
                            maximumTableColumns = 4
                            tableReplacement = { org.commonmark.node.Code(ctx.getString(R.string.message_cannot_preview_table)) }
                        }
                    } catch (_: Throwable) {
                        text = ""
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
        )
    } else {
        Text(
            text = note.content,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 12,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
        )
    }
}

@Composable
private fun TaskPreview(tasks: List<NoteTask>) {
    val shown = tasks.take(8)
    Column(modifier = Modifier.padding(top = 6.dp)) {
        shown.forEach { task ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(if (task.isDone) R.drawable.ic_box_checked_outline else R.drawable.ic_box),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = task.content,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        if (tasks.size > 8) {
            Text(
                text = androidx.compose.ui.res.pluralStringResource(R.plurals.more_items, tasks.size - 8, tasks.size - 8),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagRow(note: Note) {
    if (note.tags.isEmpty()) return
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AssistChip(
            onClick = {},
            label = { Text("# ${note.tags.first().name}", style = MaterialTheme.typography.labelSmall) },
        )
        if (note.tags.size > 1) {
            AssistChip(
                onClick = {},
                label = { Text("+${note.tags.size - 1}", style = MaterialTheme.typography.labelSmall) },
            )
        }
    }
}

@Composable
private fun AttachmentPreview(attachments: List<Attachment>, compact: Boolean) {
    if (attachments.isEmpty() || compact) return
    val context = LocalContext.current
    val shown = attachments.take(4)
    val remaining = attachments.size - shown.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        shown.forEach { attachment ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            val uri = attachment.uri(ctx)
                            load(uri) {
                                size(480, 480)
                                if (attachment.type == Attachment.Type.VIDEO) {
                                    decoderFactory(VideoFrameDecoder.Factory())
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (attachment.type == Attachment.Type.AUDIO) {
                    Icon(
                        painter = painterResource(R.drawable.ic_music),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(20.dp),
                    )
                }
                if (attachment.type == Attachment.Type.VIDEO) {
                    Icon(
                        painter = painterResource(R.drawable.ic_movie),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(20.dp),
                    )
                }
            }
        }
        if (remaining > 0) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+$remaining",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(2.dp))
}

@Composable
private fun noteCardColor(color: NoteColor): Color {
    val context = LocalContext.current
    val value = color.resId(context)
    return if (value != null) Color(value) else MaterialTheme.colorScheme.surfaceVariant
}
