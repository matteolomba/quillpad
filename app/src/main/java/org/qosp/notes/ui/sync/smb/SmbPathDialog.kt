package org.qosp.notes.ui.sync.smb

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

class SmbPathDialog : BaseDialog<DialogNextcloudServerBinding>() {
    private val model: SmbViewModel by activityViewModel()
    private var path:String=""
    override fun onCreate(savedInstanceState: Bundle?){super.onCreate(savedInstanceState);path=arguments?.getString(PATH,"").orEmpty()}
    override fun createBinding(inflater: LayoutInflater)=DialogNextcloudServerBinding.inflate(inflater)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_smb_path))
        binding.editTextServerUrl.hint="/ o /notes/"
        binding.editTextServerUrl.setText(path)
        dialog.setButton(AlertDialog.BUTTON_POSITIVE,getString(R.string.action_save),this){
            model.setPath(binding.editTextServerUrl.text?.toString().orEmpty());dismiss()
        }
        binding.editTextServerUrl.requestFocusAndKeyboard()
    }
    companion object{private const val PATH="PATH"; fun build(p:String?):SmbPathDialog=SmbPathDialog().apply{arguments=bundleOf(PATH to p)}}
}
