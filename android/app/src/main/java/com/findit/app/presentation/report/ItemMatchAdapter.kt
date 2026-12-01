package com.findit.app.presentation.report

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.findit.app.R
import com.findit.app.databinding.CardItemMatchBinding
import com.findit.app.domain.matching.ItemMatch
import com.findit.app.domain.model.ItemDates
import com.findit.app.domain.model.effectiveDateMillis

class ItemMatchAdapter(
    private val onItemClick: (ItemMatch) -> Unit
) : ListAdapter<ItemMatch, ItemMatchAdapter.MatchViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MatchViewHolder {
        val binding = CardItemMatchBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return MatchViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MatchViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class MatchViewHolder(
        private val binding: CardItemMatchBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(match: ItemMatch) {
            val context = binding.root.context
            val item = match.item

            binding.root.setOnClickListener { onItemClick(match) }
            binding.matchViewDetails.setOnClickListener { onItemClick(match) }

            binding.matchItemImage.load(
                item.imageUrl.takeIf(String::isNotBlank) ?: R.drawable.bg_image_placeholder
            ) {
                crossfade(true)
                placeholder(R.drawable.bg_image_placeholder)
                error(R.drawable.bg_image_placeholder)
            }
            binding.matchItemImage.contentDescription =
                context.getString(R.string.match_item_image, item.name)

            binding.matchItemName.text = item.name

            val category = item.category.name.replace("_", " ")
            val date = (ItemDates.formatDate(item.effectiveDateMillis()) ?: item.date)
                .ifBlank { context.getString(R.string.date_not_provided) }
            binding.matchItemMeta.text = context.getString(R.string.match_item_meta, category, date)

            binding.matchItemLocation.text = item.location.ifBlank {
                context.getString(R.string.location_not_provided)
            }

            binding.matchScore.text = context.getString(R.string.match_score_value, match.score)
            binding.matchScore.contentDescription =
                context.getString(R.string.match_score_description, match.score)

            val (background, textColor) = scoreStyle(match.score)
            binding.matchScore.setBackgroundResource(background)
            binding.matchScore.setTextColor(ContextCompat.getColor(context, textColor))

            binding.matchReasons.text = if (match.reasons.isEmpty()) {
                context.getString(R.string.match_reasons_empty)
            } else {
                match.reasons.take(3).joinToString("\n") { "• $it" }
            }
        }

        private fun scoreStyle(score: Int): Pair<Int, Int> = when {
            score >= 75 -> R.drawable.bg_badge_green to R.color.green_700
            score >= 55 -> R.drawable.bg_badge_amber to R.color.amber_700
            else -> R.drawable.bg_badge_violet to R.color.violet_700
        }
    }

    private companion object {
        val DiffCallback = object : DiffUtil.ItemCallback<ItemMatch>() {
            override fun areItemsTheSame(oldItem: ItemMatch, newItem: ItemMatch): Boolean =
                oldItem.item.id == newItem.item.id

            override fun areContentsTheSame(oldItem: ItemMatch, newItem: ItemMatch): Boolean =
                oldItem == newItem
        }
    }
}
