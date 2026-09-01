package org.qosp.notes.ui.sync.webdav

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
import org.qosp.notes.ui.utils.requestFocusAndKeyboard

class WebDavPinnedCertDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: WebDavViewModel by activityViewModel()
    private var pin: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pin = arguments?.getString(PIN, "").orEmpty()
    }

    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_webdav_pinned_cert))
        binding.editTextServerUrl.hint = "AA:BB:CC... o sha256/..."
        binding.editTextServerUrl.inputType = android.text.InputType.TYPE_CLASS_TEXT
        binding.editTextServerUrl.setText(pin)
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val newPin = binding.editTextServerUrl.text?.toString()?.trim().orEmpty()
            model.setPinnedCert(newPin)
            dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }

    companion object {
        private const val PIN = "PIN"
        fun build(pin: String?): WebDavPinnedCertDialog = WebDavPinnedCertDialog().apply {
            arguments = bundleOf(PIN to pin)
        }
    }
}
