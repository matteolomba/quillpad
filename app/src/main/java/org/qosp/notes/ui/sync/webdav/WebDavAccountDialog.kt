package org.qosp.notes.ui.sync.webdav

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.databinding.DialogNextcloudAccountBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.utils.requestFocusAndKeyboard

class WebDavAccountDialog : BaseDialog<DialogNextcloudAccountBinding>() {
    private val model: WebDavViewModel by activityViewModel()

    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudAccountBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_webdav_username))

        lifecycleScope.launch {
            val u = model.username.first()
            val p = model.password.first()
            if (u.isNotBlank()) binding.editTextUsername.setText(u)
            if (p.isNotBlank()) binding.editTextPassword.setText(p)
        }

        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val u = binding.editTextUsername.text.toString()
            val p = binding.editTextPassword.text.toString()
            if (u.isBlank() || p.isBlank()) {
                Toast.makeText(requireContext(), getString(R.string.message_credentials_cannot_be_blank), Toast.LENGTH_SHORT).show()
                return@setButton
            }
            model.setCredentials(u, p)
            dismiss()
        }
        binding.editTextUsername.requestFocusAndKeyboard()
    }
}
