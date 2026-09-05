package org.qosp.notes.ui.deleted

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.qosp.notes.R
import org.qosp.notes.data.model.NoteVersion
import org.qosp.notes.databinding.FragmentDeletedVersionsBinding
import org.qosp.notes.ui.common.BaseFragment
import org.qosp.notes.ui.utils.viewBinding
import java.text.DateFormat
import java.util.Date

/**
 * Recovery pool: snapshots whose note was permanently deleted (kept 30 days).
 * Tap a version for a preview, restore recreates the note (with its history).
 */
class DeletedVersionsFragment : BaseFragment(R.layout.fragment_deleted_versions) {
    private val binding by viewBinding(FragmentDeletedVersionsBinding::bind)
    private val model: DeletedVersionsViewModel by viewModel()

    override val toolbar: Toolbar?
        get() = binding.layoutAppBar.toolbar
    override val toolbarTitle: String
        get() = getString(R.string.nav_deleted_versions)
    override val hasMenu = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.recyclerDeletedVersions.layoutManager = LinearLayoutManager(requireContext())
        binding.indicatorDeletedVersionsEmptyText.text = getString(R.string.indicator_deleted_versions_empty)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.orphans.collect { versions ->
                    binding.recyclerDeletedVersions.adapter = VersionAdapter(versions) { askRestore(it) }
                    val empty = versions.isEmpty()
                    binding.recyclerDeletedVersions.visibility = if (empty) View.GONE else View.VISIBLE
                    binding.indicatorDeletedVersionsEmpty.visibility = if (empty) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun askRestore(version: NoteVersion) {
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.preferences_sync_version_restore_title, formatDate(version.createdAt)))
            .setMessage(version.content.take(2000))
            .setPositiveButton(R.string.preferences_sync_version_restore) { _, _ -> restore(version) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun restore(version: NoteVersion) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val newId = model.restore(version.versionId)
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    requireContext(),
                    if (newId != null) getString(R.string.preferences_sync_version_restored)
                    else getString(R.string.preferences_sync_conflict_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    private fun formatDate(epochSec: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(epochSec * 1000))

    private class VersionAdapter(
        private val versions: List<NoteVersion>,
        private val onClick: (NoteVersion) -> Unit,
    ) : RecyclerView.Adapter<VersionAdapter.Holder>() {
        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(android.R.id.text1)
            val subtitle: TextView = view.findViewById(android.R.id.text2)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(android.R.layout.simple_list_item_2, parent, false)
            return Holder(view)
        }

        override fun getItemCount() = versions.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val version = versions[position]
            val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(Date(version.createdAt * 1000))
            holder.title.text = version.title.ifBlank { "—" }
            holder.subtitle.text = "$date · ${version.origin}"
            holder.itemView.setOnClickListener { onClick(version) }
        }
    }
}
