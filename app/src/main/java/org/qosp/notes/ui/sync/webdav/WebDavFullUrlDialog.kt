package org.qosp.notes.ui.sync.webdav

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.databinding.DialogNextcloudServerBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.utils.requestFocusAndKeyboard

/**
 * Quick fill: paste a full collection URL (base + folder) and it lands in
 * the home URL with an empty remote path, so nothing gets duplicated.
 */
class WebDavFullUrlDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: WebDavViewModel by activityViewModel()
    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_webdav_url_full))
        binding.editTextServerUrl.hint = "https://nas.local:5006/notes/"
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val newUrl = binding.editTextServerUrl.text?.toString()?.trim().orEmpty()
            if (newUrl.isBlank()) {
                Toast.makeText(requireContext(), getString(R.string.message_field_required), Toast.LENGTH_SHORT).show()
                return@setButton
            }
            if (!newUrl.startsWith("http://") && !newUrl.startsWith("https://")) {
                Toast.makeText(requireContext(), getString(R.string.message_url_must_be_http), Toast.LENGTH_SHORT).show()
                return@setButton
            }
            model.setFullUrl(newUrl)
            dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }
}
