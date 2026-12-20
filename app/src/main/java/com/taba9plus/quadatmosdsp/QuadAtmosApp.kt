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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.systemBarsPadding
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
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
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================================
// 1. v3.1 BULLETPROOF ACOUSTIC LAB CONSTANTS, PRESETS & AUTOEQ PARSER
// ============================================================================

object AcousticSpec {
    const val PREFS_NAME = "quad_atmos_prefs"
    const val KEY_SCHEMA_VERSION = "tuning_schema_version"
    const val CURRENT_SCHEMA_VERSION = 7
    const val KEY_MASTER_ENABLED = "master_enabled"
    const val KEY_ACTIVE_PRESET = "active_preset"
    const val KEY_HEADPHONE_TARGET = "headphone_target"
    const val KEY_EQ_BAND_PREFIX = "eq_band_"
    const val KEY_CUSTOM_AUTOEQ_PREAMP = "custom_autoeq_preamp"
    const val KEY_CUSTOM_AUTOEQ_BAND_PREFIX = "custom_autoeq_band_"
    const val KEY_CUSTOM_AUTOEQ_HAS_DATA = "custom_autoeq_has_data"
    const val ADB_DUMP_COMMAND =
        "adb shell pm grant com.taba9plus.quadatmosdsp android.permission.DUMP"

    const val IPC_THROTTLE_MS = 30L
    const val DUMP_DEBOUNCE_MS = 2000L

    val EQ_LABELS: List<String> = listOf(
        "31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"
    )

    val EQ_CENTERS_HZ: FloatArray = floatArrayOf(
        31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
    )

    // Exact geometric contiguous upper-edge cutoffs (Hz)
    val EQ_CUTOFFS_HZ: FloatArray = floatArrayOf(
        44f, 88f, 177f, 354f, 707f, 1414f, 2828f, 5657f, 11314f, 20000f
    )

    // Split 3-Band MBC cutoffs (Hz)
    val MBC_CUTOFFS_HZ: FloatArray = floatArrayOf(200f, 4000f, 20000f)

    // Domain A (Tab A9+ Quad Speakers) Pre-EQ sub-bass excursion shield
    const val SPEAKER_SHIELD_BAND0_DB = -2.5f
    const val SPEAKER_SHIELD_BAND1_DB = -1.5f

    const val MBC_SOFT_KNEE_DB = 6.0f
    const val LIMITER_RATIO = 15.0f
    const val LIMITER_RELEASE_MS = 70.0f
    const val LIMITER_POST_GAIN_DB = 0.0f
    const val LIMITER_LINK_GROUP = 0
}

enum class SoundPreset(
    val title: String,
    val subtitle: String,
    val referenceDna: String,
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
        subtitle = "Fraunhofer / Sony Spatial Air & Quad Width",
        referenceDna = "Fraunhofer • Sony 360",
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
        mbcAttackMs = 4.0f,
        mbcReleaseMs = 100.0f,
        limiterAttackMs = 1.0f,
        isHorrorMode = false
    ),
    SONG_CLEAR(
        title = "Song (Clear)",
        subtitle = "Harman + JM-1 Crystal Reference (MBC OFF)",
        referenceDna = "Harman • JM-1 • Pure Crest",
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
        mbcAttackMs = 4.0f,
        mbcReleaseMs = 100.0f,
        limiterAttackMs = 1.0f,
        isHorrorMode = false
    ),
    SUNDAY_SUSPENSE(
        title = "Sunday Suspense",
        subtitle = "Sennheiser / Neumann Broadcast Voice + Foley",
        referenceDna = "Sennheiser • Neumann • EBU R128",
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
        mbcAttackMs = 3.0f,
        mbcReleaseMs = 110.0f,
        limiterAttackMs = 1.0f,
        isHorrorMode = false
    ),
    NIGHT_MODE(
        title = "Night Mode",
        subtitle = "Bose / ISO-226 Low-Volume Balance",
        referenceDna = "Bose • ISO-226 Loudness",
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
        mbcAttackMs = 2.5f,
        mbcReleaseMs = 120.0f,
        limiterAttackMs = 1.0f,
        isHorrorMode = false
    ),
    NIGHT_HORROR_SUSPENSE(
        title = "Night Horror Suspense",
        subtitle = "Whisper Compander + 4kHz Jumpscare Shield",
        referenceDna = "6.5:1 Thunder • +3.5dB Whisper",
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
    ),
    CUSTOM_AUTOEQ(
        title = "Custom AutoEq",
        subtitle = "Imported AutoEq / Squiglink 10-Band Slot",
        referenceDna = "AutoEq • Squiglink User Target",
        dolbyTip = "Dolby: MUSIC / MOVIE",
        preGainDb = -3.5f,
        limiterThresholdDb = -1.5f,
        eqGains = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        mbcEnabled = false,
        mbcThresholdDb = -18.0f,
        mbcBand0Ratio = 1.0f,
        mbcBand1Ratio = 1.0f,
        mbcBand2Ratio = 1.0f,
        mbcVocalGainDb = 0.0f,
        mbcFoleyGainDb = 0.0f,
        mbcAttackMs = 3.5f,
        mbcReleaseMs = 105.0f,
        limiterAttackMs = 1.0f,
        isHorrorMode = false
    );

    fun next(): SoundPreset {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

enum class HeadphoneTarget(
    val title: String,
    val subtitle: String,
    val preGainDb: Float,
    val eqGains: FloatArray
) {
    HARMAN_OE_2018(
        title = "Harman OE 2018",
        subtitle = "Harman Over-Ear Reference Target",
        preGainDb = -4.5f,
        eqGains = floatArrayOf(3.5f, 3.0f, 1.0f, -0.5f, 0.0f, 1.0f, 2.5f, 1.5f, 0.5f, 1.0f)
    ),
    SQUIG_JM1_STUDIO(
        title = "Squig JM-1 Studio",
        subtitle = "B&K 5128 Diffuse-Field Neutral",
        preGainDb = -3.5f,
        eqGains = floatArrayOf(2.0f, 1.5f, 0.5f, -0.5f, 0.5f, 1.5f, 2.0f, 0.5f, 1.0f, 1.5f)
    ),
    ORATORY_VOCAL_HD(
        title = "Oratory1990 HD600",
        subtitle = "Sennheiser HD600 Midrange Realism",
        preGainDb = -3.5f,
        eqGains = floatArrayOf(1.5f, 2.0f, 1.0f, 0.5f, 0.5f, 2.0f, 2.5f, 0.5f, 1.0f, 0.5f)
    ),
    AUTOEQ_MUD_CLEANUP(
        title = "AutoEq Mud Cleanup",
        subtitle = "Sony / Bose 125-250Hz Mud Cut",
        preGainDb = -4.0f,
        eqGains = floatArrayOf(2.0f, 1.0f, -2.5f, -3.0f, -0.5f, 1.5f, 2.5f, 1.0f, 2.0f, 2.5f)
    )
}

data class ParsedAutoEqResult(
    val preampDb: Float,
    val bands: List<Float>
)

object AutoEqParser {
    private val PREAMP_REGEX = Regex("""Preamp:\s*([+-]?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val FILTER_FC_GAIN_REGEX = Regex(
        """Fc\s+(\d+(?:\.\d+)?)\s*Hz.*?Gain\s+([+-]?\d+(?:\.\d+)?)\s*dB""",
        RegexOption.IGNORE_CASE
    )
    private val GAIN_ONLY_REGEX = Regex("""Gain\s+([+-]?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val GRAPHIC_PAIR_REGEX = Regex("""(\d+(?:\.\d+)?)\s+([+-]?\d+(?:\.\d+)?)""")
    private val NUMBER_REGEX = Regex("""[+-]?\d+(?:\.\d+)?""")

    fun parse(rawInput: String): ParsedAutoEqResult? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null

        val parsedPreamp = PREAMP_REGEX.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: -3.5f

        if (text.contains("GraphicEQ:", ignoreCase = true)) {
            val afterColon = text.substringAfter(":", "")
            val pairs = GRAPHIC_PAIR_REGEX.findAll(afterColon).mapNotNull { m ->
                val f = m.groupValues[1].toFloatOrNull()
                val g = m.groupValues[2].toFloatOrNull()
                if (f != null && g != null && f > 0f) f to g else null
            }.toList()
            if (pairs.size >= 5) {
                val mapped = AcousticSpec.EQ_CENTERS_HZ.map { center ->
                    val nearest = pairs.minByOrNull { (freq, _) ->
                        abs(ln(freq.toDouble()) - ln(center.toDouble()))
                    }
                    (nearest?.second ?: 0f).coerceIn(-10f, 10f)
                }
                return ParsedAutoEqResult(preampDb = parsedPreamp, bands = mapped)
            }
        }

        val fcGainMatches = FILTER_FC_GAIN_REGEX.findAll(text).mapNotNull { m ->
            val f = m.groupValues[1].toFloatOrNull()
            val g = m.groupValues[2].toFloatOrNull()
            if (f != null && g != null && f > 0f) f to g else null
        }.toList()
        if (fcGainMatches.size >= 5) {
            val mapped = if (fcGainMatches.size == 10) {
                fcGainMatches.map { it.second.coerceIn(-10f, 10f) }
            } else {
                AcousticSpec.EQ_CENTERS_HZ.map { center ->
                    val nearest = fcGainMatches.minByOrNull { (freq, _) ->
                        abs(ln(freq.toDouble()) - ln(center.toDouble()))
                    }
                    (nearest?.second ?: 0f).coerceIn(-10f, 10f)
                }
            }
            return ParsedAutoEqResult(preampDb = parsedPreamp, bands = mapped)
        }

        val gainMatches = GAIN_ONLY_REGEX.findAll(text).mapNotNull {
            it.groupValues[1].toFloatOrNull()?.coerceIn(-10f, 10f)
        }.toList()
        if (gainMatches.size >= 10) {
            return ParsedAutoEqResult(preampDb = parsedPreamp, bands = gainMatches.take(10))
        }

        val cleaned = text.replace(PREAMP_REGEX, "")
        val nums = NUMBER_REGEX.findAll(cleaned).mapNotNull {
            it.value.toFloatOrNull()?.coerceIn(-10f, 10f)
        }.toList()
        if (nums.size >= 10) {
            return ParsedAutoEqResult(preampDb = parsedPreamp, bands = nums.take(10))
        }

        return null
    }
}

// ============================================================================
// 2. 90Hz ZERO-JANK STATE REPOSITORY (30ms BACKGROUND IPC & PREFS THROTTLER)
// ============================================================================

data class DspUiState(
    val isMasterEnabled: Boolean = true,
    val isAbBypassHeld: Boolean = false,
    val activePreset: SoundPreset = SoundPreset.SONG_CLEAR,
    val activeHeadphoneTarget: HeadphoneTarget = HeadphoneTarget.HARMAN_OE_2018,
    val liveBands: List<Float> = SoundPreset.SONG_CLEAR.eqGains.toList(),
    val effectivePreGainDb: Float = -4.5f,
    val customAutoEqPreampDb: Float = -3.5f,
    val customAutoEqBands: List<Float> = List(10) { 0f },
    val hasCustomAutoEq: Boolean = false,
    val isHeadphoneConnected: Boolean = false,
    val isDumpPermissionGranted: Boolean = false,
    val activeSessionCount: Int = 0,
    val spatializerStatus: String = "DOLBY READY"
)

object DspStateRepository {
    private val _state = MutableStateFlow(DspUiState())
    val state: StateFlow<DspUiState> = _state.asStateFlow()

    // Dedicated single-thread background executor for all Binder IPC & SharedPreferences writes
    private val ioAndDspExecutor = Executors.newSingleThreadScheduledExecutor()
    private val pendingThrottledFlush = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var onBackgroundApplyListener: (() -> Unit)? = null

    fun setOnBackgroundApplyListener(listener: (() -> Unit)?) {
        onBackgroundApplyListener = listener
    }

    // Always-negative Dolby Atmos Pre-Gain safety: min(basePreGainDb, -(maxPositiveBoost + 1.5f))
    fun computeSafePreGainDb(basePreGainDb: Float, bands: List<Float>): Float {
        val maxPositiveBoost = (bands.maxOrNull() ?: 0f).coerceAtLeast(0f)
        return min(basePreGainDb, -(maxPositiveBoost + 1.5f))
    }

    private fun scheduleThrottledPersistAndApply(immediate: Boolean = false) {
        val delayMs = if (immediate) 0L else AcousticSpec.IPC_THROTTLE_MS
        if (!pendingThrottledFlush.compareAndSet(false, true)) return
        try {
            ioAndDspExecutor.schedule({
                pendingThrottledFlush.set(false)
                val ctx = appContext
                val snapshot = _state.value
                if (ctx != null) {
                    try {
                        val editor = ctx.getSharedPreferences(
                            AcousticSpec.PREFS_NAME,
                            Context.MODE_PRIVATE
                        ).edit()
                        editor.putInt(AcousticSpec.KEY_SCHEMA_VERSION, AcousticSpec.CURRENT_SCHEMA_VERSION)
                        editor.putBoolean(AcousticSpec.KEY_MASTER_ENABLED, snapshot.isMasterEnabled)
                        editor.putString(AcousticSpec.KEY_ACTIVE_PRESET, snapshot.activePreset.name)
                        editor.putString(AcousticSpec.KEY_HEADPHONE_TARGET, snapshot.activeHeadphoneTarget.name)
                        editor.putBoolean(AcousticSpec.KEY_CUSTOM_AUTOEQ_HAS_DATA, snapshot.hasCustomAutoEq)
                        editor.putFloat(AcousticSpec.KEY_CUSTOM_AUTOEQ_PREAMP, snapshot.customAutoEqPreampDb)
                        snapshot.liveBands.forEachIndexed { idx, gain ->
                            editor.putFloat("${AcousticSpec.KEY_EQ_BAND_PREFIX}$idx", gain)
                        }
                        snapshot.customAutoEqBands.forEachIndexed { idx, gain ->
                            editor.putFloat("${AcousticSpec.KEY_CUSTOM_AUTOEQ_BAND_PREFIX}$idx", gain)
                        }
                        editor.apply()
                    } catch (_: Throwable) {
                    }
                }
                try {
                    onBackgroundApplyListener?.invoke()
                } catch (_: Throwable) {
                }
            }, delayMs, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
            pendingThrottledFlush.set(false)
        }
    }

    @Synchronized
    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (!initialized) {
            val prefs = appCtx.getSharedPreferences(AcousticSpec.PREFS_NAME, Context.MODE_PRIVATE)
            val savedSchema = prefs.getInt(AcousticSpec.KEY_SCHEMA_VERSION, 1)

            val hasCustom = prefs.getBoolean(AcousticSpec.KEY_CUSTOM_AUTOEQ_HAS_DATA, false)
            val customPreamp = prefs.getFloat(AcousticSpec.KEY_CUSTOM_AUTOEQ_PREAMP, -3.5f)
            val customBands = List(10) { idx ->
                prefs.getFloat("${AcousticSpec.KEY_CUSTOM_AUTOEQ_BAND_PREFIX}$idx", 0f)
                    .coerceIn(-10f, 10f)
            }
            val hpName = prefs.getString(
                AcousticSpec.KEY_HEADPHONE_TARGET,
                HeadphoneTarget.HARMAN_OE_2018.name
            )
            val hpTarget = HeadphoneTarget.entries.firstOrNull { it.name == hpName }
                ?: HeadphoneTarget.HARMAN_OE_2018

            if (savedSchema < AcousticSpec.CURRENT_SCHEMA_VERSION) {
                val defaultPreset = SoundPreset.SONG_CLEAR
                val defaultBands = defaultPreset.eqGains.toList()
                _state.update {
                    it.copy(
                        isMasterEnabled = true,
                        activePreset = defaultPreset,
                        activeHeadphoneTarget = hpTarget,
                        liveBands = defaultBands,
                        effectivePreGainDb = computeSafePreGainDb(defaultPreset.preGainDb, defaultBands),
                        customAutoEqPreampDb = customPreamp,
                        customAutoEqBands = customBands,
                        hasCustomAutoEq = hasCustom
                    )
                }
                scheduleThrottledPersistAndApply(immediate = true)
            } else {
                val enabled = prefs.getBoolean(AcousticSpec.KEY_MASTER_ENABLED, true)
                val presetName = prefs.getString(
                    AcousticSpec.KEY_ACTIVE_PRESET,
                    SoundPreset.SONG_CLEAR.name
                )
                val preset = SoundPreset.entries.firstOrNull { it.name == presetName }
                    ?: SoundPreset.SONG_CLEAR
                val fallbackBands = if (preset == SoundPreset.CUSTOM_AUTOEQ && hasCustom) {
                    customBands
                } else {
                    preset.eqGains.toList()
                }
                val savedBands = List(10) { idx ->
                    prefs.getFloat(
                        "${AcousticSpec.KEY_EQ_BAND_PREFIX}$idx",
                        fallbackBands[idx]
                    ).coerceIn(-10f, 10f)
                }
                val basePre = if (preset == SoundPreset.CUSTOM_AUTOEQ && hasCustom) {
                    customPreamp
                } else {
                    preset.preGainDb
                }
                _state.update {
                    it.copy(
                        isMasterEnabled = enabled,
                        activePreset = preset,
                        activeHeadphoneTarget = hpTarget,
                        liveBands = savedBands,
                        effectivePreGainDb = computeSafePreGainDb(basePre, savedBands),
                        customAutoEqPreampDb = customPreamp,
                        customAutoEqBands = customBands,
                        hasCustomAutoEq = hasCustom
                    )
                }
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

        _state.update { current ->
            val basePre = currentBasePreGain(current, headphones)
            current.copy(
                isDumpPermissionGranted = dumpGranted,
                isHeadphoneConnected = headphones,
                spatializerStatus = spatialLabel,
                effectivePreGainDb = computeSafePreGainDb(basePre, current.liveBands)
            )
        }
    }

    private fun currentBasePreGain(st: DspUiState, isHeadphones: Boolean): Float {
        return when {
            st.activePreset == SoundPreset.CUSTOM_AUTOEQ && st.hasCustomAutoEq -> st.customAutoEqPreampDb
            isHeadphones -> st.activeHeadphoneTarget.preGainDb
            else -> st.activePreset.preGainDb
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
        appContext = context.applicationContext
        _state.update { it.copy(isMasterEnabled = enabled) }
        scheduleThrottledPersistAndApply(immediate = true)
        requestTileRefresh(context.applicationContext)
    }

    fun setAbBypassHeld(held: Boolean) {
        if (_state.value.isAbBypassHeld == held) return
        _state.update { it.copy(isAbBypassHeld = held) }
        scheduleThrottledPersistAndApply(immediate = true)
    }

    fun selectPreset(context: Context, preset: SoundPreset) {
        appContext = context.applicationContext
        val current = _state.value
        val bands = if (preset == SoundPreset.CUSTOM_AUTOEQ && current.hasCustomAutoEq) {
            current.customAutoEqBands
        } else {
            preset.eqGains.toList()
        }
        val basePre = if (preset == SoundPreset.CUSTOM_AUTOEQ && current.hasCustomAutoEq) {
            current.customAutoEqPreampDb
        } else {
            preset.preGainDb
        }
        _state.update {
            it.copy(
                activePreset = preset,
                liveBands = bands,
                effectivePreGainDb = computeSafePreGainDb(basePre, bands)
            )
        }
        scheduleThrottledPersistAndApply(immediate = true)
        requestTileRefresh(context.applicationContext)
    }

    fun selectHeadphoneTarget(context: Context, target: HeadphoneTarget) {
        appContext = context.applicationContext
        val bands = target.eqGains.toList()
        _state.update {
            it.copy(
                activeHeadphoneTarget = target,
                liveBands = bands,
                effectivePreGainDb = computeSafePreGainDb(target.preGainDb, bands)
            )
        }
        scheduleThrottledPersistAndApply(immediate = true)
        requestTileRefresh(context.applicationContext)
    }

    fun saveAndApplyCustomAutoEq(context: Context, parsed: ParsedAutoEqResult) {
        appContext = context.applicationContext
        val clampedBands = parsed.bands.map { it.coerceIn(-10f, 10f) }
        _state.update {
            it.copy(
                activePreset = SoundPreset.CUSTOM_AUTOEQ,
                liveBands = clampedBands,
                customAutoEqPreampDb = parsed.preampDb,
                customAutoEqBands = clampedBands,
                hasCustomAutoEq = true,
                effectivePreGainDb = computeSafePreGainDb(parsed.preampDb, clampedBands)
            )
        }
        scheduleThrottledPersistAndApply(immediate = true)
        requestTileRefresh(context.applicationContext)
    }

    // Immediate main-thread state update for 90Hz zero-jank dragging + 30ms throttled IPC/prefs
    fun updateBandGain(context: Context, bandIndex: Int, rawGainDb: Float) {
        if (bandIndex !in 0..9) return
        appContext = context.applicationContext
        val clamped = ((rawGainDb.coerceIn(-10f, 10f)) * 2f).roundToInt() / 2f
        _state.update { current ->
            val updatedBands = current.liveBands.toMutableList().apply {
                this[bandIndex] = clamped
            }
            val basePre = currentBasePreGain(current, current.isHeadphoneConnected)
            current.copy(
                liveBands = updatedBands,
                effectivePreGainDb = computeSafePreGainDb(basePre, updatedBands)
            )
        }
        scheduleThrottledPersistAndApply(immediate = false)
    }

    fun resetCurrentCurve(context: Context) {
        val current = _state.value
        if (current.isHeadphoneConnected && current.activePreset != SoundPreset.CUSTOM_AUTOEQ) {
            selectHeadphoneTarget(context, current.activeHeadphoneTarget)
        } else {
            selectPreset(context, current.activePreset)
        }
    }

    fun updateHeadphoneRouting(isHeadphones: Boolean, spatialStatus: String) {
        _state.update { current ->
            val domainChanged = current.isHeadphoneConnected != isHeadphones
            val nextBands = if (domainChanged && current.activePreset != SoundPreset.CUSTOM_AUTOEQ) {
                if (isHeadphones) current.activeHeadphoneTarget.eqGains.toList()
                else current.activePreset.eqGains.toList()
            } else {
                current.liveBands
            }
            val basePre = currentBasePreGain(current, isHeadphones)
            current.copy(
                isHeadphoneConnected = isHeadphones,
                spatializerStatus = spatialStatus,
                liveBands = nextBands,
                effectivePreGainDb = computeSafePreGainDb(basePre, nextBands)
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
        } catch (_: Throwable) {
        }
    }
}

// ============================================================================
// 3. CRASH-SHIELDED DUAL-DOMAIN DYNAMICSPROCESSING ENGINE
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
        try {
            onOutputRoutingChanged()
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)
        } catch (_: Throwable) {
        }
    }

    fun stopAndReleaseAll() {
        try {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Throwable) {
        }
        val iterator = sessions.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            try {
                entry.value.processor.enabled = false
                entry.value.processor.release()
            } catch (_: Throwable) {
            }
            iterator.remove()
        }
        DspStateRepository.updateActiveSessionCount(0)
    }

    private fun onOutputRoutingChanged() {
        try {
            val connected = DspStateRepository.detectExternalHeadphones(audioManager)
            val spatialStatus = DspStateRepository.detectSpatializerStatus(audioManager)
            isExternalHeadphoneConnected = connected
            DspStateRepository.updateHeadphoneRouting(connected, spatialStatus)
            applyCurrentParametersToAllSessions()
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun attachSession(sessionId: Int, fromDumpScanner: Boolean) {
        if (sessionId < 0) return
        val existing = sessions[sessionId]
        if (existing != null) {
            if (!applyParametersToProcessor(existing.processor)) {
                detachSession(sessionId)
            }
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
            if (applyParametersToProcessor(processor)) {
                sessions[sessionId] = AttachedSession(
                    sessionId = sessionId,
                    processor = processor,
                    fromDumpScanner = fromDumpScanner
                )
                DspStateRepository.updateActiveSessionCount(sessions.size)
            } else {
                try {
                    processor.release()
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun detachSession(sessionId: Int) {
        val removed = sessions.remove(sessionId) ?: return
        try {
            removed.processor.enabled = false
            removed.processor.release()
        } catch (_: Throwable) {
        }
        DspStateRepository.updateActiveSessionCount(sessions.size)
    }

    @Synchronized
    fun reconcileDumpSessions(activeDumpSessionIds: Set<Int>) {
        for (id in activeDumpSessionIds) {
            if (id > 0) attachSession(id, fromDumpScanner = true)
        }
        val staleIds = sessions.values
            .filter { it.fromDumpScanner && it.sessionId > 0 && it.sessionId !in activeDumpSessionIds }
            .map { it.sessionId }
        for (staleId in staleIds) detachSession(staleId)
    }

    @Synchronized
    fun applyCurrentParametersToAllSessions() {
        val deadSessions = mutableListOf<Int>()
        for ((sessionId, attached) in sessions) {
            if (!applyParametersToProcessor(attached.processor)) {
                deadSessions.add(sessionId)
            }
        }
        for (id in deadSessions) detachSession(id)
    }

    private fun applyParametersToProcessor(dp: DynamicsProcessing): Boolean {
        val uiState = DspStateRepository.state.value
        val preset = uiState.activePreset
        val liveBands = uiState.liveBands
        val dspActiveNow = uiState.isMasterEnabled && !uiState.isAbBypassHeld

        val basePre = when {
            preset == SoundPreset.CUSTOM_AUTOEQ && uiState.hasCustomAutoEq -> uiState.customAutoEqPreampDb
            isExternalHeadphoneConnected -> uiState.activeHeadphoneTarget.preGainDb
            else -> preset.preGainDb
        }
        val safePreGainDb = DspStateRepository.computeSafePreGainDb(basePre, liveBands)

        return try {
            // 1. Always-negative Dolby Atmos Pre-Gain Headroom (<= -1.5 dB)
            dp.setInputGainAllChannelsTo(safePreGainDb)

            // 2. Dual-Domain Pre-EQ:
            //    Domain A (Quad Speakers): -2.5dB @ 44Hz, -1.5dB @ 88Hz
            //    Domain B (Headphones): 0.0dB flat (disabled)
            val preEqEnabled = !isExternalHeadphoneConnected
            val preEq = DynamicsProcessing.Eq(true, preEqEnabled, AcousticSpec.EQ_CUTOFFS_HZ.size)
            for (i in AcousticSpec.EQ_CUTOFFS_HZ.indices) {
                val preGain = when {
                    !preEqEnabled -> 0.0f
                    i == 0 -> AcousticSpec.SPEAKER_SHIELD_BAND0_DB
                    i == 1 -> AcousticSpec.SPEAKER_SHIELD_BAND1_DB
                    else -> 0.0f
                }
                preEq.setBand(
                    i,
                    DynamicsProcessing.EqBand(preEqEnabled, AcousticSpec.EQ_CUTOFFS_HZ[i], preGain)
                )
            }
            dp.setPreEqAllChannelsTo(preEq)

            // 3. Split 3-Band MBC (200Hz, 4000Hz, 20000Hz)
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
                    AcousticSpec.MBC_SOFT_KNEE_DB,
                    -90.0f,
                    1.0f,
                    0.0f,
                    postGains[b]
                )
                mbc.setBand(b, band)
            }
            dp.setMbcAllChannelsTo(mbc)

            // 4. 10-Band Contiguous Post-EQ
            val postEq = DynamicsProcessing.Eq(true, true, AcousticSpec.EQ_CUTOFFS_HZ.size)
            for (i in AcousticSpec.EQ_CUTOFFS_HZ.indices) {
                val gain = liveBands.getOrElse(i) { 0f }.coerceIn(-10f, 10f)
                postEq.setBand(
                    i,
                    DynamicsProcessing.EqBand(true, AcousticSpec.EQ_CUTOFFS_HZ[i], gain)
                )
            }
            dp.setPostEqAllChannelsTo(postEq)

            // 5. Brickwall Protective Limiter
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

            dp.enabled = dspActiveNow
            true
        } catch (_: Throwable) {
            false
        }
    }
}

// ============================================================================
// 4. ONE UI CRASH-SHIELDED FOREGROUND SERVICE & 2000ms DEBOUNCED DUMP SCANNER
// ============================================================================

class DspForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "quad_atmos_dsp_channel"
        private const val NOTIFICATION_ID = 9001

        const val ACTION_START = "com.taba9plus.quadatmosdsp.ACTION_START"
        const val ACTION_TOGGLE_MASTER = "com.taba9plus.quadatmosdsp.ACTION_TOGGLE_MASTER"
        const val ACTION_NEXT_PRESET = "com.taba9plus.quadatmosdsp.ACTION_NEXT_PRESET"

        private val SESSION_REGEX = Regex(
            """session(?:\s+id)?[\s:=]+(\d+)""",
            RegexOption.IGNORE_CASE
        )

        fun start(context: Context) {
            try {
                val intent = Intent(context, DspForegroundService::class.java).apply {
                    action = ACTION_START
                }
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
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

            dumpExecutor.execute {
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

        DspStateRepository.setOnBackgroundApplyListener {
            dspManager.applyCurrentParametersToAllSessions()
            updateNotification()
        }

        createNotificationChannel()
        startForegroundSafe()

        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(sessionBroadcastReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(sessionBroadcastReceiver, filter)
            }
        } catch (_: Exception) {
        }

        try {
            audioManager.registerAudioPlaybackCallback(playbackCallback, null)
        } catch (_: Exception) {
        }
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
        dumpExecutor.execute {
            dspManager.applyCurrentParametersToAllSessions()
            updateNotification()
        }
        triggerSessionHunt()
        return START_STICKY
    }

    override fun onDestroy() {
        DspStateRepository.setOnBackgroundApplyListener(null)
        try {
            unregisterReceiver(sessionBroadcastReceiver)
        } catch (_: Exception) {
        }
        try {
            audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        } catch (_: Exception) {
        }
        try {
            dumpExecutor.shutdownNow()
        } catch (_: Exception) {
        }
        dspManager.stopAndReleaseAll()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun triggerSessionHunt() {
        val hasDump = checkSelfPermission(Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED
        if (hasDump) {
            val now = SystemClock.elapsedRealtime()
            val prev = lastDumpScanMs.get()
            if (now - prev < AcousticSpec.DUMP_DEBOUNCE_MS) return
            if (!lastDumpScanMs.compareAndSet(prev, now)) return

            try {
                dumpExecutor.execute {
                    val discoveredIds = scanAudioFlingerSessions()
                    dspManager.reconcileDumpSessions(discoveredIds)
                    if (discoveredIds.isEmpty()) {
                        dspManager.attachSession(0, fromDumpScanner = false)
                    }
                    updateNotification()
                }
            } catch (_: Exception) {
            }
        } else {
            try {
                dumpExecutor.execute {
                    dspManager.attachSession(0, fromDumpScanner = false)
                    updateNotification()
                }
            } catch (_: Exception) {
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
                        if (id != null && id > 0) found.add(id)
                    }
                }
            }
            process.waitFor()
        } catch (_: Throwable) {
        } finally {
            try {
                process?.destroy()
            } catch (_: Throwable) {
            }
        }
        return found
    }

    private fun createNotificationChannel() {
        try {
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
        } catch (_: Exception) {
        }
    }

    private fun startForegroundSafe() {
        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
        }
    }

    private fun updateNotification() {
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Exception) {
        }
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
        val domainText = if (ui.isHeadphoneConnected) {
            ui.activeHeadphoneTarget.title
        } else {
            ui.activePreset.title
        }
        val contentText = "$domainText • ${ui.activeSessionCount} session(s)"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle("QuadAtmos v3.1 [$statusText]")
            .setContentText(contentText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, if (ui.isMasterEnabled) "Bypass" else "Enable", toggleIntent)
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
        val nextEnabled = !DspStateRepository.state.value.isMasterEnabled
        DspStateRepository.setMasterEnabled(this, nextEnabled)
        if (nextEnabled) DspForegroundService.start(this)
        syncTileUi()
    }

    private fun syncTileUi() {
        try {
            val tile = qsTile ?: return
            val ui = DspStateRepository.state.value
            tile.label = "QuadAtmos DSP"
            tile.subtitle = when {
                !ui.isMasterEnabled -> "Bypassed"
                ui.isHeadphoneConnected -> ui.activeHeadphoneTarget.title
                else -> ui.activePreset.title
            }
            tile.state = if (ui.isMasterEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.updateTile()
        } catch (_: Exception) {
        }
    }
}

// ============================================================================
// 6. 90Hz LANDSCAPE NEON DARK STUDIO UI (MAINACTIVITY + JETPACK COMPOSE)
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
private val NeonViolet = Color(0xFFB388FF)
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

@Composable
private fun IconicEqEmblem(
    accentColor: Color,
    isEnabled: Boolean
) {
    val activeColor = if (isEnabled) accentColor else TextSecondary.copy(alpha = 0.45f)
    val barHeights = listOf(14.dp, 24.dp, 18.dp, 26.dp, 16.dp)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    listOf(activeColor.copy(alpha = 0.22f), CardElevated)
                )
            )
            .border(1.2.dp, activeColor.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            barHeights.forEachIndexed { idx, h ->
                val barTint = if (idx == 3 && isEnabled) NeonCrimson else activeColor
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 4.dp, height = 2.5.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (isEnabled) TextPrimary else TextSecondary)
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Box(
                        modifier = Modifier
                            .width(3.5.dp)
                            .height(h)
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                            .background(barTint)
                    )
                }
            }
        }
    }
}

@Composable
private fun FrequencyCurveCanvas(
    bands: List<Float>,
    isHeadphones: Boolean,
    accentColor: Color,
    isBypassed: Boolean
) {
    val effectiveGains = remember(bands, isHeadphones) {
        bands.mapIndexed { idx, g ->
            val pre = when {
                isHeadphones -> 0f
                idx == 0 -> AcousticSpec.SPEAKER_SHIELD_BAND0_DB
                idx == 1 -> AcousticSpec.SPEAKER_SHIELD_BAND1_DB
                else -> 0f
            }
            (g + pre).coerceIn(-12f, 12f)
        }
    }
    val curveColor = if (isBypassed) TextSecondary.copy(alpha = 0.45f) else accentColor

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(BgDark)
            .border(1.dp, curveColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val midY = h / 2f
            val maxDb = 12f
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

            drawLine(Color(0xFF23304A), Offset(0f, h * 0.25f), Offset(w, h * 0.25f), 1f, pathEffect = dashEffect)
            drawLine(Color(0xFF3A4B6E), Offset(0f, midY), Offset(w, midY), 1.5f)
            drawLine(Color(0xFF23304A), Offset(0f, h * 0.75f), Offset(w, h * 0.75f), 1f, pathEffect = dashEffect)

            val points = effectiveGains.mapIndexed { idx, db ->
                val x = (idx.toFloat() / (effectiveGains.size - 1).coerceAtLeast(1)) * w
                val y = midY - (db / maxDb) * (h * 0.44f)
                Offset(x, y)
            }

            if (points.size >= 2) {
                val strokePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 0 until points.size - 1) {
                        val p0 = points[i]
                        val p1 = points[i + 1]
                        val cx = (p0.x + p1.x) / 2f
                        cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(strokePath)
                    lineTo(points.last().x, midY)
                    lineTo(points.first().x, midY)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        listOf(curveColor.copy(alpha = 0.26f), curveColor.copy(alpha = 0.03f))
                    )
                )
                drawPath(
                    path = strokePath,
                    color = curveColor,
                    style = Stroke(width = 3.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                points.forEach { pt ->
                    drawCircle(color = BgDark, radius = 5.0f, center = pt)
                    drawCircle(color = curveColor, radius = 3.4f, center = pt)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuadAtmosDashboardScreen() {
    val context = LocalContext.current
    val uiState by DspStateRepository.state.collectAsState()
    var showAdbDialog by remember { mutableStateOf(false) }
    var showAutoEqDialog by remember { mutableStateOf(false) }

    val accentColor by animateColorAsState(
        targetValue = when {
            uiState.isAbBypassHeld -> NeonAmber
            uiState.activePreset.isHorrorMode -> NeonCrimson
            uiState.isHeadphoneConnected -> NeonGreen
            else -> NeonCyan
        },
        label = "studio_accent"
    )

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = BgDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // --- TOP TELEMETRY BAR ---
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
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconicEqEmblem(
                                accentColor = accentColor,
                                isEnabled = uiState.isMasterEnabled && !uiState.isAbBypassHeld
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "QUADATMOS DSP v3.1",
                                    color = accentColor,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.3.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Bulletproof 90Hz Tablet Edition • One UI Dolby Companion",
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = when {
                                    uiState.isAbBypassHeld -> "RAW A/B"
                                    uiState.isMasterEnabled -> "DSP ON"
                                    else -> "BYPASS"
                                },
                                color = if (uiState.isMasterEnabled) accentColor else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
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
                            label = if (uiState.isHeadphoneConnected) {
                                "DOMAIN B: HEADPHONE LAB"
                            } else {
                                "DOMAIN A: QUAD SPEAKERS"
                            },
                            accent = if (uiState.isHeadphoneConnected) NeonGreen else NeonCyan
                        )

                        TelemetryPill(
                            label = uiState.spatializerStatus,
                            accent = accentColor
                        )

                        TelemetryPill(
                            label = if (uiState.isDumpPermissionGranted) {
                                "ENHANCED YOUTUBE HOOK"
                            } else {
                                "STANDARD MODE • ADB"
                            },
                            accent = if (uiState.isDumpPermissionGranted) NeonGreen else NeonAmber,
                            onClick = { showAdbDialog = true }
                        )

                        TelemetryPill(
                            label = "Import AutoEq 10-Band",
                            accent = NeonViolet,
                            onClick = { showAutoEqDialog = true }
                        )

                        TelemetryPill(
                            label = "Fix One UI Sleep",
                            accent = NeonAmber,
                            onClick = { launchBatteryOptimizationFix(context) }
                        )
                    }
                }
            }

            // --- DOMAIN B: HEADPHONE LAB TARGETS (AUTO-UNLOCKED ON HEADPHONES) ---
            if (uiState.isHeadphoneConnected) {
                Text(
                    text = "DOMAIN B — HEADPHONE LAB TARGETS (<88Hz FLAT)",
                    color = NeonGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(end = 8.dp)
                ) {
                    items(HeadphoneTarget.entries) { target ->
                        val isSelected =
                            target == uiState.activeHeadphoneTarget &&
                                uiState.activePreset != SoundPreset.CUSTOM_AUTOEQ
                        HeadphoneTargetCard(
                            target = target,
                            isSelected = isSelected,
                            onClick = { DspStateRepository.selectHeadphoneTarget(context, target) }
                        )
                    }
                }
            }

            // --- DOMAIN A / MASTER PRESETS ---
            Text(
                text = "DOMAIN A — QUAD SPEAKER MASTER PRESETS",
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
                    val cardAccent = when {
                        preset.isHorrorMode -> NeonCrimson
                        preset == SoundPreset.CUSTOM_AUTOEQ -> NeonViolet
                        else -> NeonCyan
                    }
                    PresetCard(
                        preset = preset,
                        isSelected = isSelected,
                        cardAccent = cardAccent,
                        onClick = {
                            if (preset == SoundPreset.CUSTOM_AUTOEQ && !uiState.hasCustomAutoEq) {
                                showAutoEqDialog = true
                            } else {
                                DspStateRepository.selectPreset(context, preset)
                            }
                        }
                    )
                }
            }

            // --- 10-BAND PRECISION RACK + LIVE CURVE + HOLD A/B ---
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "10-BAND CONTIGUOUS POST-EQ RACK",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.9.sp
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Safe Pre-Gain: %.1f dB  •  Lim: %.1f dB  •  MBC: %s",
                                    uiState.effectivePreGainDb,
                                    uiState.activePreset.limiterThresholdDb,
                                    if (uiState.activePreset.mbcEnabled) "3-BAND ON" else "OFF"
                                ),
                                color = accentColor,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (uiState.isAbBypassHeld) NeonAmber else CardElevated)
                                    .border(
                                        1.dp,
                                        if (uiState.isAbBypassHeld) NeonAmber else accentColor.copy(alpha = 0.7f),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onPress = {
                                                DspStateRepository.setAbBypassHeld(true)
                                                try {
                                                    tryAwaitRelease()
                                                } finally {
                                                    DspStateRepository.setAbBypassHeld(false)
                                                }
                                            }
                                        )
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = if (uiState.isAbBypassHeld) "RAW" else "HOLD A/B",
                                    color = if (uiState.isAbBypassHeld) BgDark else accentColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            OutlinedButton(
                                onClick = { DspStateRepository.resetCurrentCurve(context) },
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = accentColor),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }

                    FrequencyCurveCanvas(
                        bands = uiState.liveBands,
                        isHeadphones = uiState.isHeadphoneConnected,
                        accentColor = accentColor,
                        isBypassed = !uiState.isMasterEnabled || uiState.isAbBypassHeld
                    )

                    for (rowIndex in 0 until 5) {
                        val leftIdx = rowIndex
                        val rightIdx = rowIndex + 5
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            EqBandSliderRow(
                                modifier = Modifier.weight(1f),
                                label = AcousticSpec.EQ_LABELS[leftIdx],
                                gainDb = uiState.liveBands.getOrElse(leftIdx) { 0f },
                                accentColor = accentColor,
                                shieldTag = when {
                                    uiState.isHeadphoneConnected -> null
                                    leftIdx == 0 -> "SHIELD -2.5"
                                    leftIdx == 1 -> "SHIELD -1.5"
                                    else -> null
                                },
                                onValueChange = { newVal ->
                                    DspStateRepository.updateBandGain(context, leftIdx, newVal)
                                }
                            )

                            EqBandSliderRow(
                                modifier = Modifier.weight(1f),
                                label = AcousticSpec.EQ_LABELS[rightIdx],
                                gainDb = uiState.liveBands.getOrElse(rightIdx) { 0f },
                                accentColor = accentColor,
                                shieldTag = null,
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

    if (showAutoEqDialog) {
        AutoEqImporterDialog(
            onDismiss = { showAutoEqDialog = false },
            onImportSuccess = { parsed ->
                DspStateRepository.saveAndApplyCustomAutoEq(context, parsed)
                showAutoEqDialog = false
                Toast.makeText(context, "Custom AutoEq imported", Toast.LENGTH_SHORT).show()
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
private fun HeadphoneTargetCard(
    target: HeadphoneTarget,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val borderColor = if (isSelected) NeonGreen else Color(0xFF232C42)
    val bgBrush = if (isSelected) {
        Brush.verticalGradient(listOf(NeonGreen.copy(alpha = 0.22f), CardSurface))
    } else {
        Brush.verticalGradient(listOf(CardSurface, CardSurface))
    }

    Box(
        modifier = Modifier
            .width(220.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgBrush)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = target.title,
                color = if (isSelected) NeonGreen else TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = target.subtitle,
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp
            )
            Text(
                text = String.format(Locale.US, "Pre-Gain: %.1f dB", target.preGainDb),
                color = NeonGreen,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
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
        Brush.verticalGradient(listOf(cardAccent.copy(alpha = 0.22f), CardSurface))
    } else {
        Brush.verticalGradient(listOf(CardSurface, CardSurface))
    }

    Box(
        modifier = Modifier
            .width(240.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgBrush)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = preset.title,
                color = if (isSelected) cardAccent else TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = preset.referenceDna,
                color = NeonAmber,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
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
    label: String,
    gainDb: Float,
    accentColor: Color,
    shieldTag: String?,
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
                if (shieldTag != null) {
                    Text(
                        text = shieldTag,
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
private fun AutoEqImporterDialog(
    onDismiss: () -> Unit,
    onImportSuccess: (ParsedAutoEqResult) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = { Text("Import AutoEq 10-Band", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Paste EqualizerAPO FixedBandEQ, AutoEq GraphicEQ, or 10 comma-separated dB numbers:",
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = inputText,
                    onValueChange = {
                        inputText = it
                        errorMsg = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp),
                    placeholder = {
                        Text(
                            text = "Preamp: -4.2 dB\nFilter 1: ON PK Fc 31 Hz Gain -1.5 dB Q 1.41...",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextSecondary.copy(alpha = 0.6f)
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonViolet,
                        unfocusedBorderColor = Color(0xFF2A3550),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
                if (errorMsg != null) {
                    Text(errorMsg ?: "", color = NeonCrimson, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = AutoEqParser.parse(inputText)
                    if (parsed != null) onImportSuccess(parsed)
                    else errorMsg = "Could not parse 10 EQ bands."
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = BgDark)
            ) {
                Text("Parse & Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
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
                text = if (isGranted) "Enhanced Hook Active" else "Unlock YouTube / Browser Hook (ADB / Shizuku)",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Run once via ADB or Shizuku shell to enable 2000ms-debounced AudioFlinger session scanning:",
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
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = BgDark)
            ) {
                Text("Copy Command", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onRecheck) { Text("Re-Check", color = NeonGreen) }
                TextButton(onClick = onDismiss) { Text("Close", color = TextSecondary) }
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
