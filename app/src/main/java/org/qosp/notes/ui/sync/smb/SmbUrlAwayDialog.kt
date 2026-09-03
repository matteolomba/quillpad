package org.qosp.notes.ui.sync.smb

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.core.os.bundleOf
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.data.sync.smb.SmbConfig
import org.qosp.notes.databinding.DialogNextcloudServerBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.utils.requestFocusAndKeyboard

class SmbUrlAwayDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: SmbViewModel by activityViewModel()
    private var url: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        url = arguments?.getString(URL, "").orEmpty()
    }

    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_smb_url_away))
        binding.editTextServerUrl.hint = "smb://nas.example.com/notes"
        binding.editTextServerUrl.setText(url)
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val newUrl = binding.editTextServerUrl.text?.toString()?.trim().orEmpty()
            // Away URL may be blank (no fuori-casa); validate only when non-blank.
            if (newUrl.isNotBlank() && SmbConfig.parseUrl(newUrl) == null) {
                Toast.makeText(requireContext(), getString(R.string.preferences_smb_url_invalid), Toast.LENGTH_SHORT).show()
                return@setButton
            }
            model.setAwayUrl(newUrl)
            dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }

    companion object {
        private const val URL = "URL"
        fun build(url: String?): SmbUrlAwayDialog = SmbUrlAwayDialog().apply {
            arguments = bundleOf(URL to url)
        }
    }
}
