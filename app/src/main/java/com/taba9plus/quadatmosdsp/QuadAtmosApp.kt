package com.taba9plus.quadatmosdsp

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================================
// 1. ACOUSTIC CONSTANTS & CALIBRATED PRESETS
// ============================================================================

object AcousticSpec {
    const val PREFS_NAME = "quad_atmos_prefs"
    const val KEY_MASTER_ENABLED = "master_enabled"
    const val KEY_ACTIVE_PRESET = "active_preset"
    const val KEY_EQ_BAND_PREFIX = "eq_band_"
    const val ADB_DUMP_COMMAND =
        "adb shell pm grant com.taba9plus.quadatmosdsp android.permission.DUMP"

    val EQ_LABELS: List<String> = listOf(
        "31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"
    )

    // Exact geometric top-edge cutoffs (Hz) for contiguous DynamicsProcessing EqBand ranges
    val EQ_CUTOFFS_HZ: FloatArray = floatArrayOf(
        44f, 88f, 177f, 354f, 707f, 1414f, 2828f, 5657f, 11314f, 20000f
    )

    // Split 3-band MBC cutoffs (Hz): [0..200], [200..4000], [4000..20000]
    val MBC_CUTOFFS_HZ: FloatArray = floatArrayOf(200f, 4000f, 20000f)

    // Tab A9+ 1.2W micro-driver sub-bass excursion shield (Pre-EQ bands 0 and 1)
    const val SPEAKER_SHIELD_BAND0_DB = -2.5f
    const val SPEAKER_SHIELD_BAND1_DB = -1.5f

    const val LIMITER_RATIO = 15.0f
    const val LIMITER_RELEASE_MS = 70.0f
    const val LIMITER_POST_GAIN_DB = 0.0f
    const val LIMITER_LINK_GROUP = 0
}

enum class SoundPreset(
    val title: String,
    val subtitle: String,
    val dolbyTip: String,
    val preGainDb: Float,
    val limiterThresholdDb: Float,
    val eqGains: FloatArray,
    val mbcEnabled: Boolean,
    val mbcThresholdDb: Float,
    val mbcBand0Ratio: Float,
    val mbcBand1Ratio: Float,
    val mbcBand2Ratio: Float,
    val mbcVocalGainDb: Float,
    val mbcFoleyGainDb: Float,
    val mbcAttackMs: Float,
    val mbcReleaseMs: Float,
    val limiterAttackMs: Float,
    val isHorrorMode: Boolean
) {
    SPATIAL_360(
        title = "360 Spatial",
        subtitle = "Sony-Inspired Quad Width & Air",
        dolbyTip = "Dolby: MOVIE",
        preGainDb = -4.0f,
        limiterThresholdDb = -1.5f,
        eqGains = floatArrayOf(-4.5f, -2.5f, 2.5f, 1.5f, -2.5f, 0.5f, 2.0f, -1.5f, 3.0f, 3.5f),
        mbcEnabled = true,
        mbcThresholdDb = -22.0f,
        mbcBand0Ratio = 2.0f,
        mbcBand1Ratio = 2.0f,
        mbcBand2Ratio = 2.0f,
        mbcVocalGainDb = 1.5f,
        mbcFoleyGainDb = 0.0f,
        mbcAttackMs = 5.0f,
        mbcReleaseMs = 100.0f,
        limiterAttackMs = 1.0f,
        isHorrorMode = false
    ),
    SONG_CLEAR(
        title = "Song (Clear)",
        subtitle = "Harman + Sennheiser Reference Clarity",
        dolbyTip = "Dolby: MUSIC",
        preGainDb = -4.0f,
        limiterThresholdDb = -1.2f,
        eqGains = floatArrayOf(-4.0f, -2.0f, 3.0f, 2.0f, -1.0f, 1.5f, 2.0f, -1.0f, 2.5f, 3.0f),
        mbcEnabled = false,
        mbcThresholdDb = -10.0f,
        mbcBand0Ratio = 1.0f,
        mbcBand1Ratio = 1.0f,
        mbcBand2Ratio = 1.0f,
        mbcVocalGainDb = 0.0f,
        mbcFoleyGainDb = 0.0f,
        mbcAttackMs = 5.0f,
        mbcReleaseMs = 100.0f,
        limiterAttackMs = 1.0f,
        isHorrorMode = false
    ),
    SUNDAY_SUSPENSE(
        title = "Sunday Suspense",
        subtitle = "Deep Narration + Crisp Rain/Foley",
        dolbyTip = "Dolby: MOVIE",
        preGainDb = -4.5f,
        limiterThresholdDb = -2.0f,
        eqGains = floatArrayOf(-5.0f, -3.0f, 2.5f, 3.0f, -1.5f, 2.5f, 3.5f, -0.5f, 2.0f, 1.5f),
        mbcEnabled = true,
        mbcThresholdDb = -26.0f,
        mbcBand0Ratio = 3.0f,
        mbcBand1Ratio = 3.0f,
        mbcBand2Ratio = 3.0f,
        mbcVocalGainDb = 2.5f,
        mbcFoleyGainDb = 0.0f,
        mbcAttackMs = 4.0f,
        mbcReleaseMs = 100.0f,
        limiterAttackMs = 1.0f,
        isHorrorMode = false
    ),
    NIGHT_MODE(
        title = "Night Mode",
        subtitle = "Bose-Style Low-Volume Loudness",
        dolbyTip = "Dolby: MUSIC",
        preGainDb = -3.5f,
        limiterThresholdDb = -3.5f,
        eqGains = floatArrayOf(-6.0f, -4.0f, 1.5f, 2.0f, 0.0f, 2.5f, 2.0f, -2.0f, -1.5f, -2.5f),
        mbcEnabled = true,
        mbcThresholdDb = -32.0f,
        mbcBand0Ratio = 5.0f,
        mbcBand1Ratio = 5.0f,
        mbcBand2Ratio = 5.0f,
        mbcVocalGainDb = 4.0f,
        mbcFoleyGainDb = 0.0f,
        mbcAttackMs = 3.0f,
        mbcReleaseMs = 120.0f,
        limiterAttackMs = 1.0f,
        isHorrorMode = false
    ),
    NIGHT_HORROR_SUSPENSE(
        title = "Night Horror Suspense",
        subtitle = "Whispers Up + 4kHz Jumpscare Shield",
        dolbyTip = "Dolby: MOVIE @ 15-25% Vol",
        preGainDb = -4.5f,
        limiterThresholdDb = -4.0f,
        eqGains = floatArrayOf(-6.5f, -4.5f, 2.0f, 2.5f, -1.5f, 3.0f, 3.5f, -2.5f, 1.5f, -1.0f),
        mbcEnabled = true,
        mbcThresholdDb = -30.0f,
        mbcBand0Ratio = 6.5f,
        mbcBand1Ratio = 4.0f,
        mbcBand2Ratio = 3.5f,
        mbcVocalGainDb = 3.5f,
        mbcFoleyGainDb = 2.0f,
        mbcAttackMs = 1.5f,
        mbcReleaseMs = 110.0f,
        limiterAttackMs = 0.5f,
        isHorrorMode = true
    );

    fun next(): SoundPreset {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

// ============================================================================
// 2. REACTIVE STATE & SHAREDPREFERENCES PERSISTENCE
// ============================================================================

data class DspUiState(
    val isMasterEnabled: Boolean = true,
    val activePreset: SoundPreset = SoundPreset.SPATIAL_360,
    val liveBands: List<Float> = SoundPreset.SPATIAL_360.eqGains.toList(),
    val effectivePreGainDb: Float = -5.0f,
    val isHeadphoneConnected: Boolean = false,
    val isDumpPermissionGranted: Boolean = false,
    val activeSessionCount: Int = 0,
    val spatializerStatus: String = "DOLBY READY"
)

object DspStateRepository {
    private val _state = MutableStateFlow(DspUiState())
    val state: StateFlow<DspUiState> = _state.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var onStateMutatedListener: (() -> Unit)? = null

    fun setOnStateMutatedListener(listener: (() -> Unit)?) {
        onStateMutatedListener = listener
    }

    fun computeSafePreGainDb(preset: SoundPreset, bands: List<Float>): Float {
        val maxBoost = (bands.maxOrNull() ?: 0f).coerceAtLeast(0f)
        return min(preset.preGainDb, -(maxBoost + 1.5f))
    }

    @Synchronized
    fun init(context: Context) {
        val appCtx = context.applicationContext
        if (!initialized) {
            val prefs = appCtx.getSharedPreferences(AcousticSpec.PREFS_NAME, Context.MODE_PRIVATE)
            val enabled = prefs.getBoolean(AcousticSpec.KEY_MASTER_ENABLED, true)
            val presetName = prefs.getString(
                AcousticSpec.KEY_ACTIVE_PRESET,
                SoundPreset.SPATIAL_360.name
            )
            val preset = SoundPreset.entries.firstOrNull { it.name == presetName }
                ?: SoundPreset.SPATIAL_360
            val savedBands = List(10) { idx ->
                prefs.getFloat(
                    "${AcousticSpec.KEY_EQ_BAND_PREFIX}$idx",
                    preset.eqGains[idx]
                ).coerceIn(-10f, 10f)
            }
            val safePreGain = computeSafePreGainDb(preset, savedBands)
            _state.update {
                it.copy(
                    isMasterEnabled = enabled,
                    activePreset = preset,
                    liveBands = savedBands,
                    effectivePreGainDb = safePreGain
                )
            }
            initialized = true
        }
        refreshEnvironmentFlags(appCtx)
    }

    fun refreshEnvironmentFlags(context: Context) {
        val appCtx = context.applicationContext
        val dumpGranted = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.DUMP
        ) == PackageManager.PERMISSION_GRANTED

        val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val headphones = audioManager?.let { detectExternalHeadphones(it) } ?: false
        val spatialLabel = audioManager?.let { detectSpatializerStatus(it) } ?: "DOLBY READY"

        _state.update {
            it.copy(
                isDumpPermissionGranted = dumpGranted,
                isHeadphoneConnected = headphones,
                spatializerStatus = spatialLabel
            )
        }
    }

    fun detectExternalHeadphones(audioManager: AudioManager): Boolean {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return outputs.any { device ->
            when (device.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_USB_HEADSET -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    device.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        }
    }

    fun detectSpatializerStatus(audioManager: AudioManager): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
            try {
                val spatializer = audioManager.spatializer
                when {
                    spatializer.isAvailable && spatializer.isEnabled -> "SPATIALIZER + DOLBY"
                    spatializer.isAvailable -> "DOLBY ATMOS READY"
                    else -> "ONE UI DOLBY READY"
                }
            } catch (_: Exception) {
                "ONE UI DOLBY READY"
            }
        } else {
            "ONE UI DOLBY READY"
        }
    }

    fun setMasterEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(AcousticSpec.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(AcousticSpec.KEY_MASTER_ENABLED, enabled)
            .apply()
        _state.update { it.copy(isMasterEnabled = enabled) }
        onStateMutatedListener?.invoke()
        requestTileRefresh(appCtx)
    }

    fun selectPreset(context: Context, preset: SoundPreset) {
        val appCtx = context.applicationContext
        val bands = preset.eqGains.toList()
        val safePreGain = computeSafePreGainDb(preset, bands)
        val editor = appCtx.getSharedPreferences(AcousticSpec.PREFS_NAME, Context.MODE_PRIVATE).edit()
        editor.putString(AcousticSpec.KEY_ACTIVE_PRESET, preset.name)
        bands.forEachIndexed { idx, gain ->
            editor.putFloat("${AcousticSpec.KEY_EQ_BAND_PREFIX}$idx", gain)
        }
        editor.apply()

        _state.update {
            it.copy(
                activePreset = preset,
                liveBands = bands,
                effectivePreGainDb = safePreGain
            )
        }
        onStateMutatedListener?.invoke()
        requestTileRefresh(appCtx)
    }

    fun updateBandGain(context: Context, bandIndex: Int, rawGainDb: Float) {
        if (bandIndex !in 0..9) return
        val clamped = ((rawGainDb.coerceIn(-10f, 10f)) * 2f).roundToInt() / 2f
        val current = _state.value
        val updatedBands = current.liveBands.toMutableList().apply {
            this[bandIndex] = clamped
        }
        val safePreGain = computeSafePreGainDb(current.activePreset, updatedBands)

        context.applicationContext
            .getSharedPreferences(AcousticSpec.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat("${AcousticSpec.KEY_EQ_BAND_PREFIX}$bandIndex", clamped)
            .apply()

        _state.update {
            it.copy(
                liveBands = updatedBands,
                effectivePreGainDb = safePreGain
            )
        }
        onStateMutatedListener?.invoke()
    }

    fun resetCurrentPresetCurve(context: Context) {
        selectPreset(context, _state.value.activePreset)
    }

    fun updateHeadphoneRouting(isHeadphones: Boolean, spatialStatus: String) {
        _state.update {
            it.copy(
                isHeadphoneConnected = isHeadphones,
                spatializerStatus = spatialStatus
            )
        }
    }

    fun updateActiveSessionCount(count: Int) {
        _state.update { it.copy(activeSessionCount = count) }
    }

    private fun requestTileRefresh(context: Context) {
        try {
            TileService.requestListeningState(
                context,
                ComponentName(context, QuadAtmosTileService::class.java)
            )
        } catch (_: Exception) {
            // Ignored if tile is not currently pinned
        }
    }
}

// ============================================================================
// 3. EXACT CONTIGUOUS-BAND DYNAMICSPROCESSING ENGINE
// ============================================================================

class ProAcousticDspManager(private val context: Context) {

    private data class AttachedSession(
        val sessionId: Int,
        val processor: DynamicsProcessing,
        val fromDumpScanner: Boolean
    )

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val sessions = ConcurrentHashMap<Int, AttachedSession>()

    @Volatile
    private var isExternalHeadphoneConnected: Boolean =
        DspStateRepository.detectExternalHeadphones(audioManager)

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            onOutputRoutingChanged()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            onOutputRoutingChanged()
        }
    }

    fun start() {
        onOutputRoutingChanged()
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)
    }

    fun stopAndReleaseAll() {
        try {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Exception) {
        }
        val iterator = sessions.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            try {
                entry.value.processor.enabled = false
                entry.value.processor.release()
            } catch (_: Exception) {
            }
            iterator.remove()
        }
        DspStateRepository.updateActiveSessionCount(0)
    }

    private fun onOutputRoutingChanged() {
        val connected = DspStateRepository.detectExternalHeadphones(audioManager)
        val spatialStatus = DspStateRepository.detectSpatializerStatus(audioManager)
        isExternalHeadphoneConnected = connected
        DspStateRepository.updateHeadphoneRouting(connected, spatialStatus)
        applyCurrentParametersToAllSessions()
    }

    @Synchronized
    fun attachSession(sessionId: Int, fromDumpScanner: Boolean) {
        if (sessionId < 0) return
        val existing = sessions[sessionId]
        if (existing != null) {
            applyParametersToProcessor(existing.processor)
            return
        }

        try {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                true,
                AcousticSpec.EQ_CUTOFFS_HZ.size,
                true,
                AcousticSpec.MBC_CUTOFFS_HZ.size,
                true,
                AcousticSpec.EQ_CUTOFFS_HZ.size,
                true
            ).build()

            val processor = DynamicsProcessing(0, sessionId, config)
            applyParametersToProcessor(processor)
            sessions[sessionId] = AttachedSession(
                sessionId = sessionId,
                processor = processor,
                fromDumpScanner = fromDumpScanner
            )
            DspStateRepository.updateActiveSessionCount(sessions.size)
        } catch (_: Throwable) {
            // Session may reject effect attachment (e.g., restricted output or closed handle)
        }
    }

    @Synchronized
    fun detachSession(sessionId: Int) {
        val removed = sessions.remove(sessionId) ?: return
        try {
            removed.processor.enabled = false
            removed.processor.release()
        } catch (_: Exception) {
        }
        DspStateRepository.updateActiveSessionCount(sessions.size)
    }

    @Synchronized
    fun reconcileDumpSessions(activeDumpSessionIds: Set<Int>) {
        for (id in activeDumpSessionIds) {
            if (id > 0) {
                attachSession(id, fromDumpScanner = true)
            }
        }
        val staleIds = sessions.values
            .filter { it.fromDumpScanner && it.sessionId > 0 && it.sessionId !in activeDumpSessionIds }
            .map { it.sessionId }
        for (staleId in staleIds) {
            detachSession(staleId)
        }
    }

    @Synchronized
    fun applyCurrentParametersToAllSessions() {
        val deadSessions = mutableListOf<Int>()
        for ((sessionId, attached) in sessions) {
            val ok = applyParametersToProcessor(attached.processor)
            if (!ok) {
                deadSessions.add(sessionId)
            }
        }
        for (id in deadSessions) {
            detachSession(id)
        }
    }

    private fun applyParametersToProcessor(dp: DynamicsProcessing): Boolean {
        val uiState = DspStateRepository.state.value
        val preset = uiState.activePreset
        val liveBands = uiState.liveBands

        val maxBoost = (liveBands.maxOrNull() ?: 0f).coerceAtLeast(0f)
        val safePreGainDb = min(preset.preGainDb, -(maxBoost + 1.5f))

        return try {
            dp.setInputGainAllChannelsTo(safePreGainDb)

            val preEq = DynamicsProcessing.Eq(true, true, AcousticSpec.EQ_CUTOFFS_HZ.size)
            for (i in AcousticSpec.EQ_CUTOFFS_HZ.indices) {
                val shieldGain = when {
                    isExternalHeadphoneConnected -> 0.0f
                    i == 0 -> AcousticSpec.SPEAKER_SHIELD_BAND0_DB
                    i == 1 -> AcousticSpec.SPEAKER_SHIELD_BAND1_DB
                    else -> 0.0f
                }
                preEq.setBand(
                    i,
                    DynamicsProcessing.EqBand(true, AcousticSpec.EQ_CUTOFFS_HZ[i], shieldGain)
                )
            }
            dp.setPreEqAllChannelsTo(preEq)

            val mbc = DynamicsProcessing.Mbc(true, preset.mbcEnabled, AcousticSpec.MBC_CUTOFFS_HZ.size)
            val ratios = floatArrayOf(preset.mbcBand0Ratio, preset.mbcBand1Ratio, preset.mbcBand2Ratio)
            val postGains = floatArrayOf(0.0f, preset.mbcVocalGainDb, preset.mbcFoleyGainDb)
            for (b in AcousticSpec.MBC_CUTOFFS_HZ.indices) {
                val band = DynamicsProcessing.MbcBand(
                    preset.mbcEnabled,
                    AcousticSpec.MBC_CUTOFFS_HZ[b],
                    preset.mbcAttackMs,
                    preset.mbcReleaseMs,
                    ratios[b],
                    preset.mbcThresholdDb,
                    6.0f,
                    -90.0f,
                    1.0f,
                    0.0f,
                    postGains[b]
                )
                mbc.setBand(b, band)
            }
            dp.setMbcAllChannelsTo(mbc)

            val postEq = DynamicsProcessing.Eq(true, true, AcousticSpec.EQ_CUTOFFS_HZ.size)
            for (i in AcousticSpec.EQ_CUTOFFS_HZ.indices) {
                val gain = liveBands.getOrElse(i) { 0f }.coerceIn(-10f, 10f)
                postEq.setBand(
                    i,
                    DynamicsProcessing.EqBand(true, AcousticSpec.EQ_CUTOFFS_HZ[i], gain)
                )
            }
            dp.setPostEqAllChannelsTo(postEq)

            val limiter = DynamicsProcessing.Limiter(
                true,
                true,
                AcousticSpec.LIMITER_LINK_GROUP,
                preset.limiterAttackMs,
                AcousticSpec.LIMITER_RELEASE_MS,
                AcousticSpec.LIMITER_RATIO,
                preset.limiterThresholdDb,
                AcousticSpec.LIMITER_POST_GAIN_DB
            )
            dp.setLimiterAllChannelsTo(limiter)

            dp.enabled = uiState.isMasterEnabled
            true
        } catch (_: Throwable) {
            false
        }
    }
}

// ============================================================================
// 4. DUAL-TIER SESSION HUNTER FOREGROUND SERVICE (ANDROID 15/16 SAFE)
// ============================================================================

class DspForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "quad_atmos_dsp_channel"
        private const val NOTIFICATION_ID = 9001
        private const val DUMP_DEBOUNCE_MS = 1500L

        const val ACTION_START = "com.taba9plus.quadatmosdsp.ACTION_START"
        const val ACTION_TOGGLE_MASTER = "com.taba9plus.quadatmosdsp.ACTION_TOGGLE_MASTER"
        const val ACTION_NEXT_PRESET = "com.taba9plus.quadatmosdsp.ACTION_NEXT_PRESET"

        private val SESSION_REGEX = Regex(
            """session(?:\s+id)?[\s:=]+(\d+)""",
            RegexOption.IGNORE_CASE
        )

        fun start(context: Context) {
            val intent = Intent(context, DspForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private lateinit var dspManager: ProAcousticDspManager
    private lateinit var audioManager: AudioManager
    private val dumpExecutor = Executors.newSingleThreadExecutor()
    private val lastDumpScanMs = AtomicLong(0L)

    private val sessionBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME)
            if (pkg == packageName) return
            val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
            if (sessionId <= 0) return

            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    dspManager.attachSession(sessionId, fromDumpScanner = false)
                    updateNotification()
                }
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                    dspManager.detachSession(sessionId)
                    updateNotification()
                }
            }
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            triggerSessionHunt()
        }
    }

    override fun onCreate() {
        super.onCreate()
        DspStateRepository.init(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        dspManager = ProAcousticDspManager(this)
        dspManager.start()

        DspStateRepository.setOnStateMutatedListener {
            dspManager.applyCurrentParametersToAllSessions()
            updateNotification()
        }

        createNotificationChannel()
        startForegroundCompat()

        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(sessionBroadcastReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(sessionBroadcastReceiver, filter)
        }

        audioManager.registerAudioPlaybackCallback(playbackCallback, null)
        triggerSessionHunt()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DspStateRepository.refreshEnvironmentFlags(this)
        when (intent?.action) {
            ACTION_TOGGLE_MASTER -> {
                val nextEnabled = !DspStateRepository.state.value.isMasterEnabled
                DspStateRepository.setMasterEnabled(this, nextEnabled)
            }
            ACTION_NEXT_PRESET -> {
                val nextPreset = DspStateRepository.state.value.activePreset.next()
                DspStateRepository.selectPreset(this, nextPreset)
            }
        }
        dspManager.applyCurrentParametersToAllSessions()
        triggerSessionHunt()
        updateNotification()
        return START_STICKY
    }

    override fun onDestroy() {
        DspStateRepository.setOnStateMutatedListener(null)
        try {
            unregisterReceiver(sessionBroadcastReceiver)
        } catch (_: Exception) {
        }
        try {
            audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        } catch (_: Exception) {
        }
        dumpExecutor.shutdownNow()
        dspManager.stopAndReleaseAll()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun triggerSessionHunt() {
        val hasDump = checkSelfPermission(Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED
        if (hasDump) {
            val now = SystemClock.elapsedRealtime()
            val prev = lastDumpScanMs.get()
            if (now - prev < DUMP_DEBOUNCE_MS) return
            if (!lastDumpScanMs.compareAndSet(prev, now)) return

            dumpExecutor.execute {
                val discoveredIds = scanAudioFlingerSessions()
                dspManager.reconcileDumpSessions(discoveredIds)
                if (discoveredIds.isEmpty()) {
                    try {
                        dspManager.attachSession(0, fromDumpScanner = false)
                    } catch (_: Throwable) {
                    }
                }
                updateNotification()
            }
        } else {
            try {
                dspManager.attachSession(0, fromDumpScanner = false)
            } catch (_: Throwable) {
            }
        }
    }

    private fun scanAudioFlingerSessions(): Set<Int> {
        val found = mutableSetOf<Int>()
        var process: Process? = null
        try {
            process = Runtime.getRuntime().exec(arrayOf("dumpsys", "media.audio_flinger"))
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val currentLine = line ?: continue
                    val matches = SESSION_REGEX.findAll(currentLine)
                    for (match in matches) {
                        val id = match.groupValues.getOrNull(1)?.toIntOrNull()
                        if (id != null && id > 0) {
                            found.add(id)
                        }
                    }
                }
            }
            process.waitFor()
        } catch (_: Throwable) {
        } finally {
            try {
                process?.destroy()
            } catch (_: Exception) {
            }
        }
        return found
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "QuadAtmos DSP Engine",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent audio DSP engine alongside One UI Dolby Atmos"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val ui = DspStateRepository.state.value
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DspForegroundService::class.java).apply { action = ACTION_TOGGLE_MASTER },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nextPresetIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, DspForegroundService::class.java).apply { action = ACTION_NEXT_PRESET },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = if (ui.isMasterEnabled) "ACTIVE" else "BYPASSED"
        val routingText = if (ui.isHeadphoneConnected) "Headphone Safe" else "Quad Speakers"
        val contentText =
            "${ui.activePreset.title} • $routingText • ${ui.activeSessionCount} session(s)"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("QuadAtmos DSP [$statusText]")
            .setContentText(contentText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(
                0,
                if (ui.isMasterEnabled) "Bypass" else "Enable",
                toggleIntent
            )
            .addAction(0, "Next Preset", nextPresetIntent)
            .build()
    }
}

// ============================================================================
// 5. ONE UI QUICK SETTINGS TILE SERVICE
// ============================================================================

class QuadAtmosTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        DspStateRepository.init(this)
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        DspStateRepository.init(this)
        val current = DspStateRepository.state.value
        val nextEnabled = !current.isMasterEnabled
        DspStateRepository.setMasterEnabled(this, nextEnabled)
        if (nextEnabled) {
            DspForegroundService.start(this)
        }
        syncTileUi()
    }

    private fun syncTileUi() {
        val tile = qsTile ?: return
        val ui = DspStateRepository.state.value
        tile.label = "QuadAtmos DSP"
        tile.subtitle = if (ui.isMasterEnabled) ui.activePreset.title else "Bypassed"
        tile.state = if (ui.isMasterEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}

// ============================================================================
// 6. NEON STUDIO LANDSCAPE TABLET UI (MAINACTIVITY + JETPACK COMPOSE)
// ============================================================================

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        DspForegroundService.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DspStateRepository.init(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            DspForegroundService.start(this)
        }

        setContent {
            QuadAtmosStudioTheme {
                QuadAtmosDashboardScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        DspStateRepository.refreshEnvironmentFlags(this)
    }
}

private val BgDark = Color(0xFF070A10)
private val CardSurface = Color(0xFF111622)
private val CardElevated = Color(0xFF171E2E)
private val NeonCyan = Color(0xFF00E5FF)
private val NeonCrimson = Color(0xFFFF2A5F)
private val NeonAmber = Color(0xFFFFB300)
private val NeonGreen = Color(0xFF00E676)
private val TextPrimary = Color(0xFFF2F6FF)
private val TextSecondary = Color(0xFF94A3B8)

@Composable
private fun QuadAtmosStudioTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = NeonCyan,
        secondary = NeonCrimson,
        background = BgDark,
        surface = CardSurface,
        onBackground = TextPrimary,
        onSurface = TextPrimary
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuadAtmosDashboardScreen() {
    val context = LocalContext.current
    val uiState by DspStateRepository.state.collectAsState()
    var showAdbDialog by remember { mutableStateOf(false) }

    val accentColor by animateColorAsState(
        targetValue = if (uiState.activePreset.isHorrorMode) NeonCrimson else NeonCyan,
        label = "studio_accent"
    )

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = BgDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "QUADATMOS DSP",
                                color = accentColor,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.5.sp
                            )
                            Text(
                                text = "Galaxy Tab A9+ Acoustic HAL • One UI Dolby Atmos Companion",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (uiState.isMasterEnabled) "DSP ON" else "BYPASS",
                                color = if (uiState.isMasterEnabled) accentColor else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Switch(
                                checked = uiState.isMasterEnabled,
                                onCheckedChange = { checked ->
                                    DspStateRepository.setMasterEnabled(context, checked)
                                    if (checked) DspForegroundService.start(context)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BgDark,
                                    checkedTrackColor = accentColor,
                                    uncheckedThumbColor = TextSecondary,
                                    uncheckedTrackColor = CardElevated
                                )
                            )
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryPill(
                            label = "SESSIONS: ${uiState.activeSessionCount}",
                            accent = if (uiState.activeSessionCount > 0) NeonGreen else TextSecondary
                        )

                        TelemetryPill(
                            label = if (uiState.isDumpPermissionGranted) {
                                "ENHANCED YOUTUBE HOOK"
                            } else {
                                "STANDARD MODE • UNLOCK ADB"
                            },
                            accent = if (uiState.isDumpPermissionGranted) NeonGreen else NeonAmber,
                            onClick = { showAdbDialog = true }
                        )

                        TelemetryPill(
                            label = if (uiState.isHeadphoneConnected) {
                                "HEADPHONE SAFE MODE"
                            } else {
                                "QUAD SPEAKERS (SHIELD ON)"
                            },
                            accent = if (uiState.isHeadphoneConnected) NeonGreen else accentColor
                        )

                        TelemetryPill(
                            label = uiState.spatializerStatus,
                            accent = accentColor
                        )

                        TelemetryPill(
                            label = "Fix One UI Background Sleep",
                            accent = NeonAmber,
                            onClick = { launchBatteryOptimizationFix(context) }
                        )
                    }
                }
            }

            Text(
                text = "CALIBRATED ACOUSTIC PRESETS",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(end = 8.dp)
            ) {
                items(SoundPreset.entries) { preset ->
                    val isSelected = preset == uiState.activePreset
                    val cardAccent = if (preset.isHorrorMode) NeonCrimson else NeonCyan
                    PresetCard(
                        preset = preset,
                        isSelected = isSelected,
                        cardAccent = cardAccent,
                        onClick = { DspStateRepository.selectPreset(context, preset) }
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "10-BAND CONTIGUOUS POST-EQ RACK",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Effective Pre-Gain: %.1f dB  •  Limiter Ceiling: %.1f dB  •  MBC: %s",
                                    uiState.effectivePreGainDb,
                                    uiState.activePreset.limiterThresholdDb,
                                    if (uiState.activePreset.mbcEnabled) "3-BAND ACTIVE" else "BYPASSED"
                                ),
                                color = accentColor,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        OutlinedButton(
                            onClick = { DspStateRepository.resetCurrentPresetCurve(context) },
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = accentColor)
                        ) {
                            Text(text = "Reset Curve", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    for (rowIndex in 0 until 5) {
                        val leftIdx = rowIndex
                        val rightIdx = rowIndex + 5
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            EqBandSliderRow(
                                modifier = Modifier.weight(1f),
                                bandIndex = leftIdx,
                                label = AcousticSpec.EQ_LABELS[leftIdx],
                                gainDb = uiState.liveBands.getOrElse(leftIdx) { 0f },
                                accentColor = accentColor,
                                showSpeakerShield = !uiState.isHeadphoneConnected && (leftIdx == 0 || leftIdx == 1),
                                shieldDb = if (leftIdx == 0) {
                                    AcousticSpec.SPEAKER_SHIELD_BAND0_DB
                                } else {
                                    AcousticSpec.SPEAKER_SHIELD_BAND1_DB
                                },
                                onValueChange = { newVal ->
                                    DspStateRepository.updateBandGain(context, leftIdx, newVal)
                                }
                            )

                            EqBandSliderRow(
                                modifier = Modifier.weight(1f),
                                bandIndex = rightIdx,
                                label = AcousticSpec.EQ_LABELS[rightIdx],
                                gainDb = uiState.liveBands.getOrElse(rightIdx) { 0f },
                                accentColor = accentColor,
                                showSpeakerShield = false,
                                shieldDb = 0f,
                                onValueChange = { newVal ->
                                    DspStateRepository.updateBandGain(context, rightIdx, newVal)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdbDialog) {
        AdbDumpUnlockDialog(
            isGranted = uiState.isDumpPermissionGranted,
            onDismiss = { showAdbDialog = false },
            onCopyCommand = {
                val clipboard =
                    context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(
                    ClipData.newPlainText("QuadAtmos ADB Command", AcousticSpec.ADB_DUMP_COMMAND)
                )
                Toast.makeText(context, "ADB command copied", Toast.LENGTH_SHORT).show()
            },
            onRecheck = {
                DspStateRepository.refreshEnvironmentFlags(context)
                DspForegroundService.start(context)
                showAdbDialog = false
            }
        )
    }
}

@Composable
private fun TelemetryPill(
    label: String,
    accent: Color,
    onClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(20.dp)
    val baseModifier = Modifier
        .clip(shape)
        .background(accent.copy(alpha = 0.14f))
        .border(1.dp, accent.copy(alpha = 0.55f), shape)
        .let { mod -> if (onClick != null) mod.clickable(onClick = onClick) else mod }
        .padding(horizontal = 12.dp, vertical = 6.dp)

    Row(
        modifier = baseModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun PresetCard(
    preset: SoundPreset,
    isSelected: Boolean,
    cardAccent: Color,
    onClick: () -> Unit
) {
    val borderColor = if (isSelected) cardAccent else Color(0xFF232C42)
    val bgBrush = if (isSelected) {
        Brush.verticalGradient(
            listOf(cardAccent.copy(alpha = 0.22f), CardSurface)
        )
    } else {
        Brush.verticalGradient(listOf(CardSurface, CardSurface))
    }

    Box(
        modifier = Modifier
            .width(230.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgBrush)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = preset.title,
                color = if (isSelected) cardAccent else TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = preset.subtitle,
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = preset.dolbyTip,
                color = cardAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = String.format(
                    Locale.US,
                    "Pre %.1f dB  |  Lim %.1f dB",
                    preset.preGainDb,
                    preset.limiterThresholdDb
                ),
                color = TextSecondary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun EqBandSliderRow(
    modifier: Modifier,
    bandIndex: Int,
    label: String,
    gainDb: Float,
    accentColor: Color,
    showSpeakerShield: Boolean,
    shieldDb: Float,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(CardElevated)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${label} Hz",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                if (showSpeakerShield) {
                    Text(
                        text = String.format(Locale.US, "SHIELD %.1fdB", shieldDb),
                        color = BgDark,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(NeonAmber)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }

            Text(
                text = String.format(Locale.US, "%+.1f dB", gainDb),
                color = if (gainDb > 0f) accentColor else TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }

        Slider(
            value = gainDb,
            onValueChange = onValueChange,
            valueRange = -10f..10f,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = Color(0xFF28334A)
            )
        )
    }
}

@Composable
private fun AdbDumpUnlockDialog(
    isGranted: Boolean,
    onDismiss: () -> Unit,
    onCopyCommand: () -> Unit,
    onRecheck: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = if (isGranted) {
                    "Enhanced YouTube/Browser Mode Active"
                } else {
                    "Unlock YouTube/Browser Mode (ADB / Shizuku)"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isGranted) {
                        "DUMP permission is granted. QuadAtmos DSP is actively scanning AudioFlinger sessions for YouTube, Chrome, and OTT apps."
                    } else {
                        "YouTube and browsers do not always broadcast audio session IDs. Grant the DUMP permission once via ADB or Shizuku shell to enable automatic AudioFlinger session hunting:"
                    },
                    fontSize = 13.sp
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(BgDark)
                        .border(1.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = AcousticSpec.ADB_DUMP_COMMAND,
                        color = NeonCyan,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onCopyCommand,
                colors = ButtonDefaults.buttonColors(
                    containerColor = NeonCyan,
                    contentColor = BgDark
                )
            ) {
                Text("Copy Command", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onRecheck) {
                    Text("Re-Check", color = NeonGreen)
                }
                TextButton(onClick = onDismiss) {
                    Text("Close", color = TextSecondary)
                }
            }
        }
    )
}

private fun launchBatteryOptimizationFix(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            @Suppress("BatteryLife")
            val fallback = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "Open Settings > Apps > QuadAtmos DSP > Battery > Unrestricted",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
