package org.qosp.notes.ui.sync.webdav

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

class WebDavUrlHomeDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: WebDavViewModel by activityViewModel()
    private var url: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        url = arguments?.getString(URL, "").orEmpty()
    }

    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_webdav_url_home))
        binding.editTextServerUrl.hint = "https://nas.local:5006/notes/"
        binding.editTextServerUrl.setText(url)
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
            model.setHomeUrl(newUrl)
            dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }

    companion object {
        private const val URL = "URL"
        fun build(url: String?): WebDavUrlHomeDialog = WebDavUrlHomeDialog().apply {
            arguments = bundleOf(URL to url)
        }
    }
}
