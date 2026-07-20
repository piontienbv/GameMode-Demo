package pion.tech.pionbase.feature.gamevpn.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import pion.tech.pionbase.R
import pion.tech.pionbase.databinding.ItemGameVpnAppBinding
import pion.tech.pionbase.databinding.ItemGameVpnNodeBinding
import pion.tech.pionbase.feature.gamevpn.model.GameApp
import pion.tech.pionbase.feature.gamevpn.model.NodeMeasurement

class GameAppAdapter(
    private val onClick: (GameApp) -> Unit,
) : ListAdapter<GameApp, GameAppAdapter.Holder>(DIFF) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemGameVpnAppBinding.inflate(LayoutInflater.from(parent.context), parent, false),
    )
    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ItemGameVpnAppBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: GameApp) = with(binding) {
            tvName.text = item.displayName
            tvStatus.setText(if (item.installed) R.string.game_vpn_installed else R.string.game_vpn_not_installed)
            btnSelect.setOnClickListener { onClick(item) }
            root.setOnClickListener { onClick(item) }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<GameApp>() {
            override fun areItemsTheSame(oldItem: GameApp, newItem: GameApp) = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: GameApp, newItem: GameApp) = oldItem == newItem
        }
    }
}

class EdgeNodeAdapter(
    private val onClick: (NodeMeasurement) -> Unit,
) : ListAdapter<NodeMeasurement, EdgeNodeAdapter.Holder>(DIFF) {
    var selectedNodeId: String? = null
        set(value) { field = value; notifyDataSetChanged() }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemGameVpnNodeBinding.inflate(LayoutInflater.from(parent.context), parent, false),
    )
    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ItemGameVpnNodeBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: NodeMeasurement) = with(binding) {
            val recommended = currentList.filter { it.eligible }.minByOrNull { it.score }?.node?.id == item.node.id
            tvName.text = buildString {
                append(item.node.displayName)
                if (recommended) append(" · Recommended")
                if (selectedNodeId == item.node.id) append(" · Selected")
            }
            tvMetrics.text = "Latency to accelerator: ${item.metrics.medianRttMs?.toInt() ?: "—"} ms · Loss ${(item.metrics.lossRatio * 100).toInt()}%"
            root.alpha = if (item.eligible) 1f else .5f
            root.setOnClickListener { if (item.eligible) onClick(item) }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<NodeMeasurement>() {
            override fun areItemsTheSame(oldItem: NodeMeasurement, newItem: NodeMeasurement) = oldItem.node.id == newItem.node.id
            override fun areContentsTheSame(oldItem: NodeMeasurement, newItem: NodeMeasurement) = oldItem == newItem
        }
    }
}
