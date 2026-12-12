package org.qosp.notes.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.qosp.notes.R
import org.qosp.notes.preferences.AppPreferences
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Settings body in Compose.
 *
 * Presentation-only: every row keeps the exact preference, dialog and side
 * effect the XML version had. The fragment still owns the dialogs
 * (`showPreferenceDialog`, backup/restore launchers) and passes callbacks;
 * this screen only renders sections and rows from [AppPreferences].
 */
@Composable
fun SettingsScreen(
    prefs: AppPreferences,
    onColorScheme: () -> Unit,
    onThemeMode: () -> Unit,
    onDarkThemeMode: () -> Unit,
    onLayoutMode: () -> Unit,
    onSortMethod: () -> Unit,
    onSortTagsMethod: () -> Unit,
    onSortNavdrawerMethod: () -> Unit,
    onGroupNotesWithoutNotebook: () -> Unit,
    onMoveCheckedItems: () -> Unit,
    onOpenMediaIn: () -> Unit,
    onNoteDeletionTime: () -> Unit,
    onBackupStrategy: () -> Unit,
    onShowDate: () -> Unit,
    onFontSize: () -> Unit,
    onShowFabChangeMode: () -> Unit,
    onDockLabels: () -> Unit,
    onDefaultEditorMode: () -> Unit,
    onDateFormat: () -> Unit,
    onTimeFormat: () -> Unit,
    onBackupNotes: () -> Unit,
    onRestoreNotes: () -> Unit,
    syncSection: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        SectionCard(titleRes = R.string.preferences_header_general) {
            PreferenceRow(R.string.preferences_theme_mode, R.drawable.ic_dark_mode, stringResource(prefs.themeMode.nameResource), onThemeMode)
            PreferenceRow(R.string.preferences_dark_theme_mode, R.drawable.ic_dark_mode_variant, stringResource(prefs.darkThemeMode.nameResource), onDarkThemeMode)
            PreferenceRow(R.string.preferences_color_scheme, R.drawable.ic_color, stringResource(prefs.colorScheme.nameResource), onColorScheme)
        }

        SectionCard(titleRes = R.string.preferences_header_view) {
            Text(
                text = stringResource(R.string.preferences_header_view_notebook),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            PreferenceRow(
                R.string.preferences_layout_mode,
                if (prefs.layoutMode == org.qosp.notes.preferences.LayoutMode.GRID) R.drawable.ic_grid else R.drawable.ic_list,
                stringResource(prefs.layoutMode.nameResource),
                onLayoutMode,
            )
            PreferenceRow(R.string.preferences_sort_method, R.drawable.ic_sort, stringResource(prefs.sortMethod.nameResource), onSortMethod)

            Text(
                text = stringResource(R.string.preferences_header_view_note_content),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            PreferenceRow(R.string.preferences_font_size, R.drawable.ic_text_size, stringResource(prefs.editorFontSize.nameResource), onFontSize)
            PreferenceRow(R.string.preferences_show_fab_change_mode, R.drawable.ic_pencil, stringResource(prefs.showFabChangeMode.nameResource), onShowFabChangeMode)
            PreferenceRow(R.string.preferences_dock_labels, R.drawable.ic_notes, stringResource(prefs.dockLabels.nameResource), onDockLabels)
            PreferenceRow(R.string.preferences_default_editor_mode, R.drawable.ic_pencil, stringResource(prefs.defaultEditorMode.nameResource), onDefaultEditorMode)
            PreferenceRow(R.string.preferences_show_date, R.drawable.ic_date_time, stringResource(prefs.showDate.nameResource), onShowDate)
            PreferenceRow(
                R.string.preferences_date_format,
                R.drawable.ic_date,
                DateTimeFormatter.ofPattern(stringResource(prefs.dateFormat.patternResource)).format(LocalDate.now()),
                onDateFormat,
            )
            PreferenceRow(
                R.string.preferences_time_format,
                R.drawable.ic_time,
                DateTimeFormatter.ofPattern(stringResource(prefs.timeFormat.patternResource)).format(LocalTime.now()),
                onTimeFormat,
            )

            Text(
                text = stringResource(R.string.preferences_header_view_tags),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            PreferenceRow(R.string.preferences_sort_tags_method, R.drawable.ic_sort, stringResource(prefs.sortTagsMethod.nameResource), onSortTagsMethod)

            Text(
                text = stringResource(R.string.preferences_header_view_navdrawer),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            PreferenceRow(R.string.preferences_sort_navdrawer_method, R.drawable.ic_sort, stringResource(prefs.sortNavdrawerNotebooksMethod.nameResource), onSortNavdrawerMethod)
        }

        SectionCard(titleRes = R.string.preferences_header_other) {
            PreferenceRow(R.string.preferences_open_media_in, R.drawable.ic_play, stringResource(prefs.openMediaIn.nameResource), onOpenMediaIn)
            PreferenceRow(R.string.preferences_group_notes_without_notebook, R.drawable.ic_notebook, stringResource(prefs.groupNotesWithoutNotebook.nameResource), onGroupNotesWithoutNotebook)
            PreferenceRow(R.string.preferences_move_checked_items, R.drawable.ic_box_checked_outline, stringResource(prefs.moveCheckedItems.nameResource), onMoveCheckedItems)
            PreferenceRow(R.string.preferences_note_deletion_time, R.drawable.ic_bin, stringResource(prefs.noteDeletionTime.nameResource), onNoteDeletionTime)
        }

        SectionCard(titleRes = R.string.preferences_header_backup) {
            PreferenceRow(R.string.preferences_create_backup, R.drawable.ic_export_all, null, onBackupNotes)
            PreferenceRow(R.string.preferences_restore, R.drawable.ic_restore, null, onRestoreNotes)
            PreferenceRow(R.string.preferences_backup_strategy, R.drawable.ic_backup_settings, stringResource(prefs.backupStrategy.nameResource), onBackupStrategy)
        }

        // Sync section stays embedded at the bottom, exactly as before.
        syncSection()
    }
}

@Composable
private fun SectionCard(titleRes: Int, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(vertical = 8.dp),
        ) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            content()
        }
    }
}
