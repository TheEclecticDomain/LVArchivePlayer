package theeclecticdomain.lvarchiveplayer.reader

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import theeclecticdomain.lvarchiveplayer.BuildConfig
import theeclecticdomain.lvarchiveplayer.R
import theeclecticdomain.lvarchiveplayer.data.progress.EbookProgressStore
import theeclecticdomain.lvarchiveplayer.data.progress.ReadiumProgressStore
import theeclecticdomain.lvarchiveplayer.playback.tts.TtsBookSpec
import theeclecticdomain.lvarchiveplayer.playback.tts.TtsSourceBadge
import theeclecticdomain.lvarchiveplayer.playback.tts.startTtsPlayer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.flatten
import org.readium.r2.shared.publication.services.locateProgression
import org.readium.r2.shared.publication.services.positions
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.toUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser

@OptIn(ExperimentalReadiumApi::class)
class ReadiumReaderActivity : FragmentActivity() {


    companion object {
        private const val EXTRA_BOOK_ID = "book_id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_EPUB_URL = "epub_url"
        private const val EXTRA_INITIAL_PROGRESSION = "initial_progression"
        private const val EXTRA_SOURCE_AUDIOBOOK_ID = "source_audiobook_id"
        private const val EXTRA_FORCE_INITIAL_PROGRESSION = "force_initial_progression"

        fun newIntent(
            context: Context,
            bookId: String,
            title: String,
            epubUrl: String,
            initialProgression: Float? = null,
            sourceAudiobookId: String? = null,
            forceOpenAtInitialProgression: Boolean = false,
        ): Intent {
            return Intent(context, ReadiumReaderActivity::class.java).apply {
                putExtra(EXTRA_BOOK_ID, bookId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_EPUB_URL, epubUrl)
                if (initialProgression != null) putExtra(EXTRA_INITIAL_PROGRESSION, initialProgression)
                if (!sourceAudiobookId.isNullOrBlank()) putExtra(EXTRA_SOURCE_AUDIOBOOK_ID, sourceAudiobookId)
                putExtra(EXTRA_FORCE_INITIAL_PROGRESSION, forceOpenAtInitialProgression)
            }
        }
    }

    private lateinit var readiumRoot: FrameLayout
    private lateinit var readiumContainer: FrameLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var txtReaderTitle: TextView
    private lateinit var txtReaderStatus: TextView
    private lateinit var txtBottomMode: TextView
    private lateinit var btnCloseReader: ImageButton
    private lateinit var btnReaderToc: ImageButton
    private lateinit var btnReaderTts: ImageButton
    private lateinit var btnReaderSettings: ImageButton
    private lateinit var btnPrevPage: ImageButton
    private lateinit var btnNextPage: ImageButton

    private val mainHandler = Handler(Looper.getMainLooper())
    private val chromeHideRunnable = Runnable { setChromeVisible(false) }
    private val insetsController by lazy { WindowInsetsControllerCompat(window, readiumRoot) }

    private var navigatorFragment: EpubNavigatorFragment? = null
    private var publication: Publication? = null
    private var publicationPositions: List<Locator> = emptyList()
    private var bookId: String = ""
    private var readerPrefs: ReadiumReaderPrefs.State = ReadiumReaderPrefs.State()
    private var isChromeVisible: Boolean = true
    private var initialProgression: Float? = null
    private var forceInitialProgression: Boolean = false
    private var sourceAudiobookId: String? = null
    private var initialOverrideJob: Job? = null
    private var progressNavigateJob: Job? = null
    private var navigatorReadyAtMs: Long = 0L
    private var navigatorHasLocator: Boolean = false
    private lateinit var revealChromeOnBackCallback: OnBackPressedCallback

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_readium_reader)

        bindViews()
        applyInsets()
        configureSystemBars()

        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        if (title.isNotBlank()) {
            this.title = title
            txtReaderTitle.text = title
        }

        bookId = intent.getStringExtra(EXTRA_BOOK_ID).orEmpty()
        val epubUrl = intent.getStringExtra(EXTRA_EPUB_URL).orEmpty()
        initialProgression = if (intent.hasExtra(EXTRA_INITIAL_PROGRESSION)) {
            intent.getFloatExtra(EXTRA_INITIAL_PROGRESSION, 0f).coerceIn(0f, 1f)
        } else null
        sourceAudiobookId = intent.getStringExtra(EXTRA_SOURCE_AUDIOBOOK_ID)?.trim()?.takeIf { it.isNotBlank() }
        forceInitialProgression = intent.getBooleanExtra(EXTRA_FORCE_INITIAL_PROGRESSION, false)

        if (bookId.isBlank() || epubUrl.isBlank()) {
            finish()
            return
        }

        readerPrefs = ReadiumReaderPrefs.load(this)
        updateModeLabel(readerPrefs)
        wireChrome()
        configureBackHandling()
        setChromeVisible(true, animate = false)

        lifecycleScope.launch {
            runCatching {
                openBookWithRecovery(bookId = bookId, epubUrl = epubUrl)
            }.onFailure { t ->
                Log.e("ReadiumReader", "Failed to open EPUB for bookId=$bookId", t)
                txtReaderStatus.text = "Failed to open EPUB"
                finish()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (isChromeVisible) showSystemBars() else hideSystemBars()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(chromeHideRunnable)
        initialOverrideJob?.cancel()
        progressNavigateJob?.cancel()
        super.onDestroy()
    }

    private fun configureBackHandling() {
        revealChromeOnBackCallback = object : OnBackPressedCallback(enabled = !isChromeVisible) {
            override fun handleOnBackPressed() {
                setChromeVisible(true)
            }
        }
        onBackPressedDispatcher.addCallback(this, revealChromeOnBackCallback)
    }

    private fun bindViews() {
        readiumRoot = findViewById(R.id.readiumRoot)
        readiumContainer = findViewById(R.id.readiumContainer)
        topBar = findViewById(R.id.topBar)
        bottomBar = findViewById(R.id.bottomBar)
        txtReaderTitle = findViewById(R.id.txtReaderTitle)
        txtReaderStatus = findViewById(R.id.txtReaderStatus)
        txtBottomMode = findViewById(R.id.txtBottomMode)
        btnCloseReader = findViewById(R.id.btnCloseReader)
        btnReaderToc = findViewById(R.id.btnReaderToc)
        btnReaderTts = findViewById(R.id.btnReaderTts)
        btnReaderSettings = findViewById(R.id.btnReaderSettings)
        btnPrevPage = findViewById(R.id.btnPrevPage)
        btnNextPage = findViewById(R.id.btnNextPage)
    }

    private fun applyInsets() {
        val topStart = topBar.paddingTop
        val bottomStart = bottomBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(readiumRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topBar.setPadding(topBar.paddingLeft, topStart + bars.top, topBar.paddingRight, topBar.paddingBottom)
            bottomBar.setPadding(bottomBar.paddingLeft, bottomBar.paddingTop, bottomBar.paddingRight, bottomStart + bars.bottom)
            insets
        }
    }

    private fun configureSystemBars() {
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun wireChrome() {
        btnCloseReader.setOnClickListener { finish() }
        btnReaderToc.setOnClickListener {
            setChromeVisible(true)
            showTocDialog()
        }
        btnReaderTts.setOnClickListener {
            setChromeVisible(true)
            val spec = TtsBookSpec(
                bookId = bookId,
                title = txtReaderTitle.text?.toString().orEmpty().ifBlank { "Book" },
                author = null,
                coverUrl = null,
                sourceUrl = intent.getStringExtra(EXTRA_EPUB_URL).orEmpty(),
                formatHint = "epub",
                language = null,
                sourceBadge = if (bookId.startsWith("local_")) TtsSourceBadge.LOCAL else TtsSourceBadge.BOOK_TEXT,
                pairedAudiobookId = sourceAudiobookId,
            )
            startTtsPlayer(this, spec, currentReaderProgress())
        }
        btnReaderSettings.setOnClickListener {
            setChromeVisible(true)
            showSettingsDialog()
        }
        btnPrevPage.setOnClickListener {
            handlePreviousAction()
        }
        btnNextPage.setOnClickListener {
            handleNextAction()
        }
    }

    private fun setChromeVisible(visible: Boolean, animate: Boolean = true) {
        isChromeVisible = visible
        if (::revealChromeOnBackCallback.isInitialized) {
            revealChromeOnBackCallback.isEnabled = !visible
        }
        mainHandler.removeCallbacks(chromeHideRunnable)
        val bars = listOf<View>(topBar, bottomBar)
        if (visible) {
            bars.forEach { bar ->
                bar.visibility = View.VISIBLE
                if (animate) bar.animate().alpha(1f).setDuration(180L).start() else bar.alpha = 1f
            }
            showSystemBars()
            scheduleAutoHide()
        } else {
            bars.forEach { bar ->
                if (animate) {
                    bar.animate().alpha(0f).setDuration(180L).withEndAction { bar.visibility = View.GONE }.start()
                } else {
                    bar.alpha = 0f
                    bar.visibility = View.GONE
                }
            }
            hideSystemBars()
        }
    }

    private fun toggleChrome() = setChromeVisible(!isChromeVisible)

    private fun scheduleAutoHide(delayMs: Long = 2500L) {
        mainHandler.removeCallbacks(chromeHideRunnable)
        mainHandler.postDelayed(chromeHideRunnable, delayMs)
    }

    private fun showSystemBars() {
        insetsController.show(WindowInsetsCompat.Type.systemBars())
    }

    private fun hideSystemBars() {
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    private suspend fun openBookWithRecovery(bookId: String, epubUrl: String) {
        try {
            val localFile = withContext(Dispatchers.IO) {
                downloadOrReuseEpub(bookId = bookId, epubUrl = epubUrl, forceRefresh = false)
            }
            Log.e(
                "ReadiumReader",
                "Opening EPUB bookId=$bookId path=${localFile.absolutePath} exists=${localFile.exists()} size=${localFile.length()}"
            )
            openPublication(bookId = bookId, epubFile = localFile)
        } catch (first: Throwable) {
            Log.e("ReadiumReader", "Initial EPUB open failed for bookId=$bookId. Retrying with fresh cache.", first)
            withContext(Dispatchers.IO) {
                clearCachedEpub(bookId)
            }
            val refreshedFile = withContext(Dispatchers.IO) {
                downloadOrReuseEpub(bookId = bookId, epubUrl = epubUrl, forceRefresh = true)
            }
            Log.e(
                "ReadiumReader",
                "Retrying EPUB open bookId=$bookId path=${refreshedFile.absolutePath} exists=${refreshedFile.exists()} size=${refreshedFile.length()}"
            )
            openPublication(bookId = bookId, epubFile = refreshedFile)
        }
    }

    private suspend fun openPublication(bookId: String, epubFile: File) {
        val httpClient = DefaultHttpClient()
        val assetRetriever = AssetRetriever(contentResolver = contentResolver, httpClient = httpClient)
        val publicationOpener = PublicationOpener(
            publicationParser = DefaultPublicationParser(
                context = this,
                httpClient = httpClient,
                assetRetriever = assetRetriever,
                pdfFactory = null
            )
        )

        val asset = assetRetriever.retrieve(epubFile.toUrl())
            .getOrElse { throw IllegalStateException("Failed to retrieve EPUB asset: $it") }
        val openedPublication = publicationOpener.open(asset, allowUserInteraction = true)
            .getOrElse { throw IllegalStateException("Failed to open EPUB: $it") }

        publication = openedPublication
        publicationPositions = emptyList()
        if (forceInitialProgression && initialProgression != null) {
            ReadiumProgressStore.clearLocator(this, bookId)
            ReadiumProgressStore.clearProgression(this, bookId)
        }
        val savedLocator = if (forceInitialProgression && initialProgression != null) {
            null
        } else {
            ReadiumProgressStore.loadLocator(this, bookId)
        }
        val shouldReapplyProgressAfterPositions = initialProgression != null && (forceInitialProgression || savedLocator == null)
        lifecycleScope.launch {
            publicationPositions = runCatching { openedPublication.positions() }.getOrDefault(emptyList<Locator>())
            val progress = initialProgression
            if (progress != null && shouldReapplyProgressAfterPositions && publicationPositions.isNotEmpty()) {
                navigateToApproximateProgression(progress, animated = false)
            }
        }
        val navigatorFactory = EpubNavigatorFactory(openedPublication)
        val fragmentFactory = navigatorFactory.createFragmentFactory(
            initialLocator = savedLocator,
            initialPreferences = readerPrefs.toEpubPreferences(),
            configuration = EpubNavigatorFragment.Configuration(
                disablePageTurnsWhileScrolling = false,
            )
        )

        supportFragmentManager.fragmentFactory = fragmentFactory
        val fragment = supportFragmentManager.fragmentFactory.instantiate(
            classLoader,
            EpubNavigatorFragment::class.java.name
        ) as EpubNavigatorFragment

        supportFragmentManager.beginTransaction()
            .replace(readiumContainer.id, fragment, "readium_reader")
            .commitNow()

        navigatorFragment = fragment
        installReadiumInput(fragment)
        EbookProgressStore.markRecent(this, bookId)

        if (initialProgression != null && (forceInitialProgression || savedLocator == null)) {
            applyInitialProgressionOverride(initialProgression ?: 0f)
        }

        txtReaderStatus.text = if (!sourceAudiobookId.isNullOrBlank()) {
            "Opened at audiobook position"
        } else {
            "Ready"
        }
        scheduleAutoHide(1800L)

        lifecycleScope.launch {
            fragment.currentLocator.collectLatest { locator ->
                val safeLocator = locator ?: return@collectLatest
                if (!navigatorHasLocator) {
                    navigatorHasLocator = true
                    navigatorReadyAtMs = SystemClock.elapsedRealtime()
                }
                val progression = (
                    safeLocator.locations.totalProgression ?: safeLocator.locations.progression ?: 0.0
                    ).toFloat().coerceIn(0f, 1f)
                val percent = (progression * 100f).roundToInt().coerceIn(0, 100)
                txtReaderStatus.text = "$percent% read • ${if (readerPrefs.scroll) "Scroll" else "Paged"}"
                ReadiumProgressStore.saveLocator(this@ReadiumReaderActivity, bookId, safeLocator)
                ReadiumProgressStore.saveProgression(this@ReadiumReaderActivity, bookId, progression)
            }
        }

    }

    private fun handlePreviousAction() {
        if (readerPrefs.scroll) goToAdjacentReadingOrderItem(-1) else navigatorFragment?.goBackward(animated = true)
        scheduleAutoHide()
    }

    private fun handleNextAction() {
        if (readerPrefs.scroll) goToAdjacentReadingOrderItem(1) else navigatorFragment?.goForward(animated = true)
        scheduleAutoHide()
    }

    private fun goToAdjacentReadingOrderItem(direction: Int) {
        val publication = publication ?: return
        val navigator = navigatorFragment ?: return
        val readingOrder = publication.readingOrder.filter { normalizeResourceHref(it.href).isNotBlank() }
        if (readingOrder.isEmpty()) return
        val currentIndex = currentReadingOrderIndex(readingOrder)
        val fallbackIndex = if (direction > 0) 0 else readingOrder.lastIndex
        val baseIndex = currentIndex ?: fallbackIndex
        val targetIndex = (baseIndex + direction).coerceIn(0, readingOrder.lastIndex)
        if (targetIndex == currentIndex) return
        navigator.go(readingOrder[targetIndex], animated = true)
    }

    private fun currentReadingOrderIndex(readingOrder: List<org.readium.r2.shared.publication.Link>): Int? {
        val currentHref = navigatorFragment?.currentLocator?.value?.href
            ?: (if (forceInitialProgression && initialProgression != null) null else ReadiumProgressStore.loadLocator(this, bookId)?.href)
            ?: return null
        val currentResource = normalizeResourceHref(currentHref)
        val exact = readingOrder.indexOfFirst { normalizeResourceHref(it.href) == currentResource }
        if (exact >= 0) return exact
        return readingOrder.indexOfFirst { item ->
            val candidate = normalizeResourceHref(item.href)
            candidate.endsWith(currentResource) || currentResource.endsWith(candidate)
        }.takeIf { it >= 0 }
    }

    private fun normalizeResourceHref(raw: Any?): String {
        val text = raw?.toString()?.trim().orEmpty()
        if (text.isBlank()) return ""
        return text.substringBefore('#').substringBefore('?').trim().removePrefix("file://")
    }



    private fun installReadiumInput(fragment: EpubNavigatorFragment) {
        fragment.addInputListener(
            DirectionalNavigationAdapter(
                navigator = fragment,
                handleTapsWhileScrolling = true,
                animatedTransition = true
            )
        )
        fragment.addInputListener(object : InputListener {
            override fun onTap(event: TapEvent): Boolean {
                toggleChrome()
                return true
            }
        })
    }

    private fun showTocDialog() {
        val publication = publication ?: return
        val navigator = navigatorFragment ?: return
        val toc = publication.tableOfContents.flatten().filter { !it.title.isNullOrBlank() }
        if (toc.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Contents")
                .setMessage("This EPUB does not expose a table of contents.")
                .setPositiveButton("Close", null)
                .show()
            return
        }
        val labels = toc.mapIndexed { index, link ->
            link.title?.trim().orEmpty().ifBlank { "Chapter ${index + 1}" }
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Contents")
            .setItems(labels) { dialog, which ->
                navigator.go(toc[which], animated = true)
                scheduleAutoHide()
                dialog.dismiss()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showSettingsDialog() {
        val publication = publication ?: return
        val factory = EpubNavigatorFactory(publication)
        val editor = factory.createPreferencesEditor(readerPrefs.toEpubPreferences())
        val items = mutableListOf(
            "Increase text size",
            "Decrease text size",
            "Increase line spacing",
            "Decrease line spacing",
            if (readerPrefs.scroll) "Switch to paged mode" else "Switch to scroll mode",
            "Reset reader settings"
        )

        AlertDialog.Builder(this)
            .setTitle("Reader settings")
            .setItems(items.toTypedArray()) { dialog, which ->
                when (items[which]) {
                    "Increase text size" -> editor.fontSize.increment()
                    "Decrease text size" -> editor.fontSize.decrement()
                    "Increase line spacing" -> editor.lineHeight.increment()
                    "Decrease line spacing" -> editor.lineHeight.decrement()
                    "Switch to paged mode", "Switch to scroll mode" -> editor.scroll.set(!readerPrefs.scroll)
                    "Reset reader settings" -> editor.clear()
                }
                val newState = ReadiumReaderPrefs.State.from(editor.preferences)
                applyReaderPrefs(newState)
                dialog.dismiss()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun applyReaderPrefs(newState: ReadiumReaderPrefs.State) {
        readerPrefs = newState
        ReadiumReaderPrefs.save(this, newState)
        updateModeLabel(newState)
        navigatorFragment?.submitPreferences(newState.toEpubPreferences())
        setChromeVisible(true)
    }

    private fun updateModeLabel(state: ReadiumReaderPrefs.State) {
        txtBottomMode.text = buildString {
            append(if (state.scroll) "Scroll" else "Paged")
            append(" • Text ")
            append(formatValue(state.fontSize))
            append(" • Spacing ")
            append(formatValue(state.lineHeight))
        }
    }

    private fun formatValue(v: Double): String = String.format("%.1f", v)


    private fun applyInitialProgressionOverride(progress: Float) {
        initialOverrideJob?.cancel()
        navigateToApproximateProgression(progress, animated = false)
        initialOverrideJob = lifecycleScope.launch {
            val checkpoints = listOf(250L, 900L, 1800L)
            for (waitMs in checkpoints) {
                delay(waitMs)
                navigateToApproximateProgression(progress, animated = false)
            }
        }
    }


    private fun currentReaderProgress(): Float {
        val locator = navigatorFragment?.currentLocator?.value ?: ReadiumProgressStore.loadLocator(this, bookId)
        return ((locator?.locations?.totalProgression ?: locator?.locations?.progression ?: 0.0).toFloat()).coerceIn(0f, 1f)
    }

    private fun navigateToApproximateProgression(progress: Float, animated: Boolean) {
        val navigator = navigatorFragment ?: return
        val clamped = progress.coerceIn(0f, 1f)

        val currentProgress = currentReaderProgress()
        if (abs(currentProgress - clamped) < 0.0065f) return

        val pub = publication
        if (pub != null) {
            progressNavigateJob?.cancel()
            progressNavigateJob = lifecycleScope.launch {
                val located = runCatching { pub.locateProgression(clamped.toDouble()) }.getOrNull()
                if (located != null) {
                    val currentPosition = navigator.currentLocator.value?.locations?.position
                    val targetPosition = located.locations.position
                    if (currentPosition != null && targetPosition != null && abs(currentPosition - targetPosition) <= 1) return@launch
                    navigator.go(located, animated = animated)
                    return@launch
                }

                val positions = publicationPositions
                if (positions.isNotEmpty()) {
                    val targetIndex = (clamped * positions.lastIndex.toFloat()).roundToInt().coerceIn(0, positions.lastIndex)
                    val currentIndex = navigator.currentLocator.value?.locations?.position
                        ?.minus(1)
                        ?.coerceIn(0, positions.lastIndex)
                    if (currentIndex != null && abs(currentIndex - targetIndex) <= 1) return@launch
                    navigator.go(positions[targetIndex], animated = animated)
                    return@launch
                }

                val readingOrder = pub.readingOrder.filter { normalizeResourceHref(it.href).isNotBlank() }
                if (readingOrder.isEmpty()) return@launch
                val target = (clamped * readingOrder.lastIndex.toFloat()).roundToInt().coerceIn(0, readingOrder.lastIndex)
                val current = currentReadingOrderIndex(readingOrder)
                if (current != null && abs(current - target) <= 0) return@launch
                navigator.go(readingOrder[target], animated = animated)
            }
            return
        }

        val positions = publicationPositions
        if (positions.isNotEmpty()) {
            val targetIndex = (clamped * positions.lastIndex.toFloat()).roundToInt().coerceIn(0, positions.lastIndex)
            val currentIndex = navigator.currentLocator.value?.locations?.position
                ?.minus(1)
                ?.coerceIn(0, positions.lastIndex)
            if (currentIndex != null && abs(currentIndex - targetIndex) <= 1) return
            navigator.go(positions[targetIndex], animated = animated)
        }
    }


    private fun cachedEpubFile(bookId: String): File {
        val dir = File(filesDir, "epubs").apply { mkdirs() }
        return File(dir, "$bookId.epub")
    }

    private fun clearCachedEpub(bookId: String) {
        val outFile = cachedEpubFile(bookId)
        runCatching { outFile.delete() }
        runCatching { File(outFile.parentFile, "$bookId.epub.part").delete() }
    }

    private fun looksLikeZip(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return runCatching {
            file.inputStream().use { input ->
                val sig = ByteArray(4)
                input.read(sig) == 4 &&
                    sig[0] == 0x50.toByte() &&
                    sig[1] == 0x4B.toByte() &&
                    sig[2] == 0x03.toByte() &&
                    sig[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
    }

    private fun downloadOrReuseEpub(bookId: String, epubUrl: String, forceRefresh: Boolean = false): File {
        val outFile = cachedEpubFile(bookId)
        val tmpFile = File(outFile.parentFile, "$bookId.epub.part")

        if (!forceRefresh && looksLikeZip(outFile)) return outFile

        runCatching { outFile.delete() }
        runCatching { tmpFile.delete() }

        val parsed = runCatching { Uri.parse(epubUrl) }.getOrNull()
        when (parsed?.scheme?.lowercase()) {
            "content" -> {
                contentResolver.openInputStream(parsed)?.use { input ->
                    tmpFile.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Failed to open local EPUB")
            }
            "file" -> {
                val src = File(parsed.path ?: throw IllegalStateException("Invalid local EPUB path"))
                if (!src.exists()) throw IllegalStateException("Local EPUB file does not exist: ${src.absolutePath}")
                src.inputStream().use { input ->
                    tmpFile.outputStream().use { output -> input.copyTo(output) }
                }
            }
            else -> {
                val connection = (URL(epubUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "LVArchivePlayer/${BuildConfig.VERSION_NAME} (Android)")
                }
                try {
                    connection.connect()
                    val code = connection.responseCode
                    if (code !in 200..299) throw IllegalStateException("EPUB download failed: HTTP $code")
                    connection.inputStream.use { input ->
                        tmpFile.outputStream().use { output -> input.copyTo(output) }
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }

        if (!looksLikeZip(tmpFile)) {
            val head = runCatching {
                tmpFile.inputStream().buffered().use { input ->
                    val bytes = ByteArray(120)
                    val read = input.read(bytes)
                    if (read > 0) String(bytes, 0, read, Charsets.UTF_8) else ""
                }
            }.getOrDefault("")
            runCatching { tmpFile.delete() }
            throw IllegalStateException("Downloaded/copied file is not a valid EPUB zip. Head=$head")
        }

        if (!tmpFile.renameTo(outFile)) {
            tmpFile.copyTo(outFile, overwrite = true)
            tmpFile.delete()
        }

        return outFile
    }
}
