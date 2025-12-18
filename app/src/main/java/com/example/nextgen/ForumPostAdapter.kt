package com.example.nextgen

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.Timestamp
import java.util.*
import kotlin.math.abs

class ForumPostAdapter(val onClick: (String) -> Unit) :
    ListAdapter<ForumPost, ForumPostAdapter.PostViewHolder>(DIFF) {

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<ForumPost>() {
            override fun areItemsTheSame(a: ForumPost, b: ForumPost) = a.postId == b.postId
            override fun areContentsTheSame(a: ForumPost, b: ForumPost) = a == b
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PostViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_forum_post, parent, false)
        return PostViewHolder(view)
    }

    private fun formatTimestamp(ts: Timestamp?): String {
        return ts?.toDate()?.let {
            java.text.SimpleDateFormat("hh:mm a MMM dd, yyyy", Locale.getDefault()).apply {
                timeZone = java.util.TimeZone.getDefault()
            }.format(it)
        } ?: ""
    }

    override fun onBindViewHolder(holder: PostViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class PostViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        fun bind(post: ForumPost) {
            val alias = if (post.username.isNullOrBlank()) fallbackAlias(post.userId) else post.username
            itemView.findViewById<TextView>(R.id.tvUser).text = alias
            itemView.findViewById<TextView>(R.id.tvTime).text = formatTimestamp(post.timestamp)
            itemView.findViewById<TextView>(R.id.tvTitle).text = post.content
            itemView.findViewById<TextView>(R.id.tvDescription).text = post.description
            itemView.setOnClickListener { onClick(post.postId ?: "") }
        }
    }

    private fun fallbackAlias(userId: String?): String {
        val n = abs(userId?.hashCode() ?: 0) % 10_000
        return "user" + n.toString().padStart(4, '0')
    }
}
