package org.qosp.notes.ui.sync

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.qosp.notes.R
import org.qosp.notes.databinding.DialogSyncSsidsBinding
import org.qosp.notes.databinding.LayoutSsidItemBinding
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import org.qosp.notes.ui.settings.SettingsViewModel
import org.qosp.notes.ui.utils.ConnectionManager
import org.qosp.notes.ui.utils.requestFocusAndKeyboard

/**
 * Reti consentite come lista:＋aggiungi, elimina per riga,
 *＋rete attuale. Salva in CSV come prima.
 */
class SyncSsidDialog : BaseDialog<DialogSyncSsidsBinding>() {
    private val model: SettingsViewModel by activityViewModel()
    private val ssids = mutableListOf<String>()
    private lateinit var adapter: SsidAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ssids.addAll(ConnectionManager.parseSsids(arguments?.getString(SSIDS).orEmpty()))
    }

    override fun createBinding(inflater: LayoutInflater) = DialogSyncSsidsBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_sync_ssids))
        adapter = SsidAdapter(ssids) { pos ->
            if (pos >= 0 && pos < ssids.size) {
                ssids.removeAt(pos)
                adapter.notifyItemRemoved(pos)
                refreshEmpty()
            }
        }
        binding.listSsids.layoutManager = LinearLayoutManager(requireContext())
        binding.listSsids.adapter = adapter
        refreshEmpty()
        binding.buttonAddSsid.setOnClickListener {
            val parsed = ConnectionManager.parseSsids(binding.editTextSsid.text?.toString().orEmpty())
            if (parsed.isEmpty()) {
                Toast.makeText(requireContext(), getString(R.string.message_field_required), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            parsed.forEach { ssid ->
                if (ssids.none { it.equals(ssid, ignoreCase = true) }) ssids.add(ssid)
            }
            adapter.notifyDataSetChanged()
            binding.editTextSsid.text?.clear()
            refreshEmpty()
        }
        binding.buttonAddCurrent.setOnClickListener {
            val current = ConnectionManager(requireContext()).currentWifiSsid()
            if (current == null) {
                Toast.makeText(requireContext(), getString(R.string.message_ssid_current_unknown), Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (ssids.none { it.equals(current, ignoreCase = true) }) {
                ssids.add(current)
                adapter.notifyDataSetChanged()
            }
            refreshEmpty()
        }
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.action_save), this) {
            model.setEncryptedString(
                PreferenceRepository.SYNC_WIFI_SSIDS,
                ConnectionManager.formatSsids(ssids)
            )
            dismiss()
        }
        binding.editTextSsid.requestFocusAndKeyboard()
    }

    private fun refreshEmpty() {
        binding.textSsidsEmpty.isVisible = ssids.isEmpty()
        binding.listSsids.isVisible = ssids.isNotEmpty()
    }

    private class SsidAdapter(
        private val items: List<String>,
        private val onDelete: (Int) -> Unit,
    ) : RecyclerView.Adapter<SsidAdapter.Holder>() {
        class Holder(val binding: LayoutSsidItemBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): Holder =
            Holder(LayoutSsidItemBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.binding.textSsidName.text = items[position]
            holder.binding.buttonSsidDelete.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onDelete(pos)
            }
        }

        override fun getItemCount(): Int = items.size
    }

    companion object {
        private const val SSIDS = "SSIDS"
        fun build(s: String?): SyncSsidDialog = SyncSsidDialog().apply { arguments = bundleOf(SSIDS to s) }
    }
}
