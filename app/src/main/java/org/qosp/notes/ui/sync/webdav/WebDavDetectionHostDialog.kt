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

class WebDavDetectionHostDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: WebDavViewModel by activityViewModel()
    private var host: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        host = arguments?.getString(HOST, "").orEmpty()
    }

    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_webdav_detection_host))
        binding.editTextServerUrl.hint = "192.168.1.10 o nas.local"
        binding.editTextServerUrl.inputType = android.text.InputType.TYPE_CLASS_TEXT
        binding.editTextServerUrl.setText(host)
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val newHost = binding.editTextServerUrl.text?.toString()?.trim().orEmpty()
            model.setDetectionHost(newHost)
            dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }

    companion object {
        private const val HOST = "HOST"
        fun build(host: String?): WebDavDetectionHostDialog = WebDavDetectionHostDialog().apply {
            arguments = bundleOf(HOST to host)
        }
    }
}
