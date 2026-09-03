package org.qosp.notes.ui.sync

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.core.os.bundleOf
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.databinding.DialogNextcloudServerBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.settings.SettingsViewModel
import org.qosp.notes.ui.utils.ConnectionManager
import org.qosp.notes.ui.utils.requestFocusAndKeyboard
import org.qosp.notes.preferences.PreferenceRepository

class SyncSsidDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: SettingsViewModel by activityViewModel()
    private var ssids: String = ""
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); ssids = arguments?.getString(SSIDS, "").orEmpty()
    }
    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_sync_ssids))
        binding.editTextServerUrl.hint = "Casa, Ufficio"
        binding.editTextServerUrl.setText(ssids)
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val v = binding.editTextServerUrl.text?.toString().orEmpty()
            model.setEncryptedString(
                PreferenceRepository.SYNC_WIFI_SSIDS,
                ConnectionManager.formatSsids(ConnectionManager.parseSsids(v))
            )
            dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }
    companion object { private const val SSIDS = "SSIDS"; fun build(s: String?): SyncSsidDialog = SyncSsidDialog().apply { arguments = bundleOf(SSIDS to s) } }
}
