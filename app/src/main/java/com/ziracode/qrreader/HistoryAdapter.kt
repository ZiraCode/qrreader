package com.ziracode.qrreader

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.shape.ShapeAppearanceModel
import com.ziracode.qrreader.databinding.ItemHistoryBinding
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/**
 * Adapter for the history list.
 *
 * Groups entries by day ("Today", "Yesterday", date) in Material 3
 * Expressive style: each group is a block with rounded outer corners
 * and almost straight inner ones. Simple on purpose: at most 50 entries,
 * so the grouping is computed on the fly.
 */
class HistoryAdapter(
    private val entries: List<HistoryEntry>,
    private val onTap: (HistoryEntry) -> Unit,
    private val onDelete: (HistoryEntry) -> Unit
) : RecyclerView.Adapter<HistoryAdapter.EntryViewHolder>() {

    private val timeFormat = DateFormat.getTimeInstance(DateFormat.SHORT)
    private val dateFormat = DateFormat.getDateInstance(DateFormat.LONG)

    class EntryViewHolder(val binding: ItemHistoryBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntryViewHolder {
        val binding =
            ItemHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return EntryViewHolder(binding)
    }

    override fun getItemCount() = entries.size

    override fun onBindViewHolder(holder: EntryViewHolder, position: Int) {
        val b = holder.binding
        val context = b.root.context
        val entry = entries[position]
        val content = QrContent.parse(entry.text)

        // Day header: only on the first entry of each day.
        val day = dayKey(entry.time)
        val firstOfDay = position == 0 || dayKey(entries[position - 1].time) != day
        val lastOfDay =
            position == entries.size - 1 || dayKey(entries[position + 1].time) != day
        b.header.isVisible = firstOfDay
        if (firstOfDay) b.header.text = dayName(context, entry.time)

        // The most recognizable field (network name, contact...), never the
        // raw format: a Wi-Fi password is not shown in the list.
        b.text.text = content.summary
        b.subtitle.text = context.getString(
            R.string.history_type_time,
            context.getString(content.titleRes),
            timeFormat.format(Date(entry.time))
        )
        b.icon.setImageResource(content.iconRes)

        // Corners: 20dp on the group edges, 4dp between entries of the same day.
        val density = context.resources.displayMetrics.density
        val large = 20 * density
        val small = 4 * density
        val top = if (firstOfDay) large else small
        val bottom = if (lastOfDay) large else small
        b.card.shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setTopLeftCornerSize(top)
            .setTopRightCornerSize(top)
            .setBottomLeftCornerSize(bottom)
            .setBottomRightCornerSize(bottom)
            .build()

        b.card.setOnClickListener { onTap(entry) }
        b.deleteButton.setOnClickListener { onDelete(entry) }
    }

    /** Year*1000 + day of year: identifies the local day of a date. */
    private fun dayKey(millis: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    }

    private fun dayName(context: android.content.Context, millis: Long): String {
        val today = dayKey(System.currentTimeMillis())
        val yesterday = dayKey(System.currentTimeMillis() - 24L * 60 * 60 * 1000)
        return when (dayKey(millis)) {
            today -> context.getString(R.string.today)
            yesterday -> context.getString(R.string.yesterday)
            else -> dateFormat.format(Date(millis))
        }
    }
}
