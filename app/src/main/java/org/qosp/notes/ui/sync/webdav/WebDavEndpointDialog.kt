package org.qosp.notes.ui.sync.webdav

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.databinding.DialogEndpointUrlBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.utils.requestFocusAndKeyboard

/**
 * Unica riga "URL WebDAV": casa sempre, fuori casa + host rilevamento
 * solo con toggle. Stesso pattern di SMB.
 */
class WebDavEndpointDialog : BaseDialog<DialogEndpointUrlBinding>() {
    private val model: WebDavViewModel by activityViewModel()

    override fun createBinding(inflater: LayoutInflater) = DialogEndpointUrlBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_webdav_url))
        binding.editTextHome.hint = "https://nas.local:5006/notes/"
        binding.editTextAway.hint = getString(R.string.preferences_webdav_set_url_away)
        binding.editTextHome.setText(arguments?.getString(HOME).orEmpty())
        binding.editTextAway.setText(arguments?.getString(AWAY).orEmpty())
        binding.editTextDetection.setText(arguments?.getString(DETECTION).orEmpty())
        binding.editTextDetection.hint = getString(R.string.preferences_webdav_set_detection_host)
        binding.switchAway.text = getString(R.string.preferences_webdav_away_toggle)
        binding.switchAway.isChecked =
            arguments?.getString(AWAY).orEmpty().isNotBlank() ||
                arguments?.getString(DETECTION).orEmpty().isNotBlank()
        val syncVisibility = {
            binding.editTextAway.isVisible = binding.switchAway.isChecked
            binding.editTextDetection.isVisible = binding.switchAway.isChecked
        }
        syncVisibility()
        binding.switchAway.setOnCheckedChangeListener { _, _ -> syncVisibility() }
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            val h = binding.editTextHome.text?.toString()?.trim().orEmpty()
            val a = binding.editTextAway.text?.toString()?.trim().orEmpty()
            val d = binding.editTextDetection.text?.toString()?.trim().orEmpty()
            if (h.isBlank()) {
                Toast.makeText(requireContext(), getString(R.string.message_field_required), Toast.LENGTH_SHORT).show()
                return@setButton
            }
            if (!h.startsWith("http://") && !h.startsWith("https://")) {
                Toast.makeText(requireContext(), getString(R.string.message_url_must_be_http), Toast.LENGTH_SHORT).show()
                return@setButton
            }
            if (binding.switchAway.isChecked && a.isNotBlank() &&
                !a.startsWith("http://") && !a.startsWith("https://")
            ) {
                Toast.makeText(requireContext(), getString(R.string.message_url_must_be_http), Toast.LENGTH_SHORT).show()
                return@setButton
            }
            model.setHomeUrl(h)
            model.setAwayUrl(if (binding.switchAway.isChecked) a else "")
            model.setDetectionHost(if (binding.switchAway.isChecked) d else "")
            dismiss()
        }
        binding.editTextHome.requestFocusAndKeyboard()
    }

    companion object {
        private const val HOME = "HOME"
        private const val AWAY = "AWAY"
        private const val DETECTION = "DETECTION"
        fun build(home: String?, away: String?, detection: String?): WebDavEndpointDialog =
            WebDavEndpointDialog().apply {
                arguments = bundleOf(HOME to home, AWAY to away, DETECTION to detection)
            }
    }
}
