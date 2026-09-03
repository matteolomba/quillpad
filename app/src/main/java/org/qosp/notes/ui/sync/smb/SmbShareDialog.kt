package org.qosp.notes.ui.sync.smb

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

class SmbShareDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: SmbViewModel by activityViewModel()
    private var share: String=""
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); share=arguments?.getString(SHARE,"").orEmpty() }
    override fun createBinding(inflater: LayoutInflater)=DialogNextcloudServerBinding.inflate(inflater)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_smb_share))
        binding.editTextServerUrl.hint="notes"
        binding.editTextServerUrl.setText(share)
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this){
            val v=binding.editTextServerUrl.text?.toString()?.trim().orEmpty()
            if(v.isBlank()){Toast.makeText(requireContext(),getString(R.string.message_field_required),Toast.LENGTH_SHORT).show();return@setButton}
            model.setShare(v);dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }
    companion object{private const val SHARE="SHARE"; fun build(s:String?):SmbShareDialog=SmbShareDialog().apply{arguments=bundleOf(SHARE to s)}}
}
