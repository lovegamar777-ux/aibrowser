package com.rugnath.aibrowser
import androidx.activity.enableEdgeToEdge
import android.app.AlertDialog
import android.os.Bundle
import android.net.Uri
import android.graphics.Bitmap
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebChromeClient
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import android.widget.Button
import android.widget.EditText
import android.view.MenuItem
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.widget.PopupMenu
import android.app.Dialog
import android.widget.ListView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
class MainActivity : AppCompatActivity() {

    private companion object {
        const val PREFS_NAME = "ai_browser_preferences"
        const val PREF_DESKTOP_MODE = "desktop_mode"
        const val PREF_SEARCH_HISTORY = "search_history"
        const val PREF_DELETED_SEARCH_SUGGESTIONS = "deleted_search_suggestions"
    }

    private lateinit var webView: WebView
    private var defaultUserAgent = ""
    private var defaultUserAgentMetadata: UserAgentMetadata? = null
    private var isDesktopMode = false
    private var desktopScriptHandler: ScriptHandler? = null
    private var restoreDefaultCache = false
    private var lastForcedDesktopUrl: String? = null
    private lateinit var edtUrl: EditText
    private lateinit var suggestionList: ListView
    private lateinit var suggestionAdapter: SearchSuggestionAdapter
    private lateinit var browserContentContainer: View
    private lateinit var browserBannerAd: AdView
    private var browserBannerAdRequestStarted = false
    private var showBannerAfterNavigation = false
    private lateinit var btnNavTabs: Button
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private var activeSuggestionQuery = ""
    private var suggestionLeft = 0f
    private var suggestionBottom = 0f
    private var suggestionWidth = 0f
    private var suggestionPixelRatio = 1f
    private var pendingSearchResultsUrl: String? = null

    private val tabList = mutableListOf<String>()
    private var currentTabIndex = 0
    private var currentFavicon: Bitmap? = null
    private val aiAdUnitId = "ca-app-pub-7569920824245159/2037741361"
    private var rewardedInterstitialAd: RewardedInterstitialAd? = null
    private var aiTabClickCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        val rootView = findViewById<View>(R.id.main_root)
        val initialLeft = rootView.paddingLeft
        val initialTop = rootView.paddingTop
        val initialRight = rootView.paddingRight
        val initialBottom = rootView.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val imeBottom = windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            view.setPadding(
                initialLeft + systemBars.left,
                initialTop + systemBars.top,
                initialRight + systemBars.right,
                initialBottom + maxOf(systemBars.bottom, imeBottom)
            )
            windowInsets
        }
        ViewCompat.requestApplyInsets(rootView)

        webView = findViewById(R.id.webview)
        browserBannerAd = findViewById(R.id.browser_banner_ad)
        browserBannerAd.visibility = View.GONE
        browserContentContainer = findViewById(R.id.browser_content_container)
        setupSearchSuggestionList()
        browserContentContainer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (suggestionList.visibility == View.VISIBLE) {
                positionSearchSuggestionList(suggestionLeft, suggestionBottom, suggestionWidth)
            }
        }
        defaultUserAgent = webView.settings.userAgentString
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            defaultUserAgentMetadata = WebSettingsCompat.getUserAgentMetadata(webView.settings)
        }
        isDesktopMode = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getBoolean(PREF_DESKTOP_MODE, false)
        edtUrl = findViewById(R.id.edt_url)
        edtUrl.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                showBannerAfterNavigation = false
                setBrowserBannerVisible(false)
            }
        }
        swipeRefresh = findViewById(R.id.swipe_refresh)

        val btnHome = findViewById<Button>(R.id.btn_home)
        val btnNewTab = findViewById<Button>(R.id.btn_new_tab)

        val navHome = findViewById<Button>(R.id.nav_home)
        val navBack = findViewById<Button>(R.id.nav_back)
        btnNavTabs = findViewById(R.id.nav_tabs)
        val navHistory = findViewById<Button>(R.id.nav_history)
        val btnMenu = findViewById<View>(R.id.btnMenu)
        btnMenu?.setOnClickListener { view ->
            val popup = PopupMenu(this, view)
            popup.menu.add(0, 1, 0, "History")
            popup.menu.add(0, 2, 1, if (isDesktopMode) "Desktop Site ✓" else "Desktop Site")

            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> {
                        showHistoryDialog()
                        true
                    }

                    2 -> {
                        toggleDesktopMode()
                        true
                    }

                    else -> false
                }
            }

            popup.show()
        }
        navHistory.text = "🤖\nAI Chat"
        navHistory.setOnClickListener {
            onAiTabClick()
        }
        MobileAds.initialize(this) {}
        loadAiRewardedInterstitialAd()
        // स्वाइप टू रिफ्रेश
        swipeRefresh.setOnRefreshListener {
            webView.reload()
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                currentFavicon = favicon
                if (isDesktopMode && view != null) {
                    applyUserAgent(view.settings, true)
                    view.evaluateJavascript(desktopPageScript(), null)
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.isForMainFrame && request.hasGesture() &&
                    (request.url.scheme == "http" || request.url.scheme == "https")
                ) {
                    showBannerAfterNavigation = true
                    setBrowserBannerVisible(false)
                }
                if (!isDesktopMode || !request.isForMainFrame) return false
                val url = request.url.toString()
                val desktopUrl = desktopNavigationUrl(url)
                if (desktopUrl == url || desktopUrl == lastForcedDesktopUrl) return false
                lastForcedDesktopUrl = desktopUrl
                view.loadUrl(desktopUrl, desktopRequestHeaders())
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                swipeRefresh.isRefreshing = false
                val showBanner = showBannerAfterNavigation &&
                    url?.let { it.startsWith("http://") || it.startsWith("https://") } == true
                showBannerAfterNavigation = false
                setBrowserBannerVisible(showBanner)
                if (restoreDefaultCache) {
                    webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
                    restoreDefaultCache = false
                }
                if (view != null && url != null) {
                    if (url != pendingSearchResultsUrl &&
                        !isSuggestionPermanentlyDeleted(url)
                    ) {
                        HistoryManager.addHistory(
                            this@MainActivity,
                            view.title.orEmpty(),
                            url,
                            currentFavicon
                        )
                    }
                    if (pendingSearchResultsUrl != null) {
                        pendingSearchResultsUrl = null
                    }
                }
                if (isDesktopMode && view != null && url != null && url.startsWith("http")) {
                    view.evaluateJavascript(desktopPageScript(), null)
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                super.onReceivedIcon(view, icon)
                if (view != null && icon != null) {
                    currentFavicon = icon
                    view.url?.let { HistoryManager.updateFavicon(this@MainActivity, it, icon) }
                }
            }
        }

        val settings: WebSettings = webView.settings
        @Suppress("SetJavaScriptEnabled")
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        applyUserAgent(settings, isDesktopMode)
        syncDesktopScript()

        webView.addJavascriptInterface(WebAppInterface(), "Android")

        tabList.add("Home")
        updateTabButtonText()
        loadHomePage()

        // ऊपर का सर्च बार (URL entry)
        edtUrl.setOnEditorActionListener { _, _, _ ->
            val query = edtUrl.text.toString().trim()
            if (query.isNotEmpty()) {
                performSearch(query)
            }
            true
        }

        // Home बटन
        val openHomeAction = {
            loadHomePage()
            edtUrl.setText("")
        }
        btnHome.setOnClickListener { openHomeAction() }
        navHome.setOnClickListener { openHomeAction() }

        // बैक बटन
        navBack.setOnClickListener {
            if (webView.canGoBack()) {
                webView.goBack()
            }
        }

        // New Tab (+) बटन
        btnNewTab.setOnClickListener {
            tabList.add("New Tab ${tabList.size + 1}")
            currentTabIndex = tabList.size - 1
            updateTabButtonText()
            loadHomePage()
            edtUrl.setText("")
        }

        btnNavTabs.setOnClickListener { showTabSwitcherDialog() }

        // AI Chat बटन
        navHistory.setOnClickListener {
            aiTabClickCount++
            if (aiTabClickCount == 1) {
                performSearch("https://duckduckgo.com/?q=AI+Assistant&ia=chat")
            } else {
                showAiRewardedInterstitialAd()
            }
        }

        // आधुनिक ऑन-बैक प्रेस हैंडलर
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })
    } // 👈 यह ब्रैकेट onCreate फंक्शन को बंद करने के लिए है (यह बहुत ज़रूरी है!)

    // 👇 अब performSearch फंक्शन onCreate के बाहर शुरू होगा 👇
    private fun performSearch(query: String) {
        if (query.isNotEmpty()) {
            showBannerAfterNavigation = false
            setBrowserBannerVisible(false)
            suggestionList.visibility = View.GONE
            activeSuggestionQuery = ""
            val isDirectUrl = query.startsWith("http://") || query.startsWith("https://")
            val url = if (isDirectUrl) {
                query
            } else {
                "https://html.duckduckgo.com/html/?q=${Uri.encode(query)}"
            }
            pendingSearchResultsUrl = if (isDirectUrl) null else url
            loadInWebView(url)

            if (tabList.isNotEmpty()) {
                tabList[currentTabIndex] = url
            }

        }
    }

    private fun setupSearchSuggestionList() {
        suggestionList = findViewById(R.id.search_suggestion_list)
        suggestionAdapter = SearchSuggestionAdapter(this) { suggestion ->
            deleteSearchSuggestion(suggestion)
        }
        suggestionList.adapter = suggestionAdapter
        suggestionList.isClickable = true
        suggestionList.setItemsCanFocus(true)
        suggestionList.setOnItemClickListener { _, _, position, _ ->
            val suggestion = suggestionAdapter.getItem(position) ?: return@setOnItemClickListener
            suggestionList.visibility = View.GONE
            val destination = suggestion.url ?: suggestion.title
            performSearch(destination)
        }
    }

    private fun getSearchSuggestions(): List<SearchSuggestion> {
        val deletedSuggestions = getDeletedSearchSuggestionUrls()
        val suggestions = mutableListOf<SearchSuggestion>()
        readSavedSearchQueries().forEach { query ->
            if (deletedSuggestionKey(query = query) !in deletedSuggestions) {
                suggestions.add(SearchSuggestion(title = query))
            }
        }
        val suggestionsByUrl = linkedMapOf<String, SearchSuggestion>()
        HistoryManager.getHistoryList(this).forEach { item ->
            if (deletedSuggestionKey(url = item.url) !in deletedSuggestions &&
                item.url !in deletedSuggestions
            ) {
                suggestionsByUrl[item.url] = SearchSuggestion(
                    title = item.title.ifBlank { item.url },
                    url = item.url
                )
            }
        }
        return (suggestions + suggestionsByUrl.values).take(50)
    }

    private fun readSavedSearchQueries(): List<String> {
        val json = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getString(PREF_SEARCH_HISTORY, "[]") ?: "[]"
        val history = JSONArray(json)
        return buildList {
            for (index in 0 until history.length()) {
                val value = history.opt(index)
                val query = when (value) {
                    is JSONObject -> value.optString("title").trim()
                    else -> value.toString().trim()
                }
                if (query.isNotEmpty()) add(query)
            }
        }
    }

    private fun getDeletedSearchSuggestionUrls(): Set<String> {
        val json = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getString(PREF_DELETED_SEARCH_SUGGESTIONS, "[]") ?: "[]"
        val deleted = JSONArray(json)
        return buildSet {
            for (index in 0 until deleted.length()) {
                deleted.optString(index).takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }

    private fun deletedSuggestionKey(query: String? = null, url: String? = null): String =
        if (url != null) "url:$url" else "query:${query.orEmpty().trim().lowercase()}"

    private fun isSuggestionPermanentlyDeleted(url: String): Boolean {
        val deleted = getDeletedSearchSuggestionUrls()
        return url in deleted || deletedSuggestionKey(url = url) in deleted
    }

    private fun isSearchQueryPermanentlyDeleted(query: String): Boolean =
        deletedSuggestionKey(query = query) in getDeletedSearchSuggestionUrls()

    private fun saveSearchSuggestion(query: String) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return

        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        if (isSearchQueryPermanentlyDeleted(cleanQuery)) return

        val queries = readSavedSearchQueries().toMutableList()
        queries.removeAll { it.equals(cleanQuery, ignoreCase = true) }
        queries.add(0, cleanQuery)
        prefs.edit().putString(PREF_SEARCH_HISTORY, JSONArray(queries.take(50)).toString()).apply()
    }

    private fun deleteSearchSuggestion(suggestion: SearchSuggestion) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val deletedKey = deletedSuggestionKey(query = suggestion.title, url = suggestion.url)
        val deletedKeys = getDeletedSearchSuggestionUrls() + deletedKey
        prefs.edit()
            .putString(PREF_DELETED_SEARCH_SUGGESTIONS, JSONArray(deletedKeys.toList()).toString())
            .putString(
                PREF_SEARCH_HISTORY,
                JSONArray().apply {
                    if (suggestion.url == null) {
                        readSavedSearchQueries()
                            .filterNot { it.equals(suggestion.title, ignoreCase = true) }
                            .forEach(::put)
                    } else {
                        readSavedSearchQueries().forEach(::put)
                    }
                }.toString()
            )
            .apply()
        suggestion.url?.let { HistoryManager.deleteSingleItem(this, it) }
        refreshSearchSuggestionList()
    }

    private fun updateSearchSuggestions(
        query: String,
        left: Float,
        bottom: Float,
        width: Float,
        pixelRatio: Float
    ) {
        val cleanQuery = query.trim()
        activeSuggestionQuery = cleanQuery
        suggestionLeft = left
        suggestionBottom = bottom
        suggestionWidth = width
        suggestionPixelRatio = pixelRatio.coerceAtLeast(1f)
        val matching = if (cleanQuery.isEmpty()) {
            emptyList()
        } else {
            val matches = getSearchSuggestions().filter {
                it.title.contains(cleanQuery, ignoreCase = true) ||
                    it.url?.contains(cleanQuery, ignoreCase = true) == true
            }
            when {
                matches.isNotEmpty() -> matches.take(8)
                isSearchQueryPermanentlyDeleted(cleanQuery) -> emptyList()
                else -> listOf(SearchSuggestion(cleanQuery))
            }
        }
        suggestionAdapter.submitList(matching)
        if (matching.isEmpty()) {
            suggestionList.visibility = View.GONE
            return
        }

        showBannerAfterNavigation = false
        setBrowserBannerVisible(false)
        positionSearchSuggestionList(left, bottom, width)
    }

    private fun positionSearchSuggestionList(left: Float, bottom: Float, width: Float) {
        val density = resources.displayMetrics.density
        val scale = suggestionPixelRatio
        val webViewPosition = IntArray(2)
        val containerPosition = IntArray(2)
        webView.getLocationOnScreen(webViewPosition)
        browserContentContainer.getLocationOnScreen(containerPosition)
        val x = (webViewPosition[0] + left * scale - containerPosition[0])
            .toInt().coerceAtLeast(0)
        val y = (webViewPosition[1] + bottom * scale - containerPosition[1])
            .toInt().coerceAtLeast(0)
        val availableWidth = (browserContentContainer.width - x).coerceAtLeast(1)
        val listWidth = (width * scale).toInt().coerceIn(1, availableWidth)
        val availableHeight = (browserContentContainer.height - y).coerceAtLeast(1)
        val rowHeight = (78 * density).toInt()
        val listHeight = minOf(
            (360 * density).toInt(),
            suggestionAdapter.count * rowHeight,
            availableHeight
        ).coerceAtLeast(1)

        suggestionList.layoutParams = FrameLayout.LayoutParams(listWidth, listHeight).apply {
            leftMargin = x
            topMargin = y
        }
        suggestionList.visibility = View.VISIBLE
        suggestionList.bringToFront()
    }

    private fun refreshSearchSuggestionList() {
        if (activeSuggestionQuery.isBlank()) {
            suggestionList.visibility = View.GONE
            return
        }
        val query = activeSuggestionQuery
        val matches = getSearchSuggestions().filter {
            it.title.contains(query, ignoreCase = true) ||
                it.url?.contains(query, ignoreCase = true) == true
        }.let {
            when {
                it.isNotEmpty() -> it.take(8)
                isSearchQueryPermanentlyDeleted(query) -> emptyList()
                else -> listOf(SearchSuggestion(query))
            }
        }
        suggestionAdapter.submitList(matches)
        if (matches.isEmpty()) {
            suggestionList.visibility = View.GONE
        } else {
            positionSearchSuggestionList(suggestionLeft, suggestionBottom, suggestionWidth)
        }
    }

    private fun updateTabButtonText() {
        btnNavTabs.text = "📑\nटैब्स (${tabList.size})"
    }

    private fun showHistoryDialog() {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_history)
        dialog.window?.setBackgroundDrawableResource(android.R.color.white)

        val recycler = dialog.findViewById<RecyclerView>(R.id.recyclerHistory)
        val emptyMessage = dialog.findViewById<TextView>(R.id.tvEmptyHistory)
        val bannerAd = dialog.findViewById<AdView>(R.id.historyBannerAd)
        lateinit var adapter: HistoryAdapter
        adapter = HistoryAdapter(
            HistoryManager.getHistoryList(this).toMutableList(),
            onItemClick = { item ->
                dialog.dismiss()
                performSearch(item.url)
            },
            onDeleteClick = { item ->
                deleteSearchSuggestion(SearchSuggestion(item.title, item.url))
                refreshHistoryList(recycler, emptyMessage, adapter)
            }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter
        refreshHistoryList(recycler, emptyMessage, adapter)

        dialog.findViewById<View>(R.id.btnCloseHistory).setOnClickListener { dialog.dismiss() }
        dialog.findViewById<View>(R.id.btnClearAllHistory).setOnClickListener {
            HistoryManager.clearAllHistory(this)
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(PREF_SEARCH_HISTORY, "[]")
                .putString(PREF_DELETED_SEARCH_SUGGESTIONS, "[]")
                .apply()
            refreshSearchSuggestionList()
            refreshHistoryList(recycler, emptyMessage, adapter)
        }
        dialog.setOnShowListener {
            bannerAd.loadAd(AdRequest.Builder().build())
            bannerAd.resume()
        }
        dialog.setOnDismissListener {
            bannerAd.pause()
            bannerAd.destroy()
        }
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.95f).toInt(),
            (resources.displayMetrics.heightPixels * 0.75f).toInt()
        )
    }

    private fun refreshHistoryList(
        recycler: RecyclerView,
        emptyMessage: TextView,
        adapter: HistoryAdapter
    ) {
        val items = HistoryManager.getHistoryList(this)
        adapter.submitList(items)
        val isEmpty = items.isEmpty()
        recycler.visibility = if (isEmpty) View.GONE else View.VISIBLE
        emptyMessage.visibility = if (isEmpty) View.VISIBLE else View.GONE
    }

    private fun showTabSwitcherDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("आपके खुले हुए टैब")

        val items = tabList.toTypedArray()
        builder.setItems(items) { _, which ->
            currentTabIndex = which
            val selectedUrl = tabList[which]
            if (selectedUrl == "Home" || selectedUrl.startsWith("New Tab")) {
                loadHomePage()
            } else {
                loadInWebView(selectedUrl)
            }
        }

        builder.setPositiveButton("+ नया टैब") { dialog, _ ->
            tabList.add("New Tab ${tabList.size + 1}")
            currentTabIndex = tabList.size - 1
            updateTabButtonText()
            loadHomePage()
            dialog.dismiss()
        }

        builder.setNegativeButton("बंद करें", null)
        builder.show()
    }

    inner class WebAppInterface {
        @JavascriptInterface
        fun openUrl(url: String) {
            runOnUiThread {
                performSearch(url)
            }
        }

        @JavascriptInterface
        fun updateSearchSuggestions(
            query: String,
            left: Float,
            bottom: Float,
            width: Float,
            pixelRatio: Float
        ) {
            runOnUiThread {
                this@MainActivity.updateSearchSuggestions(query, left, bottom, width, pixelRatio)
            }
        }

        @JavascriptInterface
        fun searchSubmitted(query: String) {
            runOnUiThread {
                if (!query.startsWith("http://") && !query.startsWith("https://")) {
                    saveSearchSuggestion(query)
                }
                performSearch(query)
            }
        }
    }

    private fun loadHomePage() {
        showBannerAfterNavigation = false
        setBrowserBannerVisible(false)
        val customHtml = """
            <!DOCTYPE html>
            <html>
            <head>
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
                <style>
                    * { box-sizing: border-box; }
                    body {
                        margin: 0;
                        padding: 20px 10px;
                        display: flex;
                        flex-direction: column;
                        justify-content: center;
                        align-items: center;
                        min-height: 70vh;
                        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                        background-color: #ffffff;
                    }
                    h1 {
                        font-size: 38px;
                        color: #1a73e8;
                        margin-bottom: 25px;
                        font-weight: bold;
                        letter-spacing: -0.5px;
                    }
                    .search-box {
                        display: flex;
                        align-items: center;
                        border: 1px solid #dfe1e5;
                        border-radius: 28px;
                        padding: 4px 6px 4px 16px;
                        box-shadow: 0 2px 10px rgba(32,33,36,0.1);
                        background: #fff;
                    }
                    .search-container {
                        position: relative;
                        width: 92%;
                        max-width: 420px;
                        margin-bottom: 35px;
                    }
                    .search-box input {
                        border: none;
                        outline: none;
                        width: 100%;
                        font-size: 15px;
                        padding: 8px 0;
                        color: #202124;
                    }
                    .search-box button {
                        background-color: #1a73e8;
                        color: white;
                        border: none;
                        border-radius: 50%;
                        width: 40px;
                        height: 40px;
                        display: flex;
                        justify-content: center;
                        align-items: center;
                        cursor: pointer;
                        flex-shrink: 0;
                    }
                    .shortcuts {
                        display: flex;
                        justify-content: space-evenly;
                        width: 100%;
                        max-width: 380px;
                    }
                    .shortcut-item {
                        display: flex;
                        flex-direction: column;
                        align-items: center;
                        cursor: pointer;
                        user-select: none;
                        -webkit-tap-highlight-color: transparent;
                    }
                    .icon-box {
                        width: 60px;
                        height: 60px;
                        border-radius: 50%;
                        background-color: #f1f3f4;
                        display: flex;
                        justify-content: center;
                        align-items: center;
                        margin-bottom: 8px;
                        box-shadow: 0 2px 6px rgba(0,0,0,0.08);
                    }
                    .icon-box svg { width: 32px; height: 32px; }
                    .shortcut-label {
                        font-size: 13px;
                        color: #3c4043;
                        font-weight: 500;
                    }
                </style>
            </head>
            <body>
                <h1>AiBrowser</h1>
                
                <div class="search-container">
                    <div class="search-box">
                        <input type="text" id="searchInput" placeholder="कुछ भी खोजें या URL दर्ज करें..." autocomplete="off" />
                        <button onclick="doSearch()">
                            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
                                <circle cx="11" cy="11" r="8"></circle>
                                <line x1="21" y1="21" x2="16.65" y2="16.65"></line>
                            </svg>
                        </button>
                    </div>
                </div>

                <div class="shortcuts">
                    <div class="shortcut-item" onclick="Android.openUrl('https://www.youtube.com')">
                        <div class="icon-box">
                            <svg viewBox="0 0 24 24">
                                <path fill="#FF0000" d="M23.498 6.186a3.016 3.016 0 0 0-2.122-2.136C19.505 3.545 12 3.545 12 3.545s-7.505 0-9.377.505A3.017 3.017 0 0 0 .502 6.186C0 8.07 0 12 0 12s0 3.93.502 5.814a3.016 3.016 0 0 0 2.122 2.136c1.871.505 9.376.505 9.376.505s7.505 0 9.377-.505a3.015 3.015 0 0 0 2.122-2.136C24 15.93 24 12 24 12s0-3.93-.502-5.814zM9.545 15.568V8.432L15.818 12l-6.273 3.568z"/>
                            </svg>
                        </div>
                        <span class="shortcut-label">YouTube</span>
                    </div>

                    <div class="shortcut-item" onclick="Android.openUrl('https://www.amazon.in')">
                        <div class="icon-box">
                            <svg viewBox="0 0 24 24">
                                <path fill="#FF9900" d="M13.7 15.2c-1.8 1.3-4.2 2-6.5 2-3.2 0-6.1-1.3-8.3-3.4-.2-.2-.1-.5.2-.4 2.5 1.4 5.5 2.2 8.6 2.2 2.1 0 4.2-.5 6.1-1.4.4-.2.7.2.3.6zm1.1-1.2c-.2-.3-1.2-.1-1.7 0-.2 0-.3-.2-.1-.3.8-.7 2.1-.5 2.3-.2.3.3.1 1.7-.6 2.3-.2.1-.3 0-.3-.2.1-.6.6-1.3.4-1.6z"/>
                                <path fill="#000000" d="M12.3 8.3c0-1.2-.2-2.1-.9-2.9C10.7 4.6 9.5 4 8 4c-2.3 0-4.1 1.3-4.7 3.4-.1.3.1.5.4.5l1.8.2c.2 0 .4-.2.5-.4.3-.9 1-1.5 2-1.5.7 0 1.3.3 1.6.8.3.5.3 1.2.3 1.9v.3c-.8 0-1.8.1-2.7.3-2.3.4-3.8 1.7-3.8 3.5 0 1.9 1.4 3.1 3.2 3.1 1.4 0 2.5-.6 3.1-1.6v1.3c0 .3.2.5.5.5h2.1c.3 0 .5-.2.5-.5V8.3zm-3.2 4.1c-.4.6-1.1.9-1.8.9-.9 0-1.5-.5-1.5-1.3 0-.9.7-1.4 2-1.6.7-.1 1.4-.2 2.1-.2v.3c0 .8-.3 1.4-.8 1.9z"/>
                            </svg>
                        </div>
                        <span class="shortcut-label">Amazon</span>
                    </div>

                    <div class="shortcut-item" onclick="Android.openUrl('https://www.flipkart.com')">
                        <div class="icon-box">
                            <svg viewBox="0 0 24 24">
                                <rect width="24" height="24" rx="5" fill="#2874F0"/>
                                <path fill="#FFE500" d="M7 6h10v3H7zM7 11h7v3H7z"/>
                                <circle cx="9" cy="18" r="1.5" fill="#FFF"/>
                                <circle cx="15" cy="18" r="1.5" fill="#FFF"/>
                            </svg>
                        </div>
                        <span class="shortcut-label">Flipkart</span>
                    </div>
                </div>

                <script>
                    function doSearch() {
                        var text = searchInput.value.trim();
                        if(text) {
                            Android.searchSubmitted(text);
                        }
                    }

                    var searchInput = document.getElementById('searchInput');
                    function updateSuggestions() {
                        var rect = searchInput.getBoundingClientRect();
                        Android.updateSearchSuggestions(
                            searchInput.value,
                            rect.left,
                            rect.bottom,
                            rect.width,
                            window.devicePixelRatio || 1
                        );
                    }

                    searchInput.addEventListener('input', updateSuggestions);
                    searchInput.addEventListener('focus', updateSuggestions);
                    window.addEventListener('resize', updateSuggestions);
                    if (window.visualViewport) {
                        window.visualViewport.addEventListener('resize', updateSuggestions);
                        window.visualViewport.addEventListener('scroll', updateSuggestions);
                    }
                    searchInput.addEventListener('keypress', function (e) {
                        if (e.key === 'Enter') {
                            doSearch();
                        }
                    });
                    document.addEventListener('click', function (event) {
                        if (!event.target.closest('.search-container')) {
                            Android.updateSearchSuggestions('', 0, 0, 0, window.devicePixelRatio || 1);
                        }
                    });
                </script>
            </body>
            </html>
        """.trimIndent()

        webView.loadDataWithBaseURL(null, customHtml, "text/html", "UTF-8", null)
    }

    private fun loadAiRewardedInterstitialAd() {
        val adRequest = AdRequest.Builder().build()
        RewardedInterstitialAd.load(
            this,
            aiAdUnitId,
            adRequest,
            object : RewardedInterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedInterstitialAd) {
                    rewardedInterstitialAd = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedInterstitialAd = null
                }
            }
        )
    }

    fun onAiTabClick() {
        aiTabClickCount++
        if (aiTabClickCount == 1) {
            openAiTabPage()
        } else {
            aiTabClickCount = 0
            showAiRewardedInterstitialAd()
        }
    }


    private fun showAiRewardedInterstitialAd() {
        val ad = rewardedInterstitialAd
        if (ad != null) {
            rewardedInterstitialAd = null
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    loadAiRewardedInterstitialAd()
                    openAiTabPage()
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    loadAiRewardedInterstitialAd()
                    openAiTabPage()
                }
            }
            ad.show(this) {}
        } else {
            loadAiRewardedInterstitialAd()
            openAiTabPage()
        }
    }

    private fun chromeFullVersion(): String {
        return Regex("""Chrome/(\d+\.\d+\.\d+\.\d+)""")
            .find(defaultUserAgent)
            ?.groupValues
            ?.get(1)
            ?: "131.0.0.0"
    }

    private fun desktopUserAgent(): String {
        val version = chromeFullVersion()
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$version Safari/537.36"
    }

    private fun desktopUserAgentMetadata(): UserAgentMetadata {
        val version = chromeFullVersion()
        val major = version.substringBefore('.')
        fun brand(name: String, majorVersion: String, fullVersion: String) =
            UserAgentMetadata.BrandVersion.Builder()
                .setBrand(name)
                .setMajorVersion(majorVersion)
                .setFullVersion(fullVersion)
                .build()

        val builder = UserAgentMetadata.Builder()
            .setBrandVersionList(
                listOf(
                    brand("Chromium", major, version),
                    brand("Google Chrome", major, version),
                    brand("Not_A Brand", "24", "24.0.0.0")
                )
            )
            .setFullVersion(version)
            .setPlatform("Windows")
            .setPlatformVersion("15.0.0")
            .setArchitecture("x86")
            .setModel("")
            .setMobile(false)
            .setBitness(64)
            .setWow64(false)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA_FORM_FACTORS)) {
            builder.setFormFactors(listOf(UserAgentMetadata.FORM_FACTOR_DESKTOP))
        }
        return builder.build()
    }

    private fun desktopRequestHeaders(): Map<String, String> {
        val version = chromeFullVersion()
        val major = version.substringBefore('.')
        return mapOf(
            "User-Agent" to desktopUserAgent(),
            "Sec-CH-UA" to "\"Chromium\";v=\"$major\", \"Google Chrome\";v=\"$major\", \"Not_A Brand\";v=\"24\"",
            "Sec-CH-UA-Mobile" to "?0",
            "Sec-CH-UA-Platform" to "\"Windows\"",
            "Sec-CH-UA-Form-Factors" to "\"Desktop\"",
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-Mode" to "navigate",
            "Cache-Control" to "no-cache",
            "Pragma" to "no-cache"
        )
    }

    private fun toDesktopUrl(url: String): String {
        val uri = Uri.parse(url)
        val host = uri.host ?: return url
        val newHost = when {
            host.startsWith("m.") -> host.removePrefix("m.")
            host.startsWith("mobile.") -> host.removePrefix("mobile.")
            ".m." in host -> host.replace(".m.", ".")
            else -> host
        }
        if (newHost == host) return url
        val authority = if (uri.port != -1) "$newHost:${uri.port}" else newHost
        return uri.buildUpon().authority(authority).build().toString()
    }

    private fun desktopNavigationUrl(url: String): String {
        val rewritten = toDesktopUrl(url)
        val uri = Uri.parse(rewritten)
        if (uri.host == "html.duckduckgo.com") {
            val query = uri.getQueryParameter("q")
            return if (query.isNullOrBlank()) {
                "https://duckduckgo.com/"
            } else {
                "https://duckduckgo.com/?q=${Uri.encode(query)}"
            }
        }
        return rewritten
    }

    private fun desktopPageScript(): String {
        val ua = desktopUserAgent().replace("\\", "\\\\").replace("'", "\\'")
        return """
            (function() {
              if (!/^https?:${'$'}/.test(location.protocol || '')) return;
              var UA = '$ua';
              var VIEWPORT = 'width=1280, initial-scale=1';
              function lockViewport() {
                var head = document.head || document.documentElement;
                if (!head) return;
                var metas = document.querySelectorAll('meta[name="viewport"]');
                if (!metas.length) {
                  var meta = document.createElement('meta');
                  meta.setAttribute('name', 'viewport');
                  meta.setAttribute('content', VIEWPORT);
                  head.appendChild(meta);
                  return;
                }
                for (var i = 0; i < metas.length; i++) {
                  if (metas[i].getAttribute('content') !== VIEWPORT) {
                    metas[i].setAttribute('content', VIEWPORT);
                  }
                }
              }
              function watch() {
                var root = document.documentElement;
                if (!root || root.__desktopWatch) return;
                root.__desktopWatch = true;
                new MutationObserver(lockViewport).observe(root, {
                  subtree: true, childList: true, attributes: true, attributeFilter: ['content']
                });
                lockViewport();
              }
              if (document.documentElement) watch();
              else {
                new MutationObserver(function(_, observer) {
                  if (document.documentElement) {
                    observer.disconnect();
                    watch();
                  }
                }).observe(document, { childList: true, subtree: true });
              }
              try {
                Object.defineProperty(Navigator.prototype, 'userAgent', { configurable: true, get: function() { return UA; } });
                Object.defineProperty(Navigator.prototype, 'vendor', { configurable: true, get: function() { return 'Google Inc.'; } });
                Object.defineProperty(Navigator.prototype, 'platform', { configurable: true, get: function() { return 'Win32'; } });
                Object.defineProperty(Navigator.prototype, 'maxTouchPoints', { configurable: true, get: function() { return 0; } });
                Object.defineProperty(Navigator.prototype, 'hardwareConcurrency', { configurable: true, get: function() { return 8; } });
              } catch (e) {}
              try {
                Object.defineProperty(screen, 'width', { configurable: true, get: function() { return 1920; } });
                Object.defineProperty(screen, 'height', { configurable: true, get: function() { return 1080; } });
                Object.defineProperty(screen, 'availWidth', { configurable: true, get: function() { return 1920; } });
                Object.defineProperty(screen, 'availHeight', { configurable: true, get: function() { return 1040; } });
              } catch (e) {}
              try {
                if (navigator.userAgentData) {
                  Object.defineProperty(navigator.userAgentData, 'mobile', { configurable: true, get: function() { return false; } });
                  Object.defineProperty(navigator.userAgentData, 'platform', { configurable: true, get: function() { return 'Windows'; } });
                  var orig = navigator.userAgentData.getHighEntropyValues.bind(navigator.userAgentData);
                  navigator.userAgentData.getHighEntropyValues = function(hints) {
                    return orig(hints).then(function(values) {
                      values.mobile = false;
                      values.platform = 'Windows';
                      values.model = '';
                      values.formFactors = ['Desktop'];
                      return values;
                    });
                  };
                }
              } catch (e) {}
            })();
        """.trimIndent()
    }

    private fun syncDesktopScript() {
        desktopScriptHandler?.remove()
        desktopScriptHandler = null
        if (!isDesktopMode) return
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            desktopScriptHandler = WebViewCompat.addDocumentStartJavaScript(
                webView,
                desktopPageScript(),
                setOf("*")
            )
        }
    }

    private fun applyUserAgent(webSettings: WebSettings, desktop: Boolean) {
        webSettings.useWideViewPort = true
        webSettings.loadWithOverviewMode = true
        webSettings.setSupportZoom(true)
        webSettings.builtInZoomControls = desktop
        webSettings.displayZoomControls = false
        if (desktop) {
            // Keep WebView and request headers consistent: sites should receive
            // the desktop Chrome identity on every main-frame request.
            webSettings.userAgentString = desktopUserAgent()
            webSettings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            webSettings.cacheMode = WebSettings.LOAD_NO_CACHE
            if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
                WebSettingsCompat.setUserAgentMetadata(webSettings, desktopUserAgentMetadata())
            }
        } else {
            webSettings.userAgentString = defaultUserAgent
            webSettings.cacheMode = WebSettings.LOAD_DEFAULT
            val metadata = defaultUserAgentMetadata
            if (metadata != null &&
                WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)
            ) {
                WebSettingsCompat.setUserAgentMetadata(webSettings, metadata)
            }
        }
    }

    private fun loadInWebView(url: String) {
        if (isDesktopMode) {
            applyUserAgent(webView.settings, true)
            webView.loadUrl(desktopNavigationUrl(url), desktopRequestHeaders())
        } else {
            webView.loadUrl(url)
        }
    }

    private fun setBrowserBannerVisible(visible: Boolean) {
        browserBannerAd.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) {
            browserBannerAd.resume()
            if (!browserBannerAdRequestStarted) {
                browserBannerAdRequestStarted = true
                browserBannerAd.loadAd(AdRequest.Builder().build())
            }
        } else {
            browserBannerAd.pause()
        }
    }

    override fun onPause() {
        if (::browserBannerAd.isInitialized) {
            browserBannerAd.pause()
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::browserBannerAd.isInitialized && browserBannerAd.visibility == View.VISIBLE) {
            browserBannerAd.resume()
        }
    }

    override fun onDestroy() {
        if (::browserBannerAd.isInitialized) {
            browserBannerAd.destroy()
        }
        super.onDestroy()
    }

    private fun toggleDesktopMode() {
        isDesktopMode = !isDesktopMode
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .edit()
            .putBoolean(PREF_DESKTOP_MODE, isDesktopMode)
            .apply()
        lastForcedDesktopUrl = null
        applyUserAgent(webView.settings, isDesktopMode)
        syncDesktopScript()
        webView.setInitialScale(0)
        Toast.makeText(
            this,
            if (isDesktopMode) "Desktop site on" else "Mobile site on",
            Toast.LENGTH_SHORT
        ).show()

        val currentUrl = webView.url
        if (currentUrl != null &&
            (currentUrl.startsWith("http://") || currentUrl.startsWith("https://"))
        ) {
            webView.stopLoading()
            webView.clearCache(true)
            webView.settings.cacheMode = WebSettings.LOAD_NO_CACHE
            restoreDefaultCache = true
            loadInWebView(currentUrl)
        }
    }
    private fun openAiTabPage() {
        performSearch(query = "https://html.duckduckgo.com/html/?q=AI+Assistant&ia=chat")
    }
}
