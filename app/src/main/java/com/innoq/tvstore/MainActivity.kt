package com.innoq.tvstore

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class MainActivity : Activity() {
    private val backgroundColor = Color.rgb(13, 18, 33)
    private val surfaceColor = Color.rgb(21, 29, 48)
    private val raisedSurfaceColor = Color.rgb(27, 39, 64)
    private val hoverSurfaceColor = Color.rgb(36, 50, 81)
    private val accentColor = Color.rgb(68, 185, 232)
    private val secondaryTextColor = Color.rgb(158, 172, 194)
    private val preferences by lazy { getSharedPreferences("innoq_store", Context.MODE_PRIVATE) }

    private lateinit var catalogUrlInput: EditText
    private lateinit var searchInput: EditText
    private lateinit var categoryRow: LinearLayout
    private lateinit var appRow: LinearLayout
    private lateinit var selectedName: TextView
    private lateinit var selectedMeta: TextView
    private lateinit var selectedDescription: TextView
    private lateinit var installButton: Button
    private lateinit var statusText: TextView

    private var apps: List<CatalogApp> = emptyList()
    private var selectedApp: CatalogApp? = null
    private var activeCategory = "All"
    private var visibleAppLimit = 36
    private var receiverRegistered = false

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
        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        buildScreen()
        preferences.getString("catalog_url", "")?.let { catalogUrlInput.setText(it) }
        loadBundledCatalog()
        if (catalogUrlInput.text.isNotBlank()) loadCatalog()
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
            ApkDownloads.getTrackedDownloads(this).forEach { handleDownload(it) }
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
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(42), dp(28), dp(42), dp(24))
            setBackgroundColor(backgroundColor)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(page)
        }
        setContentView(scroll)

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(ImageView(this).apply {
            setImageResource(R.drawable.innoq_store_icon)
            contentDescription = "Innoq TV Store"
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        brand.addView(label("innoq", 20, Color.WHITE, true).apply {
            setPadding(dp(12), 0, dp(4), 0)
        })
        brand.addView(label("store", 20, secondaryTextColor))
        page.addView(brand, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(48)
        ).apply { bottomMargin = dp(22) })

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val heroCopy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        heroCopy.addView(label("A BIG-SCREEN APP EXPERIENCE", 12, accentColor, true))
        heroCopy.addView(label("Your TV.", 34, Color.WHITE, true).apply {
            setPadding(0, dp(12), 0, 0)
        })
        val heroTitle = SpannableString("More to watch.")
        heroTitle.setSpan(
            ForegroundColorSpan(accentColor),
            "More to ".length,
            heroTitle.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        heroCopy.addView(TextView(this).apply {
            text = heroTitle
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        heroCopy.addView(label(
            "Discover Android TV apps and open their Aptoide results.",
            16,
            secondaryTextColor
        ).apply { setPadding(0, dp(12), 0, 0) })
        hero.addView(heroCopy, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        hero.addView(ImageView(this).apply {
            setImageResource(R.drawable.innoq_store_icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(40, 106, 141), Color.rgb(98, 83, 184))
            ).apply { cornerRadius = dp(18).toFloat() }
            contentDescription = null
        }, LinearLayout.LayoutParams(dp(126), dp(126)).apply { leftMargin = dp(20) })
        page.addView(hero, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(24) })

        page.addView(label("THE INNOQ COLLECTION", 12, Color.rgb(163, 151, 255), true))
        page.addView(label("Find your next TV app", 27, Color.WHITE, true).apply {
            setPadding(0, dp(8), 0, dp(4))
        })
        page.addView(label(
            "Open Aptoide to check availability and install.",
            14,
            secondaryTextColor
        ).apply { setPadding(0, 0, 0, dp(14)) })

        searchInput = EditText(this).apply {
            setSingleLine(true)
            hint = "Search apps, categories and creators"
            textSize = 16f
            setTextColor(Color.WHITE)
            setHintTextColor(secondaryTextColor)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = roundedBackground(surfaceColor, 12)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    visibleAppLimit = 36
                    renderApps()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        page.addView(searchInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(50)
        ).apply { bottomMargin = dp(14) })

        val urlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(14))
        }
        catalogUrlInput = EditText(this).apply {
            setSingleLine(true)
            hint = "Optional HTTPS Innoq APK catalog URL"
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(secondaryTextColor)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            imeOptions = EditorInfo.IME_ACTION_GO
            background = roundedBackground(surfaceColor, 12)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    loadCatalog()
                    true
                } else false
            }
        }
        urlRow.addView(catalogUrlInput, LinearLayout.LayoutParams(0, dp(48), 1f))
        urlRow.addView(button("Load catalog", accentColor) { loadCatalog() }.apply {
            setOnFocusChangeListener { view, focused -> view.alpha = if (focused) 1f else 0.88f }
        }, LinearLayout.LayoutParams(dp(138), dp(48)).apply { leftMargin = dp(10) })
        page.addView(label("OPTIONAL INNOQ APK CATALOG", 12, secondaryTextColor, true).apply {
            setPadding(0, 0, 0, dp(7))
        })
        page.addView(urlRow)

        page.addView(label("BROWSE CATEGORIES", 12, secondaryTextColor, true))
        categoryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(9), 0, dp(16))
        }
        page.addView(categoryRow)

        page.addView(label("TV apps", 22, Color.WHITE, true))
        page.addView(label("Browse the collection and open Aptoide results.", 14, secondaryTextColor).apply {
            setPadding(0, dp(3), 0, dp(12))
        })
        val appScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFocusable = false
        }
        appRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        appScroll.addView(appRow)
        page.addView(appScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(202)
        ))

        page.addView(label("App details", 20, Color.WHITE, true).apply {
            setPadding(0, dp(22), 0, dp(9))
        })
        selectedName = label("Select an app", 25, Color.WHITE, true)
        selectedMeta = label("", 14, secondaryTextColor)
        selectedDescription = label("Choose a title above to see its details.", 16, secondaryTextColor)
        page.addView(selectedName)
        page.addView(selectedMeta.apply { setPadding(0, dp(6), 0, dp(8)) })
        page.addView(selectedDescription)
        installButton = button("Open Aptoide", accentColor) { openSelectedApp() }.apply {
            isEnabled = false
            alpha = 0.55f
        }
        page.addView(installButton, LinearLayout.LayoutParams(dp(220), dp(54)).apply {
            topMargin = dp(14)
        })
        statusText = label("", 14, secondaryTextColor).apply {
            setPadding(0, dp(14), 0, 0)
        }
        page.addView(statusText)
        page.addView(label(
            "Aptoide handles its listings. Innoq APKs are SHA-256 verified before Android installation.",
            12,
            secondaryTextColor
        ).apply {
            setPadding(0, dp(18), 0, 0)
        })
    }

    private fun loadCatalog() {
        val catalogUrl = catalogUrlInput.text.toString().trim()
        if (!catalogUrl.startsWith("https://", ignoreCase = true)) {
            setStatus("Enter a secure HTTPS catalog URL.")
            return
        }
        preferences.edit().putString("catalog_url", catalogUrl).apply()
        setStatus("Loading catalog…")
        Thread {
            try {
                val connection = URL(catalogUrl).openConnection() as? HttpsURLConnection
                    ?: throw IOException("The catalog must use HTTPS.")
                connection.connectTimeout = 12_000
                connection.readTimeout = 12_000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/json")
                try {
                    if (connection.responseCode !in 200..299) {
                        throw IOException("Catalog server returned HTTP ${connection.responseCode}.")
                    }
                    val json = readLimited(connection, 2 * 1024 * 1024)
                    val loadedApps = parseCatalog(json)
                    runOnUiThread {
                        apps = loadedApps
                        activeCategory = "All"
                        visibleAppLimit = 36
                        renderCategories()
                        renderApps()
                        setStatus(if (loadedApps.isEmpty()) {
                            "No compatible TV apps are available in this catalog."
                        } else {
                            "${loadedApps.size} app${if (loadedApps.size == 1) "" else "s"} loaded. Aptoide handles listing availability and installation."
                        })
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (exception: Exception) {
                val message = exception.message ?: "Could not load the catalog."
                runOnUiThread { setStatus("Catalog error: $message") }
            }
        }.start()
    }

    private fun loadBundledCatalog() {
        try {
            val json = assets.open("catalog.json").bufferedReader().use { it.readText() }
            apps = parseCatalog(json)
            activeCategory = "All"
            renderCategories()
            renderApps()
            setStatus(
                "${apps.size} app links loaded. Open Aptoide to view availability and install."
            )
        } catch (exception: IOException) {
            showEmptyState("Could not read the built-in app catalog: ${exception.message}")
        } catch (exception: JSONException) {
            showEmptyState("The built-in app catalog is invalid: ${exception.message}")
        }
    }

    @Throws(IOException::class)
    private fun readLimited(connection: HttpsURLConnection, limit: Int): String {
        connection.connect()
        val stream = connection.inputStream
        stream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > limit) throw IOException("Catalog is larger than 2 MB.")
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
            val apkUrl = item.optString("apkUrl", "").takeIf { it.isNotBlank() }
            val sha256 = item.optString("sha256", "").lowercase().takeIf { it.isNotBlank() }
            val aptoideStoreUrl = item.optString("aptoideStoreUrl", "").takeIf { it.isNotBlank() }
            val storeSearch = item.optBoolean("storeSearch", false)
            val isNameOnlyEntry =
                !item.optBoolean("innoqHosted", !storeSearch) || storeSearch
            val hasApkData = packageName.isNotBlank() || apkUrl != null || sha256 != null
            val minApi = item.optInt("minApi", 21)
            val maxApi = item.optInt("maxApi", 29)

            if (!hasApkData && !isNameOnlyEntry) continue
            if (!item.optBoolean("tvSupported", !hasApkData)) continue
            if (minApi > Build.VERSION.SDK_INT || maxApi < Build.VERSION.SDK_INT) continue
            if (hasApkData) {
                if (!packageName.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+"))) {
                    throw IOException("Invalid package name for \"$name\".")
                }
                if (apkUrl == null || sha256 == null ||
                    !URL(apkUrl).protocol.equals("https", ignoreCase = true) ||
                    !sha256.matches(Regex("[a-f0-9]{64}"))) {
                    throw IOException("App \"$name\" needs an HTTPS APK URL and a SHA-256 checksum.")
                }
            } else if (!isOfficialAptoideSearch(aptoideStoreUrl)) {
                throw IOException("App \"$name\" needs a valid Aptoide search URL.")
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
                    apkUrl = apkUrl,
                    sha256 = sha256,
                    aptoideStoreUrl = if (hasApkData) null else aptoideStoreUrl
                )
            )
        }
        return result
    }

    private fun isOfficialAptoideSearch(url: String?): Boolean {
        if (url == null) return false
        return try {
            val uri = URL(url)
            uri.protocol.equals("https", true) &&
                uri.host.equals("en.aptoide.com", true) &&
                uri.path == "/search" &&
                uri.query?.contains("query=") == true
        } catch (_: IOException) {
            false
        }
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
                textSize = 14f
                setPadding(dp(14), 0, dp(14), 0)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)).apply {
                rightMargin = dp(8)
            })
        }
    }

    private fun renderApps() {
        if (!::appRow.isInitialized) return
        appRow.removeAllViews()
        val query = if (::searchInput.isInitialized) searchInput.text.toString().trim() else ""
        val visibleApps = apps.filter { app ->
            (activeCategory == "All" || app.category == activeCategory) &&
                (query.isBlank() || "${app.name} ${app.developer} ${app.category}".contains(query, true))
        }
        if (visibleApps.isEmpty()) {
            appRow.addView(label(
                if (apps.isEmpty()) "Load a catalog to see available apps." else "No apps match your search.",
                15,
                secondaryTextColor
            ).apply { setPadding(dp(4), dp(14), 0, 0) })
            return
        }
        visibleApps.take(visibleAppLimit).forEach { app ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18), dp(14), dp(18), dp(14))
                background = cardBackground(raisedSurfaceColor)
                isFocusable = true
                isClickable = true
                contentDescription = "${app.name}, ${app.category}"
                setOnClickListener { selectApp(app) }
                setOnFocusChangeListener { view, focused ->
                    view.background = cardBackground(
                        if (focused) hoverSurfaceColor else raisedSurfaceColor,
                        if (focused) accentColor else Color.argb(34, 165, 187, 225)
                    )
                }
            }
            card.addView(label(app.name.take(1).uppercase(), 27, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.rgb(40, 106, 141), Color.rgb(98, 83, 184))
                ).apply { cornerRadius = dp(12).toFloat() }
            }, LinearLayout.LayoutParams(dp(52), dp(52)))
            card.addView(label(app.name, 18, Color.WHITE, true).apply {
                maxLines = 1
                setPadding(0, dp(12), 0, dp(3))
            })
            card.addView(label(app.category, 13, secondaryTextColor))
            appRow.addView(card, LinearLayout.LayoutParams(dp(220), dp(184)).apply {
                rightMargin = dp(12)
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
    }

    private fun selectApp(app: CatalogApp) {
        selectedApp = app
        selectedName.text = app.name
        selectedMeta.text = when {
            app.apkUrl != null ->
                "${app.developer}  ·  ${app.category}  ·  Version ${app.version}"
            app.aptoideStoreUrl != null ->
                "${app.category}  ·  Open the Aptoide result to check availability"
            else -> "${app.category}  ·  No installation source available"
        }
        selectedDescription.text = app.description
        installButton.text = when {
            app.apkUrl != null -> "Download and install"
            app.aptoideStoreUrl != null -> "Open Aptoide"
            else -> "Not available"
        }
        installButton.isEnabled = app.apkUrl != null && app.sha256 != null || app.aptoideStoreUrl != null
        installButton.alpha = if (installButton.isEnabled) 1f else 0.55f
        setStatus(if (app.aptoideStoreUrl != null) {
            "Aptoide will show available options for this app."
        } else if (installButton.isEnabled) {
            ""
        } else {
            "This app has no available installation source."
        })
    }

    private fun openSelectedApp() {
        val app = selectedApp ?: return
        if (app.apkUrl != null && app.sha256 != null) {
            installSelectedApp()
            return
        }
        val aptoideStoreUrl = app.aptoideStoreUrl
        if (aptoideStoreUrl == null) {
            setStatus("This app has no available installation source.")
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(aptoideStoreUrl)))
            setStatus("Opened Aptoide. Follow its installation steps.")
        } catch (exception: android.content.ActivityNotFoundException) {
            setStatus("No browser or Aptoide app is available to open this result.")
        }
    }

    private fun installSelectedApp() {
        val app = selectedApp ?: return
        val apkUrl = app.apkUrl
        val sha256 = app.sha256
        if (apkUrl == null || sha256 == null || app.packageName.isBlank()) {
            setStatus("This app does not have a verified Innoq APK. Open its Aptoide result instead.")
            return
        }
        installButton.isEnabled = false
        setStatus("Starting secure download…")
        Thread {
            try {
                val id = ApkDownloads.enqueue(
                    this,
                    app.name,
                    app.packageName,
                    app.version,
                    apkUrl,
                    sha256
                )
                runOnUiThread { setStatus("Downloading ${app.name}. Android will show download progress.") }
            } catch (exception: Exception) {
                runOnUiThread { setStatus("Could not start download: ${exception.message ?: "unknown error"}") }
            } finally {
                runOnUiThread {
                    installButton.isEnabled = true
                    installButton.alpha = 1f
                }
            }
        }.start()
    }

    private fun handleDownload(id: Long) {
        Thread {
            try {
                val result = ApkDownloads.inspect(this, id)
                runOnUiThread {
                    when {
                        result.pending -> Unit
                        result.uri == null -> setStatus(result.error ?: "Download failed.")
                        !canInstallPackages() -> {
                            ApkDownloads.savePendingInstall(this, result.uri)
                            setStatus("Allow Innoq TV Store to install apps, then confirm the installation.")
                            val intent = Intent(
                                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:$packageName")
                            )
                            startActivity(intent)
                        }
                        else -> launchInstaller(result.uri)
                    }
                }
            } catch (exception: Exception) {
                runOnUiThread { setStatus("Could not verify the downloaded APK: ${exception.message}") }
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
            setStatus("APK verified. Confirm the installation in Android's installer.")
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
            setTextColor(if (color == accentColor) backgroundColor else Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBackground(color, 12)
            isFocusable = true
            setOnFocusChangeListener { view, focused ->
                val focusColor = if (focused) accentColor else color
                view.background = roundedBackground(focusColor, 12)
                setTextColor(if (focusColor == accentColor) backgroundColor else Color.WHITE)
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
