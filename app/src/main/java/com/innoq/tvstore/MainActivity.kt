package com.innoq.tvstore

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class MainActivity : Activity() {
    private val catalogUrl = URL(
        "https://raw.githubusercontent.com/hvamruth/Innoq-TV-Store/main/website/catalog.json"
    )
    private val preferences by lazy { getSharedPreferences("innoq_store", Context.MODE_PRIVATE) }
    private val backgroundColor = Color.WHITE
    private val primaryTextColor = Color.rgb(30, 41, 59)
    private val surfaceColor = Color.rgb(244, 247, 250)
    private val hoverSurfaceColor = Color.rgb(225, 241, 249)
    private val accentColor = Color.rgb(0, 118, 168)
    private val secondaryTextColor = Color.rgb(90, 101, 116)
    private val iconCache = object : LruCache<String, Bitmap>(4 * 1024) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount / 1024
    }

    private lateinit var searchInput: EditText
    private lateinit var categoryRow: LinearLayout
    private lateinit var categoryScroll: HorizontalScrollView
    private lateinit var appScroll: HorizontalScrollView
    private lateinit var appRow: LinearLayout
    private lateinit var selectedName: TextView
    private lateinit var selectedMeta: TextView
    private lateinit var selectedDescription: TextView
    private lateinit var installButton: Button
    private lateinit var statusText: TextView
    private lateinit var downloadProgress: ProgressBar
    private lateinit var downloadProgressText: TextView
    private lateinit var selectedIcon: ImageView
    private lateinit var selectedInitial: TextView
    private lateinit var appCountText: TextView

    private var apps: List<CatalogApp> = emptyList()
    private var selectedApp: CatalogApp? = null
    private var activeCategory = "All"
    private var visibleAppLimit = 36
    private var initialAppFocusApplied = false
    private var receiverRegistered = false
    private var activeDownloadId: Long? = null
    private val handlingDownloadIds = mutableSetOf<Long>()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val downloadProgressPoll = object : Runnable {
        override fun run() {
            val id = activeDownloadId ?: return
            Thread {
                try {
                    val progress = ApkDownloads.getProgress(this@MainActivity, id)
                    runOnUiThread {
                        if (activeDownloadId != id) return@runOnUiThread
                        if (progress == null) {
                            finishProgressPolling(id)
                            handleDownload(id)
                        } else if (progress.active) {
                            val percent = if (progress.totalBytes > 0) {
                                (progress.downloadedBytes * 100 / progress.totalBytes)
                                    .coerceIn(0, 100).toInt()
                            } else {
                                -1
                            }
                            downloadProgress.isIndeterminate = percent < 0
                            if (percent >= 0) downloadProgress.progress = percent
                            downloadProgressText.text = if (percent >= 0) {
                                "Downloading ${formatBytes(progress.downloadedBytes)} of " +
                                    "${formatBytes(progress.totalBytes)} ($percent%)"
                            } else {
                                "Downloading app…"
                            }
                            mainHandler.postDelayed(this, 500)
                        } else {
                            downloadProgress.isIndeterminate = true
                            downloadProgressText.text = "Verifying downloaded APK…"
                            finishProgressPolling(id)
                            handleDownload(id)
                        }
                    }
                } catch (exception: Exception) {
                    runOnUiThread {
                        if (activeDownloadId == id) {
                            setStatus("Could not check download progress: ${exception.message}")
                            mainHandler.postDelayed(this, 1_000)
                        }
                    }
                }
            }.start()
        }
    }

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == DownloadManager.ACTION_DOWNLOAD_COMPLETE) {
                val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                if (id >= 0) handleDownload(id)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            backgroundColor
        } else {
            primaryTextColor
        }
        window.navigationBarColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            backgroundColor
        } else {
            primaryTextColor
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility =
                window.decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window.decorView.systemUiVisibility =
                window.decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        buildScreen()
        loadBundledCatalog()
        loadCachedCatalog()
        refreshCatalog()
    }

    override fun onResume() {
        super.onResume()
        if (!receiverRegistered) {
            registerReceiver(downloadReceiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE))
            receiverRegistered = true
        }
        val pendingUri = ApkDownloads.getPendingInstall(this)
        if (pendingUri != null && canInstallPackages()) {
            ApkDownloads.clearPendingInstall(this)
            launchInstaller(pendingUri)
        } else {
            val trackedDownloads = ApkDownloads.getTrackedDownloads(this)
            trackedDownloads.maxOrNull()?.let { startProgressPolling(it) }
            trackedDownloads.forEach { handleDownload(it) }
        }
        renderApps()
        selectedApp?.let { selectApp(it) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || initialAppFocusApplied || !::appRow.isInitialized) return
        initialAppFocusApplied = true
        appRow.post {
            appRow.getChildAt(0)?.requestFocus()
            appScroll.post { appScroll.scrollTo(0, 0) }
        }
    }

    override fun onPause() {
        if (receiverRegistered) {
            unregisterReceiver(downloadReceiver)
            receiverRegistered = false
        }
        super.onPause()
    }

    private fun buildScreen() {
        val compactLayout = resources.configuration.screenHeightDp < 420
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(30), dp(16), dp(30), dp(16))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.WHITE, Color.rgb(248, 250, 252), Color.rgb(238, 243, 248))
            )
        }
        setContentView(page)

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(ImageView(this).apply {
            setImageResource(R.drawable.innoq_logo)
            scaleType = ImageView.ScaleType.FIT_START
            contentDescription = "Innoq"
        }, LinearLayout.LayoutParams(dp(174), dp(54)))
        page.addView(brand, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(54)
        ).apply { bottomMargin = dp(2) })

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        page.addView(content, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        val detailsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                dp(20),
                dp(if (compactLayout) 10 else 16),
                dp(20),
                dp(if (compactLayout) 10 else 16)
            )
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.WHITE, Color.rgb(244, 247, 250))
            ).apply {
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.rgb(218, 227, 237))
            }
        }
        content.addView(detailsPanel, LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.MATCH_PARENT, 0.37f))
        detailsPanel.addView(label("YOUR TV. YOUR NEXT FAVORITE.", 11, accentColor, true))

        val featuredIcon = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(42, 116, 154), Color.rgb(97, 81, 174))
            ).apply { cornerRadius = dp(18).toFloat() }
        }
        selectedInitial = label("▶", 32, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }
        featuredIcon.addView(selectedInitial, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        selectedIcon = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Selected app icon"
            visibility = View.GONE
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        featuredIcon.addView(selectedIcon, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val featuredIconSize = if (compactLayout) 54 else 72
        detailsPanel.addView(featuredIcon, LinearLayout.LayoutParams(
            dp(featuredIconSize), dp(featuredIconSize)
        ).apply {
            topMargin = dp(if (compactLayout) 6 else 12)
            bottomMargin = dp(if (compactLayout) 6 else 10)
        })
        selectedName = label("Choose an app", if (compactLayout) 23 else 27, primaryTextColor, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        selectedMeta = label("", 13, accentColor)
        selectedDescription = label(
            "Explore a curated collection of apps made for the big screen.",
            if (compactLayout) 12 else 14,
            secondaryTextColor
        ).apply {
            maxLines = if (compactLayout) 2 else 3
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        detailsPanel.addView(selectedName)
        detailsPanel.addView(selectedMeta.apply { setPadding(0, dp(4), 0, dp(6)) })
        detailsPanel.addView(selectedDescription)

        searchInput = EditText(this).apply {
            setSingleLine(true)
            hint = "Search apps, categories and creators"
            textSize = 15f
            setTextColor(primaryTextColor)
            setHintTextColor(secondaryTextColor)
            setPadding(dp(16), 0, dp(16), 0)
            background = roundedBackground(surfaceColor, 14)
            isFocusable = true
            isFocusableInTouchMode = true
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    visibleAppLimit = 36
                    renderApps()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        val libraryPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(4), 0, dp(4))
        }
        content.addView(libraryPanel, LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.MATCH_PARENT, 0.63f))

        val libraryHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val libraryTitle = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        libraryTitle.addView(label("THE INNOQ COLLECTION", 11, accentColor, true))
        libraryTitle.addView(label("Discover apps", 27, primaryTextColor, true).apply {
            setPadding(0, dp(3), 0, 0)
        })
        libraryHeader.addView(libraryTitle, LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        appCountText = label("0 APPS", 12, accentColor, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = roundedBackground(Color.rgb(225, 241, 249), 18)
        }
        libraryHeader.addView(appCountText)
        libraryPanel.addView(libraryHeader, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        libraryPanel.addView(searchInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(44)
        ).apply { bottomMargin = dp(8) })

        categoryScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFocusable = false
        }
        categoryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(8))
        }
        categoryScroll.addView(categoryRow)
        libraryPanel.addView(categoryScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(45)
        ))

        appScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFocusable = false
            clipToPadding = false
        }
        appRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        appScroll.addView(appRow)
        libraryPanel.addView(appScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        installButton = button("Install from Innoq", accentColor) { openSelectedApp() }.apply {
            isEnabled = false
            alpha = 0.55f
        }
        detailsPanel.addView(installButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(if (compactLayout) 42 else 50)
        ).apply {
            topMargin = dp(if (compactLayout) 7 else 12)
        })
        downloadProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        detailsPanel.addView(downloadProgress, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(6)
        ).apply { topMargin = dp(10) })
        downloadProgressText = label("", 13, secondaryTextColor).apply {
            visibility = View.GONE
            setPadding(0, dp(5), 0, 0)
        }
        detailsPanel.addView(downloadProgressText)
        statusText = label("", 14, secondaryTextColor).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(7), 0, 0)
        }
        detailsPanel.addView(statusText)
    }

    private fun loadBundledCatalog() {
        try {
            val json = assets.open("catalog.json").bufferedReader().use { it.readText() }
            apps = parseCatalog(json)
            activeCategory = "All"
            renderCategories()
            renderApps()
            apps.firstOrNull()?.let { selectApp(it) }
            setStatus("${apps.size} APK apps loaded from the Innoq collection.")
        } catch (exception: IOException) {
            showEmptyState("Could not read the built-in app catalog: ${exception.message}")
        } catch (exception: JSONException) {
            showEmptyState("The built-in app catalog is invalid: ${exception.message}")
        }
    }

    private fun loadCachedCatalog() {
        val json = preferences.getString("catalog_json", null) ?: return
        try {
            val cachedApps = parseCatalog(json)
            if (cachedApps.isEmpty()) return
            apps = cachedApps
            renderCategories()
            renderApps()
            selectedApp?.id?.let { selectedId ->
                cachedApps.firstOrNull { it.id == selectedId }?.let { selectApp(it) }
            } ?: cachedApps.firstOrNull()?.let { selectApp(it) }
            setStatus("Showing saved APKs while checking for updates.")
        } catch (exception: IOException) {
            setStatus("The saved app collection is invalid: ${exception.message}")
        } catch (exception: JSONException) {
            setStatus("The saved app collection is invalid: ${exception.message}")
        }
    }

    private fun refreshCatalog() {
        Thread {
            var connection: HttpsURLConnection? = null
            try {
                connection = catalogUrl.openConnection() as? HttpsURLConnection
                    ?: throw IOException("The app catalog must use HTTPS.")
                connection.connectTimeout = 12_000
                connection.readTimeout = 12_000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/json")
                if (connection.responseCode !in 200..299) {
                    throw IOException("The catalog server returned HTTP ${connection.responseCode}.")
                }

                val json = readLimited(connection, 2 * 1024 * 1024)
                val latestApps = parseCatalog(json)
                if (latestApps.isEmpty()) {
                    throw IOException("The online catalog contains no compatible apps.")
                }
                preferences.edit().putString("catalog_json", json).apply()
                runOnUiThread {
                    apps = latestApps
                    activeCategory = "All"
                    visibleAppLimit = 36
                    renderCategories()
                    renderApps()
                    val selected = selectedApp?.id?.let { selectedId ->
                        latestApps.firstOrNull { it.id == selectedId }
                    } ?: latestApps.firstOrNull()
                    selected?.let { selectApp(it) }
                    setStatus("${latestApps.size} Innoq APKs loaded. Updates checked.")
                }
            } catch (exception: IOException) {
                runOnUiThread {
                    setStatus("Could not check for app updates: ${exception.message}")
                }
            } catch (exception: JSONException) {
                runOnUiThread {
                    setStatus("The online app catalog is invalid: ${exception.message}")
                }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    @Throws(IOException::class)
    private fun readLimited(connection: HttpsURLConnection, limit: Int): String {
        connection.connect()
        connection.inputStream.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > limit) throw IOException("The app catalog is larger than 2 MB.")
                output.write(buffer, 0, count)
            }
            return output.toString(Charsets.UTF_8.name())
        }
    }

    @Throws(IOException::class, JSONException::class)
    private fun parseCatalog(json: String): List<CatalogApp> {
        val entries = JSONObject(json).getJSONArray("apps")
        val result = ArrayList<CatalogApp>()
        for (index in 0 until entries.length()) {
            val item = entries.getJSONObject(index)
            val id = item.getString("id")
            val name = item.getString("name")
            val packageName = item.optString("packageName", "")
            val version = item.optString("version", "")
            val rawApkUrl = item.optString("apkUrl", "").takeIf { it.isNotBlank() }
            val apkUrl = rawApkUrl?.let { URL(catalogUrl, it).toExternalForm() }
            val sha256 = item.optString("sha256", "").lowercase().takeIf { it.isNotBlank() }
            val iconUrl = item.optString("iconUrl", "").takeIf { it.isNotBlank() }
                ?.let { URL(catalogUrl, it).toExternalForm() }
            if (rawApkUrl == null || !item.optBoolean("innoqHosted", false)) continue
            val minApi = item.optInt("minApi", 21)
            val maxApi = item.optInt("maxApi", Int.MAX_VALUE)
            val supportedAbis = item.optJSONArray("supportedAbis")?.let { abis ->
                (0 until abis.length()).mapNotNull { abiIndex ->
                    abis.optString(abiIndex).takeIf { it.isNotBlank() }
                }
            }.orEmpty()
            val versionCode = item.optLong("versionCode", -1L).takeIf { it > 0L }

            if (!item.optBoolean("tvSupported", false)) continue
            if (minApi > Build.VERSION.SDK_INT || maxApi < Build.VERSION.SDK_INT) continue
            if (supportedAbis.isNotEmpty() &&
                supportedAbis.none { it in Build.SUPPORTED_ABIS }) continue
            if (!packageName.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+"))) {
                throw IOException("Invalid package name for \"$name\".")
            }
            if (apkUrl == null || sha256 == null ||
                !URL(apkUrl).protocol.equals("https", ignoreCase = true) ||
                URL(apkUrl).host.isNullOrBlank() ||
                URL(apkUrl).userInfo != null ||
                !sha256.matches(Regex("[a-f0-9]{64}"))) {
                throw IOException("App \"$name\" needs an HTTPS APK URL and a SHA-256 checksum.")
            }
            if (versionCode == null) {
                throw IOException("App \"$name\" needs a valid versionCode for update checks.")
            }
            if (iconUrl != null && (!URL(iconUrl).protocol.equals("https", true) ||
                    URL(iconUrl).host.isNullOrBlank() || URL(iconUrl).userInfo != null)) {
                throw IOException("App \"$name\" needs an HTTPS icon URL.")
            }

            result.add(
                CatalogApp(
                    id = id,
                    name = name,
                    packageName = packageName,
                    developer = item.optString("developer", "Unknown developer"),
                    description = item.optString("description", "No description provided."),
                    category = item.optString("category", "Other"),
                    version = version,
                    versionCode = versionCode,
                    apkUrl = apkUrl,
                    sha256 = sha256,
                    iconUrl = iconUrl
                )
            )
        }
        return result
    }

    private fun renderCategories() {
        categoryRow.removeAllViews()
        val categories = listOf("All") + apps.map { it.category }.distinct().sorted()
        categories.forEach { category ->
            val chosen = activeCategory == category
            categoryRow.addView(button(category, if (chosen) accentColor else surfaceColor) {
                activeCategory = category
                visibleAppLimit = 36
                renderCategories()
                renderApps()
            }.apply {
                textSize = 12f
                setPadding(dp(12), 0, dp(12), 0)
                minHeight = dp(36)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                rightMargin = dp(7)
            })
        }
        categoryScroll.post {
            val selectedIndex = categories.indexOf(activeCategory)
            val selectedCategory = categoryRow.getChildAt(selectedIndex)
            if (selectedCategory != null) {
                categoryScroll.scrollTo(selectedCategory.left, 0)
            }
        }
    }

    private fun renderApps() {
        if (!::appRow.isInitialized) return
        val focusedAppId = (appRow.findFocus()?.tag as? String)
        appRow.removeAllViews()
        val compactCards = resources.configuration.screenHeightDp < 420
        val cardIconSize = if (compactCards) 48 else 62
        val cardHeight = if (compactCards) 120 else 174
        val query = if (::searchInput.isInitialized) searchInput.text.toString().trim() else ""
        val visibleApps = apps.filter { app ->
            (activeCategory == "All" || app.category == activeCategory) &&
                (query.isBlank() || "${app.name} ${app.developer} ${app.category}".contains(query, true))
        }
        appCountText.text = "${visibleApps.size} APPS"
        if (visibleApps.isEmpty()) {
            appRow.addView(label(
                if (apps.isEmpty()) "No apps are available in the collection." else "No apps match your search.",
                15,
                secondaryTextColor
            ).apply { setPadding(dp(4), dp(14), 0, 0) })
            appScroll.post { appScroll.scrollTo(0, 0) }
            return
        }
        visibleApps.take(visibleAppLimit).forEach { app ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(if (compactCards) 6 else 10), dp(12), dp(if (compactCards) 6 else 10))
                background = cardBackground(Color.WHITE)
                isFocusable = true
                isClickable = true
                tag = app.id
                contentDescription = "${app.name}, ${app.category}"
                setOnClickListener { selectApp(app) }
                setOnFocusChangeListener { view, focused ->
                    view.animate().scaleX(if (focused) 1.035f else 1f)
                        .scaleY(if (focused) 1.035f else 1f)
                        .setDuration(120)
                        .start()
                    if (focused) selectApp(app)
                    view.background = cardBackground(
                        if (focused) hoverSurfaceColor else Color.WHITE,
                        if (focused) accentColor else Color.rgb(218, 227, 237)
                    )
                }
            }
            val icon = FrameLayout(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.rgb(40, 106, 141), Color.rgb(98, 83, 184))
                ).apply { cornerRadius = dp(16).toFloat() }
            }
            icon.addView(label(app.name.take(1).uppercase(), 27, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
            val iconImage = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "${app.name} icon"
                visibility = View.GONE
                tag = app.iconUrl
            }
            icon.addView(iconImage, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
            val installedIcon = installedAppIcon(app)
            if (installedIcon != null) {
                iconImage.apply {
                    setImageDrawable(installedIcon)
                    visibility = View.VISIBLE
                }
            } else {
                app.iconUrl?.let { loadCatalogIcon(it, iconImage) }
            }
            card.addView(icon, LinearLayout.LayoutParams(dp(cardIconSize), dp(cardIconSize)))
            card.addView(label(app.name, if (compactCards) 16 else 18, primaryTextColor, true).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setPadding(0, dp(if (compactCards) 4 else 8), 0, dp(2))
            })
            card.addView(label(app.category, if (compactCards) 10 else 12, secondaryTextColor).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            })
            val installedVersion = installedVersionCode(app)
            val appState = when {
                installedVersion == null -> "Available to install"
                app.versionCode != null && app.versionCode > installedVersion -> "Update available"
                else -> "Installed · up to date"
            }
            card.addView(label(
                appState,
                if (compactCards) 10 else 12,
                if (appState == "Update available") accentColor else secondaryTextColor,
                appState == "Update available"
            ).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, dp(if (compactCards) 3 else 5), 0, 0)
            })
            appRow.addView(card, LinearLayout.LayoutParams(dp(156), dp(cardHeight)).apply {
                rightMargin = dp(10)
            })
        }
        if (visibleApps.size > visibleAppLimit) {
            appRow.addView(button("Show more apps", surfaceColor) {
                visibleAppLimit += 36
                renderApps()
            }, LinearLayout.LayoutParams(dp(170), dp(72)).apply {
                rightMargin = dp(12)
            })
        }
        appScroll.post {
            val focusedCard = focusedAppId?.let { id ->
                (0 until appRow.childCount)
                    .map { appRow.getChildAt(it) }
                    .firstOrNull { it.tag == id }
            }
            if (focusedCard != null) {
                focusedCard.requestFocus()
            } else {
                appScroll.scrollTo(0, 0)
            }
        }
    }

    private fun selectApp(app: CatalogApp) {
        selectedApp = app
        selectedName.text = app.name
        selectedInitial.text = app.name.firstOrNull()?.uppercase() ?: "▶"
        selectedIcon.tag = app.iconUrl
        selectedIcon.visibility = View.GONE
        val installedIcon = installedAppIcon(app)
        if (installedIcon != null) {
            selectedIcon.setImageDrawable(installedIcon)
            selectedIcon.visibility = View.VISIBLE
        } else {
            app.iconUrl?.let { loadCatalogIcon(it, selectedIcon) }
        }
        val installedVersion = installedVersionCode(app)
        val updateAvailable = installedVersion != null &&
            app.versionCode != null &&
            app.versionCode > installedVersion
        selectedMeta.text = when {
            updateAvailable ->
                "${app.developer}  ·  ${app.category}  ·  Update ${app.version} available"
            installedVersion != null ->
                "${app.developer}  ·  ${app.category}  ·  Installed and up to date"
            app.apkUrl != null ->
                "${app.developer}  ·  ${app.category}  ·  Version ${app.version}"
            else -> "${app.category}  ·  APK unavailable"
        }
        selectedDescription.text = app.description
        installButton.text = when {
            app.apkUrl != null && updateAvailable -> "Update"
            app.apkUrl != null && installedVersion == null -> "Install"
            app.apkUrl != null -> "Open app"
            else -> "APK unavailable"
        }
        installButton.isEnabled = app.apkUrl != null && app.sha256 != null &&
            activeDownloadId == null
        installButton.alpha = if (installButton.isEnabled) 1f else 0.55f
        setStatus(when {
            activeDownloadId != null -> "An app is downloading. Please wait for it to finish."
            installButton.isEnabled -> ""
            else -> "This app has no verified APK in the Innoq collection."
        })
    }

    private fun openSelectedApp() {
        val app = selectedApp ?: return
        val installedVersion = installedVersionCode(app)
        val updateAvailable = installedVersion != null &&
            app.versionCode != null &&
            app.versionCode > installedVersion
        if (installedVersion != null && !updateAvailable) {
            val launchIntent = packageManager.getLeanbackLaunchIntentForPackage(app.packageName)
                ?: packageManager.getLaunchIntentForPackage(app.packageName)
            if (launchIntent == null) {
                setStatus("The installed app does not provide a launch action.")
                return
            }
            try {
                startActivity(launchIntent)
            } catch (exception: android.content.ActivityNotFoundException) {
                setStatus("Could not open the installed app: ${exception.message}")
            }
            return
        }
        if (app.apkUrl != null && app.sha256 != null) {
            installSelectedApp()
            return
        }
        setStatus("This app has no verified APK in the Innoq collection.")
    }

    private fun installedVersionCode(app: CatalogApp): Long? {
        if (app.packageName.isBlank()) return null
        return try {
            val packageInfo = packageManager.getPackageInfo(app.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun installedAppIcon(app: CatalogApp): android.graphics.drawable.Drawable? {
        if (app.packageName.isBlank()) return null
        return try {
            packageManager.getApplicationIcon(app.packageName)
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun loadCatalogIcon(url: String, target: ImageView) {
        iconCache.get(url)?.let { bitmap ->
            target.setImageBitmap(bitmap)
            target.visibility = View.VISIBLE
            return
        }

        Thread {
            var connection: HttpsURLConnection? = null
            try {
                connection = URL(url).openConnection() as? HttpsURLConnection
                    ?: throw IOException("App icons must use HTTPS.")
                connection.connectTimeout = 5_000
                connection.readTimeout = 5_000
                connection.instanceFollowRedirects = false
                if (connection.responseCode !in 200..299) {
                    throw IOException("Icon server returned HTTP ${connection.responseCode}.")
                }
                val bitmap = connection.inputStream.use { BitmapFactory.decodeStream(it) }
                    ?: throw IOException("The app icon could not be decoded.")
                iconCache.put(url, bitmap)
                runOnUiThread {
                    if (target.tag == url) {
                        target.setImageBitmap(bitmap)
                        target.visibility = View.VISIBLE
                    }
                }
            } catch (exception: IOException) {
                android.util.Log.w("InnoqTvStore", "Could not load an app icon.", exception)
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun installSelectedApp() {
        val app = selectedApp ?: return
        val apkUrl = app.apkUrl
        val sha256 = app.sha256
        if (apkUrl == null || sha256 == null || app.packageName.isBlank()) {
            setStatus("This app does not have a verified APK in the Innoq collection.")
            return
        }
        installButton.isEnabled = false
        installButton.alpha = 0.55f
        setStatus("Starting secure download…")
        Thread {
            try {
                val downloadUri = Uri.parse(apkUrl).buildUpon()
                    .appendQueryParameter("versionCode", app.versionCode.toString())
                    .build()
                val id = ApkDownloads.enqueue(
                    this,
                    app.name,
                    app.packageName,
                    app.version,
                    downloadUri.toString(),
                    sha256
                )
                runOnUiThread {
                    setStatus("")
                    startProgressPolling(id)
                }
            } catch (exception: Exception) {
                runOnUiThread {
                    setStatus("Could not start download: ${exception.message ?: "unknown error"}")
                    selectApp(app)
                }
            }
        }.start()
    }

    private fun startProgressPolling(id: Long) {
        activeDownloadId = id
        installButton.isEnabled = false
        installButton.alpha = 0.55f
        downloadProgress.visibility = View.VISIBLE
        downloadProgressText.visibility = View.VISIBLE
        downloadProgress.isIndeterminate = true
        downloadProgressText.text = "Starting download…"
        mainHandler.removeCallbacks(downloadProgressPoll)
        mainHandler.post(downloadProgressPoll)
    }

    private fun finishProgressPolling(id: Long) {
        if (activeDownloadId != id) return
        activeDownloadId = null
        mainHandler.removeCallbacks(downloadProgressPoll)
        downloadProgress.visibility = View.GONE
        downloadProgressText.visibility = View.GONE
        selectedApp?.let { selectApp(it) }
    }

    private fun formatBytes(bytes: Long): String {
        val megabytes = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.ROOT, "%.1f MB", megabytes)
    }

    private fun handleDownload(id: Long) {
        if (!handlingDownloadIds.add(id)) return
        Thread {
            try {
                val result = ApkDownloads.inspect(this, id)
                runOnUiThread {
                    handlingDownloadIds.remove(id)
                    when {
                        result.pending -> Unit
                        result.uri == null -> {
                            finishProgressPolling(id)
                            setStatus(result.error ?: "Download failed.")
                        }
                        !canInstallPackages() -> {
                            finishProgressPolling(id)
                            ApkDownloads.savePendingInstall(this, result.uri)
                            setStatus("Allow Innoq TV Store to install apps, then confirm the installation.")
                            val intent = Intent(
                                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:$packageName")
                            )
                            startActivity(intent)
                        }
                        else -> {
                            finishProgressPolling(id)
                            launchInstaller(result.uri)
                        }
                    }
                }
            } catch (exception: Exception) {
                runOnUiThread {
                    handlingDownloadIds.remove(id)
                    finishProgressPolling(id)
                    setStatus("Could not verify the downloaded APK: ${exception.message}")
                }
            }
        }.start()
    }

    private fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()

    private fun launchInstaller(uri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
            setStatus("APK verified. Android's installer will ask you to confirm.")
        } catch (exception: Exception) {
            setStatus("Could not open Android's package installer: ${exception.message}")
        }
    }

    private fun showEmptyState(message: String) {
        renderCategories()
        renderApps()
        setStatus(message)
    }

    private fun setStatus(message: String) {
        if (::statusText.isInitialized) statusText.text = message
    }

    private fun button(title: String, color: Int, action: () -> Unit): Button =
        Button(this).apply {
            text = title
            textSize = 15f
            isAllCaps = false
            setTextColor(if (color == accentColor) Color.WHITE else primaryTextColor)
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBackground(color, 14)
            isFocusable = true
            setOnFocusChangeListener { view, focused ->
                val focusColor = if (focused) accentColor else color
                view.background = roundedBackground(focusColor, 14)
                view.scaleX = if (focused) 1.04f else 1f
                view.scaleY = if (focused) 1.04f else 1f
                setTextColor(if (focusColor == accentColor) Color.WHITE else primaryTextColor)
            }
            setOnClickListener { action() }
        }

    private fun label(text: String, size: Int, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun roundedBackground(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun cardBackground(
        color: Int,
        borderColor: Int = Color.argb(34, 165, 187, 225)
    ): GradientDrawable =
        roundedBackground(color, 14).apply {
            setStroke(dp(1), borderColor)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
