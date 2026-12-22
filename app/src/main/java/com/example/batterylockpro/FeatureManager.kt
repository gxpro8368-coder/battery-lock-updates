package com.example.batterylockpro

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FeatureManager private constructor() {
    companion object {
        private val INSTANCE = FeatureManager()
        fun get(): FeatureManager = INSTANCE

        private const val TAG = "FeatureManager"
        private const val DEDUP_MS = 7_000L
        private const val RESTORE_TIMEOUT_MS = 20_000L
        private const val KEY_SAVED_RING = "fm_saved_ring"
        private const val KEY_SAVED_MEDIA = "fm_saved_media"
        private const val KEY_SAVED_ALARM = "fm_saved_alarm"
        private const val KEY_HEURISTIC_DONE = "fm_heuristic_ring_done"
        private const val DUCKED_RING = 1
        private const val DUCK_MS = 7_000L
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
    private val restoreRunnable = Runnable { finishSpeech(false) }
    private var pendingFallbackRing: Runnable? = null
    private val screeningTimeout = Runnable { isRinging = false }
    private val ringRestoreRunnable = Runnable { restoreRing() }
    private var duckTimerStarted = false

    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false

    var onChargerConnected: (() -> Unit)? = null
    var onCallIncoming: ((String) -> Unit)? = null
    var onCallEnded: (() -> Unit)? = null
    var onTtsReady: (() -> Unit)? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
        fixStuckRingVolume()
        if (tts?.isSpeaking != true) {
            restoreAlarm()
            restoreMedia()
        }
        initTtsIfNeeded()
        registerPhoneReceiverIfNeeded()
    }

    // إصلاح الرنة العالقة (من نسخة قديمة) + heuristic مرة واحدة
    private fun fixStuckRingVolume() {
        val ctx = appContext ?: return
        val prefs = Constants.getPrefs(ctx)
        try {
            val am = audioManager(ctx)
            // 1) لو محفوظ مستوى أصلي، رجّعه
            val savedRing = prefs.getInt(KEY_SAVED_RING, -1)
            if (savedRing > 0) {
                val current = am.getStreamVolume(AudioManager.STREAM_RING)
                if (current < savedRing) {
                    am.setStreamVolume(AudioManager.STREAM_RING, savedRing, 0)
                    dbg("fixed stuck ring from prefs: $current -> $savedRing")
                }
                prefs.edit().remove(KEY_SAVED_RING).apply()
            }
            // 2) heuristic مرة واحدة: لو الرنة 0/1 في الوضع العادي، ارفعها
            if (!prefs.getBoolean(KEY_HEURISTIC_DONE, false)) {
                if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                    val current = am.getStreamVolume(AudioManager.STREAM_RING)
                    if (current <= 1) {
                        val max = am.getStreamMaxVolume(AudioManager.STREAM_RING)
                        val target = (max * 0.6f).toInt().coerceAtLeast(1)
                        am.setStreamVolume(AudioManager.STREAM_RING, target, 0)
                        dbg("heuristic ring fix: $current -> $target")
                    }
                }
                prefs.edit().putBoolean(KEY_HEURISTIC_DONE, true).apply()
            }
        } catch (e: Exception) {
            dbg("fixStuckRingVolume failed: ${e.message}")
        }
    }

    private fun audioManager(ctx: Context) =
        ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun dbg(msg: String) {
        Log.d(TAG, msg)
        try {
            val ctx = appContext ?: return
            val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
            val f = File(dir, "feature_debug.txt")
            val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
            if (f.length() > 200_000) f.delete()
            f.appendText("$ts  $msg\n")
        } catch (_: Exception) {}
    }

    private fun dumpAudioState(tag: String) {
        val ctx = appContext ?: return
        try {
            val am = audioManager(ctx)
            val ringVol = am.getStreamVolume(AudioManager.STREAM_RING)
            val ringMax = am.getStreamMaxVolume(AudioManager.STREAM_RING)
            val mediaVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val mediaMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val alarmVol = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val alarmMax = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val callVol = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            dbg("$tag: mode=${am.mode} ringerMode=${am.ringerMode} ring=$ringVol/$ringMax media=$mediaVol/$mediaMax alarm=$alarmVol/$alarmMax call=$callVol hasFocus=$hasAudioFocus musicActive=${am.isMusicActive}")
        } catch (e: Exception) {
            dbg("$tag: dumpAudioState err ${e.message}")
        }
    }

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
            dbg("TTS init FAILED status=$status")
            engine.shutdown()
            tts = null
            return
        }
        ttsReady = true
        dbg("TTS init OK")

        val locales = listOf(Locale("ar", "EG"), Locale("ar", "SA"), Locale("ar"))
        arabicSupported = locales.any { engine.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE }
        if (!arabicSupported) engine.setLanguage(Locale.getDefault())
        dbg("TTS arabic=$arabicSupported")

        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                dbg("TTS onStart id=$utteranceId")
                dumpAudioState("onStart")
                mainHandler.post {
                    if (utteranceId == currentUtteranceId && currentRingingCall) {
                        duckTimerStarted = true
                    }
                }
            }
            override fun onDone(utteranceId: String?) {
                dbg("TTS onDone id=$utteranceId")
                onUtteranceFinished(utteranceId)
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                dbg("TTS onError(legacy) id=$utteranceId")
                onUtteranceFinished(utteranceId)
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                dbg("TTS onError id=$utteranceId code=$errorCode")
                onUtteranceFinished(utteranceId)
            }
            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                dbg("TTS onStop id=$utteranceId interrupted=$interrupted")
                onUtteranceFinished(utteranceId)
            }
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
            if (utteranceId == currentUtteranceId) finishSpeech(false)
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
                dbg("PHONE state=$state number=***${number.takeLast(3)}")
                when (state) {
                    TelephonyManager.EXTRA_STATE_RINGING -> {
                        if (isOffHook) return
                        mainHandler.removeCallbacks(screeningTimeout)
                        isRinging = true
                        onBroadcastRinging(number)
                    }
                    TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                        isOffHook = true
                        stopCallAnnouncement("OFFHOOK")
                    }
                    TelephonyManager.EXTRA_STATE_IDLE -> {
                        isOffHook = false
                        stopCallAnnouncement("IDLE")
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
            dbg("register receiver err ${e.message}")
        }
    }

    private fun stopCallAnnouncement(reason: String) {
        dbg("stopCallAnnouncement reason=$reason")
        isRinging = false
        callGeneration++
        currentRingingCall = false
        mainHandler.removeCallbacks(screeningTimeout)
        cancelFallback()
        pendingSpeech = null
        try { tts?.stop() } catch (_: Exception) {}
        finishSpeech()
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
        dbg("contact lookup failed ${e.message}")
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
            dbg("handleIncomingCall display=$display real=$real")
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
        dbg("speakInternal text='${speech.text}' isCall=${speech.isCall}")

        if (!speech.force) {
            if (Constants.getPrefs(ctx).getBoolean("tts_muted", false)) return
            if (speech.isCall && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            if (isOffHook || am.mode == AudioManager.MODE_IN_CALL ||
                am.mode == AudioManager.MODE_IN_COMMUNICATION) return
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
            engine.setSpeechRate(speed.coerceIn(0.9f, 1.2f))
        }

        // أي إعلان مكالمة معناه فيه رنة، حتى لو الـ receiver مش متسجّل
        val ringingCall = speech.isCall
        currentRingingCall = ringingCall
        callSpeaking = speech.isCall

        val id = "tts_${SystemClock.elapsedRealtimeNanos()}"
        currentUtteranceId = id

        // ✅ AudioFocus بكداة ALARM لو رنة (أعلى أولوية من الرنة)
        requestAudioFocus(ctx, ringingCall)

        // ✅ USAGE_ALARM (مش بيتكتم من الرنة) أو USAGE_MEDIA
        val attrs = if (ringingCall) {
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        } else {
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        }
        engine.setAudioAttributes(attrs)

        // ✅ ارفع مستوى القناة المناسبة
        if (ringingCall) {
            duckRing(ctx)
            raiseAlarmTemporarily(ctx)
        } else {
            raiseMediaTemporarily(ctx)
        }

        val stream = if (ringingCall) AudioManager.STREAM_ALARM else AudioManager.STREAM_MUSIC
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, stream)
        }

        dumpAudioState("before speak")

        val result = engine.speak(speech.text, TextToSpeech.QUEUE_FLUSH, params, id)
        dbg("engine.speak result=$result stream=${if (ringingCall) "ALARM" else "MUSIC"}")
        if (result == TextToSpeech.ERROR) {
            finishSpeech()
            return
        }

        mainHandler.removeCallbacks(restoreRunnable)
        mainHandler.postDelayed(restoreRunnable, RESTORE_TIMEOUT_MS)
    }

    private fun requestAudioFocus(ctx: Context, forRing: Boolean) {
        try {
            val am = audioManager(ctx)
            // لو فيه focus قديم (إشعار بطارية مثلًا) سيبه واطلب بالنوع الصح
            abandonAudioFocus()
            val listener = AudioManager.OnAudioFocusChangeListener { change ->
                dbg("AudioFocus changed: $change (callSpeaking=$callSpeaking)")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val gain = if (forRing) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                           else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                val req = AudioFocusRequest.Builder(gain)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(if (forRing) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(listener)
                    .build()
                audioFocusRequest = req
                val r = am.requestAudioFocus(req)
                hasAudioFocus = (r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                dbg("requestAudioFocus granted=$hasAudioFocus forRing=$forRing")
            } else {
                @Suppress("DEPRECATION")
                val gain = if (forRing) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                           else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                @Suppress("DEPRECATION")
                val r = am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, gain)
                hasAudioFocus = (r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                dbg("requestAudioFocus(legacy) granted=$hasAudioFocus forRing=$forRing")
            }
        } catch (e: Exception) {
            dbg("requestAudioFocus err ${e.message}")
        }
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        val ctx = appContext
        try {
            if (ctx != null) {
                val am = audioManager(ctx)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                } else {
                    @Suppress("DEPRECATION")
                    am.abandonAudioFocus(null)
                }
            }
        } catch (_: Exception) {}
        hasAudioFocus = false
        audioFocusRequest = null
        dbg("abandonAudioFocus")
    }

    // ==== رفع وتخفيض القنوات ====

    private fun raiseAlarmTemporarily(ctx: Context) {
        try {
            val am = audioManager(ctx)
            val prefs = Constants.getPrefs(ctx)
            val current = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val target = (max * 0.7f).toInt().coerceAtLeast(1)
            if (current >= target) return
            if (!prefs.contains(KEY_SAVED_ALARM)) {
                prefs.edit().putInt(KEY_SAVED_ALARM, current).commit()
            }
            am.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
            dbg("alarm raised: $current -> $target")
        } catch (e: Exception) {
            dbg("raiseAlarm failed ${e.message}")
        }
    }

    private fun raiseMediaTemporarily(ctx: Context) {
        try {
            val am = audioManager(ctx)
            val prefs = Constants.getPrefs(ctx)
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = (max * 0.7f).toInt().coerceAtLeast(1)
            if (current >= target) return
            if (!prefs.contains(KEY_SAVED_MEDIA)) {
                prefs.edit().putInt(KEY_SAVED_MEDIA, current).commit()
            }
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            dbg("media raised: $current -> $target")
        } catch (e: Exception) {
            dbg("raiseMedia failed ${e.message}")
        }
    }

    private fun duckRing(ctx: Context) {
        try {
            val am = audioManager(ctx)
            if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            val current = am.getStreamVolume(AudioManager.STREAM_RING)
            if (current <= DUCKED_RING) return
            // commit علشان المستوى الأصلي يفضل محفوظ لو التطبيق اتقفل
            Constants.getPrefs(ctx).edit().putInt(KEY_SAVED_RING, current).commit()
            am.setStreamVolume(AudioManager.STREAM_RING, DUCKED_RING, 0)
            dbg("ring ducked: $current -> $DUCKED_RING")
            // احتياطي لو onStart ماوصلش
            duckTimerStarted = false
            val seconds = Constants.getPrefs(ctx).getInt("ring_silent_after_seconds", 7).coerceIn(3, 30)
            mainHandler.removeCallbacks(ringRestoreRunnable)
            mainHandler.postDelayed(ringRestoreRunnable, (seconds * 1_000L) + 2_000L)
        } catch (e: Exception) {
            dbg("duckRing failed ${e.message}")
        }
    }

    private fun restoreAlarm() {
        val ctx = appContext ?: return
        val prefs = Constants.getPrefs(ctx)
        val saved = prefs.getInt(KEY_SAVED_ALARM, -1)
        if (saved < 0) return
        try {
            val am = audioManager(ctx)
            am.setStreamVolume(AudioManager.STREAM_ALARM, saved, 0)
            prefs.edit().remove(KEY_SAVED_ALARM).apply()
            dbg("alarm restored to $saved")
        } catch (e: Exception) {
            dbg("restoreAlarm failed ${e.message}")
        }
    }

    private fun restoreMedia() {
        val ctx = appContext ?: return
        val prefs = Constants.getPrefs(ctx)
        val saved = prefs.getInt(KEY_SAVED_MEDIA, -1)
        if (saved < 0) return
        try {
            val am = audioManager(ctx)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, saved, 0)
            prefs.edit().remove(KEY_SAVED_MEDIA).apply()
            dbg("media restored to $saved")
        } catch (e: Exception) {
            dbg("restoreMedia failed ${e.message}")
        }
    }

    private fun restoreRing() {
        mainHandler.removeCallbacks(ringRestoreRunnable)
        duckTimerStarted = false
        val ctx = appContext ?: return
        val prefs = Constants.getPrefs(ctx)
        val saved = prefs.getInt(KEY_SAVED_RING, -1)
        if (saved <= 0) return
        try {
            val am = audioManager(ctx)
            if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
                am.getStreamVolume(AudioManager.STREAM_RING) < saved
            ) {
                am.setStreamVolume(AudioManager.STREAM_RING, saved, 0)
                dbg("ring restored to $saved")
            }
            prefs.edit().remove(KEY_SAVED_RING).apply()
        } catch (e: Exception) {
            dbg("restoreRing failed ${e.message}")
        }
    }

    private fun finishSpeech(restoreRingImmediately: Boolean = true) {
        dbg("finishSpeech restoreRingImmediately=$restoreRingImmediately")
        mainHandler.removeCallbacks(restoreRunnable)
        val ringingCall = currentRingingCall
        callSpeaking = false
        currentRingingCall = false
        abandonAudioFocus()
        if (ringingCall && !restoreRingImmediately) {
            val ctx = appContext
            val seconds = ctx?.let {
                Constants.getPrefs(it).getInt("ring_silent_after_seconds", 7).coerceIn(3, 30)
            } ?: 7
            mainHandler.removeCallbacks(ringRestoreRunnable)
            mainHandler.postDelayed(ringRestoreRunnable, seconds * 1_000L)
        } else {
            restoreRing()
        }
        restoreAlarm()
        restoreMedia()
        dumpAudioState("after speech")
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
        dbg("battery plugged=$plugged last=$lastPlugged init=$batteryInitialized status=$status")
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
            dbg("vibrate failed ${e.message}")
        }
    }
}