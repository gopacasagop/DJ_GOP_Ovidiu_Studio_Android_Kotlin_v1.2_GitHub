package ro.djgop.studio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.Equalizer
import android.net.Uri

class DeckPlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var equalizer: Equalizer? = null

    var currentUri: String = ""
        private set
    var currentTitle: String = ""
        private set
    var isPrepared: Boolean = false
        private set

    var baseVolume: Float = 1.0f
        set(value) { field = value.coerceIn(0f, 1f); applyVolume() }
    var fadeMult: Float = 1.0f
        set(value) { field = value.coerceIn(0f, 1f); applyVolume() }
    var externalMult: Float = 1.0f
        set(value) { field = value.coerceIn(0f, 1.5f); applyVolume() }

    var pitchPct: Float = 0f
        private set
    var loopActive: Boolean = false
    var loopInMs: Int = -1
    var loopOutMs: Int = -1
    val hotCuesMs = IntArray(4) { -1 }

    var onEnded: (() -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    private var eqEnabled: Boolean = true
    private var eqBandsDb: IntArray = IntArray(10) { 0 }

    val isPlaying: Boolean
        get() = try { isPrepared && (player?.isPlaying == true) } catch (_: Exception) { false }

    val currentPositionMs: Int
        get() = try { if (isPrepared) player?.currentPosition ?: 0 else 0 } catch (_: Exception) { 0 }

    val durationMs: Int
        get() = try { if (isPrepared) (player?.duration ?: 0).coerceAtLeast(0) else 0 } catch (_: Exception) { 0 }

    fun load(uriStr: String, title: String, autoPlay: Boolean) {
        release()
        currentUri = uriStr
        currentTitle = title
        loopActive = false
        loopInMs = -1
        loopOutMs = -1
        hotCuesMs.fill(-1)
        fadeMult = 1.0f

        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            if (uriStr.startsWith("http://", true) || uriStr.startsWith("https://", true)) {
                mp.setDataSource(uriStr)
            } else {
                mp.setDataSource(context, Uri.parse(uriStr))
            }
            mp.setOnPreparedListener {
                isPrepared = true
                applyVolume()
                applyPitch(pitchPct)
                setupEqualizer(it.audioSessionId)
                if (autoPlay) it.start()
            }
            mp.setOnCompletionListener {
                if (isPrepared) onEnded?.invoke()
            }
            mp.setOnErrorListener { _, _, _ ->
                isPrepared = false
                onError?.invoke(title)
                true
            }
            player = mp
            mp.prepareAsync()
        } catch (e: Exception) {
            isPrepared = false
            onError?.invoke(title)
        }
    }

    private fun setupEqualizer(sessionId: Int) {
        try {
            equalizer?.release()
            val eq = Equalizer(0, sessionId)
            equalizer = eq
            applyEq()
        } catch (_: Exception) {
            equalizer = null
        }
    }

    fun updateEq(bandsDb: IntArray, enabled: Boolean) {
        eqEnabled = enabled
        System.arraycopy(bandsDb, 0, eqBandsDb, 0, minOf(10, bandsDb.size))
        applyEq()
    }

    private fun applyEq() {
        val eq = equalizer ?: return
        try {
            eq.enabled = eqEnabled
            val numBands = eq.numberOfBands.toInt()
            if (numBands <= 0) return
            val range = eq.bandLevelRange
            val minLv = range[0].toInt()
            val maxLv = range[1].toInt()
            for (b in 0 until numBands) {
                val mappedIdx = ((b.toFloat() / numBands) * 10).toInt().coerceIn(0, 9)
                val mb = (eqBandsDb[mappedIdx] * 100).coerceIn(minLv, maxLv).toShort()
                eq.setBandLevel(b.toShort(), mb)
            }
        } catch (_: Exception) {}
    }

    fun applyPitch(pct: Float) {
        pitchPct = pct.coerceIn(-16f, 16f)
        val mp = player ?: return
        if (!isPrepared) return
        try {
            val rate = (1.0f + pitchPct / 100f).coerceIn(0.84f, 1.16f)
            val wasPlaying = mp.isPlaying
            val params = PlaybackParams().setSpeed(rate).setPitch(rate)
            mp.playbackParams = params
            if (!wasPlaying && mp.isPlaying) mp.pause()
        } catch (_: Exception) {}
    }

    fun play() { try { if (isPrepared) player?.start() } catch (_: Exception) {} }
    fun pause() { try { if (isPrepared && player?.isPlaying == true) player?.pause() } catch (_: Exception) {} }
    fun stop() {
        try {
            if (isPrepared) {
                if (player?.isPlaying == true) player?.pause()
                player?.seekTo(0)
            }
            fadeMult = 1.0f
            applyVolume()
        } catch (_: Exception) {}
    }

    fun seekTo(ms: Int) {
        try {
            if (isPrepared && durationMs > 0) player?.seekTo(ms.coerceIn(0, durationMs - 50))
        } catch (_: Exception) {}
    }

    fun checkLoop() {
        if (isPlaying && loopActive && loopInMs >= 0 && loopOutMs > loopInMs + 50) {
            if (currentPositionMs >= loopOutMs) seekTo(loopInMs)
        }
    }

    private fun applyVolume() {
        val v = (baseVolume * fadeMult * externalMult).coerceIn(0f, 1f)
        try { player?.setVolume(v, v) } catch (_: Exception) {}
    }

    fun release() {
        isPrepared = false
        try { equalizer?.release() } catch (_: Exception) {}
        equalizer = null
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
    }
}
