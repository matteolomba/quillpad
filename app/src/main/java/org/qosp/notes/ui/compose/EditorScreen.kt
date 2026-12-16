package org.qosp.notes.ui.compose

import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.decode.VideoFrameDecoder
import coil.load
import io.noties.markwon.Markwon
import org.qosp.notes.R
import org.qosp.notes.data.model.Attachment
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.model.NoteTask
import org.qosp.notes.ui.attachments.uri
import org.qosp.notes.ui.editor.markdown.applyTo

/**
 * Note editor body in Compose.
 *
 * Data contract is unchanged: title/content writes go through
 * [org.qosp.notes.ui.editor.EditorViewModel.setNoteTitle] /
 * [org.qosp.notes.ui.editor.EditorViewModel.setNoteContent] (serialized, no
 * trim on content), tasks through `updateTaskList`, attachments through
 * `insertAttachments`. The fragment still owns the toolbar, menus, dialogs
 * and the markdown live-preview watcher; this screen only replaces the
 * scrollable body (title, content/task list, attachments, date, tags and the
 * sync status row at the bottom).
 */
@Composable
fun EditorScreen(
    note: Note,
    inEditMode: Boolean,
    showDates: Boolean,
    dateText: String?,
    syncStateText: String?,
    syncStateColor: androidx.compose.ui.graphics.Color,
    markwon: Markwon,
    onTitleChange: (String) -> Unit,
    onContentChange: (String) -> Unit,
    onTaskStatusChange: (NoteTask, Boolean) -> Unit,
    onTaskContentChange: (NoteTask, String) -> Unit,
    onTaskNext: (NoteTask) -> Unit,
    onAddTask: () -> Unit,
    onAttachmentClick: (Attachment) -> Unit,
    onSyncClick: (Note) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        AttachmentRow(note.attachments, onAttachmentClick)

        if (inEditMode) {
            TitleField(note.title, onTitleChange)
        } else if (note.title.isNotEmpty()) {
            Text(
                text = note.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (note.isList) {
            TaskList(
                tasks = note.taskList,
                enabled = inEditMode,
                onStatusChange = onTaskStatusChange,
                onContentChange = onTaskContentChange,
                onNext = onTaskNext,
                onAdd = onAddTask,
            )
        } else if (inEditMode) {
            ContentField(note.content, onContentChange)
        } else {
            PreviewText(note, markwon)
        }

        if (showDates && dateText != null) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }

        TagRow(note)

        if (syncStateText != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .clickable { onSyncClick(note) }
                    .padding(vertical = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(syncStateColor),
                )
                Text(
                    text = syncStateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = syncStateColor,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun TitleField(initial: String, onChange: (String) -> Unit) {
    var text by remember(initial) { mutableStateOf(initial) }
    LaunchedEffect(initial) {
        if (text != initial) text = initial
    }
    BasicTextField(
        value = text,
        onValueChange = { value ->
            text = value
            onChange(value.trim())
        },
        textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            if (text.isEmpty()) {
                Text(
                    text = stringResource(R.string.indicator_untitled),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            inner()
        },
    )
}

@Composable
private fun ContentField(initial: String, onChange: (String) -> Unit) {
    var text by remember(initial) { mutableStateOf(initial) }
    LaunchedEffect(initial) {
        if (text != initial) text = initial
    }
    BasicTextField(
        value = text,
        onValueChange = { value ->
            text = value
            // Never trim content: it is markdown (see EditorFragment).
            onChange(value)
        },
        textStyle = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 160.dp),
    )
}

@Composable
private fun PreviewText(note: Note, markwon: Markwon) {
    if (note.isMarkdownEnabled && note.content.isNotBlank()) {
        AndroidView(
            factory = { ctx ->
                android.widget.TextView(ctx).apply {
                    try {
                        markwon.applyTo(this, note.content) {
                            tableReplacement = {
                                org.commonmark.node.Code(ctx.getString(R.string.message_cannot_preview_table))
                            }
                            maximumTableColumns = 15
                        }
                    } catch (_: Throwable) {
                        text = ""
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    } else if (note.content.isNotEmpty()) {
        Text(
            text = note.content,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun TaskList(
    tasks: List<NoteTask>,
    enabled: Boolean,
    onStatusChange: (NoteTask, Boolean) -> Unit,
    onContentChange: (NoteTask, String) -> Unit,
    onNext: (NoteTask) -> Unit,
    onAdd: () -> Unit,
) {
    Column {
        tasks.forEach { task ->
            TaskRow(task, enabled, onStatusChange, onContentChange, onNext)
        }
        if (enabled) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onAdd)
                    .padding(vertical = 8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.action_add_task),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun TaskRow(
    task: NoteTask,
    enabled: Boolean,
    onStatusChange: (NoteTask, Boolean) -> Unit,
    onContentChange: (NoteTask, String) -> Unit,
    onNext: (NoteTask) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = task.isDone,
            onCheckedChange = { onStatusChange(task, it) },
            enabled = enabled,
        )
        if (enabled) {
            var text by remember(task.id) { mutableStateOf(task.content) }
            BasicTextField(
                value = text,
                onValueChange = { value ->
                    text = value
                    onContentChange(task, value)
                },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { onNext(task) }),
                modifier = Modifier.weight(1f),
            )
        } else {
            Text(
                text = task.content,
                style = MaterialTheme.typography.bodyLarge.copy(
                    textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None,
                ),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AttachmentRow(attachments: List<Attachment>, onClick: (Attachment) -> Unit) {
    if (attachments.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        attachments.forEach { attachment ->
            AttachmentThumb(attachment, onClick)
        }
    }
}

@Composable
private fun AttachmentThumb(attachment: Attachment, onClick: (Attachment) -> Unit) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .size(width = 96.dp, height = 72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick(attachment) },
    ) {
        AndroidView(
            factory = { ctx ->
                ImageView(ctx).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    val uri = attachment.uri(ctx)
                    when (attachment.type) {
                        Attachment.Type.GENERIC -> {
                            setImageResource(R.drawable.ic_file)
                            setColorFilter(android.graphics.Color.WHITE)
                        }
                        else -> load(uri) {
                            size(480, 480)
                            if (attachment.type == Attachment.Type.VIDEO) {
                                decoderFactory(VideoFrameDecoder.Factory())
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        val badge = when (attachment.type) {
            Attachment.Type.VIDEO -> R.drawable.ic_movie
            Attachment.Type.AUDIO -> R.drawable.ic_music
            else -> null
        }
        if (badge != null) {
            Icon(
                painter = painterResource(badge),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagRow(note: Note) {
    if (note.tags.isEmpty()) return
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        note.tags.forEach { tag ->
            AssistChip(
                onClick = {},
                label = { Text("# ${tag.name}", style = MaterialTheme.typography.labelSmall) },
            )
        }
    }
}

