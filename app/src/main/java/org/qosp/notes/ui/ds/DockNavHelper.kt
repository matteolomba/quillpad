package org.qosp.notes.ui.ds

import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.ImageViewCompat
import org.qosp.notes.R
import org.qosp.notes.ui.utils.resolveAttribute

/**
 * Unica bottom-bar dell'app: colori e selezione in un punto solo.
 * Il drawer non duplica piu Note/Taccuini/Tag (solo Archivio, Cestino,
 * singoli taccuini, Impostazioni, Info).
 */
object DockNavHelper {
    enum class Selection { NOTES, NOTEBOOKS, TAGS, NONE }

    fun selectionFor(destinationId: Int): Selection = when (destinationId) {
        R.id.fragment_main, R.id.fragment_notebook -> Selection.NOTES
        R.id.fragment_manage_notebooks -> Selection.NOTEBOOKS
        R.id.fragment_tags -> Selection.TAGS
        else -> Selection.NONE
    }

    fun wire(
        root: View,
        onNotes: () -> Unit,
        onNotebooks: () -> Unit,
        onTags: () -> Unit,
        onNew: () -> Unit,
    ) {
        ViewCompat.setTransitionName(root.findViewById(R.id.dock_new_fab), "editor_create")
        root.findViewById<View>(R.id.dock_item_new).setOnClickListener { onNew() }
        root.findViewById<View>(R.id.dock_item_notes).setOnClickListener { onNotes() }
        root.findViewById<View>(R.id.dock_item_notebooks).setOnClickListener { onNotebooks() }
        root.findViewById<View>(R.id.dock_item_tags).setOnClickListener { onTags() }
    }

    fun updateSelection(root: View, selection: Selection) {
        setItem(root, R.id.dock_item_notes, R.id.dock_icon_notes, R.id.dock_label_notes, selection == Selection.NOTES)
        setItem(root, R.id.dock_item_notebooks, R.id.dock_icon_notebooks, R.id.dock_label_notebooks, selection == Selection.NOTEBOOKS)
        setItem(root, R.id.dock_item_tags, R.id.dock_icon_tags, R.id.dock_label_tags, selection == Selection.TAGS)
    }

    private fun setItem(root: View, itemId: Int, iconId: Int, labelId: Int, selected: Boolean) {
        val context = root.context
        root.findViewById<View>(itemId).background = if (selected) {
            ContextCompat.getDrawable(context, R.drawable.dock_item_active)
        } else {
            null
        }
        val color = context.resolveAttribute(
            if (selected) R.attr.colorOnPrimary else R.attr.colorOnSurfaceVariant
        ) ?: 0
        ImageViewCompat.setImageTintList(root.findViewById<ImageView>(iconId), ColorStateList.valueOf(color))
        root.findViewById<TextView>(labelId).setTextColor(color)
    }
}
