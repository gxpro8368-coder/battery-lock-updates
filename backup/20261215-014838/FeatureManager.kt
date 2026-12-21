package com.example.batterylockpro

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.ContactsContract
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.Locale

class FeatureManager private constructor() {
    companion object {
        private val INSTANCE = FeatureManager()
        fun get(): FeatureManager = INSTANCE

        private const val TAG = "FeatureManager"
        private const val KEY_SAVED_RING = "fm_saved_ring"
        private const val KEY_SAVED_MEDIA = "fm_saved_media"
        private const val DUCKED_RING = 1
        private const val DEDUP_MS = 7_000L
        private const val RESTORE_TIMEOUT_MS = 20_000L
        private const val MAX_DUCK_MS = 3_000L
    }

    private var tts: TextToSpeech? = null
    private var ttsInitializing = false
    private var ttsReady = false
    private var arabicSupported = false
    private var phoneReceiverRegistered = false
    private var appContext: Context? = null

    private class Speech(val text: String, val force: Boolean, val isCall: Boolean)
    private var pendingSpeech: Speech? = null
    private var currentUtteranceId: String? = null
    private var callSpeaking = false
    private var currentRingingCall = false

    private var isRinging = false
    private var isOffHook = false
    private var callGeneration = 0
    private var lastAnnouncedTime = -DEDUP_MS
    private var lastAnnouncedUnknown = false

    private var batteryInitialized = false
    private var lastPlugged = false
    private var lastFull = false
    private var lastLowThreshold = Int.MAX_VALUE

    private val mainHandler = Handler(Looper.getMainLooper())
    private val restoreRunnable = Runnable { restoreVolumes() }
    private var pendingFallbackRing: Runnable? = null
    private val ringRestoreRunnable = Runnable { restoreRing() }
    private val screeningTimeout = Runnable { isRinging = false }

    var onChargerConnected: (() -> Unit)? = null
    var onCallIncoming: ((String) -> Unit)? = null
    var onCallEnded: (() -> Unit)? = null
    var onTtsReady: (() -> Unit)? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
        if (!isRinging && tts?.isSpeaking != true) restoreVolumes()
        initTtsIfNeeded()
        registerPhoneReceiverIfNeeded()
    }

    private fun audioManager(ctx: Context) =
        ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun initTtsIfNeeded() {
        if (ttsReady || ttsInitializing) return
        val ctx = appContext ?: return
        ttsInitializing = true

        tts = TextToSpeech(ctx) { status ->
            mainHandler.post { onTtsInit(status) }
        }
    }

    private fun onTtsInit(status: Int) {
        ttsInitializing = false
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            Log.e(TAG, "TTS init failed status=$status")
            engine.shutdown()
            tts = null
            return
        }
        ttsReady = true

        val locales = listOf(Locale("ar", "EG"), Locale("ar", "SA"), Locale("ar"))
        arabicSupported = locales.any { engine.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE }
        if (!arabicSupported) engine.setLanguage(Locale.getDefault())

        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post {
                    if (utteranceId == currentUtteranceId && currentRingingCall) {
                        mainHandler.removeCallbacks(ringRestoreRunnable)
                        mainHandler.postDelayed(ringRestoreRunnable, MAX_DUCK_MS)
                    }
                }
            }

            override fun onDone(utteranceId: String?) = onUtteranceFinished(utteranceId)

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = onUtteranceFinished(utteranceId)

            override fun onError(utteranceId: String?, errorCode: Int) {
                Log.e(TAG, "TTS error code=$errorCode")
                onUtteranceFinished(utteranceId)
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) =
                onUtteranceFinished(utteranceId)
        })

        applyTtsPrefs()
        onTtsReady?.invoke()

        pendingSpeech?.let {
            pendingSpeech = null
            speakInternal(it)
        }
    }

    private fun onUtteranceFinished(utteranceId: String?) {
        mainHandler.post {
            if (utteranceId == currentUtteranceId) restoreVolumes()
        }
    }

    private fun registerPhoneReceiverIfNeeded() {
        if (phoneReceiverRegistered) return
        val ctx = appContext ?: return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) return

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val state = intent?.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
                @Suppress("DEPRECATION")
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: ""
                when (state) {
                    TelephonyManager.EXTRA_STATE_RINGING -> {
                        if (isOffHook) return
                        mainHandler.removeCallbacks(screeningTimeout)
                        isRinging = true
                        onBroadcastRinging(number)
                    }
                    TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                        isOffHook = true
                        stopCallAnnouncement()
                    }
                    TelephonyManager.EXTRA_STATE_IDLE -> {
                        isOffHook = false
                        stopCallAnnouncement()
                        lastAnnouncedTime = -DEDUP_MS
                        onCallEnded?.invoke()
                    }
                }
            }
        }
        try {
            ContextCompat.registerReceiver(
                ctx, receiver,
                IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED),
                ContextCompat.RECEIVER_EXPORTED
            )
            phoneReceiverRegistered = true
        } catch (e: Exception) {
            Log.e(TAG, "register receiver err", e)
        }
    }

    private fun stopCallAnnouncement() {
        isRinging = false
        callGeneration++
        currentRingingCall = false
        mainHandler.removeCallbacks(screeningTimeout)
        cancelFallback()
        pendingSpeech = null
        tts?.stop()
        restoreVolumes()
    }

    private fun cancelFallback() {
        pendingFallbackRing?.let { mainHandler.removeCallbacks(it) }
        pendingFallbackRing = null
    }

    private fun onBroadcastRinging(number: String) {
        cancelFallback()
        if (isRealNumber(number)) {
            handleIncomingCall(number)
        } else {
            val r = Runnable { handleIncomingCall("") }
            pendingFallbackRing = r
            mainHandler.postDelayed(r, 2_000L)
        }
    }

    fun handleIncomingFromScreening(number: String) {
        mainHandler.post {
            if (isOffHook) return@post
            cancelFallback()
            if (phoneReceiverRegistered && !isRinging) {
                isRinging = true
                mainHandler.postDelayed(screeningTimeout, 5_000L)
            }
            handleIncomingCall(number)
        }
    }

    private fun isRealNumber(number: String?): Boolean {
        val n = number?.trim() ?: return false
        return n != "-1" && n.any { it.isDigit() }
    }

    private fun findContactName(ctx: Context, number: String): String? = try {
        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)
        )
        ctx.contentResolver.query(
            uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null }
    } catch (e: Exception) {
        Log.w(TAG, "contact lookup failed", e)
        null
    }

    private fun handleIncomingCall(number: String) {
        val ctx = appContext ?: return
        val real = isRealNumber(number)
        val now = SystemClock.elapsedRealtime()
        val upgrade = lastAnnouncedUnknown && real
        if (now - lastAnnouncedTime < DEDUP_MS && !upgrade) return
        lastAnnouncedTime = now
        lastAnnouncedUnknown = !real
        val generation = ++callGeneration

        Thread {
            val prefs = Constants.getPrefs(ctx)
            val display = if (!real) {
                "رقم غير معروف"
            } else {
                findContactName(ctx, number) ?: run {
                    val arabic = prefs.getBoolean("use_arabic_digits", true)
                    "رقم ${Constants.formatDigits(number, arabic)}"
                }
            }
            mainHandler.post {
                if (generation != callGeneration) return@post
                onCallIncoming?.invoke(display)
                speakInternal(Speech("في اتصال من $display", force = false, isCall = true))
            }
        }.start()
    }

    fun speak(text: String, force: Boolean = false) {
        mainHandler.post { speakInternal(Speech(text, force, isCall = false)) }
    }

    private fun speakInternal(speech: Speech) {
        val ctx = appContext ?: return
        val am = audioManager(ctx)

        if (!speech.force) {
            if (Constants.getPrefs(ctx).getBoolean("tts_muted", false)) return
            if (speech.isCall && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            if (isOffHook || am.mode == AudioManager.MODE_IN_CALL ||
                am.mode == AudioManager.MODE_IN_COMMUNICATION
            ) return
            if ((isRinging || callSpeaking) && !speech.isCall) return
        }

        val engine = tts
        if (!ttsReady || engine == null) {
            pendingSpeech = speech
            initTtsIfNeeded()
            return
        }
        applyTtsPrefs()
        if (speech.isCall) {
            val speed = Constants.getPrefs(ctx).getFloat("tts_speed", 0.5f)
            engine.setSpeechRate(speed.coerceIn(0.7f, 1.1f))
        }

        val ringingCall = speech.isCall && isRinging
        currentRingingCall = ringingCall
        callSpeaking = speech.isCall

        val usage = if (ringingCall) AudioAttributes.USAGE_NOTIFICATION_RINGTONE
                    else AudioAttributes.USAGE_MEDIA
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )

        val id = "tts_${SystemClock.elapsedRealtimeNanos()}"
        currentUtteranceId = id

        if (ringingCall) duckRing(ctx)
        if (!ringingCall) raiseMediaTemporarily(ctx)

        val stream = if (ringingCall) AudioManager.STREAM_RING
                     else AudioManager.STREAM_MUSIC
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, stream)
        }
        // مهم: بدون engine.stop() — QUEUE_FLUSH بيتكفل بقطع النطق القديم
        if (engine.speak(speech.text, TextToSpeech.QUEUE_FLUSH, params, id) == TextToSpeech.ERROR) {
            Log.e(TAG, "TTS speak returned ERROR")
            restoreVolumes()
            return
        }

        mainHandler.removeCallbacks(restoreRunnable)
        mainHandler.postDelayed(restoreRunnable, RESTORE_TIMEOUT_MS)
    }

    private fun duckRing(ctx: Context) {
        try {
            val am = audioManager(ctx)
            val prefs = Constants.getPrefs(ctx)
            if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            val current = am.getStreamVolume(AudioManager.STREAM_RING)
            if (current <= DUCKED_RING) return
            prefs.edit().putInt(KEY_SAVED_RING, current).commit()
            am.setStreamVolume(AudioManager.STREAM_RING, DUCKED_RING, 0)
        } catch (e: Exception) {
            Log.w(TAG, "duck ring failed", e)
        }
    }

    private fun raiseMediaTemporarily(ctx: Context) {
        try {
            val am = audioManager(ctx)
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != 0) return
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            Constants.getPrefs(ctx).edit().putInt(KEY_SAVED_MEDIA, 0).commit()
            am.setStreamVolume(AudioManager.STREAM_MUSIC, (max * 0.7).toInt().coerceAtLeast(1), 0)
        } catch (e: Exception) {
            Log.w(TAG, "raise media failed", e)
        }
    }

    private fun restoreVolumes() {
        mainHandler.removeCallbacks(restoreRunnable)
        val ctx = appContext ?: return
        val am = audioManager(ctx)
        val prefs = Constants.getPrefs(ctx)

        callSpeaking = false
        currentRingingCall = false
        restoreRing()

        val media = prefs.getInt(KEY_SAVED_MEDIA, -1)
        if (media >= 0) {
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, media, 0)
                prefs.edit().remove(KEY_SAVED_MEDIA).apply()
            } catch (e: Exception) {
                Log.w(TAG, "restore media failed", e)
            }
        }
    }

    private fun restoreRing() {
        mainHandler.removeCallbacks(ringRestoreRunnable)
        val ctx = appContext ?: return
        val prefs = Constants.getPrefs(ctx)
        val ring = prefs.getInt(KEY_SAVED_RING, -1)
        if (ring <= 0) return
        try {
            val am = audioManager(ctx)
            // يرجّع لو الصوت أقل من الأصلي (بدون شرط == 1)
            if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
                am.getStreamVolume(AudioManager.STREAM_RING) < ring
            ) {
                am.setStreamVolume(AudioManager.STREAM_RING, ring, 0)
            }
            prefs.edit().remove(KEY_SAVED_RING).apply()
        } catch (e: Exception) {
            Log.w(TAG, "restore ring failed", e)
        }
    }

    fun testSpeak(text: String) = speak(text, force = true)

    fun testFullAnnouncement() {
        val ctx = appContext ?: return
        val text = Constants.getPrefs(ctx).getString("tts_text_full", "اكتمل الشحن") ?: "اكتمل الشحن"
        speak(text, force = true)
    }

    fun isTtsReady() = ttsReady
    fun isArabicSupported() = arabicSupported
    fun isPhoneReceiverRegistered() = phoneReceiverRegistered

    fun applyTtsPrefs() {
        val p = Constants.getPrefs(appContext ?: return)
        tts?.setSpeechRate(p.getFloat("tts_speed", 0.5f).coerceIn(0.2f, 2.0f))
        tts?.setPitch(p.getFloat("tts_pitch", 1.0f).coerceIn(0.5f, 2.0f))
    }

    fun handleBatteryIntent(intent: Intent) {
        val ctx = appContext ?: return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return
        val pct = level * 100 / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val full = plugged && (pct >= 100 || status == BatteryManager.BATTERY_STATUS_FULL)
        val prefs = Constants.getPrefs(ctx)

        fun announce(enabledKey: String, textKey: String, default: String) {
            if (prefs.getBoolean(enabledKey, true)) speak(prefs.getString(textKey, default) ?: default)
        }

        if (batteryInitialized) {
            if (plugged && !lastPlugged) {
                if (!full) announce("sound_on_connect", "tts_text_connect", "جاري الشحن")
                onChargerConnected?.invoke()
            }
            if (full && !lastFull) announce("sound_on_full", "tts_text_full", "اكتمل الشحن")
            if (!plugged && lastPlugged) announce("sound_on_disconnect", "tts_text_disconnect", "تم فصل الشاحن")
        }

        if (plugged) {
            lastLowThreshold = Int.MAX_VALUE
        } else {
            val threshold = listOf(5, 10, 15).firstOrNull { pct <= it }
            if (threshold != null && threshold < lastLowThreshold &&
                prefs.getBoolean("vibrate_on_low", true)
            ) {
                lastLowThreshold = threshold
                vibrate(ctx)
                val lowText = prefs.getString("tts_text_low", "البطارية ضعيفة") ?: "البطارية ضعيفة"
                val arabic = prefs.getBoolean("use_arabic_digits", true)
                speak("$lowText ${Constants.formatDigits("$pct%", arabic)}")
            }
        }

        batteryInitialized = true
        lastPlugged = plugged
        lastFull = full
    }

    private fun vibrate(ctx: Context) {
        try {
            if (audioManager(ctx).ringerMode == AudioManager.RINGER_MODE_SILENT) return
            val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(400)
            }
        } catch (e: Exception) {
            Log.w(TAG, "vibrate failed", e)
        }
    }
}