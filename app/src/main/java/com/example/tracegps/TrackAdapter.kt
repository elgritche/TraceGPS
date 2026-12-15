package com.example.tracegps

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.tracegps.data.TrackEntity
import com.example.tracegps.databinding.ItemTrackBinding
import java.text.SimpleDateFormat
import java.util.Date

class TrackAdapter(
    private val onOpen: (TrackEntity) -> Unit,
    private val onOptions: (TrackEntity) -> Unit,
    private val onExport: (TrackEntity) -> Unit,
    private val onShare: (TrackEntity) -> Unit,
    private val onDelete: (TrackEntity) -> Unit
) : RecyclerView.Adapter<TrackAdapter.ViewHolder>() {

    private val items = mutableListOf<TrackEntity>()
    private var dateFormat: SimpleDateFormat? = null

    fun submit(tracks: List<TrackEntity>, format: SimpleDateFormat) {
        items.clear()
        items.addAll(tracks)
        dateFormat = format
        notifyDataSetChanged()
    }

    class ViewHolder(val binding: ItemTrackBinding) : RecyclerView.ViewHolder(binding.root)

    fun refreshName(track: TrackEntity) {
        val index = items.indexOfFirst { it.id == track.id }
        if (index >= 0) {
            items[index] = track
            notifyItemChanged(index)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ItemTrackBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val track = items[position]
        val context = holder.binding.root.context
        val format = dateFormat
        holder.binding.textName.text = track.name
        holder.binding.textDetails.text = if (format != null) {
            context.getString(
                R.string.track_item_details,
                format.format(Date(track.startTime)),
                track.distanceMeters / 1000.0,
                track.avgSpeedKmh,
                track.elevationGainMeters
            )
        } else {
            ""
        }
        holder.binding.textHeader.setOnClickListener { onOptions(track) }
        holder.binding.buttonOpen.setOnClickListener { onOpen(track) }
        holder.binding.buttonExport.setOnClickListener { onExport(track) }
        holder.binding.buttonShare.setOnClickListener { onShare(track) }
        holder.binding.buttonDelete.setOnClickListener { onDelete(track) }
    }
}
