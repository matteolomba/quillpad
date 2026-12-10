package org.qosp.notes.ui.sync.hub

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.core.os.bundleOf
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.databinding.DialogNextcloudServerBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.utils.requestFocusAndKeyboard

/** Single-row dialog for the Sync Hub server URL. */
class SyncHubUrlDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: SyncHubViewModel by activityViewModel()

    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_sync_hub_base_url))
        binding.editTextServerUrl.hint = getString(R.string.preferences_sync_hub_set_url)
        binding.editTextServerUrl.setText(arguments?.getString(URL).orEmpty())
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val v = binding.editTextServerUrl.text?.toString()?.trim().orEmpty()
            if (v.isBlank()) {
                Toast.makeText(requireContext(), getString(R.string.message_field_required), Toast.LENGTH_SHORT).show()
                return@setButton
            }
            if (!v.startsWith("http://") && !v.startsWith("https://")) {
                Toast.makeText(requireContext(), getString(R.string.message_url_must_be_http), Toast.LENGTH_SHORT).show()
                return@setButton
            }
            model.setBaseUrl(v)
            dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }

    companion object {
        private const val URL = "URL"
        fun build(url: String?): SyncHubUrlDialog = SyncHubUrlDialog().apply {
            arguments = bundleOf(URL to url)
        }
    }
}
