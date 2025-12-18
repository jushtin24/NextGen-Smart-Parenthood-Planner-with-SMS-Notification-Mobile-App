package com.example.nextgen

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

class ForumReplyAdapter :
    ListAdapter<ForumReply, ForumReplyAdapter.ReplyViewHolder>(DIFF) {

    fun formatTimestamp(ts: com.google.firebase.Timestamp?): String {
        return ts?.toDate()?.let {
            java.text.SimpleDateFormat("hh:mm a MMM dd, yyyy").apply {
                timeZone = java.util.TimeZone.getDefault()
            }.format(it)
        } ?: ""
    }
    companion object {
        val DIFF = object : DiffUtil.ItemCallback<ForumReply>() {
            override fun areItemsTheSame(a: ForumReply, b: ForumReply) = a.replyId == b.replyId
            override fun areContentsTheSame(a: ForumReply, b: ForumReply) = a == b
        }
    }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ReplyViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_forum_reply, parent, false)
        return ReplyViewHolder(view)
    }
    override fun onBindViewHolder(holder: ReplyViewHolder, position: Int) {
        holder.bind(getItem(position))
    }
    inner class ReplyViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        fun bind(reply: ForumReply) {
            itemView.findViewById<TextView>(R.id.tvReplyUser).text = reply.adminName
            itemView.findViewById<TextView>(R.id.tvReplyTime).text = formatTimestamp(reply.timestamp)
            itemView.findViewById<TextView>(R.id.tvReplyContent).text = reply.content
        }
    }

}
