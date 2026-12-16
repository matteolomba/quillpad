package org.qosp.notes.ui.compose

import android.content.Context
import android.view.View
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import org.qosp.notes.R
import org.qosp.notes.ui.ds.DockNavHelper

/**
 * The app's single navigation bar, in Compose.
 *
 * Hosted by [org.qosp.notes.ui.MainActivity] in place of the XML dock, so the
 * fragment navigation graph, back handler and drawer stay exactly as they are;
 * only this bar's presentation changes. The "new" action keeps a real View
 * carrying the `editor_create` transition name, because the shared-element
 * transition into the existing editor is driven from views (see
 * [org.qosp.notes.ui.MainActivity.goToNewNoteEditor]).
 */
@Composable
fun DockBar(
    showLabels: Boolean,
    selected: DockNavHelper.Selection,
    onNotes: () -> Unit,
    onNotebooks: () -> Unit,
    onTags: () -> Unit,
    onNew: () -> Unit,
    onNewView: (View) -> Unit,
) {
    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockItem(
                iconRes = R.drawable.ic_notes,
                label = stringResource(R.string.dock_notes),
                selected = selected == DockNavHelper.Selection.NOTES,
                showLabel = showLabels,
                onClick = onNotes,
            )
            DockItem(
                iconRes = R.drawable.ic_notebook,
                label = stringResource(R.string.dock_notebooks),
                selected = selected == DockNavHelper.Selection.NOTEBOOKS,
                showLabel = showLabels,
                onClick = onNotebooks,
            )
            DockItem(
                iconRes = R.drawable.ic_tag,
                label = stringResource(R.string.dock_tags),
                selected = selected == DockNavHelper.Selection.TAGS,
                showLabel = showLabels,
                onClick = onTags,
            )
            NewDockItem(showLabel = showLabels, onClick = onNew, onView = onNewView)
        }
    }
}

@Composable
private fun RowScope.DockItem(
    iconRes: Int,
    label: String,
    selected: Boolean,
    showLabel: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val fg = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .semantics { contentDescription = label },
    ) {
        Icon(painterResource(iconRes), contentDescription = null, tint = fg, modifier = Modifier.size(24.dp))
        if (showLabel) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = fg)
        }
    }
}

@Composable
private fun RowScope.NewDockItem(
    showLabel: Boolean,
    onClick: () -> Unit,
    onView: (View) -> Unit,
) {
    val label = stringResource(R.string.dock_new)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
            .semantics { contentDescription = label },
    ) {
        AndroidView(
            factory = { ctx ->
                ImageView(ctx).apply {
                    id = View.generateViewId()
                    setImageResource(R.drawable.ic_add)
                    contentDescription = label
                    background = ContextCompat.getDrawable(ctx, R.drawable.dock_new_background)
                    setPadding(28, 28, 28, 28)
                    ViewCompat.setTransitionName(this, "editor_create")
                    onView(this)
                }
            },
            modifier = Modifier.size(44.dp),
        )
        if (showLabel) {
            Text(text = label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * Creates the Compose dock view. Kept separate from
 * [org.qosp.notes.ui.MainActivity] so the activity only swaps the included
 * XML dock for this view and forwards the same callbacks it already had.
 */
fun dockComposeView(
    context: Context,
    showLabels: () -> Boolean,
    selected: () -> DockNavHelper.Selection,
    visible: () -> Boolean,
    onNotes: () -> Unit,
    onNotebooks: () -> Unit,
    onTags: () -> Unit,
    onNew: () -> Unit,
    onNewView: (View) -> Unit,
): ComposeView = ComposeView(context).apply {
    id = View.generateViewId()
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    setContent {
        org.qosp.notes.ui.theme.QuillpadTheme {
            if (visible()) {
                DockBar(
                    showLabels = showLabels(),
                    selected = selected(),
                    onNotes = onNotes,
                    onNotebooks = onNotebooks,
                    onTags = onTags,
                    onNew = onNew,
                    onNewView = onNewView,
                )
            }
        }
    }
}
