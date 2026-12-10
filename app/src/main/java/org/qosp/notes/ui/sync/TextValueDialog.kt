package org.qosp.notes.ui.sync

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.core.os.bundleOf
import org.qosp.notes.R
import org.qosp.notes.databinding.DialogNextcloudServerBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.utils.requestFocusAndKeyboard

/**
 * Single-field sync dialog. Replaces the per-provider username/password
 * duplicates: the caller registers a fragment-result listener for [requestKey]
 * and receives `value` on save. Passwords are never prefilled and the field is
 * always cleared on destroy.
 */
class TextValueDialog : BaseDialog<DialogNextcloudServerBinding>() {

    private var requestKey: String = ""
    private var titleRes: Int = 0
    private var hintRes: Int = 0
    private var initialValue: String = ""
    private var isPassword: Boolean = false
    private var trimValue: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestKey = arguments?.getString(ARG_REQUEST_KEY).orEmpty()
        titleRes = arguments?.getInt(ARG_TITLE, 0) ?: 0
        hintRes = arguments?.getInt(ARG_HINT, 0) ?: 0
        initialValue = arguments?.getString(ARG_INITIAL).orEmpty()
        isPassword = arguments?.getBoolean(ARG_PASSWORD, false) ?: false
        trimValue = arguments?.getBoolean(ARG_TRIM, true) ?: true
    }

    override fun createBinding(inflater: LayoutInflater) = DialogNextcloudServerBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(if (titleRes != 0) getString(titleRes) else "")
        binding.editTextServerUrl.hint = if (hintRes != 0) getString(hintRes) else ""
        if (isPassword) {
            // NEVER prefill a stored password into the UI.
            binding.editTextServerUrl.inputType =
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            binding.editTextServerUrl.setText("")
        } else {
            binding.editTextServerUrl.inputType = InputType.TYPE_CLASS_TEXT
            binding.editTextServerUrl.setText(initialValue)
        }
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val value = normalizedValue(binding.editTextServerUrl.text?.toString().orEmpty(), trimValue)
            if (value == null) {
                Toast.makeText(requireContext(), getString(R.string.message_credentials_cannot_be_blank), Toast.LENGTH_SHORT).show()
                return@setButton
            }
            parentFragmentManager.setFragmentResult(requestKey, bundleOf(RESULT_VALUE to value))
            if (isPassword) binding.editTextServerUrl.setText("")
            dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }

    override fun onDestroyView() {
        try { binding.editTextServerUrl.setText("") } catch (_: Exception) { }
        super.onDestroyView()
    }

    companion object {
        const val RESULT_VALUE = "value"
        private const val ARG_REQUEST_KEY = "REQUEST_KEY"
        private const val ARG_TITLE = "TITLE"
        private const val ARG_HINT = "HINT"
        private const val ARG_INITIAL = "INITIAL"
        private const val ARG_PASSWORD = "PASSWORD"
        private const val ARG_TRIM = "TRIM"


        /** Trim (usernames) or keep verbatim (passwords); null when the value is unusable. */
        fun normalizedValue(raw: String, trim: Boolean): String? {
            val value = if (trim) raw.trim() else raw
            val invalid = if (trim) value.isBlank() else value.isEmpty()
            return if (invalid) null else value
        }

        fun build(
            requestKey: String,
            titleRes: Int,
            hintRes: Int,
            initialValue: String = "",
            isPassword: Boolean = false,
            trimValue: Boolean = true,
        ): TextValueDialog = TextValueDialog().apply {
            arguments = bundleOf(
                ARG_REQUEST_KEY to requestKey,
                ARG_TITLE to titleRes,
                ARG_HINT to hintRes,
                ARG_INITIAL to initialValue,
                ARG_PASSWORD to isPassword,
                ARG_TRIM to trimValue,
            )
        }
    }
}