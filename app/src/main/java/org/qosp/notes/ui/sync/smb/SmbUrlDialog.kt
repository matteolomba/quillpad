package org.qosp.notes.ui.sync.smb

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.data.sync.smb.SmbConfig
import org.qosp.notes.databinding.DialogNextcloudServerBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.utils.requestFocusAndKeyboard

class SmbUrlDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: SmbViewModel by activityViewModel()
    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_smb_url))
        binding.editTextServerUrl.hint = "smb://nas.local/notes"
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val v = binding.editTextServerUrl.text?.toString().orEmpty()
            val parts = SmbConfig.parseUrl(v)
            if (parts == null) { Toast.makeText(requireContext(), getString(R.string.preferences_smb_url_invalid), Toast.LENGTH_SHORT).show(); return@setButton }
            model.setUrl(parts); dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }
}
