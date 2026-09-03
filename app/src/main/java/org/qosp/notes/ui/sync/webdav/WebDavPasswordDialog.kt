package org.qosp.notes.ui.sync.webdav

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.databinding.DialogNextcloudServerBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.utils.requestFocusAndKeyboard

class WebDavPasswordDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: WebDavViewModel by activityViewModel()
    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_webdav_password))
        // NEVER prefill stored password into UI.
        binding.editTextServerUrl.hint = getString(R.string.hint_password)
        binding.editTextServerUrl.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        binding.editTextServerUrl.setText("")
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val v = binding.editTextServerUrl.text?.toString().orEmpty()
            if (v.isEmpty()) { Toast.makeText(requireContext(), getString(R.string.message_credentials_cannot_be_blank), Toast.LENGTH_SHORT).show(); return@setButton }
            model.setPassword(v)
            binding.editTextServerUrl.setText("")
            dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }

    override fun onDestroyView() {
        try { binding.editTextServerUrl.setText("") } catch (_: Exception) { }
        super.onDestroyView()
    }
}
