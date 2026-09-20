package org.qosp.notes.ui.sync

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.FragmentManager
import org.qosp.notes.R
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.databinding.DialogConnectionTestBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.utils.resolveAttribute

/**
 * Verifica connessione visibile: progress animato durante il probe,
 * poi esito con errore esatto oppure ok. Usato da tutti i backend
 * (Nextcloud, File, WebDAV, SMB); i probe automatici dopo ogni save
 * restano silenziosi e aggiornano solo la riga.
 */
class ConnectionTestDialog : BaseDialog<DialogConnectionTestBinding>() {
    private var viewReady = false
    private var hasResult = false
    private var pending: AvailabilityStatus? = null

    override fun createBinding(inflater: LayoutInflater) = DialogConnectionTestBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(arguments?.getString(TITLE).orEmpty())
        viewReady = true
        isCancelable = hasResult
        render(if (hasResult) pending else null)
    }

    override fun onDestroyView() {
        viewReady = false
        super.onDestroyView()
    }

    fun showTesting() {
        hasResult = false
        pending = null
        if (viewReady) render(null)
    }

    fun showResult(status: AvailabilityStatus) {
        hasResult = true
        pending = status
        if (viewReady) render(status)
    }

    private fun render(status: AvailabilityStatus?) {
        val context = requireContext()
        when (status) {
            null -> {
                isCancelable = false
                binding.progressTest.isVisible = true
                binding.iconTestResult.isVisible = false
                binding.textTestTitle.text = getString(R.string.preferences_test_connection_testing)
                binding.textTestDetail.isVisible = false
            }
            is AvailabilityStatus.Available -> {
                isCancelable = true
                binding.progressTest.isVisible = false
                binding.iconTestResult.isVisible = true
                binding.iconTestResult.setImageResource(R.drawable.ic_check)
                ImageViewCompat.setImageTintList(
                    binding.iconTestResult,
                    ColorStateList.valueOf(context.resolveAttribute(R.attr.colorPrimary) ?: 0)
                )
                binding.textTestTitle.text = getString(R.string.preferences_test_connection_success)
                binding.textTestDetail.isVisible = false
                dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.ok), this) {
                    dismiss()
                }
            }
            is AvailabilityStatus.Unavailable -> {
                isCancelable = true
                binding.progressTest.isVisible = false
                binding.iconTestResult.isVisible = true
                binding.iconTestResult.setImageResource(R.drawable.ic_close)
                ImageViewCompat.setImageTintList(
                    binding.iconTestResult,
                    ColorStateList.valueOf(context.resolveAttribute(R.attr.colorError) ?: 0)
                )
                binding.textTestTitle.text = getString(R.string.preferences_test_connection_testing)
                binding.textTestDetail.isVisible = true
                binding.textTestDetail.text = status.reason
                dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.ok), this) {
                    dismiss()
                }
            }
        }
    }

    companion object {
        private const val TITLE = "TITLE"

        fun show(fm: FragmentManager, tag: String, title: String): ConnectionTestDialog {
            (fm.findFragmentByTag(tag) as? ConnectionTestDialog)?.let {
                it.showTesting()
                return it
            }
            return ConnectionTestDialog().apply {
                arguments = bundleOf(TITLE to title)
            }.also { it.show(fm, tag) }
        }
    }
}
