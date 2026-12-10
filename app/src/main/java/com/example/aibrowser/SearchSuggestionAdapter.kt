package com.rugnath.aibrowser

import android.content.Context
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.TextView

data class SearchSuggestion(
    val title: String,
    val url: String? = null
)

class SearchSuggestionAdapter(
    context: Context,
    private val onDelete: (SearchSuggestion) -> Unit
) : ArrayAdapter<SearchSuggestion>(context, 0) {

    private val suggestions = mutableListOf<SearchSuggestion>()
    private val inflater = LayoutInflater.from(context)

    override fun getCount(): Int = suggestions.size

    override fun getItem(position: Int): SearchSuggestion? = suggestions.getOrNull(position)

    fun submitList(items: List<SearchSuggestion>) {
        suggestions.clear()
        suggestions.addAll(items)
        notifyDataSetChanged()
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: inflater.inflate(R.layout.item_search_suggestion, parent, false)
        view.isClickable = false
        view.isFocusable = false
        val suggestion = suggestions[position]
        val icon = view.findViewById<ImageView>(R.id.suggestion_icon)
        val searchIcon = view.findViewById<TextView>(R.id.suggestion_search_icon)
        val title = view.findViewById<TextView>(R.id.suggestion_title)
        val url = view.findViewById<TextView>(R.id.suggestion_url)
        val delete = view.findViewById<TextView>(R.id.suggestion_delete)

        title.text = suggestion.title
        if (suggestion.url == null) {
            url.visibility = View.GONE
        } else {
            url.text = suggestion.url
            url.visibility = View.VISIBLE
        }
        val logo = suggestion.url?.let(::logoFor)
        if (logo == null) {
            icon.visibility = View.GONE
            searchIcon.visibility = View.VISIBLE
        } else {
            icon.setImageResource(logo)
            icon.visibility = View.VISIBLE
            searchIcon.visibility = View.GONE
        }
        delete.isFocusable = false
        delete.isClickable = true
        delete.setOnClickListener {
            onDelete(suggestion)
        }
        return view
    }

    private fun logoFor(url: String): Int? {
        val host = Uri.parse(url).host?.lowercase()?.removePrefix("www.") ?: return null
        return when {
            host == "youtube.com" || host.endsWith(".youtube.com") -> R.drawable.ic_youtube
            host == "amazon.com" || host.endsWith(".amazon.com") ||
                host == "amazon.in" || host.endsWith(".amazon.in") -> R.drawable.ic_amazon
            host == "flipkart.com" || host.endsWith(".flipkart.com") -> R.drawable.ic_flipkart
            else -> null
        }
    }
}
