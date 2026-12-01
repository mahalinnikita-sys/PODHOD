package ru.podhod.app.core.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.content.ContextCompat

enum class RestSignalMode(val vibration: Boolean, val sound: Boolean) {
    VIBRATION(true, false),
    BOTH(true, true),
    SOUND(false, true),
    OFF(false, false);

    companion object {
        fun fromStorage(value: String?, legacyVibration: Boolean): RestSignalMode =
            entries.firstOrNull { it.name == value } ?: if (legacyVibration) VIBRATION else OFF
    }
}

enum class RestVibrationIntensity(
    val pulses: Int,
    val pulseMs: Long,
    val gapMs: Long,
    private val amplitude: Int,
) {
    SOFT(2, 160, 150, 90),
    NORMAL(3, 350, 200, 175),
    STRONG(5, 700, 250, 255);

    internal fun timings() = LongArray(pulses * 2) { index ->
        when {
            index == 0 -> 0
            index % 2 == 1 -> pulseMs
            else -> gapMs
        }
    }

    internal fun amplitudes() = IntArray(pulses * 2) { index -> if (index % 2 == 1) amplitude else 0 }

    companion object {
        fun fromStorage(value: String?) = entries.firstOrNull { it.name == value } ?: NORMAL
    }
}

data class RestSignalSettings(val mode: RestSignalMode, val intensity: RestVibrationIntensity)

internal data class RestVibrationWaveform(val timings: LongArray, val amplitudes: IntArray) {
    fun remainingAfter(elapsedMs: Long): RestVibrationWaveform? {
        var elapsed = elapsedMs.coerceAtLeast(0)
        for (index in timings.indices) {
            if (elapsed >= timings[index]) {
                elapsed -= timings[index]
                continue
            }
            val durations = timings.copyOfRange(index, timings.size)
            durations[0] -= elapsed
            val levels = amplitudes.copyOfRange(index, amplitudes.size)
            // The fallback waveform expects an initial delay, even when resuming mid-pulse.
            return if (index % 2 == 0) RestVibrationWaveform(durations, levels)
            else RestVibrationWaveform(longArrayOf(0) + durations, intArrayOf(0) + levels)
        }
        return null
    }
}

internal class RestSignalScreen(initiallyInteractive: Boolean) {
    private var interactive = initiallyInteractive
    private var offBroadcastHandled = !initiallyInteractive

    fun sample(screenInteractive: Boolean): Boolean {
        if (screenInteractive == interactive) return false
        interactive = screenInteractive
        if (interactive) offBroadcastHandled = false
        return !interactive
    }

    fun screenOffBroadcast(): Boolean {
        if (offBroadcastHandled) return false
        interactive = false
        offBroadcastHandled = true
        return true
    }
}

internal class RestSignalPlayer(private val context: Context) {
    private data class VibrationPlayback(
        val device: Vibrator,
        val waveform: RestVibrationWaveform,
        val startedAtMs: Long,
        val screen: RestSignalScreen,
    )

    private val handler = Handler(Looper.getMainLooper())
    private val power = context.getSystemService(PowerManager::class.java)
    private val alarmAudio = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private var audio: MediaPlayer? = null
    private var playbackId: Any? = null
    private var vibration: VibrationPlayback? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var screenReceiverRegistered = false
    private var finishPlayback: Runnable? = null
    private var resumeVibration: Runnable? = null
    private val screenProbe = object : Runnable {
        override fun run() = checkScreen()
    }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> checkScreen(reschedule = false)
                Intent.ACTION_SCREEN_OFF -> onScreenOffBroadcast()
            }
        }
    }

    private val vibrator: Vibrator?
        get() = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else context.getSystemService(Vibrator::class.java)

    fun hasVibrator() = vibrator?.hasVibrator() == true

    @Synchronized
    fun play(settings: RestSignalSettings, id: Any) {
        if (playbackId == id) return
        stop()
        playbackId = id
        finishPlayback = Runnable { stop(id) }.also { handler.postDelayed(it, MAX_PLAYBACK_MS) }
        if (settings.mode != RestSignalMode.OFF) keepCpuAwake()
        if (settings.mode.vibration) {
            val device = vibrator
            if (device?.hasVibrator() == true) runCatching {
                val waveform = RestVibrationWaveform(settings.intensity.timings(), settings.intensity.amplitudes())
                vibration = VibrationPlayback(
                    device, waveform, SystemClock.elapsedRealtime(), RestSignalScreen(power?.isInteractive == true),
                )
                watchScreenDuringVibration()
                vibrate(device, waveform)
            }.onFailure { Log.w("RestSignal", "Alarm vibration unavailable", it) }
        }
        if (settings.mode.sound) {
            runCatching {
                val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
                if (uri != null) {
                    audio = MediaPlayer.create(context, uri, null, alarmAudio, 0)
                    audio?.start()
                }
            }.onFailure { Log.w("RestSignal", "Alarm sound unavailable", it) }
        }
    }

    private fun keepCpuAwake() {
        runCatching {
            wakeLock = power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "podhod:rest-signal")?.apply {
                setReferenceCounted(false)
                acquire(MAX_PLAYBACK_MS + SCREEN_OFF_CONTINUATION_MS)
            }
        }.onFailure { Log.w("RestSignal", "Could not keep CPU awake for alarm vibration", it) }
    }

    private fun watchScreenDuringVibration() {
        runCatching {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
            ContextCompat.registerReceiver(context, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            screenReceiverRegistered = true
        }.onFailure { Log.w("RestSignal", "Screen changes unavailable for alarm vibration", it) }
        handler.postDelayed(screenProbe, SCREEN_PROBE_MS)
    }

    @Synchronized
    private fun checkScreen(reschedule: Boolean = true) {
        val current = vibration ?: return
        if (SystemClock.elapsedRealtime() - current.startedAtMs >= current.waveform.timings.sum()) return
        if (power?.let { current.screen.sample(it.isInteractive) } == true) {
            scheduleTail(current, SCREEN_OFF_FALLBACK_MS)
        }
        if (reschedule) handler.postDelayed(screenProbe, SCREEN_PROBE_MS)
    }

    @Synchronized
    private fun onScreenOffBroadcast() {
        val current = vibration ?: return
        if (power?.isInteractive == true || !current.screen.screenOffBroadcast()) return
        scheduleTail(current, SCREEN_OFF_CONTINUATION_MS)
    }

    private fun scheduleTail(current: VibrationPlayback, afterMs: Long) {
        // The actual broadcast can arrive after the interactive flag changes and can cancel
        // the fallback submission on some system versions. Both paths share one deadline.
        resumeVibration?.let { handler.removeCallbacks(it) }
        resumeVibration = Runnable { playRemainingVibration(current) }.also {
            handler.postDelayed(it, afterMs)
        }
    }

    @Synchronized
    private fun playRemainingVibration(current: VibrationPlayback) {
        if (vibration !== current) return
        val remaining = current.waveform.remainingAfter(SystemClock.elapsedRealtime() - current.startedAtMs) ?: return
        runCatching {
            Log.d("RestSignal", "Continuing ${remaining.timings.sum()} ms of the rest vibration")
            vibrate(current.device, remaining)
        }
            .onFailure { Log.w("RestSignal", "Alarm vibration continuation unavailable", it) }
    }

    private fun vibrate(device: Vibrator, waveform: RestVibrationWaveform) {
        val effect = if (device.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(waveform.timings, waveform.amplitudes, -1)
        } else VibrationEffect.createWaveform(waveform.timings, -1)
        if (Build.VERSION.SDK_INT >= 33) {
            device.vibrate(effect, VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build())
        } else {
            @Suppress("DEPRECATION")
            device.vibrate(effect, alarmAudio)
        }
    }

    @Synchronized
    fun stop(id: Any? = null) {
        if (id != null && playbackId != id) return
        finishPlayback?.let { handler.removeCallbacks(it) }
        resumeVibration?.let { handler.removeCallbacks(it) }
        handler.removeCallbacks(screenProbe)
        finishPlayback = null
        resumeVibration = null
        audio?.release()
        audio = null
        vibration?.device?.cancel()
        vibration = null
        if (screenReceiverRegistered) {
            context.unregisterReceiver(screenReceiver)
            screenReceiverRegistered = false
        }
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        playbackId = null
    }

    companion object {
        const val MAX_PLAYBACK_MS = 4_600L
        private const val SCREEN_OFF_CONTINUATION_MS = 32L
        private const val SCREEN_OFF_FALLBACK_MS = 120L
        private const val SCREEN_PROBE_MS = 50L
    }
}
