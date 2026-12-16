package org.qosp.notes.ui.ds

import org.qosp.notes.R

/**
 * Shared dock contract.
 *
 * The bar itself is Compose ([org.qosp.notes.ui.compose.DockBar]); this object
 * only maps a navigation destination to the highlighted item, so every caller
 * agrees on what "current section" means. The drawer intentionally does not
 * duplicate Note/Taccuini/Tag: it keeps Archive, Bin, notebooks,
 * Settings and About.
 */
object DockNavHelper {
    enum class Selection { NOTES, NOTEBOOKS, TAGS, NONE }

    fun selectionFor(destinationId: Int): Selection = when (destinationId) {
        R.id.fragment_main, R.id.fragment_notebook -> Selection.NOTES
        R.id.fragment_manage_notebooks -> Selection.NOTEBOOKS
        R.id.fragment_tags -> Selection.TAGS
        else -> Selection.NONE
    }
}
