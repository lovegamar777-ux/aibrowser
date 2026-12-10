package com.rugnath.aibrowser

import android.graphics.BitmapFactory
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class HistoryAdapter(
    private var historyList: MutableList<HistoryItem>,
    private val onItemClick: (HistoryItem) -> Unit,
    private val onDeleteClick: (HistoryItem) -> Unit
) : RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val favicon: ImageView = view.findViewById(R.id.imgFavicon)
        val title: TextView = view.findViewById(R.id.tvHistoryTitle)
        val url: TextView = view.findViewById(R.id.tvHistoryUrl)
        val deleteBtn: ImageView = view.findViewById(R.id.btnDeleteSingleHistory)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = android.view.LayoutInflater.from(parent.context)
            .inflate(R.layout.item_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = historyList[position]
        holder.title.text = item.title
        holder.url.text = item.url
        val faviconBytes = item.favicon?.let { Base64.decode(it, Base64.NO_WRAP) }
        val favicon = faviconBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        if (favicon == null) {
            holder.favicon.setImageResource(android.R.drawable.ic_menu_compass)
        } else {
            holder.favicon.setImageBitmap(favicon)
        }

        holder.itemView.setOnClickListener {
            onItemClick(item)
        }

        holder.deleteBtn.setOnClickListener {
            onDeleteClick(item)
        }
    }

    fun submitList(items: List<HistoryItem>) {
        historyList = items.toMutableList()
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int {
        return historyList.size
    }
}