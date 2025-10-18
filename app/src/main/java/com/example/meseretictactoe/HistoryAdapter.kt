package com.example.meseretictactoe

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class HistoryAdapter(private val gameRecords: List<GameRecord>) :
    RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val winnerTextView: TextView = view.findViewById(R.id.winnerTextView)
        val detailsTextView: TextView = view.findViewById(R.id.detailsTextView)
        val timestampTextView: TextView = view.findViewById(R.id.timestampTextView)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.history_item, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val record = gameRecords[position]

        holder.winnerTextView.text = "Winner: ${record.winner}"
        holder.timestampTextView.text = record.timestamp

        if (record.opponent == "Computer") {
            holder.detailsTextView.text = "vs ${record.opponent} (${record.difficulty})"
        } else {
            holder.detailsTextView.text = "vs ${record.opponent}"
        }
    }

    override fun getItemCount() = gameRecords.size
}