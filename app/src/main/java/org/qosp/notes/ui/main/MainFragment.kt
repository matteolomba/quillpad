package org.qosp.notes.ui.main

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.clearFragmentResult
import androidx.fragment.app.setFragmentResultListener
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.NavDirections
import androidx.navigation.fragment.FragmentNavigatorExtras
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.qosp.notes.R
import org.qosp.notes.data.model.Attachment
import org.qosp.notes.databinding.FragmentMainBinding
import org.qosp.notes.databinding.LayoutNoteBinding
import org.qosp.notes.preferences.LayoutMode
import org.qosp.notes.preferences.SortMethod
import org.qosp.notes.ui.attachments.fromUri
import org.qosp.notes.ui.common.AbstractNotesFragment
import org.qosp.notes.ui.recorder.RECORDED_ATTACHMENT
import org.qosp.notes.ui.recorder.RECORD_CODE
import org.qosp.notes.ui.recorder.RecordAudioDialog
import org.qosp.notes.ui.utils.ChooseFilesContract
import org.qosp.notes.ui.utils.TakePictureContract
import org.qosp.notes.ui.utils.navigateSafely
import org.qosp.notes.ui.utils.resolveAttribute
import org.qosp.notes.ui.utils.views.BottomSheet
import org.qosp.notes.ui.utils.viewBinding

open class MainFragment : AbstractNotesFragment(R.layout.fragment_main) {
    private val binding by viewBinding(FragmentMainBinding::bind)

    override val currentDestinationId: Int = R.id.fragment_main
    override val model: MainViewModel by viewModel()

    open val notebookId: Long? = null

    private val chooseFileLauncher = registerForActivityResult(ChooseFilesContract) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult

        val attachments = uris.map {
            requireContext().contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Attachment.fromUri(requireContext(), it)
        }

        goToEditor(
            attachments = attachments,
            sharedElement = binding.dockNewFab
        )
    }

    private val takePhotoLauncher = registerForActivityResult(TakePictureContract) { saved ->
        if (!saved) return@registerForActivityResult

        activityModel.tempPhotoUri?.toString()?.let { path ->
            goToEditor(
                attachments = listOf(Attachment(Attachment.Type.IMAGE, path = path)),
                sharedElement = binding.dockNewFab
            )
        }
        activityModel.tempPhotoUri = null
    }

    override val recyclerView: RecyclerView
        get() = binding.recyclerMain
    override val swipeRefreshLayout: SwipeRefreshLayout
        get() = binding.layoutSwipeRefresh
    override val snackbarLayout: View
        get() = binding.dockNav
    override val snackbarAnchor: View
        get() = binding.dockNav
    override val emptyIndicator: View
        get() = binding.indicatorNotesEmpty
    override val appBarLayout: AppBarLayout
        get() = binding.layoutAppBar.appBar
    override val toolbar: Toolbar
        get() = binding.layoutAppBar.toolbar
    override val toolbarTitle: String
        get() = getString(R.string.nav_notes)
    override val secondaryToolbar: Toolbar
        get() = binding.layoutAppBar.toolbarSelection
    override val secondaryToolbarMenuRes: Int = R.menu.main_selected_notes

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        model.initialize(notebookId)

        setupDock()
        setFragmentResultListener(RECORD_CODE) { s, bundle ->
            val attachment = bundle.getParcelable<Attachment>(RECORDED_ATTACHMENT) ?: return@setFragmentResultListener
            goToEditor(
                attachments = listOf(attachment),
                sharedElement = binding.dockNewFab
            )
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        super.onCreateOptionsMenu(menu, inflater)
        inflater.inflate(R.menu.main_top, menu)
        mainMenu = menu
        setHiddenNotesItemActionText()
        setLayoutChangeActionIcon()
        selectSortMethodItem()
    }

    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_search -> findNavController().navigateSafely(actionToSearch())
            R.id.action_layout_mode -> toggleLayoutMode()
            R.id.action_sort_name_asc -> activityModel.setSortMethod(SortMethod.TITLE_ASC)
            R.id.action_sort_name_desc -> activityModel.setSortMethod(SortMethod.TITLE_DESC)
            R.id.action_sort_created_asc -> activityModel.setSortMethod(SortMethod.CREATION_ASC)
            R.id.action_sort_created_desc -> activityModel.setSortMethod(SortMethod.CREATION_DESC)
            R.id.action_sort_modified_asc -> activityModel.setSortMethod(SortMethod.MODIFIED_ASC)
            R.id.action_sort_modified_desc -> activityModel.setSortMethod(SortMethod.MODIFIED_DESC)
            R.id.action_show_hidden_notes -> toggleHiddenNotes()
            R.id.action_select_all -> selectAllNotes()
        }
        return super.onOptionsItemSelected(item)
    }

    open fun actionToEditor(
        transitionName: String,
        noteId: Long,
        attachments: List<Attachment> = listOf(),
        isList: Boolean = false,
    ): NavDirections =
        MainFragmentDirections.actionMainToEditor(transitionName)
            .setNoteId(noteId)
            .setNewNoteAttachments(attachments.toTypedArray())
            .setNewNoteIsList(isList)
            .setNewNoteNotebookId(notebookId ?: 0L)

    open fun actionToSearch(searchQuery: String = ""): NavDirections =
        MainFragmentDirections.actionMainToSearch().setSearchQuery(searchQuery)

    override fun onNoteClick(noteId: Long, position: Int, viewBinding: LayoutNoteBinding) {
        goToEditor(noteId, sharedElement = viewBinding.root, fromPosition = position)
    }

    override fun onNoteLongClick(noteId: Long, position: Int, viewBinding: LayoutNoteBinding): Boolean {
        showMenuForNote(position)
        return true
    }

    override fun onSelectionChanged(selectedIds: List<Long>) {
        super.onSelectionChanged(selectedIds)

        binding.dockNav.isVisible = selectedIds.isEmpty()
    }

    override fun onLayoutModeChanged() {
        super.onLayoutModeChanged()
        setLayoutChangeActionIcon()
    }

    override fun onSortMethodChanged() {
        super.onSortMethodChanged()
        selectSortMethodItem()
    }

    private fun goToEditor(
        noteId: Long? = null,
        attachments: List<Attachment> = listOf(),
        isList: Boolean = false,
        fromPosition: Int? = null,
        sharedElement: View,
    ) {
        applyNavToEditorAnimation(fromPosition)
        when (noteId) {
            null -> {
                findNavController().navigateSafely(
                    actionToEditor(
                        transitionName = "editor_create",
                        noteId = 0L,
                        attachments = attachments,
                        isList = isList
                    ),
                    FragmentNavigatorExtras(sharedElement to "editor_create")
                )
            }
            else -> {
                findNavController().navigateSafely(
                    actionToEditor("editor_$noteId", noteId),
                    FragmentNavigatorExtras(sharedElement to "editor_$noteId")
                )
            }
        }
    }

    private val destinationListener =
        NavController.OnDestinationChangedListener { _, destination, _ -> updateDockSelection(destination.id) }

    private fun setupDock() {
        ViewCompat.setTransitionName(binding.dockNewFab, "editor_create")
        binding.dockItemNew.setOnClickListener { showCreateSheet() }
        binding.dockItemNotes.setOnClickListener { goToDockDestination(R.id.fragment_main) }
        binding.dockItemNotebooks.setOnClickListener { goToDockDestination(R.id.fragment_manage_notebooks) }
        binding.dockItemTags.setOnClickListener { goToDockDestination(R.id.fragment_tags) }
        findNavController().addOnDestinationChangedListener(destinationListener)
        updateDockSelection(findNavController().currentDestination?.id)
    }

    override fun onDestroyView() {
        runCatching { findNavController().removeOnDestinationChangedListener(destinationListener) }
        super.onDestroyView()
    }

    private fun goToDockDestination(destinationId: Int) {
        if (findNavController().currentDestination?.id != destinationId) {
            findNavController().navigateSafely(destinationId)
        }
    }

    private fun updateDockSelection(destinationId: Int?) {
        setDockItemSelected(binding.dockItemNotes, binding.dockIconNotes, binding.dockLabelNotes,
            destinationId == R.id.fragment_main || destinationId == R.id.fragment_notebook)
        setDockItemSelected(binding.dockItemNotebooks, binding.dockIconNotebooks, binding.dockLabelNotebooks,
            destinationId == R.id.fragment_manage_notebooks)
        setDockItemSelected(binding.dockItemTags, binding.dockIconTags, binding.dockLabelTags,
            destinationId == R.id.fragment_tags)
    }

    private fun setDockItemSelected(item: View, icon: ImageView, label: TextView, selected: Boolean) {
        item.background = if (selected) {
            ContextCompat.getDrawable(requireContext(), R.drawable.dock_item_active)
        } else {
            null
        }
        val color = requireContext().resolveAttribute(
            if (selected) R.attr.colorOnPrimary else R.attr.colorOnSurfaceVariant
        ) ?: 0
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(color))
        label.setTextColor(color)
    }

    private fun showCreateSheet() {
        BottomSheet.show(getString(R.string.action_new_note), parentFragmentManager) {
            action(R.string.action_new_note, R.drawable.ic_add) {
                goToEditor(sharedElement = binding.dockNewFab)
            }
            action(R.string.action_create_list, R.drawable.ic_box_checked_outline) {
                goToEditor(isList = true, sharedElement = binding.dockNewFab)
            }
            action(R.string.action_attach_files, R.drawable.ic_file) {
                chooseFileLauncher.launch(null)
            }
            action(R.string.action_take_photo, R.drawable.ic_camera) {
                lifecycleScope.launch {
                    runCatching {
                        takePhotoLauncher.launch(activityModel.createImageFile())
                    }.getOrElse { Log.e(TAG, "Cannot launch camera app", it) }
                }
            }
            action(R.string.action_record_audio, R.drawable.ic_microphone) {
                clearFragmentResult(RECORD_CODE)
                RecordAudioDialog().show(parentFragmentManager, null)
            }
        }
    }

    private fun setLayoutChangeActionIcon() {
        mainMenu?.findItem(R.id.action_layout_mode)?.apply {
            isVisible = true
            setIcon(if (data.layoutMode == LayoutMode.GRID) R.drawable.ic_list else R.drawable.ic_grid)
        }
    }

    private fun selectSortMethodItem() {
        mainMenu?.findItem(
            when (data.sortMethod) {
                SortMethod.TITLE_ASC -> R.id.action_sort_name_asc
                SortMethod.TITLE_DESC -> R.id.action_sort_name_desc
                SortMethod.CREATION_ASC -> R.id.action_sort_created_asc
                SortMethod.CREATION_DESC -> R.id.action_sort_created_desc
                SortMethod.MODIFIED_ASC -> R.id.action_sort_modified_asc
                SortMethod.MODIFIED_DESC -> R.id.action_sort_modified_desc
            }
        )?.isChecked = true
    }
}
