package org.qosp.notes.ui.settings

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.databinding.FragmentSettingsBinding
import org.qosp.notes.preferences.AppPreferences
import org.qosp.notes.preferences.DarkThemeMode
import org.qosp.notes.preferences.DateFormat
import org.qosp.notes.preferences.LayoutMode
import org.qosp.notes.preferences.ThemeMode
import org.qosp.notes.preferences.TimeFormat
import org.qosp.notes.ui.MainActivity
import org.qosp.notes.ui.common.BaseFragment
import org.qosp.notes.ui.utils.RestoreNotesContract
import org.qosp.notes.ui.utils.collect
import org.qosp.notes.ui.utils.liftAppBarOnScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import org.qosp.notes.ui.compose.SettingsScreen
import org.qosp.notes.ui.theme.QuillpadTheme
import org.qosp.notes.ui.utils.viewBinding
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class SettingsFragment : BaseFragment(resId = R.layout.fragment_settings) {
    private val binding by viewBinding(FragmentSettingsBinding::bind)
    private val model: SettingsViewModel by activityViewModel()

    private var appPreferences = AppPreferences()

    override val hasMenu = false
    override val toolbar: Toolbar
        get() = binding.layoutAppBar.toolbar
    override val toolbarTitle: String
        get() = getString(R.string.nav_settings)

    private val loadBackupLauncher = registerForActivityResult(RestoreNotesContract) { uri ->
        if (uri == null) return@registerForActivityResult
        (activity as MainActivity).restoreNotes(uri)
    }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.scrollView.liftAppBarOnScroll(
            binding.layoutAppBar.appBar,
            requireContext().resources.getDimension(R.dimen.app_bar_elevation)
        )
        installComposeBody()
    }

    private fun installComposeBody() {
        val composeView = ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                QuillpadTheme {
                    val prefs by model.appPreferences.collectAsState(initial = appPreferences)
                    SettingsScreen(
                        prefs = prefs,
                        onColorScheme = { pickColorScheme() },
                        onThemeMode = { pickThemeMode() },
                        onDarkThemeMode = { pickDarkThemeMode() },
                        onLayoutMode = { pickEnum(R.string.preferences_layout_mode, prefs.layoutMode) { model.setPreference(it) } },
                        onSortMethod = { pickEnum(R.string.preferences_sort_method, prefs.sortMethod) { model.setPreference(it) } },
                        onSortTagsMethod = { pickEnum(R.string.preferences_sort_tags_method, prefs.sortTagsMethod) { model.setPreference(it) } },
                        onSortNavdrawerMethod = { pickEnum(R.string.preferences_sort_navdrawer_method, prefs.sortNavdrawerNotebooksMethod) { model.setPreference(it) } },
                        onGroupNotesWithoutNotebook = { pickEnum(R.string.preferences_group_notes_without_notebook, prefs.groupNotesWithoutNotebook) { model.setPreference(it) } },
                        onMoveCheckedItems = { pickEnum(R.string.preferences_move_checked_items, prefs.moveCheckedItems) { model.setPreference(it) } },
                        onOpenMediaIn = { pickEnum(R.string.preferences_open_media_in, prefs.openMediaIn) { model.setPreference(it) } },
                        onNoteDeletionTime = { pickEnum(R.string.preferences_note_deletion_time, prefs.noteDeletionTime) { model.setPreference(it) } },
                        onBackupStrategy = { pickEnum(R.string.preferences_backup_strategy, prefs.backupStrategy) { model.setPreference(it) } },
                        onShowDate = { pickEnum(R.string.preferences_show_date, prefs.showDate) { model.setPreference(it) } },
                        onFontSize = { pickEnum(R.string.preferences_font_size, prefs.editorFontSize) { model.setPreference(it) } },
                        onShowFabChangeMode = { pickEnum(R.string.preferences_show_fab_change_mode, prefs.showFabChangeMode) { model.setPreference(it) } },
                        onDockLabels = { pickEnum(R.string.preferences_dock_labels, prefs.dockLabels) { model.setPreference(it) } },
                        onDefaultEditorMode = { pickEnum(R.string.preferences_default_editor_mode, prefs.defaultEditorMode) { model.setPreference(it) } },
                        onDateFormat = { pickDateFormat() },
                        onTimeFormat = { pickTimeFormat() },
                        onBackupNotes = {
                            activityModel.notesToBackup = null
                            exportNotesLauncher.launch(null)
                        },
                        onRestoreNotes = { loadBackupLauncher.launch(null) },
                        syncSection = { /* embedded fragment below the Compose body */ },
                    )
                }
            }
        }
        binding.composeContainer.removeAllViews()
        binding.composeContainer.addView(composeView)
    }

    private inline fun <reified T> pickEnum(titleRes: Int, selected: T, crossinline onClick: (T) -> Unit)
        where T : Enum<T>, T : me.msoul.datastore.EnumPreference {
        showPreferenceDialog(titleRes, selected, onClick = onClick)
    }

    private fun pickColorScheme() {
        showPreferenceDialog(R.string.preferences_color_scheme, appPreferences.colorScheme) { selected ->
            lifecycleScope.launch {
                model.setPreferenceSuspending(selected)
                activity?.recreate()
            }
        }
    }

    private fun pickThemeMode() {
        showPreferenceDialog(R.string.preferences_theme_mode, appPreferences.themeMode) { selected ->
            lifecycleScope.launch {
                model.setPreferenceSuspending(selected)
                if (selected.mode != AppCompatDelegate.getDefaultNightMode()) {
                    AppCompatDelegate.setDefaultNightMode(selected.mode)
                    if (selected != ThemeMode.LIGHT && appPreferences.darkThemeMode == DarkThemeMode.BLACK) {
                        activity?.recreate()
                    }
                }
            }
        }
    }

    private fun pickDarkThemeMode() {
        showPreferenceDialog(R.string.preferences_dark_theme_mode, appPreferences.darkThemeMode) { selected ->
            lifecycleScope.launch {
                model.setPreferenceSuspending(selected)
                activity?.recreate()
            }
        }
    }

    private fun pickDateFormat() {
        val localDate = LocalDate.now()
        val items = org.qosp.notes.preferences.DateFormat.entries
            .map { java.time.format.DateTimeFormatter.ofPattern(getString(it.patternResource)).format(localDate) }
            .toTypedArray()
        showPreferenceDialog(R.string.preferences_date_format, appPreferences.dateFormat, items = items) { selected ->
            model.setPreference(selected)
        }
    }

    private fun pickTimeFormat() {
        val localTime = LocalTime.now()
        val items = org.qosp.notes.preferences.TimeFormat.entries
            .map { java.time.format.DateTimeFormatter.ofPattern(getString(it.patternResource)).format(localTime) }
            .toTypedArray()
        showPreferenceDialog(R.string.preferences_time_format, appPreferences.timeFormat, items = items) { selected ->
            model.setPreference(selected)
        }
    }

}
