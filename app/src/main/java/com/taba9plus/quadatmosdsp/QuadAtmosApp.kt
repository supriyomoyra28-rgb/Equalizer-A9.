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
import android.media.audiofx.Visualizer
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.KeyEvent
import android.view.Surface
import android.view.WindowManager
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
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================================
// 1. v4.2 MASTERPIECE CONSTANTS, 20-BAND PRESETS, HEADPHONE TARGETS & PARSER
// ============================================================================

object AcousticSpec {
    const val PREFS_NAME = "quad_atmos_v42_prefs"
    const val KEY_MASTER_ENABLED = "master_enabled"
    const val KEY_ACTIVE_PRESET = "active_preset"
    const val KEY_HEADPHONE_TARGET = "headphone_target"
    const val KEY_BED_PLACEMENT = "bed_placement"
    const val KEY_VOICE_LOCK = "voice_lock"
    const val KEY_NEIGHBOR_SMOOTH = "neighbor_smooth"
    const val KEY_LR_BALANCE = "lr_balance_db"
    const val KEY_AUTO_SWITCH = "auto_switch_enabled"
    const val KEY_BANDS_JSON = "live_bands_20"
    const val KEY_MBC_OVERRIDES_JSON = "mbc_overrides"
    const val KEY_PROFILES_JSON = "saved_profiles_json"
    const val ADB_DUMP_COMMAND =
        "adb shell pm grant com.taba9plus.quadatmosdsp android.permission.DUMP"

    const val BAND_COUNT = 20
    const val IPC_THROTTLE_MS = 30L
    const val MORPH_STEPS = 5
    const val MORPH_STEP_MS = 45L
    const val DUMP_DEBOUNCE_MS = 2000L

    // Exact 20-Band 1/2-Octave Display Labels
    val EQ_LABELS: List<String> = listOf(
        "31", "45", "63", "90", "125", "180", "250", "355", "500", "710",
        "1k", "1.4k", "2k", "2.8k", "4k", "5.6k", "8k", "11.2k", "16k", "20k"
    )

    val EQ_CENTERS_HZ: FloatArray = floatArrayOf(
        31f, 45f, 63f, 90f, 125f, 180f, 250f, 355f, 500f, 710f,
        1000f, 1400f, 2000f, 2800f, 4000f, 5600f, 8000f, 11200f, 16000f, 20000f
    )

    // Exact Contiguous Upper-Edge Cutoffs (Hz) for Android DynamicsProcessing
    val EQ_CUTOFFS_HZ: FloatArray = floatArrayOf(
        38f, 53f, 75f, 106f, 150f, 212f, 300f, 420f, 600f, 850f,
        1200f, 1700f, 2400f, 3350f, 4750f, 6700f, 9500f, 13400f, 18000f, 20000f
    )

    // Split 3-Band MBC Cutoffs (Hz): [0..200], [200..4000], [4000..20000]
    val MBC_CUTOFFS_HZ: FloatArray = floatArrayOf(200f, 4000f, 20000f)

    // Pre-EQ Quad Speaker Sub-Bass Excursion Shield
    const val SHIELD_BAND0_DB = -3.0f  // < 38 Hz
    const val SHIELD_BAND1_DB = -2.0f  // 38 - 53 Hz
    const val SHIELD_BAND2_DB = -1.5f  // 53 - 75 Hz

    // Pre-EQ Bed / Pillow Flat Compensation
    const val BED_MUD_CUT_DB = -2.0f   // 212 - 600 Hz (bands 6, 7, 8)
    const val BED_AIR_LIFT_DB = 1.5f   // 6.7k - 13.4k Hz (bands 16, 17)

    // Quick Voice Lock Delta
    const val VOICE_LOCK_MID_CUT_DB = -1.5f  // 125 - 250 Hz (bands 4, 5, 6)
    const val VOICE_LOCK_VOCAL_UP_DB = 1.5f  // 1k - 2.8k Hz (bands 10, 11, 12, 13)

    const val MBC_SOFT_KNEE_DB = 6.0f
    const val LIMITER_RATIO = 15.0f
    const val LIMITER_RELEASE_MS = 70.0f
    const val LIMITER_POST_GAIN_DB = 0.0f
    const val LIMITER_LINK_GROUP = 0

    val SLEEP_TIMER_OPTIONS_MIN: List<Int> = listOf(0, 15, 30, 45, 60, 90)
}

data class MbcConfigState(
    val mbcActive: Boolean = false,
    val thresholdDb: Float = -22.0f,
    val band0Ratio: Float = 2.0f,
    val band1Ratio: Float = 2.0f,
    val band2Ratio: Float = 2.0f,
    val vocalLiftDb: Float = 0.0f,
    val foleyLiftDb: Float = 0.0f,
    val attackMs: Float = 3.5f,
    val releaseMs: Float = 105.0f,
    val limiterCeilingDb: Float = -1.5f,
    val limiterAttackMs: Float = 1.0f
)

enum class SoundPreset(
    val title: String,
    val subtitle: String,
    val referenceDna: String,
    val dolbyTip: String,
    val preGainDb: Float,
    val eqGains20: FloatArray,
    val mbcDefaults: MbcConfigState,
    val isHorrorMode: Boolean
) {
    SPATIAL_360(
        title = "360 Spatial",
        subtitle = "Sony / Fraunhofer Wide Quad Stage & Air",
        referenceDna = "Sony 360 • Fraunhofer • Dirac",
        dolbyTip = "Dolby: MOVIE",
        preGainDb = -4.0f,
        eqGains20 = floatArrayOf(
            -4.5f, -3.5f, -2.5f, 0.5f, 2.5f, 2.0f, 1.5f, -0.5f, -2.5f, -1.0f,
            0.5f, 1.2f, 2.0f, 0.5f, -1.5f, 0.8f, 3.0f, 3.2f, 3.5f, 2.5f
        ),
        mbcDefaults = MbcConfigState(
            mbcActive = true, thresholdDb = -22.0f,
            band0Ratio = 2.0f, band1Ratio = 2.0f, band2Ratio = 2.0f,
            vocalLiftDb = 1.5f, foleyLiftDb = 0.0f,
            attackMs = 4.0f, releaseMs = 100.0f,
            limiterCeilingDb = -1.5f, limiterAttackMs = 1.0f
        ),
        isHorrorMode = false
    ),
    SONG_CLEAR(
        title = "Song (Clear)",
        subtitle = "Harman + JM-1 Pure Musical Crest (1:1 MBC)",
        referenceDna = "Harman • JM-1 • Transparent 1:1",
        dolbyTip = "Dolby: MUSIC",
        preGainDb = -4.0f,
        eqGains20 = floatArrayOf(
            -4.0f, -3.0f, -2.0f, 1.0f, 3.0f, 2.5f, 2.0f, 0.5f, -1.0f, 0.2f,
            1.5f, 1.8f, 2.0f, 0.5f, -1.0f, 0.8f, 2.5f, 2.8f, 3.0f, 2.0f
        ),
        mbcDefaults = MbcConfigState(
            mbcActive = false, thresholdDb = 0.0f,
            band0Ratio = 1.0f, band1Ratio = 1.0f, band2Ratio = 1.0f,
            vocalLiftDb = 0.0f, foleyLiftDb = 0.0f,
            attackMs = 4.0f, releaseMs = 100.0f,
            limiterCeilingDb = -1.2f, limiterAttackMs = 1.0f
        ),
        isHorrorMode = false
    ),
    SUNDAY_SUSPENSE(
        title = "Sunday Suspense",
        subtitle = "Sennheiser Broadcast Narration + Rain/Foley",
        referenceDna = "Sennheiser • Neumann • EBU R128",
        dolbyTip = "Dolby: MOVIE",
        preGainDb = -4.5f,
        eqGains20 = floatArrayOf(
            -5.0f, -4.0f, -3.0f, 0.0f, 2.5f, 2.8f, 3.0f, 0.8f, -1.5f, 0.5f,
            2.5f, 3.0f, 3.5f, 1.5f, -0.5f, 0.8f, 2.0f, 1.8f, 1.5f, 1.0f
        ),
        mbcDefaults = MbcConfigState(
            mbcActive = true, thresholdDb = -26.0f,
            band0Ratio = 3.0f, band1Ratio = 3.0f, band2Ratio = 3.0f,
            vocalLiftDb = 2.5f, foleyLiftDb = 0.0f,
            attackMs = 3.0f, releaseMs = 110.0f,
            limiterCeilingDb = -2.0f, limiterAttackMs = 1.0f
        ),
        isHorrorMode = false
    ),
    NIGHT_MODE(
        title = "Night Mode",
        subtitle = "Bose / ISO-226 Low-Volume Warm Balance",
        referenceDna = "Bose • ISO-226 Loudness",
        dolbyTip = "Dolby: MUSIC",
        preGainDb = -3.5f,
        eqGains20 = floatArrayOf(
            -6.0f, -5.0f, -4.0f, -1.0f, 1.5f, 1.8f, 2.0f, 1.0f, 0.0f, 1.2f,
            2.5f, 2.2f, 2.0f, 0.0f, -2.0f, -1.8f, -1.5f, -2.0f, -2.5f, -3.0f
        ),
        mbcDefaults = MbcConfigState(
            mbcActive = true, thresholdDb = -32.0f,
            band0Ratio = 5.0f, band1Ratio = 5.0f, band2Ratio = 5.0f,
            vocalLiftDb = 4.0f, foleyLiftDb = 0.0f,
            attackMs = 2.5f, releaseMs = 120.0f,
            limiterCeilingDb = -3.5f, limiterAttackMs = 1.0f
        ),
        isHorrorMode = false
    ),
    NIGHT_HORROR_SUSPENSE(
        title = "Night Horror Suspense",
        subtitle = "Whispers Up + 4kHz Jumpscare & Thunder Shield",
        referenceDna = "6.5:1 Thunder • +3.5dB Whisper",
        dolbyTip = "Dolby: MOVIE @ 15-25% Vol",
        preGainDb = -4.5f,
        eqGains20 = floatArrayOf(
            -6.5f, -5.5f, -4.5f, -1.0f, 2.0f, 2.2f, 2.5f, 0.5f, -1.5f, 0.8f,
            3.0f, 3.2f, 3.5f, 0.5f, -2.5f, -0.5f, 1.5f, 0.2f, -1.0f, -1.5f
        ),
        mbcDefaults = MbcConfigState(
            mbcActive = true, thresholdDb = -30.0f,
            band0Ratio = 6.5f, band1Ratio = 4.0f, band2Ratio = 3.5f,
            vocalLiftDb = 3.5f, foleyLiftDb = 2.0f,
            attackMs = 1.5f, releaseMs = 110.0f,
            limiterCeilingDb = -4.0f, limiterAttackMs = 0.5f
        ),
        isHorrorMode = true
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
    val eqGains20: FloatArray
) {
    HARMAN_OE_2018(
        title = "Harman OE 2018",
        subtitle = "Harman Over-Ear Reference Target",
        preGainDb = -4.5f,
        eqGains20 = floatArrayOf(
            3.5f, 3.3f, 3.0f, 2.0f, 1.0f, 0.2f, -0.5f, -0.2f, 0.0f, 0.5f,
            1.0f, 1.8f, 2.5f, 2.0f, 1.5f, 1.0f, 0.5f, 0.8f, 1.0f, 0.8f
        )
    ),
    SQUIG_JM1_STUDIO(
        title = "Squig JM-1 Studio",
        subtitle = "B&K 5128 Diffuse-Field Studio Neutral",
        preGainDb = -3.5f,
        eqGains20 = floatArrayOf(
            2.0f, 1.8f, 1.5f, 1.0f, 0.5f, 0.0f, -0.5f, 0.0f, 0.5f, 1.0f,
            1.5f, 1.8f, 2.0f, 1.2f, 0.5f, 0.8f, 1.0f, 1.2f, 1.5f, 1.0f
        )
    ),
    ORATORY_VOCAL_HD(
        title = "Oratory1990 HD600",
        subtitle = "Sennheiser HD600 Midrange Realism",
        preGainDb = -3.5f,
        eqGains20 = floatArrayOf(
            1.5f, 1.8f, 2.0f, 1.5f, 1.0f, 0.8f, 0.5f, 0.5f, 0.5f, 1.2f,
            2.0f, 2.2f, 2.5f, 1.5f, 0.5f, 0.8f, 1.0f, 0.8f, 0.5f, 0.2f
        )
    ),
    AUTOEQ_MUD_CLEANUP(
        title = "AutoEq Mud Cleanup",
        subtitle = "Sony / Bose 125-250Hz Mud Cleanup",
        preGainDb = -4.0f,
        eqGains20 = floatArrayOf(
            2.0f, 1.5f, 1.0f, -0.8f, -2.5f, -2.8f, -3.0f, -1.8f, -0.5f, 0.5f,
            1.5f, 2.0f, 2.5f, 1.8f, 1.0f, 1.5f, 2.0f, 2.2f, 2.5f, 2.0f
        )
    )
}

data class SavedLabProfile(
    val name: String,
    val preampDb: Float,
    val bands20: List<Float>,
    val mbc: MbcConfigState
)

object AutoEq20Parser {
    private val PREAMP_REGEX = Regex("""Preamp:\s*([+-]?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val FILTER_FC_GAIN_REGEX = Regex(
        """Fc\s+(\d+(?:\.\d+)?)\s*Hz.*?Gain\s+([+-]?\d+(?:\.\d+)?)\s*dB""",
        RegexOption.IGNORE_CASE
    )
    private val GRAPHIC_PAIR_REGEX = Regex("""(\d+(?:\.\d+)?)\s+([+-]?\d+(?:\.\d+)?)""")
    private val NUMBER_REGEX = Regex("""[+-]?\d+(?:\.\d+)?""")

    fun parseTo20Bands(rawInput: String): Pair<Float, List<Float>>? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null

        val preamp = PREAMP_REGEX.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: -3.5f

        if (text.contains("GraphicEQ:", ignoreCase = true)) {
            val after = text.substringAfter(":", "")
            val pairs = GRAPHIC_PAIR_REGEX.findAll(after).mapNotNull { m ->
                val f = m.groupValues[1].toFloatOrNull()
                val g = m.groupValues[2].toFloatOrNull()
                if (f != null && g != null && f > 0f) f to g else null
            }.toList()
            if (pairs.size >= 5) {
                return preamp to mapFreqPairsTo20(pairs)
            }
        }

        val fcPairs = FILTER_FC_GAIN_REGEX.findAll(text).mapNotNull { m ->
            val f = m.groupValues[1].toFloatOrNull()
            val g = m.groupValues[2].toFloatOrNull()
            if (f != null && g != null && f > 0f) f to g else null
        }.toList()
        if (fcPairs.size >= 5) {
            return preamp to mapFreqPairsTo20(fcPairs)
        }

        val cleaned = text.replace(PREAMP_REGEX, "")
        val nums = NUMBER_REGEX.findAll(cleaned).mapNotNull {
            it.value.toFloatOrNull()?.coerceIn(-10f, 10f)
        }.toList()

        return when {
            nums.size >= 20 -> preamp to nums.take(20)
            nums.size >= 10 -> {
                // Smoothly upsample 10-band numbers to 20 half-octave bands
                val ten = nums.take(10)
                val up20 = List(20) { i ->
                    val pos = (i / 2.0f)
                    val lo = pos.toInt().coerceIn(0, 9)
                    val hi = (lo + 1).coerceIn(0, 9)
                    val frac = pos - lo
                    (ten[lo] + (ten[hi] - ten[lo]) * frac).coerceIn(-10f, 10f)
                }
                preamp to up20
            }
            else -> null
        }
    }

    private fun mapFreqPairsTo20(pairs: List<Pair<Float, Float>>): List<Float> {
        return AcousticSpec.EQ_CENTERS_HZ.map { center ->
            val nearest = pairs.minByOrNull { (freq, _) ->
                abs(ln(freq.toDouble()) - ln(center.toDouble()))
            }
            (nearest?.second ?: 0f).coerceIn(-10f, 10f)
        }
    }
}

// ============================================================================
// 2. 90Hz ZERO-JANK STATE, SILKY 250ms MORPHING, SLEEP TIMER & JSON PROFILES
// ============================================================================

data class DspUiState(
    val isMasterEnabled: Boolean = true,
    val isAbFlatHeld: Boolean = false,
    val activePreset: SoundPreset = SoundPreset.SONG_CLEAR,
    val activeHeadphoneTarget: HeadphoneTarget = HeadphoneTarget.HARMAN_OE_2018,
    val activeCustomProfileName: String? = null,
    val liveBands: List<Float> = SoundPreset.SONG_CLEAR.eqGains20.toList(),
    val mbc: MbcConfigState = SoundPreset.SONG_CLEAR.mbcDefaults,
    val isBedPlacement: Boolean = false,
    val isVoiceLockEnabled: Boolean = false,
    val isNeighborSmoothEnabled: Boolean = true,
    val lrBalanceDb: Float = 0.0f,
    val isReverseLandscape: Boolean = false,
    val effectivePreGainDb: Float = -4.5f,
    val sleepTimerRemainingSec: Int = 0,
    val sleepFadeDb: Float = 0.0f,
    val isFftEnabled: Boolean = false,
    val isAutoSwitchEnabled: Boolean = false,
    val lastAutoSwitchedPkg: String? = null,
    val isHeadphoneConnected: Boolean = false,
    val isDumpPermissionGranted: Boolean = false,
    val activeSessionCount: Int = 0,
    val primaryActiveSessionId: Int = 0,
    val spatializerStatus: String = "DOLBY READY",
    val savedProfiles: List<SavedLabProfile> = emptyList()
)

object DspStateRepository {
    private val _state = MutableStateFlow(DspUiState())
    val state: StateFlow<DspUiState> = _state.asStateFlow()

    private val _fftBars = MutableStateFlow(List(32) { 0f })
    val fftBars: StateFlow<List<Float>> = _fftBars.asStateFlow()

    private val dspExecutor = Executors.newSingleThreadExecutor()
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val pendingFlush = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var activeMorphTask: ScheduledFuture<*>? = null

    @Volatile
    private var activeSleepTask: ScheduledFuture<*>? = null

    @Volatile
    private var onApplyHardwareListener: (() -> Unit)? = null

    fun setOnApplyHardwareListener(listener: (() -> Unit)?) {
        onApplyHardwareListener = listener
    }

    fun updateFftBars(bars: List<Float>) {
        _fftBars.value = bars
    }

    fun clearFftBars() {
        _fftBars.value = List(32) { 0f }
    }

    fun computeEffectivePostEqBands(st: DspUiState): List<Float> {
        if (!st.isVoiceLockEnabled) return st.liveBands
        return st.liveBands.mapIndexed { idx, g ->
            val delta = when (idx) {
                4, 5, 6 -> AcousticSpec.VOICE_LOCK_MID_CUT_DB
                10, 11, 12, 13 -> AcousticSpec.VOICE_LOCK_VOCAL_UP_DB
                else -> 0f
            }
            (g + delta).coerceIn(-10f, 10f)
        }
    }

    fun computeSafePreGainDb(st: DspUiState): Float {
        val effBands = computeEffectivePostEqBands(st)
        val maxPostBoost = (effBands.maxOrNull() ?: 0f).coerceAtLeast(0f)
        val bedBoost = if (!st.isHeadphoneConnected && st.isBedPlacement) AcousticSpec.BED_AIR_LIFT_DB else 0f
        val maxBoost = maxPostBoost + bedBoost
        val basePre = when {
            st.activeCustomProfileName != null ->
                st.savedProfiles.firstOrNull { it.name == st.activeCustomProfileName }?.preampDb
                    ?: st.activePreset.preGainDb
            st.isHeadphoneConnected -> st.activeHeadphoneTarget.preGainDb
            else -> st.activePreset.preGainDb
        }
        return min(basePre, -(maxBoost + 1.5f))
    }

    private fun scheduleThrottledApplyAndSave(immediate: Boolean = false) {
        val delay = if (immediate) 0L else AcousticSpec.IPC_THROTTLE_MS
        if (!pendingFlush.compareAndSet(false, true)) return
        try {
            scheduler.schedule({
                pendingFlush.set(false)
                dspExecutor.execute {
                    persistSnapshot()
                    try {
                        onApplyHardwareListener?.invoke()
                    } catch (_: Throwable) {
                    }
                }
            }, delay, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
            pendingFlush.set(false)
        }
    }

    private fun persistSnapshot() {
        val ctx = appContext ?: return
        val st = _state.value
        try {
            val bandsArr = JSONArray().apply { st.liveBands.forEach { put(it.toDouble()) } }
            val mbcObj = JSONObject().apply {
                put("mbcActive", st.mbc.mbcActive)
                put("thresholdDb", st.mbc.thresholdDb.toDouble())
                put("b0", st.mbc.band0Ratio.toDouble())
                put("b1", st.mbc.band1Ratio.toDouble())
                put("b2", st.mbc.band2Ratio.toDouble())
                put("vLift", st.mbc.vocalLiftDb.toDouble())
                put("fLift", st.mbc.foleyLiftDb.toDouble())
                put("att", st.mbc.attackMs.toDouble())
                put("rel", st.mbc.releaseMs.toDouble())
                put("limC", st.mbc.limiterCeilingDb.toDouble())
                put("limA", st.mbc.limiterAttackMs.toDouble())
            }
            val profArr = JSONArray()
            st.savedProfiles.forEach { p ->
                val obj = JSONObject()
                obj.put("name", p.name)
                obj.put("preampDb", p.preampDb.toDouble())
                obj.put("bands", JSONArray().apply { p.bands20.forEach { put(it.toDouble()) } })
                obj.put("mbcActive", p.mbc.mbcActive)
                obj.put("thresholdDb", p.mbc.thresholdDb.toDouble())
                obj.put("b0", p.mbc.band0Ratio.toDouble())
                obj.put("b1", p.mbc.band1Ratio.toDouble())
                obj.put("b2", p.mbc.band2Ratio.toDouble())
                obj.put("vLift", p.mbc.vocalLiftDb.toDouble())
                obj.put("fLift", p.mbc.foleyLiftDb.toDouble())
                obj.put("limC", p.mbc.limiterCeilingDb.toDouble())
                profArr.put(obj)
            }

            ctx.getSharedPreferences(AcousticSpec.PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putBoolean(AcousticSpec.KEY_MASTER_ENABLED, st.isMasterEnabled)
                .putString(AcousticSpec.KEY_ACTIVE_PRESET, st.activePreset.name)
                .putString(AcousticSpec.KEY_HEADPHONE_TARGET, st.activeHeadphoneTarget.name)
                .putBoolean(AcousticSpec.KEY_BED_PLACEMENT, st.isBedPlacement)
                .putBoolean(AcousticSpec.KEY_VOICE_LOCK, st.isVoiceLockEnabled)
                .putBoolean(AcousticSpec.KEY_NEIGHBOR_SMOOTH, st.isNeighborSmoothEnabled)
                .putFloat(AcousticSpec.KEY_LR_BALANCE, st.lrBalanceDb)
                .putBoolean(AcousticSpec.KEY_AUTO_SWITCH, st.isAutoSwitchEnabled)
                .putString(AcousticSpec.KEY_BANDS_JSON, bandsArr.toString())
                .putString(AcousticSpec.KEY_MBC_OVERRIDES_JSON, mbcObj.toString())
                .putString(AcousticSpec.KEY_PROFILES_JSON, profArr.toString())
                .apply()
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (!initialized) {
            try {
                val prefs = appCtx.getSharedPreferences(AcousticSpec.PREFS_NAME, Context.MODE_PRIVATE)
                val enabled = prefs.getBoolean(AcousticSpec.KEY_MASTER_ENABLED, true)
                val presetName = prefs.getString(AcousticSpec.KEY_ACTIVE_PRESET, SoundPreset.SONG_CLEAR.name)
                val preset = SoundPreset.entries.firstOrNull { it.name == presetName } ?: SoundPreset.SONG_CLEAR
                val hpName = prefs.getString(AcousticSpec.KEY_HEADPHONE_TARGET, HeadphoneTarget.HARMAN_OE_2018.name)
                val hp = HeadphoneTarget.entries.firstOrNull { it.name == hpName } ?: HeadphoneTarget.HARMAN_OE_2018
                val bed = prefs.getBoolean(AcousticSpec.KEY_BED_PLACEMENT, false)
                val voiceLock = prefs.getBoolean(AcousticSpec.KEY_VOICE_LOCK, false)
                val smooth = prefs.getBoolean(AcousticSpec.KEY_NEIGHBOR_SMOOTH, true)
                val lrBal = prefs.getFloat(AcousticSpec.KEY_LR_BALANCE, 0f).coerceIn(-6f, 6f)
                val autoSw = prefs.getBoolean(AcousticSpec.KEY_AUTO_SWITCH, false)

                val bandsJson = prefs.getString(AcousticSpec.KEY_BANDS_JSON, null)
                val loadedBands = if (bandsJson != null) {
                    try {
                        val arr = JSONArray(bandsJson)
                        if (arr.length() == AcousticSpec.BAND_COUNT) {
                            List(AcousticSpec.BAND_COUNT) { idx -> arr.getDouble(idx).toFloat().coerceIn(-10f, 10f) }
                        } else preset.eqGains20.toList()
                    } catch (_: Throwable) {
                        preset.eqGains20.toList()
                    }
                } else preset.eqGains20.toList()

                val mbcJson = prefs.getString(AcousticSpec.KEY_MBC_OVERRIDES_JSON, null)
                val loadedMbc = if (mbcJson != null) {
                    try {
                        val o = JSONObject(mbcJson)
                        MbcConfigState(
                            mbcActive = o.optBoolean("mbcActive", preset.mbcDefaults.mbcActive),
                            thresholdDb = o.optDouble("thresholdDb", preset.mbcDefaults.thresholdDb.toDouble()).toFloat(),
                            band0Ratio = o.optDouble("b0", preset.mbcDefaults.band0Ratio.toDouble()).toFloat(),
                            band1Ratio = o.optDouble("b1", preset.mbcDefaults.band1Ratio.toDouble()).toFloat(),
                            band2Ratio = o.optDouble("b2", preset.mbcDefaults.band2Ratio.toDouble()).toFloat(),
                            vocalLiftDb = o.optDouble("vLift", preset.mbcDefaults.vocalLiftDb.toDouble()).toFloat(),
                            foleyLiftDb = o.optDouble("fLift", preset.mbcDefaults.foleyLiftDb.toDouble()).toFloat(),
                            attackMs = o.optDouble("att", preset.mbcDefaults.attackMs.toDouble()).toFloat(),
                            releaseMs = o.optDouble("rel", preset.mbcDefaults.releaseMs.toDouble()).toFloat(),
                            limiterCeilingDb = o.optDouble("limC", preset.mbcDefaults.limiterCeilingDb.toDouble()).toFloat(),
                            limiterAttackMs = o.optDouble("limA", preset.mbcDefaults.limiterAttackMs.toDouble()).toFloat()
                        )
                    } catch (_: Throwable) {
                        preset.mbcDefaults
                    }
                } else preset.mbcDefaults

                val profilesJson = prefs.getString(AcousticSpec.KEY_PROFILES_JSON, null)
                val loadedProfiles = parseProfilesJson(profilesJson)

                _state.update { base ->
                    val next = base.copy(
                        isMasterEnabled = enabled,
                        activePreset = preset,
                        activeHeadphoneTarget = hp,
                        liveBands = loadedBands,
                        mbc = loadedMbc,
                        isBedPlacement = bed,
                        isVoiceLockEnabled = voiceLock,
                        isNeighborSmoothEnabled = smooth,
                        lrBalanceDb = lrBal,
                        isAutoSwitchEnabled = autoSw,
                        savedProfiles = loadedProfiles
                    )
                    next.copy(effectivePreGainDb = computeSafePreGainDb(next))
                }
            } catch (_: Throwable) {
            }
            initialized = true
        }
        refreshEnvironmentFlags(appCtx)
    }

    private fun parseProfilesJson(raw: String?): List<SavedLabProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<SavedLabProfile>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val bArr = o.getJSONArray("bands")
                if (bArr.length() == AcousticSpec.BAND_COUNT) {
                    val bands = List(AcousticSpec.BAND_COUNT) { idx ->
                        bArr.getDouble(idx).toFloat().coerceIn(-10f, 10f)
                    }
                    list.add(
                        SavedLabProfile(
                            name = o.optString("name", "Profile ${i + 1}"),
                            preampDb = o.optDouble("preampDb", -3.5).toFloat(),
                            bands20 = bands,
                            mbc = MbcConfigState(
                                mbcActive = o.optBoolean("mbcActive", false),
                                thresholdDb = o.optDouble("thresholdDb", -22.0).toFloat(),
                                band0Ratio = o.optDouble("b0", 2.0).toFloat(),
                                band1Ratio = o.optDouble("b1", 2.0).toFloat(),
                                band2Ratio = o.optDouble("b2", 2.0).toFloat(),
                                vocalLiftDb = o.optDouble("vLift", 0.0).toFloat(),
                                foleyLiftDb = o.optDouble("fLift", 0.0).toFloat(),
                                limiterCeilingDb = o.optDouble("limC", -1.5).toFloat()
                            )
                        )
                    )
                }
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun exportCurrentProfileToJson(): String {
        val st = _state.value
        return JSONObject().apply {
            put("name", st.activeCustomProfileName ?: st.activePreset.title)
            put("preampDb", st.effectivePreGainDb.toDouble())
            put("bands", JSONArray().apply { st.liveBands.forEach { put(it.toDouble()) } })
            put("mbcActive", st.mbc.mbcActive)
            put("thresholdDb", st.mbc.thresholdDb.toDouble())
            put("b0", st.mbc.band0Ratio.toDouble())
            put("b1", st.mbc.band1Ratio.toDouble())
            put("b2", st.mbc.band2Ratio.toDouble())
            put("vLift", st.mbc.vocalLiftDb.toDouble())
            put("fLift", st.mbc.foleyLiftDb.toDouble())
            put("limC", st.mbc.limiterCeilingDb.toDouble())
        }.toString(2)
    }

    fun importProfileFromJson(context: Context, jsonText: String): Boolean {
        return try {
            val o = JSONObject(jsonText.trim())
            val bArr = o.getJSONArray("bands")
            if (bArr.length() != AcousticSpec.BAND_COUNT) return false
            val bands = List(AcousticSpec.BAND_COUNT) { i -> bArr.getDouble(i).toFloat().coerceIn(-10f, 10f) }
            val profile = SavedLabProfile(
                name = o.optString("name", "Imported JSON"),
                preampDb = o.optDouble("preampDb", -3.5).toFloat(),
                bands20 = bands,
                mbc = MbcConfigState(
                    mbcActive = o.optBoolean("mbcActive", false),
                    thresholdDb = o.optDouble("thresholdDb", -22.0).toFloat(),
                    band0Ratio = o.optDouble("b0", 2.0).toFloat(),
                    band1Ratio = o.optDouble("b1", 2.0).toFloat(),
                    band2Ratio = o.optDouble("b2", 2.0).toFloat(),
                    vocalLiftDb = o.optDouble("vLift", 0.0).toFloat(),
                    foleyLiftDb = o.optDouble("fLift", 0.0).toFloat(),
                    limiterCeilingDb = o.optDouble("limC", -1.5).toFloat()
                )
            )
            saveAndApplyProfile(context, profile)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun saveAndApplyProfile(context: Context, profile: SavedLabProfile) {
        appContext = context.applicationContext
        val updated = _state.value.savedProfiles
            .filterNot { it.name.equals(profile.name, ignoreCase = true) }
            .toMutableList()
            .apply {
                add(0, profile)
                while (size > 6) removeAt(lastIndex)
            }
        _state.update {
            val next = it.copy(
                savedProfiles = updated,
                activeCustomProfileName = profile.name,
                mbc = profile.mbc
            )
            next.copy(effectivePreGainDb = computeSafePreGainDb(next))
        }
        morphToTargetBands(profile.bands20)
        requestTileRefresh(context.applicationContext)
    }

    fun deleteProfile(context: Context, name: String) {
        appContext = context.applicationContext
        _state.update { st ->
            st.copy(
                savedProfiles = st.savedProfiles.filterNot { it.name == name },
                activeCustomProfileName = if (st.activeCustomProfileName == name) null else st.activeCustomProfileName
            )
        }
        scheduleThrottledApplyAndSave(immediate = true)
    }

    fun refreshEnvironmentFlags(context: Context) {
        val appCtx = context.applicationContext
        val dumpGranted = ContextCompat.checkSelfPermission(
            appCtx, Manifest.permission.DUMP
        ) == PackageManager.PERMISSION_GRANTED
        val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val headphones = audioManager?.let { detectExternalHeadphones(it) } ?: false
        val spatialLabel = audioManager?.let { detectSpatializerStatus(it) } ?: "DOLBY READY"
        val revLand = detectReverseLandscape(context)

        _state.update { current ->
            val next = current.copy(
                isDumpPermissionGranted = dumpGranted,
                isHeadphoneConnected = headphones,
                spatializerStatus = spatialLabel,
                isReverseLandscape = revLand
            )
            next.copy(effectivePreGainDb = computeSafePreGainDb(next))
        }
    }

    fun detectReverseLandscape(context: Context): Boolean {
        val rot = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try { context.display?.rotation } catch (_: Throwable) { null }
        } else null
        val finalRot = rot ?: try {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation
        } catch (_: Throwable) {
            Surface.ROTATION_0
        } ?: Surface.ROTATION_0
        return finalRot == Surface.ROTATION_270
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
                val sp = audioManager.spatializer
                when {
                    sp.isAvailable && sp.isEnabled -> "SPATIALIZER + DOLBY"
                    sp.isAvailable -> "DOLBY ATMOS READY"
                    else -> "ONE UI DOLBY READY"
                }
            } catch (_: Throwable) {
                "ONE UI DOLBY READY"
            }
        } else "ONE UI DOLBY READY"
    }

    // 250ms Silky Morphing (5 steps x 45ms on background executor) to prevent clicks/pops
    private fun morphToTargetBands(targetBands: List<Float>) {
        try {
            activeMorphTask?.cancel(false)
        } catch (_: Throwable) {
        }
        val startBands = _state.value.liveBands
        var step = 0
        activeMorphTask = scheduler.scheduleAtFixedRate({
            step++
            val fraction = (step.toFloat() / AcousticSpec.MORPH_STEPS).coerceIn(0f, 1f)
            val interpolated = List(AcousticSpec.BAND_COUNT) { idx ->
                val s = startBands.getOrElse(idx) { 0f }
                val e = targetBands.getOrElse(idx) { 0f }
                ((s + (e - s) * fraction) * 10f).roundToInt() / 10f
            }
            _state.update { cur ->
                val next = cur.copy(liveBands = interpolated)
                next.copy(effectivePreGainDb = computeSafePreGainDb(next))
            }
            dspExecutor.execute {
                try {
                    onApplyHardwareListener?.invoke()
                } catch (_: Throwable) {
                }
                if (step >= AcousticSpec.MORPH_STEPS) {
                    persistSnapshot()
                }
            }
            if (step >= AcousticSpec.MORPH_STEPS) {
                activeMorphTask?.cancel(false)
            }
        }, 0L, AcousticSpec.MORPH_STEP_MS, TimeUnit.MILLISECONDS)
    }

    fun selectPreset(context: Context, preset: SoundPreset, autoPkg: String? = null) {
        appContext = context.applicationContext
        _state.update { cur ->
            val next = cur.copy(
                activePreset = preset,
                activeCustomProfileName = null,
                mbc = preset.mbcDefaults,
                lastAutoSwitchedPkg = autoPkg ?: cur.lastAutoSwitchedPkg
            )
            next.copy(effectivePreGainDb = computeSafePreGainDb(next))
        }
        morphToTargetBands(preset.eqGains20.toList())
        requestTileRefresh(context.applicationContext)
    }

    fun selectHeadphoneTarget(context: Context, target: HeadphoneTarget) {
        appContext = context.applicationContext
        _state.update { cur ->
            val next = cur.copy(
                activeHeadphoneTarget = target,
                activeCustomProfileName = null
            )
            next.copy(effectivePreGainDb = computeSafePreGainDb(next))
        }
        morphToTargetBands(target.eqGains20.toList())
        requestTileRefresh(context.applicationContext)
    }

    fun setMasterEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        _state.update { it.copy(isMasterEnabled = enabled) }
        scheduleThrottledApplyAndSave(immediate = true)
        requestTileRefresh(context.applicationContext)
    }

    fun setAbFlatHeld(held: Boolean) {
        if (_state.value.isAbFlatHeld == held) return
        _state.update { it.copy(isAbFlatHeld = held) }
        scheduleThrottledApplyAndSave(immediate = true)
    }

    fun setBedPlacement(context: Context, bedOn: Boolean) {
        appContext = context.applicationContext
        _state.update { cur ->
            val next = cur.copy(isBedPlacement = bedOn)
            next.copy(effectivePreGainDb = computeSafePreGainDb(next))
        }
        scheduleThrottledApplyAndSave(immediate = true)
    }

    fun setVoiceLock(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        _state.update { cur ->
            val next = cur.copy(isVoiceLockEnabled = enabled)
            next.copy(effectivePreGainDb = computeSafePreGainDb(next))
        }
        scheduleThrottledApplyAndSave(immediate = true)
    }

    fun setNeighborSmooth(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        _state.update { it.copy(isNeighborSmoothEnabled = enabled) }
        scheduleThrottledApplyAndSave(immediate = false)
    }

    fun setLrBalance(context: Context, balanceDb: Float) {
        appContext = context.applicationContext
        val stepped = ((balanceDb.coerceIn(-6f, 6f)) * 2f).roundToInt() / 2f
        _state.update { it.copy(lrBalanceDb = stepped) }
        scheduleThrottledApplyAndSave(immediate = false)
    }

    fun setFftEnabled(enabled: Boolean) {
        _state.update { it.copy(isFftEnabled = enabled) }
        if (!enabled) clearFftBars()
    }

    fun setAutoSwitchEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        _state.update { it.copy(isAutoSwitchEnabled = enabled) }
        scheduleThrottledApplyAndSave(immediate = true)
    }

    fun updateMbc(context: Context, transform: (MbcConfigState) -> MbcConfigState) {
        appContext = context.applicationContext
        _state.update { cur -> cur.copy(mbc = transform(cur.mbc)) }
        scheduleThrottledApplyAndSave(immediate = false)
    }

    fun updateBandGain(context: Context, bandIndex: Int, rawGainDb: Float, applyNeighborSmooth: Boolean = false) {
        if (bandIndex !in 0 until AcousticSpec.BAND_COUNT) return
        appContext = context.applicationContext
        val clamped = ((rawGainDb.coerceIn(-10f, 10f)) * 2f).roundToInt() / 2f
        _state.update { cur ->
            val updated = cur.liveBands.toMutableList()
            val prevDelta = clamped - updated[bandIndex]
            updated[bandIndex] = clamped
            if (applyNeighborSmooth && cur.isNeighborSmoothEnabled) {
                if (bandIndex > 0) {
                    updated[bandIndex - 1] = (updated[bandIndex - 1] + prevDelta * 0.35f).coerceIn(-10f, 10f)
                }
                if (bandIndex < AcousticSpec.BAND_COUNT - 1) {
                    updated[bandIndex + 1] = (updated[bandIndex + 1] + prevDelta * 0.35f).coerceIn(-10f, 10f)
                }
            }
            val next = cur.copy(liveBands = updated)
            next.copy(effectivePreGainDb = computeSafePreGainDb(next))
        }
        scheduleThrottledApplyAndSave(immediate = false)
    }

    fun resetCurrentCurve(context: Context) {
        val cur = _state.value
        val custom = cur.savedProfiles.firstOrNull { it.name == cur.activeCustomProfileName }
        when {
            custom != null -> saveAndApplyProfile(context, custom)
            cur.isHeadphoneConnected -> selectHeadphoneTarget(context, cur.activeHeadphoneTarget)
            else -> selectPreset(context, cur.activePreset)
        }
    }

    // Horror Sleep Timer: smooth 60-second fade down to -35dB -> KEYCODE_MEDIA_PAUSE -> restore gain
    fun setSleepTimerMinutes(context: Context, minutes: Int) {
        appContext = context.applicationContext
        try {
            activeSleepTask?.cancel(false)
        } catch (_: Throwable) {
        }
        if (minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingSec = 0, sleepFadeDb = 0f) }
            scheduleThrottledApplyAndSave(immediate = true)
            return
        }

        val totalSec = minutes * 60
        _state.update { it.copy(sleepTimerRemainingSec = totalSec, sleepFadeDb = 0f) }

        activeSleepTask = scheduler.scheduleAtFixedRate({
            val curSec = _state.value.sleepTimerRemainingSec
            if (curSec <= 1) {
                activeSleepTask?.cancel(false)
                // Dispatch media pause cleanly
                try {
                    val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
                    am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
                } catch (_: Throwable) {
                }
                // Restore normal gain after pause
                _state.update { it.copy(sleepTimerRemainingSec = 0, sleepFadeDb = 0f) }
                dspExecutor.execute {
                    try {
                        onApplyHardwareListener?.invoke()
                    } catch (_: Throwable) {
                    }
                }
            } else {
                val nextSec = curSec - 1
                val fadeDb = if (nextSec <= 60) {
                    val progress = (60 - nextSec) / 60f
                    -35.0f * progress
                } else 0f
                _state.update { it.copy(sleepTimerRemainingSec = nextSec, sleepFadeDb = fadeDb) }
                if (fadeDb < 0f) {
                    dspExecutor.execute {
                        try {
                            onApplyHardwareListener?.invoke()
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
        }, 1L, 1L, TimeUnit.SECONDS)
    }

    fun updateHeadphoneRouting(isHeadphones: Boolean, spatialStatus: String) {
        _state.update { cur ->
            val changed = cur.isHeadphoneConnected != isHeadphones
            val nextBands = if (changed && cur.activeCustomProfileName == null) {
                if (isHeadphones) cur.activeHeadphoneTarget.eqGains20.toList()
                else cur.activePreset.eqGains20.toList()
            } else cur.liveBands
            val next = cur.copy(
                isHeadphoneConnected = isHeadphones,
                spatializerStatus = spatialStatus,
                liveBands = nextBands
            )
            next.copy(effectivePreGainDb = computeSafePreGainDb(next))
        }
    }

    fun updateSessionTelemetry(count: Int, primarySessionId: Int) {
        _state.update { it.copy(activeSessionCount = count, primaryActiveSessionId = primarySessionId) }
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
// 3. CRASH-SHIELDED 20-BAND DYNAMICSPROCESSING ENGINE (ZERO-MUTE MBC + L/R)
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
        DspStateRepository.updateSessionTelemetry(0, 0)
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
            if (!applyParametersToProcessor(existing.processor)) detachSession(sessionId)
            return
        }

        try {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                true,
                AcousticSpec.BAND_COUNT,
                true,
                AcousticSpec.MBC_CUTOFFS_HZ.size,
                true,
                AcousticSpec.BAND_COUNT,
                true
            ).build()

            val processor = DynamicsProcessing(0, sessionId, config)
            if (applyParametersToProcessor(processor)) {
                sessions[sessionId] = AttachedSession(sessionId, processor, fromDumpScanner)
                publishSessionTelemetry()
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
        publishSessionTelemetry()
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
        val dead = mutableListOf<Int>()
        for ((sessionId, attached) in sessions) {
            if (!applyParametersToProcessor(attached.processor)) dead.add(sessionId)
        }
        for (id in dead) detachSession(id)
    }

    private fun publishSessionTelemetry() {
        val primary = sessions.keys.firstOrNull { it > 0 } ?: 0
        DspStateRepository.updateSessionTelemetry(sessions.size, primary)
    }

    private fun applyParametersToProcessor(dp: DynamicsProcessing): Boolean {
        val st = DspStateRepository.state.value
        val dspActive = st.isMasterEnabled && !st.isAbFlatHeld

        val safePreGainDb = DspStateRepository.computeSafePreGainDb(st)
        val effBands = DspStateRepository.computeEffectivePostEqBands(st)

        // Reverse-landscape 180-deg auto-flip L/R Balance (pure attenuation, never clips)
        val effectiveBalance = if (st.isReverseLandscape) -st.lrBalanceDb else st.lrBalanceDb
        val leftGain = (safePreGainDb + st.sleepFadeDb - effectiveBalance.coerceAtLeast(0f))
        val rightGain = (safePreGainDb + st.sleepFadeDb + effectiveBalance.coerceAtMost(0f))

        return try {
            // 1. Exact Android SDK per-channel input gain signature: setInputGainbyChannel
            dp.setInputGainbyChannel(0, leftGain)
            dp.setInputGainbyChannel(1, rightGain)

            // 2. 20-Band Pre-EQ (Speaker Sub-Bass Shield + Bed/Pillow Flat Compensation)
            val preEq = DynamicsProcessing.Eq(true, true, AcousticSpec.BAND_COUNT)
            for (i in 0 until AcousticSpec.BAND_COUNT) {
                val gain = if (isExternalHeadphoneConnected) {
                    0.0f
                } else {
                    var g = when (i) {
                        0 -> AcousticSpec.SHIELD_BAND0_DB
                        1 -> AcousticSpec.SHIELD_BAND1_DB
                        2 -> AcousticSpec.SHIELD_BAND2_DB
                        else -> 0.0f
                    }
                    if (st.isBedPlacement) {
                        if (i in 6..8) g += AcousticSpec.BED_MUD_CUT_DB
                        if (i in 16..17) g += AcousticSpec.BED_AIR_LIFT_DB
                    }
                    g
                }
                preEq.setBand(i, DynamicsProcessing.EqBand(true, AcousticSpec.EQ_CUTOFFS_HZ[i], gain))
            }
            dp.setPreEqAllChannelsTo(preEq)

            // 3. CRITICAL AOSP MBC MUTE BUG FIX:
            //    Always pass enabled = true to Mbc and MbcBand!
            //    When bypassed, apply transparent 1:1 neutral parameters (ratio=1.0f, threshold=0.0f, postGain=0.0f).
            val mbcCfg = st.mbc
            val mbc = DynamicsProcessing.Mbc(true, true, AcousticSpec.MBC_CUTOFFS_HZ.size)
            val ratios = floatArrayOf(mbcCfg.band0Ratio, mbcCfg.band1Ratio, mbcCfg.band2Ratio)
            val postGains = floatArrayOf(0.0f, mbcCfg.vocalLiftDb, mbcCfg.foleyLiftDb)
            for (b in AcousticSpec.MBC_CUTOFFS_HZ.indices) {
                val band = if (mbcCfg.mbcActive) {
                    DynamicsProcessing.MbcBand(
                        true,
                        AcousticSpec.MBC_CUTOFFS_HZ[b],
                        mbcCfg.attackMs,
                        mbcCfg.releaseMs,
                        ratios[b].coerceAtLeast(1.0f),
                        mbcCfg.thresholdDb.coerceAtMost(0.0f),
                        AcousticSpec.MBC_SOFT_KNEE_DB,
                        -90.0f,
                        1.0f,
                        0.0f,
                        postGains[b]
                    )
                } else {
                    DynamicsProcessing.MbcBand(
                        true,
                        AcousticSpec.MBC_CUTOFFS_HZ[b],
                        mbcCfg.attackMs,
                        mbcCfg.releaseMs,
                        1.0f,
                        0.0f,
                        0.0f,
                        -90.0f,
                        1.0f,
                        0.0f,
                        0.0f
                    )
                }
                mbc.setBand(b, band)
            }
            dp.setMbcAllChannelsTo(mbc)

            // 4. 20-Band Contiguous Post-EQ
            val postEq = DynamicsProcessing.Eq(true, true, AcousticSpec.BAND_COUNT)
            for (i in 0 until AcousticSpec.BAND_COUNT) {
                val gain = effBands.getOrElse(i) { 0f }.coerceIn(-10f, 10f)
                postEq.setBand(i, DynamicsProcessing.EqBand(true, AcousticSpec.EQ_CUTOFFS_HZ[i], gain))
            }
            dp.setPostEqAllChannelsTo(postEq)

            // 5. Brickwall Protective Limiter
            val limiter = DynamicsProcessing.Limiter(
                true,
                true,
                AcousticSpec.LIMITER_LINK_GROUP,
                mbcCfg.limiterAttackMs,
                AcousticSpec.LIMITER_RELEASE_MS,
                AcousticSpec.LIMITER_RATIO,
                mbcCfg.limiterCeilingDb,
                AcousticSpec.LIMITER_POST_GAIN_DB
            )
            dp.setLimiterAllChannelsTo(limiter)

            dp.enabled = dspActive
            true
        } catch (_: Throwable) {
            false
        }
    }
}

// ============================================================================
// 4. FOREGROUND SERVICE, DUAL-TIER SESSION HUNTER & NOTIFICATION LISTENER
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
            } catch (_: Throwable) {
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

        DspStateRepository.setOnApplyHardwareListener {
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
        } catch (_: Throwable) {
        }

        try {
            audioManager.registerAudioPlaybackCallback(playbackCallback, null)
        } catch (_: Throwable) {
        }
        triggerSessionHunt()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DspStateRepository.refreshEnvironmentFlags(this)
        when (intent?.action) {
            ACTION_TOGGLE_MASTER -> {
                val next = !DspStateRepository.state.value.isMasterEnabled
                DspStateRepository.setMasterEnabled(this, next)
            }
            ACTION_NEXT_PRESET -> {
                DspStateRepository.selectPreset(this, DspStateRepository.state.value.activePreset.next())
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
        DspStateRepository.setOnApplyHardwareListener(null)
        try { unregisterReceiver(sessionBroadcastReceiver) } catch (_: Throwable) {}
        try { audioManager.unregisterAudioPlaybackCallback(playbackCallback) } catch (_: Throwable) {}
        try { dumpExecutor.shutdownNow() } catch (_: Throwable) {}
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
                    val discovered = scanAudioFlingerSessions()
                    dspManager.reconcileDumpSessions(discovered)
                    if (discovered.isEmpty()) dspManager.attachSession(0, fromDumpScanner = false)
                    updateNotification()
                }
            } catch (_: Throwable) {
            }
        } else {
            try {
                dumpExecutor.execute {
                    dspManager.attachSession(0, fromDumpScanner = false)
                    updateNotification()
                }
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
                    for (match in SESSION_REGEX.findAll(currentLine)) {
                        val id = match.groupValues.getOrNull(1)?.toIntOrNull()
                        if (id != null && id > 0) found.add(id)
                    }
                }
            }
            process.waitFor()
        } catch (_: Throwable) {
        } finally {
            try { process?.destroy() } catch (_: Throwable) {}
        }
        return found
    }

    private fun createNotificationChannel() {
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID, "QuadAtmos DSP Engine", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent 20-band audio DSP alongside One UI Dolby Atmos"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        } catch (_: Throwable) {
        }
    }

    private fun startForegroundSafe() {
        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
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
        } catch (_: Throwable) {
        }
    }

    private fun buildNotification(): Notification {
        val ui = DspStateRepository.state.value
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleIntent = PendingIntent.getService(
            this, 1, Intent(this, DspForegroundService::class.java).apply { action = ACTION_TOGGLE_MASTER },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nextIntent = PendingIntent.getService(
            this, 2, Intent(this, DspForegroundService::class.java).apply { action = ACTION_NEXT_PRESET },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val status = if (ui.isMasterEnabled) "ACTIVE" else "BYPASSED"
        val mode = ui.activeCustomProfileName
            ?: if (ui.isHeadphoneConnected) ui.activeHeadphoneTarget.title else ui.activePreset.title
        val sleepSuffix = if (ui.sleepTimerRemainingSec > 0) " • Sleep ${ui.sleepTimerRemainingSec / 60}m" else ""

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle("QuadAtmos v4.2 [$status]")
            .setContentText("$mode • ${ui.activeSessionCount} session(s)$sleepSuffix")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, if (ui.isMasterEnabled) "Bypass" else "Enable", toggleIntent)
            .addAction(0, "Next Preset", nextIntent)
            .build()
    }
}

// Optional NotificationListenerService for zero-lag App & Night-Window Auto-Switching
class QuadMediaAutoService : NotificationListenerService() {

    private var mediaSessionManager: MediaSessionManager? = null

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        evaluateAutoSwitch(controllers)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        DspStateRepository.init(this)
        try {
            mediaSessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            val comp = ComponentName(this, QuadMediaAutoService::class.java)
            mediaSessionManager?.addOnActiveSessionsChangedListener(sessionsChangedListener, comp)
            evaluateAutoSwitch(mediaSessionManager?.getActiveSessions(comp))
        } catch (_: Throwable) {
        }
    }

    override fun onListenerDisconnected() {
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Throwable) {
        }
        super.onListenerDisconnected()
    }

    private fun evaluateAutoSwitch(controllers: List<MediaController>?) {
        val st = DspStateRepository.state.value
        if (!st.isAutoSwitchEnabled || st.isHeadphoneConnected) return
        val pkg = controllers?.firstOrNull()?.packageName ?: return
        if (pkg == packageName) return

        val cal = Calendar.getInstance()
        val minutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val isNightWindow = minutesOfDay >= (22 * 60 + 30) || minutesOfDay <= (5 * 60 + 30)

        val lower = pkg.lowercase(Locale.US)
        val isStoryOrVideo = lower.contains("youtube") || lower.contains("pocket") ||
            lower.contains("kuku") || lower.contains("audible") || lower.contains("vlc") ||
            lower.contains("mxtech") || lower.contains("mirchi")
        val isMusic = lower.contains("spotify") || lower.contains("music") ||
            lower.contains("poweramp") || lower.contains("musicolet") || lower.contains("gaana") ||
            lower.contains("jiosaavn") || lower.contains("wynk")

        val desired = when {
            isStoryOrVideo && isNightWindow -> SoundPreset.NIGHT_HORROR_SUSPENSE
            isStoryOrVideo -> SoundPreset.SUNDAY_SUSPENSE
            isMusic -> SoundPreset.SONG_CLEAR
            else -> null
        }

        if (desired != null && desired != st.activePreset) {
            DspStateRepository.selectPreset(this, desired, autoPkg = pkg)
        }
    }
}

class QuadAtmosTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        DspStateRepository.init(this)
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        DspStateRepository.init(this)
        val next = !DspStateRepository.state.value.isMasterEnabled
        DspStateRepository.setMasterEnabled(this, next)
        if (next) DspForegroundService.start(this)
        syncTileUi()
    }

    private fun syncTileUi() {
        try {
            val tile = qsTile ?: return
            val ui = DspStateRepository.state.value
            tile.label = "QuadAtmos DSP"
            tile.subtitle = when {
                !ui.isMasterEnabled -> "Bypassed"
                ui.activeCustomProfileName != null -> ui.activeCustomProfileName
                ui.isHeadphoneConnected -> ui.activeHeadphoneTarget.title
                else -> ui.activePreset.title
            }
            tile.state = if (ui.isMasterEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.updateTile()
        } catch (_: Throwable) {
        }
    }
}

// ============================================================================
// 5. OPTIONAL 32-BAR NEON FFT VISUALIZER CONTROLLER (OFF BY DEFAULT)
// ============================================================================

class OptionalFftController {
    private var visualizer: Visualizer? = null

    fun start(sessionId: Int) {
        stop()
        try {
            val v = Visualizer(sessionId)
            val range = Visualizer.getCaptureSizeRange()
            v.captureSize = range[1].coerceAtMost(1024)
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
                    override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        if (fft == null || fft.size < 64) return
                        val bars = MutableList(32) { 0f }
                        val binCount = fft.size / 2
                        for (b in 0 until 32) {
                            val startIdx = ((b * b) * binCount / (32 * 32)).coerceIn(1, binCount - 1)
                            val endIdx = (((b + 1) * (b + 1)) * binCount / (32 * 32)).coerceIn(startIdx + 1, binCount)
                            var maxMag = 0f
                            for (k in startIdx until endIdx) {
                                val r = fft[2 * k].toFloat()
                                val im = fft[2 * k + 1].toFloat()
                                val mag = hypot(r.toDouble(), im.toDouble()).toFloat()
                                if (mag > maxMag) maxMag = mag
                            }
                            bars[b] = (ln(1.0 + maxMag.toDouble()).toFloat() / 5.2f).coerceIn(0f, 1f)
                        }
                        DspStateRepository.updateFftBars(bars)
                    }
                },
                Visualizer.getMaxCaptureRate() / 2,
                false,
                true
            )
            v.enabled = true
            visualizer = v
        } catch (_: Throwable) {
            DspStateRepository.clearFftBars()
        }
    }

    fun stop() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Throwable) {
        } finally {
            visualizer = null
            DspStateRepository.clearFftBars()
        }
    }
}

// ============================================================================
// 6. MAINACTIVITY & v4.2 ULTRA STUDIO 3-TAB JETPACK COMPOSE UI
// ============================================================================

class MainActivity : ComponentActivity() {

    private val fftController = OptionalFftController()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        DspForegroundService.start(this)
    }

    private val recordAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            DspStateRepository.setFftEnabled(true)
            fftController.start(DspStateRepository.state.value.primaryActiveSessionId)
        } else {
            DspStateRepository.setFftEnabled(false)
            Toast.makeText(this, "RECORD_AUDIO denied — Pure Dolby Path active", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DspStateRepository.init(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            DspForegroundService.start(this)
        }

        setContent {
            QuadAtmosStudioTheme {
                QuadAtmosV42Screen(
                    onRequestToggleFft = { wantOn ->
                        if (wantOn) {
                            if (ContextCompat.checkSelfPermission(
                                    this, Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                            ) {
                                DspStateRepository.setFftEnabled(true)
                                fftController.start(DspStateRepository.state.value.primaryActiveSessionId)
                            } else {
                                recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        } else {
                            DspStateRepository.setFftEnabled(false)
                            fftController.stop()
                        }
                    },
                    onStopFft = {
                        fftController.stop()
                        DspStateRepository.setFftEnabled(false)
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        DspStateRepository.refreshEnvironmentFlags(this)
    }

    override fun onStop() {
        fftController.stop()
        DspStateRepository.setFftEnabled(false)
        super.onStop()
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
private fun IconicEqEmblem(accentColor: Color, isEnabled: Boolean) {
    val active = if (isEnabled) accentColor else TextSecondary.copy(alpha = 0.45f)
    val bars = listOf(14.dp, 24.dp, 18.dp, 26.dp, 16.dp)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(active.copy(alpha = 0.22f), CardElevated)))
            .border(1.2.dp, active.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            bars.forEachIndexed { idx, h ->
                val tint = if (idx == 3 && isEnabled) NeonCrimson else active
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
                            .background(tint)
                    )
                }
            }
        }
    }
}

@Composable
private fun InteractiveEqSplineCanvas(
    bands: List<Float>,
    fftBars: List<Float>,
    isFftEnabled: Boolean,
    isHeadphones: Boolean,
    isBedPlacement: Boolean,
    isVoiceLock: Boolean,
    accentColor: Color,
    isBypassed: Boolean,
    onDrawBand: (Int, Float) -> Unit
) {
    val curveColor = if (isBypassed) TextSecondary.copy(alpha = 0.45f) else accentColor

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(145.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(BgDark)
            .border(1.dp, curveColor.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val idx = ((offset.x / w) * (AcousticSpec.BAND_COUNT - 1)).roundToInt()
                        .coerceIn(0, AcousticSpec.BAND_COUNT - 1)
                    val db = ((0.5f - (offset.y / h)) * 22f).coerceIn(-10f, 10f)
                    onDrawBand(idx, db)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val pos = change.position
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val idx = ((pos.x / w) * (AcousticSpec.BAND_COUNT - 1)).roundToInt()
                        .coerceIn(0, AcousticSpec.BAND_COUNT - 1)
                    val db = ((0.5f - (pos.y / h)) * 22f).coerceIn(-10f, 10f)
                    onDrawBand(idx, db)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val midY = h / 2f
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

            drawLine(Color(0xFF1F2B42), Offset(0f, h * 0.25f), Offset(w, h * 0.25f), 1f, pathEffect = dash)
            drawLine(Color(0xFF3A4B6E), Offset(0f, midY), Offset(w, midY), 1.5f)
            drawLine(Color(0xFF1F2B42), Offset(0f, h * 0.75f), Offset(w, h * 0.75f), 1f, pathEffect = dash)

            // Optional 32-Bar Neon FFT background spectrum (only when user toggled FFT ON)
            if (isFftEnabled) {
                val barW = (w / 32f) * 0.68f
                val step = w / 32f
                fftBars.forEachIndexed { idx, mag ->
                    val barH = (mag * h * 0.82f).coerceAtLeast(2f)
                    drawRoundRect(
                        color = curveColor.copy(alpha = 0.28f),
                        topLeft = Offset(idx * step + (step - barW) / 2f, h - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(3f, 3f)
                    )
                }
            }

            // Compute combined spline points
            val points = bands.mapIndexed { idx, g ->
                var eff = g
                if (isVoiceLock) {
                    if (idx in 4..6) eff += AcousticSpec.VOICE_LOCK_MID_CUT_DB
                    if (idx in 10..13) eff += AcousticSpec.VOICE_LOCK_VOCAL_UP_DB
                }
                if (!isHeadphones) {
                    if (idx == 0) eff += AcousticSpec.SHIELD_BAND0_DB
                    if (idx == 1) eff += AcousticSpec.SHIELD_BAND1_DB
                    if (idx == 2) eff += AcousticSpec.SHIELD_BAND2_DB
                    if (isBedPlacement) {
                        if (idx in 6..8) eff += AcousticSpec.BED_MUD_CUT_DB
                        if (idx in 16..17) eff += AcousticSpec.BED_AIR_LIFT_DB
                    }
                }
                val clamped = eff.coerceIn(-12f, 12f)
                val x = (idx.toFloat() / (AcousticSpec.BAND_COUNT - 1)) * w
                val y = midY - (clamped / 12f) * (h * 0.45f)
                Offset(x, y)
            }

            if (points.size >= 2) {
                val path = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 0 until points.size - 1) {
                        val p0 = points[i]
                        val p1 = points[i + 1]
                        val cx = (p0.x + p1.x) / 2f
                        cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                    }
                }
                val fill = Path().apply {
                    addPath(path)
                    lineTo(points.last().x, midY)
                    lineTo(points.first().x, midY)
                    close()
                }
                drawPath(
                    path = fill,
                    brush = Brush.verticalGradient(
                        listOf(curveColor.copy(alpha = 0.26f), curveColor.copy(alpha = 0.02f))
                    )
                )
                drawPath(
                    path = path,
                    color = curveColor,
                    style = Stroke(width = 3.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                points.forEach { pt ->
                    drawCircle(color = BgDark, radius = 4.2f, center = pt)
                    drawCircle(color = curveColor, radius = 2.8f, center = pt)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuadAtmosV42Screen(
    onRequestToggleFft: (Boolean) -> Unit,
    onStopFft: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ui by DspStateRepository.state.collectAsState()
    val fftBars by DspStateRepository.fftBars.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showAdbDialog by remember { mutableStateOf(false) }
    var showAutoEqDialog by remember { mutableStateOf(false) }
    var showSaveProfileDialog by remember { mutableStateOf(false) }
    var showJsonImportDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                onStopFft()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val accentColor by animateColorAsState(
        targetValue = when {
            ui.isAbFlatHeld -> NeonAmber
            ui.activePreset.isHorrorMode && ui.activeCustomProfileName == null -> NeonCrimson
            ui.activeCustomProfileName != null -> NeonViolet
            ui.isHeadphoneConnected -> NeonGreen
            else -> NeonCyan
        },
        label = "v42_accent"
    )

    Surface(modifier = Modifier.fillMaxSize(), color = BgDark) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // --- HEADER & TELEMETRY ---
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconicEqEmblem(accentColor, ui.isMasterEnabled && !ui.isAbFlatHeld)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "QUADATMOS DSP v4.2",
                                    color = accentColor,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.2.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "20-Band Ultra Studio • Tab A9+ Quad HAL",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = when {
                                    ui.isAbFlatHeld -> "A/B FLAT"
                                    ui.isMasterEnabled -> "DSP ON"
                                    else -> "BYPASS"
                                },
                                color = if (ui.isMasterEnabled) accentColor else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Switch(
                                checked = ui.isMasterEnabled,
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TelemetryPill(
                            label = String.format(Locale.US, "Pre-Gain %.1fdB", ui.effectivePreGainDb),
                            accent = accentColor
                        )
                        TelemetryPill(
                            label = String.format(Locale.US, "Whisper +%.1fdB", if (ui.mbc.mbcActive) ui.mbc.vocalLiftDb else 0f),
                            accent = NeonViolet
                        )
                        TelemetryPill(
                            label = String.format(Locale.US, "Ceiling %.1fdB", ui.mbc.limiterCeilingDb),
                            accent = NeonCrimson
                        )
                        TelemetryPill(
                            label = if (ui.isHeadphoneConnected) "Sub-Shield: OFF (HP)" else "Sub-Shield: ON",
                            accent = if (ui.isHeadphoneConnected) NeonGreen else NeonAmber
                        )
                        TelemetryPill(
                            label = "SESSIONS: ${ui.activeSessionCount}",
                            accent = if (ui.activeSessionCount > 0) NeonGreen else TextSecondary
                        )
                        TelemetryPill(
                            label = if (ui.isFftEnabled) "FFT: 32-BAR LIVE" else "FFT: OFF [Pure Dolby]",
                            accent = if (ui.isFftEnabled) NeonGreen else TextSecondary,
                            onClick = { onRequestToggleFft(!ui.isFftEnabled) }
                        )
                    }
                }
            }

            // --- 3 CLEAN STUDIO TABS ---
            val tabTitles = listOf("Studio EQ & Curve", "3-Band MBC & Lab", "Auto, Timer & Profiles")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabTitles.forEachIndexed { index, title ->
                    val active = selectedTab == index
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) accentColor.copy(alpha = 0.2f) else CardSurface)
                            .border(
                                1.2.dp,
                                if (active) accentColor else Color(0xFF232C42),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { selectedTab = index }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            color = if (active) accentColor else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // --- TAB CONTENT ---
            when (selectedTab) {
                0 -> StudioEqTab(
                    ui = ui,
                    fftBars = fftBars,
                    accentColor = accentColor,
                    onOpenAutoEq = { showAutoEqDialog = true }
                )
                1 -> MbcAndQuadLabTab(
                    ui = ui,
                    accentColor = accentColor,
                    onRequestToggleFft = onRequestToggleFft
                )
                else -> AutoTimerProfilesTab(
                    ui = ui,
                    accentColor = accentColor,
                    onOpenSaveProfile = { showSaveProfileDialog = true },
                    onOpenJsonImport = { showJsonImportDialog = true },
                    onOpenAutoEq = { showAutoEqDialog = true },
                    onOpenAdb = { showAdbDialog = true }
                )
            }
        }
    }

    if (showSaveProfileDialog) {
        SaveProfileDialog(
            onDismiss = { showSaveProfileDialog = false },
            onSave = { name ->
                DspStateRepository.saveAndApplyProfile(
                    context,
                    SavedLabProfile(name, ui.effectivePreGainDb, ui.liveBands, ui.mbc)
                )
                showSaveProfileDialog = false
                Toast.makeText(context, "Saved: $name", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showJsonImportDialog) {
        JsonImportDialog(
            onDismiss = { showJsonImportDialog = false },
            onImport = { json ->
                if (DspStateRepository.importProfileFromJson(context, json)) {
                    showJsonImportDialog = false
                    Toast.makeText(context, "JSON profile imported", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Invalid 20-band JSON profile", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showAutoEqDialog) {
        AutoEqImporterDialog(
            onDismiss = { showAutoEqDialog = false },
            onImport = { name, preamp, bands20 ->
                DspStateRepository.saveAndApplyProfile(
                    context,
                    SavedLabProfile(name, preamp, bands20, ui.mbc)
                )
                showAutoEqDialog = false
                Toast.makeText(context, "Imported AutoEq: $name", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showAdbDialog) {
        AdbDumpDialog(
            isGranted = ui.isDumpPermissionGranted,
            onDismiss = { showAdbDialog = false },
            onCopy = {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("QuadAtmos ADB", AcousticSpec.ADB_DUMP_COMMAND))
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudioEqTab(
    ui: DspUiState,
    fftBars: List<Float>,
    accentColor: Color,
    onOpenAutoEq: () -> Unit
) {
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Domain B Headphone Target Strip when headphones connected
        if (ui.isHeadphoneConnected) {
            Text(
                text = "HEADPHONE LAB TARGETS (SUB-BASS FLAT)",
                color = NeonGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(HeadphoneTarget.entries) { target ->
                    val sel = target == ui.activeHeadphoneTarget && ui.activeCustomProfileName == null
                    HeadphoneTargetCard(target, sel) {
                        DspStateRepository.selectHeadphoneTarget(context, target)
                    }
                }
            }
        }

        // 5 Speaker Master Presets (250ms Silky Morph)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(SoundPreset.entries) { preset ->
                val sel = preset == ui.activePreset && ui.activeCustomProfileName == null
                val cAccent = if (preset.isHorrorMode) NeonCrimson else NeonCyan
                PresetCard(preset, sel, cAccent) {
                    DspStateRepository.selectPreset(context, preset)
                }
            }
        }

        // Interactive Touch-to-Draw 90Hz Spline + Quick Studio Toggles
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "TOUCH-TO-DRAW 20-BAND SPLINE",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (ui.isAbFlatHeld) NeonAmber else CardElevated)
                                .border(
                                    1.dp,
                                    if (ui.isAbFlatHeld) NeonAmber else accentColor.copy(alpha = 0.7f),
                                    RoundedCornerShape(8.dp)
                                )
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            DspStateRepository.setAbFlatHeld(true)
                                            try {
                                                tryAwaitRelease()
                                            } finally {
                                                DspStateRepository.setAbFlatHeld(false)
                                            }
                                        }
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (ui.isAbFlatHeld) "FLAT REF" else "HOLD A/B FLAT",
                                color = if (ui.isAbFlatHeld) BgDark else accentColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        OutlinedButton(
                            onClick = { DspStateRepository.resetCurrentCurve(context) },
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = accentColor),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Reset", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                InteractiveEqSplineCanvas(
                    bands = ui.liveBands,
                    fftBars = fftBars,
                    isFftEnabled = ui.isFftEnabled,
                    isHeadphones = ui.isHeadphoneConnected,
                    isBedPlacement = ui.isBedPlacement,
                    isVoiceLock = ui.isVoiceLockEnabled,
                    accentColor = accentColor,
                    isBypassed = !ui.isMasterEnabled || ui.isAbFlatHeld,
                    onDrawBand = { idx, db ->
                        DspStateRepository.updateBandGain(context, idx, db, applyNeighborSmooth = true)
                    }
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelemetryPill(
                        label = if (ui.isBedPlacement) "Placement: BED / PILLOW" else "Placement: STAND / HAND",
                        accent = if (ui.isBedPlacement) NeonAmber else NeonCyan,
                        onClick = { DspStateRepository.setBedPlacement(context, !ui.isBedPlacement) }
                    )
                    TelemetryPill(
                        label = if (ui.isVoiceLockEnabled) "Voice Lock: ON" else "Voice Lock: OFF",
                        accent = if (ui.isVoiceLockEnabled) NeonGreen else TextSecondary,
                        onClick = { DspStateRepository.setVoiceLock(context, !ui.isVoiceLockEnabled) }
                    )
                    TelemetryPill(
                        label = if (ui.isNeighborSmoothEnabled) "Neighbor Smooth: ON" else "Neighbor Smooth: OFF",
                        accent = if (ui.isNeighborSmoothEnabled) NeonViolet else TextSecondary,
                        onClick = { DspStateRepository.setNeighborSmooth(context, !ui.isNeighborSmoothEnabled) }
                    )
                    TelemetryPill(
                        label = "Import AutoEq",
                        accent = NeonViolet,
                        onClick = onOpenAutoEq
                    )
                }

                // 20-Band Precision Rack (2 columns x 10 rows)
                for (row in 0 until 10) {
                    val left = row
                    val right = row + 10
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        EqBandSliderRow(
                            modifier = Modifier.weight(1f),
                            label = AcousticSpec.EQ_LABELS[left],
                            gainDb = ui.liveBands.getOrElse(left) { 0f },
                            accentColor = accentColor,
                            badge = when {
                                ui.isHeadphoneConnected -> null
                                left == 0 -> "-3.0"
                                left == 1 -> "-2.0"
                                left == 2 -> "-1.5"
                                ui.isBedPlacement && left in 6..8 -> "BED"
                                else -> null
                            },
                            onValueChange = { DspStateRepository.updateBandGain(context, left, it) }
                        )
                        EqBandSliderRow(
                            modifier = Modifier.weight(1f),
                            label = AcousticSpec.EQ_LABELS[right],
                            gainDb = ui.liveBands.getOrElse(right) { 0f },
                            accentColor = accentColor,
                            badge = when {
                                !ui.isHeadphoneConnected && ui.isBedPlacement && right in 16..17 -> "AIR"
                                ui.isVoiceLockEnabled && right in 10..13 -> "VOX"
                                else -> null
                            },
                            onValueChange = { DspStateRepository.updateBandGain(context, right, it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MbcAndQuadLabTab(
    ui: DspUiState,
    accentColor: Color,
    onRequestToggleFft: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val mbc = ui.mbc

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "3-BAND MBC & BRICKWALL LAB",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Zero-Mute AOSP Architecture (1:1 Transparent when OFF)",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = mbc.mbcActive,
                    onCheckedChange = { on ->
                        DspStateRepository.updateMbc(context) { it.copy(mbcActive = on) }
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = BgDark, checkedTrackColor = accentColor)
                )
            }

            LabParamSlider("MBC Threshold", mbc.thresholdDb, -40f..0f, "dB", accentColor) { v ->
                DspStateRepository.updateMbc(context) { it.copy(thresholdDb = v) }
            }
            LabParamSlider("Band 0 Bass Clamp (<200Hz)", mbc.band0Ratio, 1f..8f, ":1", NeonAmber) { v ->
                DspStateRepository.updateMbc(context) { it.copy(band0Ratio = v) }
            }
            LabParamSlider("Band 1 Vocal Ratio (200-4k)", mbc.band1Ratio, 1f..6f, ":1", accentColor) { v ->
                DspStateRepository.updateMbc(context) { it.copy(band1Ratio = v) }
            }
            LabParamSlider("Band 1 Whisper Lift", mbc.vocalLiftDb, 0f..5f, "dB", NeonGreen) { v ->
                DspStateRepository.updateMbc(context) { it.copy(vocalLiftDb = v) }
            }
            LabParamSlider("Band 2 Foley Ratio (4k-20k)", mbc.band2Ratio, 1f..6f, ":1", NeonViolet) { v ->
                DspStateRepository.updateMbc(context) { it.copy(band2Ratio = v) }
            }
            LabParamSlider("Band 2 Foley Air Lift", mbc.foleyLiftDb, 0f..4f, "dB", NeonViolet) { v ->
                DspStateRepository.updateMbc(context) { it.copy(foleyLiftDb = v) }
            }
            LabParamSlider("Brickwall Limiter Ceiling", mbc.limiterCeilingDb, -6f..-0.5f, "dB", NeonCrimson) { v ->
                DspStateRepository.updateMbc(context) { it.copy(limiterCeilingDb = v) }
            }

            // L/R Balance with 180-deg Reverse-Landscape Auto-Flip
            LabParamSlider(
                label = if (ui.isReverseLandscape) "L/R Balance [180° FLIPPED]" else "L/R Quad Balance",
                value = ui.lrBalanceDb,
                range = -6f..6f,
                unit = "dB",
                color = NeonCyan
            ) { v ->
                DspStateRepository.setLrBalance(context, v)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("32-Bar Neon FFT Visualizer", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "OFF by default to preserve One UI Pure Dolby Offload",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = ui.isFftEnabled,
                    onCheckedChange = onRequestToggleFft,
                    colors = SwitchDefaults.colors(checkedThumbColor = BgDark, checkedTrackColor = NeonGreen)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoTimerProfilesTab(
    ui: DspUiState,
    accentColor: Color,
    onOpenSaveProfile: () -> Unit,
    onOpenJsonImport: () -> Unit,
    onOpenAutoEq: () -> Unit,
    onOpenAdb: () -> Unit
) {
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Horror Sleep Timer Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            border = BorderStroke(1.dp, NeonCrimson.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("HORROR SLEEP TIMER (60s FADE TO -35dB)", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (ui.sleepTimerRemainingSec > 0) {
                        val m = ui.sleepTimerRemainingSec / 60
                        val s = ui.sleepTimerRemainingSec % 60
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", m, s),
                            color = NeonCrimson,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AcousticSpec.SLEEP_TIMER_OPTIONS_MIN.forEach { mins ->
                        val active = (mins == 0 && ui.sleepTimerRemainingSec == 0) ||
                            (mins > 0 && ui.sleepTimerRemainingSec in ((mins - 1) * 60 + 1)..(mins * 60))
                        TelemetryPill(
                            label = if (mins == 0) "OFF" else "${mins}m",
                            accent = if (active) NeonCrimson else TextSecondary,
                            onClick = { DspStateRepository.setSleepTimerMinutes(context, mins) }
                        )
                    }
                }
            }
        }

        // Auto-Switch & System Tools Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("App & Night Auto-Switch (22:30–05:30)", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Story/Video apps at night -> Night Horror; Music -> Song (Clear)",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = ui.isAutoSwitchEnabled,
                        onCheckedChange = { DspStateRepository.setAutoSwitchEnabled(context, it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = BgDark, checkedTrackColor = accentColor)
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelemetryPill("Grant Notification Listener", NeonCyan) {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Throwable) {
                        }
                    }
                    TelemetryPill("Fix One UI Background Sleep", NeonAmber) {
                        launchBatteryOptimizationFix(context)
                    }
                    TelemetryPill(
                        if (ui.isDumpPermissionGranted) "DUMP Hook: ACTIVE" else "Unlock YouTube ADB Hook",
                        if (ui.isDumpPermissionGranted) NeonGreen else NeonAmber,
                        onClick = onOpenAdb
                    )
                }
            }
        }

        // Profiles & JSON Export/Import Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            border = BorderStroke(1.dp, NeonViolet.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("PROFILES & CLIPBOARD JSON SHARE", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelemetryPill("+ Save Current Slot", NeonViolet, onClick = onOpenSaveProfile)
                    TelemetryPill("Copy JSON Profile", NeonCyan) {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("QuadAtmos Profile JSON", DspStateRepository.exportCurrentProfileToJson()))
                        Toast.makeText(context, "Profile JSON copied", Toast.LENGTH_SHORT).show()
                    }
                    TelemetryPill("Import JSON", NeonGreen, onClick = onOpenJsonImport)
                    TelemetryPill("Import AutoEq Text", NeonAmber, onClick = onOpenAutoEq)
                }

                if (ui.savedProfiles.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ui.savedProfiles.forEach { prof ->
                            val active = prof.name == ui.activeCustomProfileName
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) NeonViolet.copy(alpha = 0.22f) else CardElevated)
                                    .border(1.dp, if (active) NeonViolet else Color(0xFF28334A), RoundedCornerShape(10.dp))
                                    .clickable { DspStateRepository.saveAndApplyProfile(context, prof) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(prof.name, color = if (active) NeonViolet else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "×", color = TextSecondary, fontSize = 14.sp,
                                    modifier = Modifier.clickable { DspStateRepository.deleteProfile(context, prof.name) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unit: String,
    color: Color,
    onChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CardElevated)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(
                String.format(Locale.US, "%.1f %s", value, unit),
                color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = Color(0xFF28334A))
        )
    }
}

@Composable
private fun TelemetryPill(label: String, accent: Color, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(20.dp)
    val mod = Modifier
        .clip(shape)
        .background(accent.copy(alpha = 0.14f))
        .border(1.dp, accent.copy(alpha = 0.55f), shape)
        .let { m -> if (onClick != null) m.clickable(onClick = onClick) else m }
        .padding(horizontal = 10.dp, vertical = 5.dp)

    Row(modifier = mod, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(accent))
        Text(label, color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun HeadphoneTargetCard(target: HeadphoneTarget, isSelected: Boolean, onClick: () -> Unit) {
    val border = if (isSelected) NeonGreen else Color(0xFF232C42)
    Box(
        modifier = Modifier
            .width(210.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) NeonGreen.copy(alpha = 0.16f) else CardSurface)
            .border(if (isSelected) 1.5.dp else 1.dp, border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(target.title, color = if (isSelected) NeonGreen else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(target.subtitle, color = TextSecondary, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PresetCard(preset: SoundPreset, isSelected: Boolean, cardAccent: Color, onClick: () -> Unit) {
    val border = if (isSelected) cardAccent else Color(0xFF232C42)
    Box(
        modifier = Modifier
            .width(225.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) cardAccent.copy(alpha = 0.18f) else CardSurface)
            .border(if (isSelected) 1.5.dp else 1.dp, border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(preset.title, color = if (isSelected) cardAccent else TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(preset.referenceDna, color = NeonAmber, fontSize = 9.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
            Text(preset.subtitle, color = TextSecondary, fontSize = 10.sp, maxLines = 2, lineHeight = 13.sp)
            Text(preset.dolbyTip, color = cardAccent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun EqBandSliderRow(
    modifier: Modifier,
    label: String,
    gainDb: Float,
    accentColor: Color,
    badge: String?,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(CardElevated)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${label}Hz", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                if (badge != null) {
                    Text(
                        badge, color = BgDark, fontSize = 8.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(NeonAmber).padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            Text(
                String.format(Locale.US, "%+.1f", gainDb),
                color = if (gainDb > 0f) accentColor else TextSecondary,
                fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace
            )
        }
        Slider(
            value = gainDb.coerceIn(-10f, 10f),
            onValueChange = onValueChange,
            valueRange = -10f..10f,
            colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor, inactiveTrackColor = Color(0xFF28334A))
        )
    }
}

@Composable
private fun SaveProfileDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = CardSurface, titleContentColor = TextPrimary,
        title = { Text("Save 20-Band Profile", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                placeholder = { Text("e.g., Retro Bengali", fontSize = 12.sp) },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = NeonViolet, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
            )
        },
        confirmButton = {
            Button(onClick = { onSave(name.ifBlank { "Custom Lab" }) }, colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = BgDark)) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } }
    )
}

@Composable
private fun JsonImportDialog(onDismiss: () -> Unit, onImport: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = CardSurface, titleContentColor = TextPrimary,
        title = { Text("Import JSON Profile", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth().height(140.dp),
                placeholder = { Text("Paste exported QuadAtmos JSON...", fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = NeonGreen, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
            )
        },
        confirmButton = {
            Button(onClick = { onImport(text) }, colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = BgDark)) {
                Text("Import", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } }
    )
}

@Composable
private fun AutoEqImporterDialog(onDismiss: () -> Unit, onImport: (String, Float, List<Float>) -> Unit) {
    var name by remember { mutableStateOf("AutoEq 20-Band") }
    var text by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = CardSurface, titleContentColor = TextPrimary,
        title = { Text("Import AutoEq / Squiglink", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text("Profile Name", fontSize = 11.sp) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = NeonCyan, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                )
                OutlinedTextField(
                    value = text, onValueChange = { text = it; err = null },
                    modifier = Modifier.fillMaxWidth().height(130.dp),
                    placeholder = { Text("Paste FixedBandEQ, GraphicEQ, or 10/20 dB values", fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = NeonViolet, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                )
                if (err != null) Text(err ?: "", color = NeonCrimson, fontSize = 12.sp)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val res = AutoEq20Parser.parseTo20Bands(text)
                    if (res != null) onImport(name.ifBlank { "AutoEq" }, res.first, res.second)
                    else err = "Could not parse EQ bands."
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = BgDark)
            ) { Text("Import", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } }
    )
}

@Composable
private fun AdbDumpDialog(isGranted: Boolean, onDismiss: () -> Unit, onCopy: () -> Unit, onRecheck: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = CardSurface, titleContentColor = TextPrimary, textContentColor = TextSecondary,
        title = { Text(if (isGranted) "DUMP Hook Active" else "Unlock YouTube / Chrome Hook", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Run once via ADB or Shizuku shell:", fontSize = 12.sp)
                Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(BgDark).padding(10.dp)) {
                    Text(AcousticSpec.ADB_DUMP_COMMAND, color = NeonCyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        },
        confirmButton = {
            Button(onClick = onCopy, colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = BgDark)) {
                Text("Copy", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onRecheck) { Text("Re-Check", color = NeonGreen) }
                TextButton(onClick = onDismiss) { Text("Close", color = TextSecondary) }
            }
        }
    )
}

private fun launchBatteryOptimizationFix(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Throwable) {
        try {
            @Suppress("BatteryLife")
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (_: Throwable) {
        }
    }
}
