package com.ziracode.qrreader

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.ziracode.qrreader.databinding.ActivityHistoryBinding

/**
 * List of the last scanned codes (stored only on this phone).
 *
 * The layout root uses fitsSystemWindows: the system reserves the space
 * of the status and navigation bars, so the top bar stays always
 * visible and usable.
 *
 * Tapping an entry returns it to the main screen to show it again
 * with its actions.
 */
class HistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHistoryBinding
    private lateinit var adapter: HistoryAdapter
    private var entries: MutableList<HistoryEntry> = mutableListOf()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.buttonBack.setOnClickListener { finish() }
        binding.buttonClear.setOnClickListener { confirmClear() }
        binding.buttonScan.setOnClickListener { finish() }

        entries = History.load(this)
        adapter = HistoryAdapter(
            entries,
            onTap = { entry ->
                setResult(RESULT_OK, Intent().putExtra(EXTRA_TEXT, entry.text))
                finish()
            },
            onDelete = { entry ->
                val index = entries.indexOf(entry)
                if (index >= 0) {
                    entries.removeAt(index)
                    History.save(this, entries)
                    // Whole list: day headers and the neighbors' corners change.
                    adapter.notifyDataSetChanged()
                    refreshEmptyState()
                }
            }
        )
        binding.list.adapter = adapter
        refreshEmptyState()
    }

    private fun refreshEmptyState() {
        binding.emptyText.isVisible = entries.isEmpty()
        binding.list.isVisible = entries.isNotEmpty()
        binding.counter.isVisible = entries.isNotEmpty()
        binding.counter.text = resources.getQuantityString(
            R.plurals.history_count, entries.size, entries.size
        )
    }

    private fun confirmClear() {
        if (entries.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.clear_confirm_title)
            .setMessage(getString(R.string.clear_confirm_message, entries.size))
            .setPositiveButton(R.string.clear_confirm_accept) { _, _ ->
                entries.clear()
                History.save(this, entries)
                adapter.notifyDataSetChanged()
                refreshEmptyState()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        // Stored extra name kept for data compatibility.
        const val EXTRA_TEXT = "texto"
    }
}
