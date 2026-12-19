package ro.djgop.studio

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.provider.DocumentsContract
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

class MainActivity : AppCompatActivity() {

    private lateinit var db: StudioDatabase
    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val handler = Handler(Looper.getMainLooper())
    private val rng = Random()

    private lateinit var p1: DeckPlayer
    private lateinit var p2: DeckPlayer
    private lateinit var p3: DeckPlayer
    private lateinit var cuePlayer: DeckPlayer
    private val activePads = mutableListOf<DeckPlayer>()

    private lateinit var organView: LightOrganView
    private lateinit var txtStatus: TextView
    private lateinit var txtDbInfo: TextView
    private lateinit var tabContainer: FrameLayout
    private val tabViews = mutableListOf<View>()
    private val navBtns = mutableListOf<TextView>()

    // Deck UI refs
    private lateinit var txtP1Title: TextView; private lateinit var txtP1Time: TextView; private lateinit var seekP1: SeekBar; private lateinit var btnP1Play: TextView
    private lateinit var txtP2Title: TextView; private lateinit var txtP2Time: TextView; private lateinit var seekP2: SeekBar; private lateinit var btnP2Play: TextView
    private lateinit var txtP1Pitch: TextView; private lateinit var seekP1Pitch: SeekBar
    private lateinit var txtP2Pitch: TextView; private lateinit var seekP2Pitch: SeekBar
    private lateinit var btnP1Cues: Array<TextView>; private lateinit var btnP2Cues: Array<TextView>
    private lateinit var cardP1: LinearLayout; private lateinit var cardP2: LinearLayout; private lateinit var cardAutoMix: LinearLayout; private lateinit var cardP3: LinearLayout
    private lateinit var seekCrossfader: SeekBar; private lateinit var txtXfInfo: TextView; private lateinit var btnXfToggle: TextView

    // Playlist UI refs
    private lateinit var trackAdapter: TrackAdapter
    private lateinit var rvPlaylist: RecyclerView
    private lateinit var edtSearch: EditText
    private lateinit var btnTabAll: TextView; private lateinit var btnTabFav: TextView; private lateinit var btnTabQueue: TextView; private lateinit var btnTabHist: TextView
    private var activePlaylistTab = "all"
    private var sortBy = "added"
    private var searchJob: Job? = null
    private val priorityQueue = mutableListOf<String>()

    // Jingles & Pads UI refs
    private lateinit var jingleAdapter: TrackAdapter
    private lateinit var rvJingles: RecyclerView
    private lateinit var txtP3Title: TextView; private lateinit var txtP3Count: TextView; private lateinit var txtP3Countdown: TextView
    private lateinit var btnP3Auto: TextView; private lateinit var btnP3Order: TextView; private lateinit var btnP3Duck: TextView
    private val jingleQueue = mutableListOf<String>()
    private var jingleIndex = -1
    private var jingleRemainingSec = 300
    private var jingleAuto = true
    private var jingleRandom = false
    private var jingleDuck = true
    private var jingleIntervalMin = 5
    private val padBtns = mutableListOf<TextView>()
    private val padUris = arrayOfNulls<String>(24)
    private var padsVolume = 1.0f
    private var pendingPadIndex = -1

    // EQ & Mic refs
    private val eqBands = IntArray(10) { 0 }
    private var eqEnabled = true
    private var eqOrganMode = 0
    private var micOn = false
    private var pttHeld = false
    private var pttDuckPct = 20

    // State
    private var crossfaderEnabled = true
    private var crossfaderCurve = "equal_power"
    private var autoMixSec = 10
    private var autoMixActive = false
    private var autoMixTimer: Runnable? = null
    private var p1Random = false; private var p1RepList = true; private var p1RepOne = false
    private var p2Random = false; private var p2RepList = true; private var p2RepOne = false
    private var autoTitleEnabled = true
    private var httpsServerUrl = ""
    private var httpsServerPass = ""
    private var lastTitleSent = ""
    private var sleepEndMs: Long = 0L
    private var selectedPlaylistFolderUri: String = ""
    private var selectedJingleFolderUri: String = ""
    private val eqPresets = arrayOf(
        intArrayOf(4, 3, 1, 0, -1, 1, 3, 4, 4, 3),
        intArrayOf(6, 5, 2, 0, 0, 0, 1, 2, 2, 2),
        intArrayOf(-2, -1, 1, 3, 4, 3, 1, 0, -1, -2),
        intArrayOf(5, 4, 1, -2, -1, 2, 4, 5, 5, 4),
        intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
    )
    private var secTick = 0
    private var isVisible = true

    private val audioExts = setOf("mp3", "wav", "flac", "ogg", "opus", "m4a", "aac", "wma", "webm")

    // SAF Pickers
    private val pickFilesLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) ingestSafUris(uris, isJingle = false)
    }
    private val pickFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri != null) ingestSafTree(treeUri, isJingle = false)
    }
    private val pickJingleFilesLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) ingestSafUris(uris, isJingle = true)
    }
    private val pickJingleFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri != null) ingestSafTree(treeUri, isJingle = true)
    }
    private val importM3uLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importPlaylistM3u8(uri)
    }
    private val exportM3uLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) exportPlaylistM3u8(uri)
    }
    private val exportJinglesM3uLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) exportJinglesM3u8(uri)
    }
    private val pickPadFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && pendingPadIndex in 0..23) {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            val name = getDisplayName(uri).substringBeforeLast(".")
            padUris[pendingPadIndex] = uri.toString()
            db.savePad(pendingPadIndex, name, uri.toString())
            val key = if (pendingPadIndex < 8) "F${pendingPadIndex + 1}" else "P${pendingPadIndex + 1}"
            padBtns[pendingPadIndex].text = "$key\n${name.take(12)}"
            padBtns[pendingPadIndex].setTextColor(Color.parseColor("#6EE7B7"))
            setStatus("Pad $key salvat: $name")
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = StudioDatabase(this)
        prefs = getSharedPreferences("dj_gop_android_prefs", Context.MODE_PRIVATE)
        loadPrefs()

        p1 = DeckPlayer(this).apply {
            onEnded = { handler.post { onDeckEnded(1) } }
            onError = { t -> handler.post { setStatus("⚠️ Eroare la P1: $t"); onDeckEnded(1) } }
        }
        p2 = DeckPlayer(this).apply {
            onEnded = { handler.post { onDeckEnded(2) } }
            onError = { t -> handler.post { setStatus("⚠️ Eroare la P2: $t"); onDeckEnded(2) } }
        }
        p3 = DeckPlayer(this).apply {
            onEnded = { handler.post { txtP3Title.text = "Pregătit"; updateVolumes(); updateForegroundAndTitle() } }
            onError = { handler.post { txtP3Title.text = "Pregătit"; updateVolumes() } }
        }
        cuePlayer = DeckPlayer(this).apply {
            onEnded = { handler.post { stopCue() } }
        }

        StudioForegroundService.onTaskRemovedCallback = {
            handler.post {
                p1.release(); p2.release(); p3.release(); cuePlayer.release()
                stopAllPads()
            }
        }

        buildUi()
        requestRuntimePermissions()
        reloadPlaylist()
        reloadJingles()
        restorePads()
        updateVolumes()
        applyEqToAll()
        startUiLoop()
    }

    override fun onResume() { super.onResume(); isVisible = true }
    override fun onPause() { super.onPause(); isVisible = false; savePrefs() }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        moveTaskToBack(true) // Keep music playing in background on Back!
    }

    override fun onDestroy() {
        savePrefs()
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        p1.release(); p2.release(); p3.release(); cuePlayer.release()
        stopAllPads()
        StudioForegroundService.update(this, false, "")
        db.close()
        super.onDestroy()
    }

    private fun requestRuntimePermissions() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }
    }

    // ---------------- UI HELPERS ----------------
    private fun makeBtn(text: String, colorHex: String = "#F1F5F9", padH: Int = 8, padV: Int = 5, txtSp: Float = 11f, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = txtSp
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(colorHex))
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_btn)
            setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
            setOnClickListener { onClick() }
        }
    }

    private fun makePanel(borderHex: String = "#1E293B"): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val gd = GradientDrawable().apply {
                setColor(Color.parseColor("#111627"))
                setStroke(dp(1), Color.parseColor(borderHex))
                cornerRadius = dp(10).toFloat()
            }
            background = gd
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
        }
    }

    private fun makeRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#070B14"))
            setPadding(dp(6), dp(6), dp(6), dp(4))
        }

        // TOP BAR (Clickable Radio Haimana logo + title)
        val topBar = makeRow().apply {
            setBackgroundResource(R.drawable.bg_panel)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) }
            setOnClickListener { showAboutDialog() }
        }
        val logoIv = ImageView(this).apply {
            setImageResource(R.drawable.logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(8) }
        }
        val titleTv = TextView(this).apply {
            text = "DJ GOP Ovidiu Studio\n100% Nativ Android • Zero-Copy"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#67E8F9"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val spOrgan = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, OrganPalette.modeNames.map { it.take(28) })
            setSelection(prefs.getInt("organMode", 0).coerceIn(0, OrganPalette.modeNames.lastIndex))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    organView.mode = pos
                    prefs.edit().putInt("organMode", pos).apply()
                    (v as? TextView)?.apply { setTextColor(Color.parseColor("#CFFAFE")); textSize = 10f }
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            layoutParams = LinearLayout.LayoutParams(dp(145), dp(30))
        }
        topBar.addView(logoIv); topBar.addView(titleTv); topBar.addView(spOrgan)
        root.addView(topBar)

        // LIGHT ORGAN
        organView = LightOrganView(this).apply {
            mode = prefs.getInt("organMode", 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(68)).apply { bottomMargin = dp(4) }
        }
        root.addView(organView)

        // TAB CONTENT CONTAINER
        tabContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        tabViews.add(buildConsoleTab())
        tabViews.add(buildPlaylistTab())
        tabViews.add(buildJinglesPadsTab())
        tabViews.add(buildEqMicTab())
        tabViews.add(buildSettingsTab())
        tabViews.forEachIndexed { idx, v ->
            v.visibility = if (idx == 0) View.VISIBLE else View.GONE
            tabContainer.addView(v)
        }
        root.addView(tabContainer)

        // STATUS LINE
        txtStatus = TextView(this).apply {
            text = "Pregătit — Motor nativ Android (Zero-Copy, fără umplerea memoriei)"
            textSize = 10f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        root.addView(txtStatus)

        // BOTTOM NAV BAR
        val nav = makeRow().apply {
            setBackgroundResource(R.drawable.bg_panel)
            setPadding(dp(2), dp(3), dp(2), dp(3))
        }
        val labels = listOf("🎛️ Consolă", "📂 Playlist", "⚡ P3 & Pad", "🎚️ EQ/Mic", "⚙️ HTTPS")
        labels.forEachIndexed { idx, lbl ->
            val b = makeBtn(lbl, if (idx == 0) "#22D3EE" else "#94A3B8", 2, 8, 10f) { selectTab(idx) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(2) }
            }
            navBtns.add(b)
            nav.addView(b)
        }
        root.addView(nav)
        setContentView(root)
    }

    private fun selectTab(idx: Int) {
        tabViews.forEachIndexed { i, v -> v.visibility = if (i == idx) View.VISIBLE else View.GONE }
        navBtns.forEachIndexed { i, b -> b.setTextColor(Color.parseColor(if (i == idx) "#22D3EE" else "#94A3B8")) }
    }

    private fun buildDeckCard(deck: Int, accentHex: String): LinearLayout {
        val card = makePanel(accentHex)
        val hdr = makeRow()
        val badge = TextView(this).apply {
            text = " P$deck "; textSize = 12f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor(accentHex))
        }
        val txtTime = TextView(this).apply {
            text = "00:00 / -00:00"; textSize = 10f; setTextColor(Color.parseColor(accentHex)); gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnRnd = makeBtn("🔀", "#94A3B8", 5, 2, 10f) {
            if (deck == 1) p1Random = !p1Random else p2Random = !p2Random
            setStatus("Random P$deck: ${if (deck == 1) p1Random else p2Random}")
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(4) } }
        val btnRep = makeBtn("🔁", "#34D399", 5, 2, 10f) {
            if (deck == 1) p1RepList = !p1RepList else p2RepList = !p2RepList
            setStatus("Repetă listă P$deck: ${if (deck == 1) p1RepList else p2RepList}")
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(2) } }
        val btnRep1 = makeBtn("🔂", "#94A3B8", 5, 2, 10f) {
            if (deck == 1) p1RepOne = !p1RepOne else p2RepOne = !p2RepOne
            setStatus("Repetă piesă P$deck: ${if (deck == 1) p1RepOne else p2RepOne}")
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(2) } }
        hdr.addView(badge); hdr.addView(btnRnd); hdr.addView(btnRep); hdr.addView(btnRep1); hdr.addView(txtTime)

        val txtTitle = TextView(this).apply {
            text = "Nicio piesă încărcată în P$deck"
            textSize = 12f; setTextColor(Color.WHITE); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            setBackgroundResource(R.drawable.bg_deep); setPadding(dp(8), dp(5), dp(8), dp(5))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4); bottomMargin = dp(4) }
        }
        val seek = SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val pl = if (deck == 1) p1 else p2
                        if (pl.durationMs > 0) pl.seekTo((p / 1000.0 * pl.durationMs).toInt())
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        val controls = makeRow()
        val btnPrev = makeBtn("⏮", "#F1F5F9", 8, 6, 12f) { stepDeck(deck, -1) }
        val btnPlay = makeBtn("▶ Play", accentHex, 14, 6, 12f) { toggleDeck(deck) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(4) } }
        val btnStop = makeBtn("⏹", "#F1F5F9", 8, 6, 12f) { (if (deck == 1) p1 else p2).stop(); updateForegroundAndTitle() }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(4) } }
        val btnNext = makeBtn("⏭", "#F1F5F9", 8, 6, 12f) { stepDeck(deck, 1) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(4) } }
        val volSeek = SeekBar(this).apply {
            max = 100; progress = 100
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8) }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { (if (deck == 1) p1 else p2).baseVolume = p / 100f }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        controls.addView(btnPrev); controls.addView(btnPlay); controls.addView(btnStop); controls.addView(btnNext); controls.addView(volSeek)

        // Hot Cues row
        val cueRow = makeRow().apply { setPadding(0, dp(4), 0, 0) }
        val cueBtns = Array(4) { i ->
            makeBtn("C${i + 1}", "#94A3B8", 4, 3, 10f) { triggerHotCue(deck, i) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(3) }
                setOnLongClickListener {
                    (if (deck == 1) p1 else p2).hotCuesMs[i] = -1
                    refreshCueLabels(deck)
                    true
                }
            }
        }
        cueBtns.forEach { cueRow.addView(it) }
        cueRow.addView(makeBtn("IN", "#6EE7B7", 5, 3, 9f) { val pl = if (deck == 1) p1 else p2; pl.loopInMs = pl.currentPositionMs })
        cueRow.addView(makeBtn("OUT", "#FDE68A", 5, 3, 9f) {
            val pl = if (deck == 1) p1 else p2
            if (pl.loopInMs < 0) pl.loopInMs = (pl.currentPositionMs - 2000).coerceAtLeast(0)
            if (pl.currentPositionMs > pl.loopInMs + 100) { pl.loopOutMs = pl.currentPositionMs; pl.loopActive = true; setStatus("🔁 Loop P$deck activ") }
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(2) } })
        cueRow.addView(makeBtn("EXIT", "#FDA4AF", 5, 3, 9f) { val pl = if (deck == 1) p1 else p2; pl.loopActive = false; pl.loopInMs = -1; pl.loopOutMs = -1 }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(2) } })

        // Pitch row
        val pitchRow = makeRow().apply { setPadding(0, dp(3), 0, 0) }
        val txtPitch = TextView(this).apply { text = "0.0%"; textSize = 10f; setTextColor(Color.parseColor(accentHex)); layoutParams = LinearLayout.LayoutParams(dp(42), ViewGroup.LayoutParams.WRAP_CONTENT) }
        val sldPitch = SeekBar(this).apply {
            max = 320; progress = 160
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    val pct = (p - 160) / 10f
                    (if (deck == 1) p1 else p2).applyPitch(pct)
                    txtPitch.text = String.format(Locale.US, "%+.1f%%", pct)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        pitchRow.addView(makeBtn("Pitch", "#94A3B8", 5, 2, 9f) { sldPitch.progress = 160 })
        pitchRow.addView(sldPitch); pitchRow.addView(txtPitch)

        card.addView(hdr); card.addView(txtTitle); card.addView(seek); card.addView(controls); card.addView(cueRow); card.addView(pitchRow)

        if (deck == 1) { cardP1 = card; txtP1Title = txtTitle; txtP1Time = txtTime; seekP1 = seek; btnP1Play = btnPlay; btnP1Cues = cueBtns; txtP1Pitch = txtPitch; seekP1Pitch = sldPitch }
        else { cardP2 = card; txtP2Title = txtTitle; txtP2Time = txtTime; seekP2 = seek; btnP2Play = btnPlay; btnP2Cues = cueBtns; txtP2Pitch = txtPitch; seekP2Pitch = sldPitch }
        return card
    }

    private fun buildConsoleTab(): View {
        val sv = ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(buildDeckCard(1, "#22D3EE"))
        col.addView(buildDeckCard(2, "#FB923C"))

        // Auto-Mix & Crossfader
        cardAutoMix = makePanel("#C084FC")
        val xfHdr = makeRow()
        btnXfToggle = makeBtn(if (crossfaderEnabled) "Crossfader: ON" else "Crossfader: OFF", "#34D399", 8, 3, 10f) {
            crossfaderEnabled = !crossfaderEnabled
            btnXfToggle.text = if (crossfaderEnabled) "Crossfader: ON" else "Crossfader: OFF"
            updateVolumes(); savePrefs()
        }
        val btnCenter = makeBtn("50% CENTRU", "#E9D5FF", 8, 3, 10f) { seekCrossfader.progress = 50 }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) }
        }
        txtXfInfo = TextView(this).apply {
            text = if (autoMixSec > 0) "Auto-Mix: ${autoMixSec}s" else "Manual"
            textSize = 10f; setTextColor(Color.parseColor("#FDE68A")); gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        xfHdr.addView(btnXfToggle); xfHdr.addView(btnCenter); xfHdr.addView(txtXfInfo)

        seekCrossfader = SeekBar(this).apply {
            max = 100; progress = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { updateVolumes() }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        val mixRow = makeRow()
        val spMix = Spinner(this).apply {
            val opts = listOf("Oprit" to 0, "5s" to 5, "10s" to 10, "15s" to 15, "20s" to 20, "25s" to 25, "30s" to 30)
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, opts.map { "Auto-Mix: ${it.first}" })
            setSelection(opts.indexOfFirst { it.second == autoMixSec }.coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    autoMixSec = opts[pos].second
                    txtXfInfo.text = if (autoMixSec > 0) "Auto-Mix: ${autoMixSec}s" else "Manual"
                    (v as? TextView)?.setTextColor(Color.parseColor("#FDE68A"))
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
        }
        val spCurve = Spinner(this).apply {
            val opts = listOf("Equal-Power" to "equal_power", "Liniară" to "linear")
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, opts.map { it.first })
            setSelection(if (crossfaderCurve == "linear") 1 else 0)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    crossfaderCurve = opts[pos].second
                    updateVolumes()
                    (v as? TextView)?.setTextColor(Color.parseColor("#67E8F9"))
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
        }
        mixRow.addView(spMix); mixRow.addView(spCurve)

        cardAutoMix.addView(xfHdr); cardAutoMix.addView(seekCrossfader); cardAutoMix.addView(mixRow)
        col.addView(cardAutoMix)
        sv.addView(col)
        return sv
    }

    private fun buildPlaylistTab(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Action row (Strict Single-Folder Zero-Copy!)
        val actRow = makeRow().apply { setPadding(0, 0, 0, dp(4)) }
        actRow.addView(makeBtn("📂 Alege Dosar", "#34D399", 7, 5, 10f) { pickFolderLauncher.launch(null) })
        actRow.addView(makeBtn("🔄", "#67E8F9", 7, 5, 10f) {
            if (selectedPlaylistFolderUri.isNotEmpty()) ingestSafTree(Uri.parse(selectedPlaylistFolderUri), false)
            else setStatus("Alege mai întâi un dosar cu 📂 Alege Dosar.")
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(3) } })
        actRow.addView(makeBtn("📥 M3U8", "#FDE68A", 6, 5, 10f) { importM3uLauncher.launch(arrayOf("*/*")) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(3) } })
        actRow.addView(makeBtn("💾 M3U8", "#34D399", 6, 5, 10f) { exportM3uLauncher.launch("Playlist_DJ_GOP.m3u8") }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(3) } })
        actRow.addView(makeBtn("🗑️", "#FDA4AF", 7, 5, 10f) {
            AlertDialog.Builder(this).setTitle("Golește Playlist?").setMessage("Nu șterge fișierele din telefon, doar lista din aplicație.")
                .setPositiveButton("Da") { _, _ -> scope.launch { withContext(Dispatchers.IO) { db.clearTracks() }; priorityQueue.clear(); reloadPlaylist() } }
                .setNegativeButton("Nu", null).show()
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(3) } })
        col.addView(actRow)

        txtDbInfo = TextView(this).apply {
            text = "Zero-Copy SQLite: 0 KB (nu copiază melodiile!)"
            textSize = 9f; setTextColor(Color.parseColor("#6EE7B7"))
            setPadding(dp(2), 0, dp(2), dp(3))
        }
        col.addView(txtDbInfo)

        // Sub-tabs
        val tRow = makeRow().apply { setPadding(0, 0, 0, dp(4)) }
        btnTabAll = makeBtn("Toate (0)", "#22D3EE", 6, 4, 10f) { activePlaylistTab = "all"; reloadPlaylist() }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(2) } }
        btnTabFav = makeBtn("★ Fav (0)", "#FBBF24", 6, 4, 10f) { activePlaylistTab = "fav"; reloadPlaylist() }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(2) } }
        btnTabQueue = makeBtn("⏭ (0)", "#FCD34D", 6, 4, 10f) { activePlaylistTab = "queue"; reloadPlaylist() }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(2) } }
        btnTabHist = makeBtn("Istoric", "#CBD5E1", 6, 4, 10f) { activePlaylistTab = "history"; reloadPlaylist() }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        tRow.addView(btnTabAll); tRow.addView(btnTabFav); tRow.addView(btnTabQueue); tRow.addView(btnTabHist)
        col.addView(tRow)

        // Search + Sort (Debounced SQLite!)
        val sRow = makeRow().apply { setPadding(0, 0, 0, dp(4)) }
        edtSearch = EditText(this).apply {
            hint = "🔍 Caută în 20.000+ piese (instant)..."
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            textSize = 12f
            isSingleLine = true
            setBackgroundResource(R.drawable.bg_deep)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    searchJob?.cancel()
                    searchJob = scope.launch { delay(180); reloadPlaylist() }
                }
            })
        }
        val btnSort = makeBtn("A→Z", "#67E8F9", 8, 6, 10f) {
            sortBy = when (sortBy) { "added" -> "name_asc"; "name_asc" -> "name_desc"; else -> "added" }
            setStatus("Sortare: $sortBy")
            reloadPlaylist()
        }
        sRow.addView(edtSearch); sRow.addView(btnSort)
        col.addView(sRow)

        // RecyclerView with faded Radio Haimana logo watermark
        val box = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.bg_deep)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val wm = ImageView(this).apply {
            setImageResource(R.drawable.logo)
            alpha = 0.14f
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        trackAdapter = TrackAdapter(
            onFav = { t ->
                t.isFavorite = !t.isFavorite
                scope.launch { withContext(Dispatchers.IO) { db.setFavorite(t.uri, t.isFavorite) }; reloadPlaylist() }
            },
            onCue = { t -> toggleCue(t) },
            onQueue = { t -> priorityQueue.add(t.uri); updateAdapterStates(); setStatus("⏭ Urmează: ${t.title}") },
            onP1 = { t -> loadTrackOnDeck(1, t, true) },
            onP2 = { t -> loadTrackOnDeck(2, t, true) },
            onDelete = { t ->
                if (activePlaylistTab == "queue") priorityQueue.remove(t.uri)
                else scope.launch { withContext(Dispatchers.IO) { db.deleteTrack(t.uri) }; reloadPlaylist() }
                reloadPlaylist()
            }
        )
        rvPlaylist = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = trackAdapter
            addItemDecoration(DividerItemDecoration(this@MainActivity, DividerItemDecoration.VERTICAL))
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        box.addView(wm); box.addView(rvPlaylist)
        col.addView(box)
        return col
    }

    private fun buildJinglesPadsTab(): View {
        val sv = ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // P3 Jingles
        cardP3 = makePanel("#FBBF24")
        val hdr = makeRow()
        txtP3Count = TextView(this).apply { text = "⚡ P3 JINGLES (0)"; textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#FBBF24")); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        hdr.addView(txtP3Count)
        hdr.addView(makeBtn("⚡ Acum", "#FBBF24", 7, 3, 10f) { playNextJingle() })
        hdr.addView(makeBtn("⏹", "#F1F5F9", 7, 3, 10f) { p3.stop(); txtP3Title.text = "Oprit"; updateVolumes() }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(3) } })

        val p3ActRow = makeRow().apply { setPadding(0, dp(3), 0, dp(1)) }
        p3ActRow.addView(makeBtn("📂 Alege Dosar", "#E9D5FF", 7, 4, 9f) { pickJingleFolderLauncher.launch(null) })
        p3ActRow.addView(makeBtn("🔄", "#67E8F9", 7, 4, 9f) {
            if (selectedJingleFolderUri.isNotEmpty()) ingestSafTree(Uri.parse(selectedJingleFolderUri), true)
            else setStatus("Alege mai întâi un dosar de jingle-uri cu 📂 Alege Dosar.")
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(3) } })
        p3ActRow.addView(makeBtn("+Fiș", "#67E8F9", 6, 4, 9f) { pickJingleFilesLauncher.launch(arrayOf("audio/*")) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(3) } })
        p3ActRow.addView(makeBtn("💾 M3U8", "#34D399", 6, 4, 9f) { exportJinglesM3uLauncher.launch("Jingles_DJ_GOP.m3u8") }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(3) } })

        txtP3Title = TextView(this).apply { text = "Pregătit"; textSize = 10f; setTextColor(Color.parseColor("#FDE68A")); setPadding(0, dp(3), 0, dp(3)) }
        val r2 = makeRow()
        btnP3Auto = makeBtn(if (jingleAuto) "⏱ Auto: ON" else "⏱ Auto: OFF", "#FB923C", 6, 3, 9f) {
            jingleAuto = !jingleAuto; btnP3Auto.text = if (jingleAuto) "⏱ Auto: ON" else "⏱ Auto: OFF"; savePrefs()
        }
        val edtMin = EditText(this).apply {
            setText(jingleIntervalMin.toString()); inputType = InputType.TYPE_CLASS_NUMBER; setTextColor(Color.WHITE); textSize = 11f
            setBackgroundResource(R.drawable.bg_deep); gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(28)).apply { marginStart = dp(4) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    jingleIntervalMin = s?.toString()?.toIntOrNull()?.coerceIn(1, 60) ?: 5
                    jingleRemainingSec = jingleIntervalMin * 60
                }
            })
        }
        txtP3Countdown = TextView(this).apply { text = "05:00"; textSize = 11f; setTextColor(Color.parseColor("#FBBF24")); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8) } }
        btnP3Order = makeBtn(if (jingleRandom) "🔀Rnd" else "🔁Ord", "#F1F5F9", 6, 3, 9f) { jingleRandom = !jingleRandom; btnP3Order.text = if (jingleRandom) "🔀Rnd" else "🔁Ord" }
        btnP3Duck = makeBtn("🦆 Duck", if (jingleDuck) "#22D3EE" else "#94A3B8", 6, 3, 9f) { jingleDuck = !jingleDuck; btnP3Duck.setTextColor(Color.parseColor(if (jingleDuck) "#22D3EE" else "#94A3B8")); updateVolumes() }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(3) } }
        r2.addView(btnP3Auto); r2.addView(edtMin); r2.addView(txtP3Countdown); r2.addView(btnP3Order); r2.addView(btnP3Duck)

        jingleAdapter = TrackAdapter(
            onFav = {}, onCue = {},
            onQueue = { j -> jingleQueue.add(j.uri); updateAdapterStates(); setStatus("⏭ Jingle: ${j.title}") },
            onP1 = { j -> playJingle(j) }, onP2 = {},
            onDelete = { j -> scope.launch { withContext(Dispatchers.IO) { db.deleteJingle(j.uri) }; reloadJingles() } },
            isJingleMode = true
        )
        rvJingles = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = jingleAdapter
            setBackgroundResource(R.drawable.bg_deep)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)).apply { topMargin = dp(4) }
        }
        cardP3.addView(hdr); cardP3.addView(p3ActRow); cardP3.addView(txtP3Title); cardP3.addView(r2); cardP3.addView(rvJingles)
        col.addView(cardP3)

        // 24 Pads
        val padCard = makePanel("#C084FC")
        val pHdr = makeRow()
        pHdr.addView(TextView(this).apply { text = "📻 24 PAD-URI (Apasă lung: alege audio)"; textSize = 10f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#E9D5FF")); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        pHdr.addView(makeBtn("⏹ Stop Pad", "#FECDD3", 6, 3, 9f) { stopAllPads() })
        padCard.addView(pHdr)

        val grid = GridLayout(this).apply { columnCount = 4; setPadding(0, dp(4), 0, 0) }
        for (i in 0 until 24) {
            val key = if (i < 8) "F${i + 1}" else "P${i + 1}"
            val b = makeBtn("$key\n---", "#94A3B8", 2, 8, 9f) { triggerPad(i) }.apply {
                maxLines = 2
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0; height = dp(48)
                    columnSpec = GridLayout.spec(i % 4, 1f)
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
                setOnLongClickListener { pendingPadIndex = i; pickPadFileLauncher.launch(arrayOf("audio/*")); true }
            }
            padBtns.add(b)
            grid.addView(b)
        }
        padCard.addView(grid)
        col.addView(padCard)
        sv.addView(col)
        return sv
    }

    private fun buildEqMicTab(): View {
        val sv = ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // EQ 10 bands
        val eqCard = makePanel("#22D3EE")
        val hdr = makeRow()
        val btnPwr = makeBtn(if (eqEnabled) "⏻ EQ: ON" else "⏻ EQ: OFF", "#22D3EE", 8, 4, 10f) {
            eqEnabled = !eqEnabled
            applyEqToAll(); savePrefs()
        }
        btnPwr.setOnClickListener {
            eqEnabled = !eqEnabled
            btnPwr.text = if (eqEnabled) "⏻ EQ: ON" else "⏻ EQ: OFF"
            applyEqToAll(); savePrefs()
        }
        val sliders = mutableListOf<SeekBar>()
        val btnFlat = makeBtn("0 dB Flat", "#F1F5F9", 8, 4, 10f) { sliders.forEach { it.progress = 12 } }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) } }
        hdr.addView(btnPwr); hdr.addView(btnFlat)
        eqCard.addView(hdr)

        val presetRow = makeRow().apply { setPadding(0, dp(4), 0, dp(4)) }
        for (s in 0 until 5) {
            val slot = s
            val bLoad = makeBtn("Mod ${s + 1}", "#67E8F9", 2, 4, 9f) {
                for (b in 0..9) {
                    eqBands[b] = eqPresets[slot][b]
                    sliders[b].progress = eqBands[b] + 12
                }
                applyEqToAll(); savePrefs()
                setStatus("🎚️ EQ încărcat: Mod ${slot + 1}")
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(2) }
                setOnLongClickListener {
                    for (b in 0..9) eqPresets[slot][b] = eqBands[b]
                    savePrefs()
                    setStatus("💾 EQ salvat în Mod ${slot + 1}")
                    true
                }
            }
            presetRow.addView(bLoad)
        }
        eqCard.addView(presetRow)
        eqCard.addView(TextView(this).apply { text = "Apăsare scurtă = încarcă Mod • Apăsare lungă = salvează în Mod"; textSize = 8f; setTextColor(Color.parseColor("#64748B")); setPadding(0, 0, 0, dp(3)) })

        val labels = arrayOf("60Hz", "170Hz", "310Hz", "600Hz", "1kHz", "3kHz", "6kHz", "12kHz", "14kHz", "16kHz")
        for (i in 0 until 10) {
            val r = makeRow().apply { setPadding(0, dp(2), 0, dp(2)) }
            val lbl = TextView(this).apply { text = labels[i]; textSize = 10f; setTextColor(Color.parseColor("#94A3B8")); layoutParams = LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT) }
            val valTv = TextView(this).apply { text = "${eqBands[i]} dB"; textSize = 10f; setTextColor(Color.parseColor("#67E8F9")); gravity = Gravity.END; layoutParams = LinearLayout.LayoutParams(dp(42), ViewGroup.LayoutParams.WRAP_CONTENT) }
            val sld = SeekBar(this).apply {
                max = 24; progress = eqBands[i] + 12
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                        eqBands[i] = p - 12
                        valTv.text = "${if (eqBands[i] > 0) "+" else ""}${eqBands[i]} dB"
                        applyEqToAll()
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) { savePrefs() }
                })
            }
            sliders.add(sld)
            r.addView(lbl); r.addView(sld); r.addView(valTv)
            eqCard.addView(r)
        }
        col.addView(eqCard)

        // Mic / PTT Ducking
        val micCard = makePanel("#FB7185")
        micCard.addView(TextView(this).apply { text = "🎙️ Microfon & PTT (Reducere automată muzică)"; textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#FECDD3")); setPadding(0, 0, 0, dp(6)) })
        val mr = makeRow()
        val btnMic = makeBtn("🎙️ MIC: OFF", "#94A3B8", 10, 8, 11f) {}
        btnMic.setOnClickListener {
            micOn = !micOn
            btnMic.text = if (micOn) "🎙️ MIC: ON" else "🎙️ MIC: OFF"
            btnMic.setTextColor(Color.parseColor(if (micOn) "#FB7185" else "#94A3B8"))
            updateVolumes()
        }
        val btnPtt = makeBtn("🗣️ PTT (Ține apăsat)", "#F1F5F9", 14, 8, 11f) {}.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6); marginEnd = dp(6) }
            setOnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> { pttHeld = true; text = "🔴 ACTIV ($pttDuckPct%)"; setTextColor(Color.parseColor("#FB7185")); updateVolumes(); true }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { pttHeld = false; text = "🗣️ PTT (Ține apăsat)"; setTextColor(Color.WHITE); updateVolumes(); true }
                    else -> false
                }
            }
        }
        val spDuck = Spinner(this).apply {
            val vals = listOf(10, 15, 20, 25)
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, vals.map { "$it%" })
            setSelection(vals.indexOf(pttDuckPct).coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    pttDuckPct = vals[pos]
                    (v as? TextView)?.setTextColor(Color.parseColor("#FBBF24"))
                    updateVolumes()
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(36))
        }
        mr.addView(btnMic); mr.addView(btnPtt); mr.addView(spDuck)
        micCard.addView(mr)
        col.addView(micCard)

        sv.addView(col)
        return sv
    }

    private fun buildSettingsTab(): View {
        val sv = ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // HTTPS Stream URL
        val stCard = makePanel("#34D399")
        stCard.addView(TextView(this).apply { text = "🌐 Stream Live URL (HTTPS)"; textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#67E8F9")) })
        val edtStream = EditText(this).apply { hint = "https://haimanaradio.go.ro/live"; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE); setBackgroundResource(R.drawable.bg_deep); setPadding(dp(8), dp(6), dp(8), dp(6)); textSize = 12f }
        val sr = makeRow().apply { setPadding(0, dp(4), 0, 0) }
        sr.addView(makeBtn("▶ Încarcă pe P1", "#22D3EE", 10, 6, 10f) {
            val u = edtStream.text.toString().trim()
            if (u.startsWith("http")) { p1.load(u, "🌐 LIVE STREAM", true); txtP1Title.text = "🌐 $u"; updateForegroundAndTitle() }
        })
        stCard.addView(edtStream); stCard.addView(sr)
        col.addView(stCard)

        // HTTPS Auto-Title (NO hardcoded password!)
        val atCard = makePanel("#FBBF24")
        atCard.addView(TextView(this).apply { text = "🎵 Auto-Titlu HTTPS către Server"; textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#FDE68A")) })
        val edtUrl = EditText(this).apply { setText(httpsServerUrl); hint = "https://domeniu.ro/api/now-playing"; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE); setBackgroundResource(R.drawable.bg_deep); setPadding(dp(8), dp(6), dp(8), dp(6)); textSize = 11f }
        val edtPass = EditText(this).apply { setText(httpsServerPass); hint = "Parolă server (opțional)"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE); setBackgroundResource(R.drawable.bg_deep); setPadding(dp(8), dp(6), dp(8), dp(6)); textSize = 11f; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) } }
        val atr = makeRow().apply { setPadding(0, dp(4), 0, 0) }
        val btnSaveAt = makeBtn("💾 Salvează & Trimite", "#34D399", 10, 6, 10f) {
            httpsServerUrl = edtUrl.text.toString().trim()
            httpsServerPass = edtPass.text.toString()
            savePrefs()
            lastTitleSent = ""
            updateForegroundAndTitle()
            setStatus("💾 Setări HTTPS Auto-Titlu salvate.")
        }
        atr.addView(btnSaveAt)
        atCard.addView(edtUrl); atCard.addView(edtPass); atCard.addView(atr)
        col.addView(atCard)

        // Sleep Timer
        val slCard = makePanel("#C084FC")
        slCard.addView(TextView(this).apply { text = "⏲️ Sleep Timer (Oprire automată)"; textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#E9D5FF")) })
        val slRow = makeRow().apply { setPadding(0, dp(4), 0, 0) }
        listOf("OFF" to 0, "15m" to 15, "30m" to 30, "60m" to 60).forEach { (lbl, m) ->
            slRow.addView(makeBtn(lbl, "#F1F5F9", 10, 6, 10f) {
                sleepEndMs = if (m > 0) System.currentTimeMillis() + m * 60_000L else 0L
                setStatus(if (m > 0) "⏲️ Sleep Timer: $m minute" else "⏲️ Sleep Timer oprit")
            }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(3) } })
        }
        slCard.addView(slRow)
        col.addView(slCard)

        // About Button
        col.addView(makeBtn("ℹ️ Despre DJ GOP Ovidiu Studio Profesional", "#67E8F9", 12, 10, 11f) { showAboutDialog() })

        sv.addView(col)
        return sv
    }

    // ---------------- STRICT SINGLE-FOLDER ZERO-COPY SCANNING ----------------
    private fun ingestSafUris(uris: List<Uri>, isJingle: Boolean) {
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                val batch = ArrayList<Triple<String, String, String>>()
                for (u in uris) {
                    try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                    val name = getDisplayName(u)
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
                    if (ext !in audioExts) continue
                    batch.add(Triple(u.toString(), name.substringBeforeLast('.'), ext.uppercase(Locale.getDefault())))
                }
                if (isJingle) db.insertJinglesBatch(batch) else db.insertTracksBatch(batch)
            }
            if (isJingle) reloadJingles() else reloadPlaylist()
            setStatus("✅ Adăugate $added fișiere (doar linkuri, 0 MB copiați).")
        }
    }

    private fun ingestSafTree(treeUri: Uri, isJingle: Boolean) {
        try { contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        if (isJingle) selectedJingleFolderUri = treeUri.toString() else selectedPlaylistFolderUri = treeUri.toString()
        savePrefs()
        setStatus("⏳ Citire rapidă STRICT din dosarul ales (fără subdosare)...")
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                val batch = ArrayList<Triple<String, String, String>>(1024)
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                )
                contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                    val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (c.moveToNext()) {
                        val mime = if (mimeCol >= 0) c.getString(mimeCol) ?: "" else ""
                        // Ignore subfolders completely!
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                        val name = if (nameCol >= 0) c.getString(nameCol) ?: continue else continue
                        val ext = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
                        if (ext !in audioExts) continue
                        val childId = if (idCol >= 0) c.getString(idCol) ?: continue else continue
                        val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()
                        batch.add(Triple(fileUri, name.substringBeforeLast('.'), ext.uppercase(Locale.getDefault())))
                    }
                }
                if (isJingle) {
                    db.clearJingles()
                    db.insertJinglesBatch(batch)
                } else {
                    db.clearTracks()
                    db.insertTracksBatch(batch)
                }
            }
            if (isJingle) { jingleQueue.clear(); reloadJingles() } else { priorityQueue.clear(); reloadPlaylist() }
            setStatus("✅ Încărcate $added piese STRICT din dosarul selectat (SQLite: ${db.getDatabaseSizeKb(this@MainActivity)} KB).")
        }
    }

    private fun exportPlaylistM3u8(uri: Uri) {
        scope.launch {
            val count = withContext(Dispatchers.IO) {
                val items = db.queryTracks("", false, "added")
                contentResolver.openOutputStream(uri)?.use { os ->
                    OutputStreamWriter(os, Charsets.UTF_8).use { w ->
                        w.write("#EXTM3U\n")
                        for (t in items) {
                            w.write("#EXTINF:-1,${t.title}\n")
                            w.write("${t.uri}\n")
                        }
                    }
                }
                items.size
            }
            setStatus("💾 Exportat M3U8 ($count piese).")
        }
    }

    private fun exportJinglesM3u8(uri: Uri) {
        scope.launch {
            val count = withContext(Dispatchers.IO) {
                val items = db.getAllJingles()
                contentResolver.openOutputStream(uri)?.use { os ->
                    OutputStreamWriter(os, Charsets.UTF_8).use { w ->
                        w.write("#EXTM3U\n")
                        for (j in items) {
                            w.write("#EXTINF:-1,${j.title}\n")
                            w.write("${j.uri}\n")
                        }
                    }
                }
                items.size
            }
            setStatus("💾 Exportat Jingles M3U8 ($count piese).")
        }
    }

    private fun importPlaylistM3u8(uri: Uri) {
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                val batch = ArrayList<Triple<String, String, String>>()
                var pendingTitle: String? = null
                contentResolver.openInputStream(uri)?.use { ins ->
                    BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).useLines { lines ->
                        for (raw in lines) {
                            val line = raw.trim()
                            if (line.isEmpty()) continue
                            if (line.startsWith("#EXTINF:", true)) {
                                pendingTitle = line.substringAfter(',', "").trim().ifEmpty { null }
                                continue
                            }
                            if (line.startsWith("#")) continue
                            val title = pendingTitle ?: Uri.decode(line).substringAfterLast('/').substringBeforeLast('.')
                            val ext = Uri.decode(line).substringAfterLast('.', "MP3").uppercase(Locale.getDefault()).take(5)
                            batch.add(Triple(line, title, ext))
                            pendingTitle = null
                        }
                    }
                }
                db.insertTracksBatch(batch)
            }
            reloadPlaylist()
            setStatus("📥 Importat M3U8: +$added piese.")
        }
    }

    private fun getDisplayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "Audio"
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Audio"
    }

    private fun reloadPlaylist() {
        val q = edtSearch.text?.toString() ?: ""
        scope.launch {
            val (list, totalCnt, favCnt, dbKb) = withContext(Dispatchers.IO) {
                val items = when (activePlaylistTab) {
                    "fav" -> db.queryTracks(q, true, sortBy)
                    "queue" -> {
                        val all = db.queryTracks("", false, "added").associateBy { it.uri }
                        priorityQueue.mapNotNull { all[it] }
                    }
                    "history" -> db.getHistory().mapIndexed { i, h -> TrackItem(i.toLong(), h.uri, "[${h.time} ${h.source}] ${h.title}", "") }
                    else -> db.queryTracks(q, false, sortBy)
                }
                Quad(items, db.getTrackCount(), db.getFavoriteCount(), db.getDatabaseSizeKb(this@MainActivity))
            }
            trackAdapter.items = list
            btnTabAll.text = "Toate ($totalCnt)"
            btnTabFav.text = "★ Fav ($favCnt)"
            btnTabQueue.text = "⏭ (${priorityQueue.size})"
            txtDbInfo.text = "Zero-Copy SQLite: $totalCnt piese = $dbKb KB (0 MB audio copiat!)"
            updateAdapterStates()
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun reloadJingles() {
        scope.launch {
            val list = withContext(Dispatchers.IO) { db.getAllJingles() }
            jingleAdapter.items = list
            txtP3Count.text = "⚡ P3 JINGLES (${list.size})"
            updateAdapterStates()
        }
    }

    private fun restorePads() {
        val saved = db.getPads()
        for ((idx, pair) in saved) {
            if (idx in 0..23) {
                padUris[idx] = pair.second
                val key = if (idx < 8) "F${idx + 1}" else "P${idx + 1}"
                padBtns[idx].text = "$key\n${pair.first.take(12)}"
                padBtns[idx].setTextColor(Color.parseColor("#6EE7B7"))
            }
        }
    }

    private fun updateAdapterStates() {
        trackAdapter.p1Uri = p1.currentUri
        trackAdapter.p2Uri = p2.currentUri
        trackAdapter.cueUri = cuePlayer.currentUri.takeIf { cuePlayer.isPlaying } ?: ""
        trackAdapter.queueSet = priorityQueue.mapIndexed { i, u -> u to i }.toMap()
        trackAdapter.notifyDataSetChanged()

        jingleAdapter.cueUri = p3.currentUri.takeIf { p3.isPlaying } ?: ""
        jingleAdapter.queueSet = jingleQueue.mapIndexed { i, u -> u to i }.toMap()
        jingleAdapter.notifyDataSetChanged()
    }

    // ---------------- PLAYBACK & AUTO-MIX ----------------
    private fun loadTrackOnDeck(deck: Int, item: TrackItem, autoPlay: Boolean) {
        val pl = if (deck == 1) p1 else p2
        pl.applyPitch(0f)
        if (deck == 1) seekP1Pitch.progress = 160 else seekP2Pitch.progress = 160
        pl.load(item.uri, item.title, autoPlay)
        pl.updateEq(eqBands, eqEnabled)
        if (deck == 1) txtP1Title.text = item.title else txtP2Title.text = item.title
        refreshCueLabels(deck)
        if (autoPlay) {
            val tm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            scope.launch(Dispatchers.IO) { db.addHistory(tm, "P$deck", item.title, item.uri) }
            // Auto-center active track
            val pos = trackAdapter.items.indexOfFirst { it.uri == item.uri }
            if (pos >= 0) (rvPlaylist.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(pos, rvPlaylist.height / 2)
        }
        updateAdapterStates()
        updateForegroundAndTitle()
    }

    private fun pickNextTrack(deck: Int): TrackItem? {
        val list = trackAdapter.items.takeIf { activePlaylistTab != "history" && activePlaylistTab != "queue" } ?: return null
        if (priorityQueue.isNotEmpty()) {
            val u = priorityQueue.removeAt(0)
            val found = list.firstOrNull { it.uri == u }
            updateAdapterStates()
            if (found != null) return found
        }
        if (list.isEmpty()) return null
        val rnd = if (deck == 1) p1Random else p2Random
        val rep = if (deck == 1) p1RepList else p2RepList
        val curUri = (if (deck == 1) p1 else p2).currentUri
        val idx = list.indexOfFirst { it.uri == curUri }
        if (rnd) return list[rng.nextInt(list.size)]
        if (idx < 0) return list[0]
        if (idx + 1 < list.size) return list[idx + 1]
        return if (rep) list[0] else null
    }

    private fun onDeckEnded(deck: Int) {
        val pl = if (deck == 1) p1 else p2
        if ((deck == 1 && p1RepOne) || (deck == 2 && p2RepOne)) { pl.seekTo(0); pl.play(); return }
        if (!autoMixActive) {
            val next = pickNextTrack(deck)
            if (next != null) loadTrackOnDeck(deck, next, true)
            else { pl.stop(); updateForegroundAndTitle() }
        }
    }

    private fun stepDeck(deck: Int, dir: Int) {
        val list = trackAdapter.items
        if (list.isEmpty()) return
        if (dir > 0) { pickNextTrack(deck)?.let { loadTrackOnDeck(deck, it, true) }; return }
        val idx = list.indexOfFirst { it.uri == (if (deck == 1) p1 else p2).currentUri }
        loadTrackOnDeck(deck, list[if (idx > 0) idx - 1 else list.lastIndex], true)
    }

    private fun toggleDeck(deck: Int) {
        val pl = if (deck == 1) p1 else p2
        if (pl.currentUri.isEmpty()) { pickNextTrack(deck)?.let { loadTrackOnDeck(deck, it, true) }; return }
        if (pl.isPlaying) pl.pause() else pl.play()
        updateForegroundAndTitle()
    }

    private fun triggerHotCue(deck: Int, idx: Int) {
        val pl = if (deck == 1) p1 else p2
        if (!pl.isPrepared) return
        if (pl.hotCuesMs[idx] >= 0) { pl.seekTo(pl.hotCuesMs[idx]); if (!pl.isPlaying) pl.play() }
        else { pl.hotCuesMs[idx] = pl.currentPositionMs; refreshCueLabels(deck) }
    }

    private fun refreshCueLabels(deck: Int) {
        val pl = if (deck == 1) p1 else p2
        val btns = if (deck == 1) btnP1Cues else btnP2Cues
        val col = if (deck == 1) "#22D3EE" else "#FB923C"
        for (i in 0..3) {
            val ms = pl.hotCuesMs[i]
            btns[i].text = if (ms >= 0) "C${i + 1} ${fmtMs(ms)}" else "C${i + 1}"
            btns[i].setTextColor(Color.parseColor(if (ms >= 0) col else "#94A3B8"))
        }
    }

    private fun toggleCue(t: TrackItem) {
        if (cuePlayer.isPlaying && cuePlayer.currentUri == t.uri) { stopCue(); return }
        cuePlayer.load(t.uri, t.title, true)
        updateAdapterStates()
    }
    private fun stopCue() { cuePlayer.stop(); updateAdapterStates() }

    private fun playNextJingle() {
        val list = jingleAdapter.items
        if (jingleQueue.isNotEmpty()) {
            val u = jingleQueue.removeAt(0)
            list.firstOrNull { it.uri == u }?.let { playJingle(it); return }
        }
        if (list.isEmpty()) return
        jingleIndex = if (jingleRandom) rng.nextInt(list.size) else (jingleIndex + 1) % list.size
        playJingle(list[jingleIndex])
    }

    private fun playJingle(j: TrackItem) {
        p3.load(j.uri, j.title, true)
        txtP3Title.text = "⚡ ${j.title}"
        val pos = jingleAdapter.items.indexOfFirst { it.uri == j.uri }
        if (pos >= 0) (rvJingles.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(pos, rvJingles.height / 2)
        updateVolumes(); updateAdapterStates(); updateForegroundAndTitle()
    }

    private fun triggerPad(idx: Int) {
        val u = padUris[idx] ?: run { setStatus("Pad gol. Apasă lung pentru a alege audio."); return }
        val pl = DeckPlayer(this)
        pl.baseVolume = padsVolume
        pl.onEnded = { handler.post { activePads.remove(pl); pl.release() } }
        pl.load(u, "Pad $idx", true)
        activePads.add(pl)
    }
    private fun stopAllPads() { activePads.forEach { it.release() }; activePads.clear() }

    private fun updateVolumes() {
        var duck = 1.0f
        if (pttHeld) duck = min(duck, pttDuckPct / 100f)
        if (p3.isPlaying && jingleDuck) duck = min(duck, 0.22f)

        var xf1 = 1f; var xf2 = 1f
        if (crossfaderEnabled) {
            val pos = seekCrossfader.progress / 100.0
            if (crossfaderCurve == "equal_power") {
                xf1 = if (pos <= 0.02) 1f else if (pos >= 0.98) 0f else cos(pos * 0.5 * PI).toFloat()
                xf2 = if (pos <= 0.02) 0f else if (pos >= 0.98) 1f else sin(pos * 0.5 * PI).toFloat()
            } else {
                xf1 = if (pos <= 0.5) 1f else max(0.0, 1.0 - (pos - 0.5) * 2.0).toFloat()
                xf2 = if (pos >= 0.5) 1f else max(0.0, pos * 2.0).toFloat()
            }
        }
        p1.externalMult = xf1 * duck
        p2.externalMult = xf2 * duck
        p3.externalMult = 1.0f
    }

    private fun startAutoMix(fromDeck: Int) {
        if (autoMixActive || autoMixSec <= 0) return
        val toDeck = if (fromDeck == 1) 2 else 1
        val next = pickNextTrack(toDeck) ?: return
        autoMixActive = true
        loadTrackOnDeck(toDeck, next, true)
        val startXf = seekCrossfader.progress.toDouble()
        val targetXf = if (toDeck == 1) 0.0 else 100.0
        val steps = max(20, autoMixSec * 10)
        var tick = 0
        autoMixTimer?.let { handler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                tick++
                seekCrossfader.progress = (startXf + (targetXf - startXf) * min(1.0, tick.toDouble() / steps)).toInt()
                updateVolumes()
                if (tick >= steps) {
                    autoMixActive = false
                    (if (fromDeck == 1) p1 else p2).stop()
                    updateForegroundAndTitle()
                } else handler.postDelayed(this, 100)
            }
        }
        autoMixTimer = r
        handler.post(r)
    }

    private fun applyEqToAll() { p1.updateEq(eqBands, eqEnabled); p2.updateEq(eqBands, eqEnabled); p3.updateEq(eqBands, eqEnabled) }

    // ---------------- UI LOOP & FOREGROUND / HTTPS ----------------
    private fun startUiLoop() {
        val r = object : Runnable {
            override fun run() {
                val any = p1.isPlaying || p2.isPlaying || p3.isPlaying || activePads.any { it.isPlaying }
                p1.checkLoop(); p2.checkLoop()

                if (isVisible) {
                    val lvl = maxOf(if (p1.isPlaying) p1.baseVolume else 0f, if (p2.isPlaying) p2.baseVolume else 0f, if (p3.isPlaying) p3.baseVolume else 0f)
                    organView.tick(any, lvl)
                    updateDeckBar(1, p1, txtP1Time, seekP1, btnP1Play)
                    updateDeckBar(2, p2, txtP2Time, seekP2, btnP2Play)
                }

                secTick++
                if (secTick >= 20) {
                    secTick = 0
                    if (jingleAuto && jingleAdapter.items.isNotEmpty() && !p3.isPlaying) {
                        jingleRemainingSec = (jingleRemainingSec - 1).coerceAtLeast(0)
                        txtP3Countdown.text = fmtMs(jingleRemainingSec * 1000)
                        if (jingleRemainingSec <= 0) { jingleRemainingSec = jingleIntervalMin * 60; playNextJingle() }
                    }
                    if (sleepEndMs > 0 && System.currentTimeMillis() >= sleepEndMs) {
                        sleepEndMs = 0L; p1.stop(); p2.stop(); p3.stop(); updateForegroundAndTitle(); setStatus("⏲️ Sleep Timer expirat.")
                    }
                }
                handler.postDelayed(this, if (isVisible) 50 else 500)
            }
        }
        handler.post(r)
    }

    private fun updateDeckBar(deck: Int, pl: DeckPlayer, txt: TextView, seek: SeekBar, btn: TextView) {
        btn.text = if (pl.isPlaying) "⏸ Pauză" else "▶ Play"
        val cur = pl.currentPositionMs; val dur = pl.durationMs; val rem = (dur - cur).coerceAtLeast(0)
        txt.text = "${fmtMs(cur)} / -${fmtMs(rem)}"
        if (dur > 0 && !seek.isPressed) seek.progress = ((cur.toDouble() / dur) * 1000).toInt()
        if (pl.isPlaying && autoMixSec > 0 && !autoMixActive && dur > (autoMixSec + 2) * 1000 && rem <= autoMixSec * 1000) {
            startAutoMix(deck)
        }
    }

    private fun updateForegroundAndTitle() {
        val any = p1.isPlaying || p2.isPlaying || p3.isPlaying
        val title = when {
            p3.isPlaying -> p3.currentTitle
            p1.isPlaying -> p1.currentTitle
            p2.isPlaying -> p2.currentTitle
            else -> ""
        }
        StudioForegroundService.update(this, any, if (title.isNotEmpty()) title else "DJ GOP Ovidiu Studio")
        if (autoTitleEnabled && title.isNotEmpty() && title != lastTitleSent && httpsServerUrl.startsWith("https://", true)) {
            lastTitleSent = title
            pushHttpsTitle(title)
        }
    }

    private fun pushHttpsTitle(title: String) {
        scope.launch(Dispatchers.IO) {
            try {
                val conn = (URL(httpsServerUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 4000; readTimeout = 4000; doOutput = true
                }
                val body = JSONObject().apply {
                    put("title", title); put("song", title)
                    if (httpsServerPass.isNotEmpty()) put("password", httpsServerPass)
                }.toString()
                OutputStreamWriter(conn.outputStream).use { it.write(body) }
                conn.responseCode
                conn.disconnect()
            } catch (_: Exception) {}
        }
    }

    private fun showAboutDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(20), dp(16), dp(20), dp(10)); setBackgroundColor(Color.parseColor("#111627"))
        }
        box.addView(ImageView(this).apply { setImageResource(R.drawable.logo); layoutParams = LinearLayout.LayoutParams(dp(150), dp(150)).apply { bottomMargin = dp(10) } })
        box.addView(TextView(this).apply { text = "DJ GOP Ovidiu Studio Profesional"; textSize = 16f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#67E8F9")); gravity = Gravity.CENTER })
        box.addView(TextView(this).apply { text = "Telefon & WhatsApp: +40 766 517 650\nCreată și dezvoltată în decembrie 2026\n100% Nativ Android (Zero-Copy SQLite)"; textSize = 12f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) })
        AlertDialog.Builder(this).setView(box)
            .setPositiveButton("💬 WhatsApp") { _, _ -> try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/40766517650"))) } catch (_: Exception) {} }
            .setNeutralButton("📋 Copiază nr.") { _, _ -> (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("tel", "+40 766 517 650")); setStatus("📋 Copiat: +40 766 517 650") }
            .setNegativeButton("Închide", null).show()
    }

    private fun fmtMs(ms: Int): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    private fun setStatus(msg: String) { txtStatus.text = msg }

    private fun loadPrefs() {
        crossfaderEnabled = prefs.getBoolean("xfOn", true)
        crossfaderCurve = prefs.getString("xfCurve", "equal_power") ?: "equal_power"
        autoMixSec = prefs.getInt("autoMixSec", 10)
        jingleAuto = prefs.getBoolean("jAuto", true)
        jingleIntervalMin = prefs.getInt("jMin", 5)
        jingleRemainingSec = jingleIntervalMin * 60
        jingleRandom = prefs.getBoolean("jRnd", false)
        jingleDuck = prefs.getBoolean("jDuck", true)
        eqEnabled = prefs.getBoolean("eqOn", true)
        eqOrganMode = prefs.getInt("eqOrganMode", 0)
        pttDuckPct = prefs.getInt("pttDuck", 20)
        httpsServerUrl = prefs.getString("httpsUrl", "") ?: ""
        httpsServerPass = prefs.getString("httpsPass", "") ?: ""
        for (i in 0..9) eqBands[i] = prefs.getInt("eq_$i", 0)
        selectedPlaylistFolderUri = prefs.getString("plFolderUri", "") ?: ""
        selectedJingleFolderUri = prefs.getString("jgFolderUri", "") ?: ""
        for (s in 0..4) {
            for (b in 0..9) eqPresets[s][b] = prefs.getInt("eqp_${s}_$b", eqPresets[s][b])
        }
    }

    private fun savePrefs() {
        prefs.edit().apply {
            putBoolean("xfOn", crossfaderEnabled)
            putString("xfCurve", crossfaderCurve)
            putInt("autoMixSec", autoMixSec)
            putBoolean("jAuto", jingleAuto)
            putInt("jMin", jingleIntervalMin)
            putBoolean("jRnd", jingleRandom)
            putBoolean("jDuck", jingleDuck)
            putBoolean("eqOn", eqEnabled)
            putInt("eqOrganMode", eqOrganMode)
            putInt("pttDuck", pttDuckPct)
            putString("httpsUrl", httpsServerUrl)
            putString("httpsPass", httpsServerPass)
            for (i in 0..9) putInt("eq_$i", eqBands[i])
            putString("plFolderUri", selectedPlaylistFolderUri)
            putString("jgFolderUri", selectedJingleFolderUri)
            for (s in 0..4) {
                for (b in 0..9) putInt("eqp_${s}_$b", eqPresets[s][b])
            }
        }.apply()
    }
}
