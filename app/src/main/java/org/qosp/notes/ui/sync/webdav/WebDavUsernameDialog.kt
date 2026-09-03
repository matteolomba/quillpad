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

class WebDavUsernameDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: WebDavViewModel by activityViewModel()
    private var username: String = ""
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); username = arguments?.getString(USERNAME, "").orEmpty()
    }
    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_webdav_username))
        binding.editTextServerUrl.hint = getString(R.string.hint_username)
        binding.editTextServerUrl.setText(username)
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val v = binding.editTextServerUrl.text?.toString()?.trim().orEmpty()
            if (v.isBlank()) { Toast.makeText(requireContext(), getString(R.string.message_credentials_cannot_be_blank), Toast.LENGTH_SHORT).show(); return@setButton }
            model.setUsername(v); dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }
    companion object { private const val USERNAME = "USERNAME"; fun build(u: String?): WebDavUsernameDialog = WebDavUsernameDialog().apply { arguments = bundleOf(USERNAME to u) } }
}
