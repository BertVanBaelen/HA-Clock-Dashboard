package alarmclock.vanbaelen.dev.ui.screens

import alarmclock.vanbaelen.dev.App
import alarmclock.vanbaelen.dev.R
import alarmclock.vanbaelen.dev.core.Alarm
import alarmclock.vanbaelen.dev.core.Bedroom
import alarmclock.vanbaelen.dev.core.Checklist
import alarmclock.vanbaelen.dev.core.Draft
import alarmclock.vanbaelen.dev.core.Drafts
import alarmclock.vanbaelen.dev.core.HaState
import alarmclock.vanbaelen.dev.core.NightAlarm
import alarmclock.vanbaelen.dev.core.NightBrightness
import alarmclock.vanbaelen.dev.core.NightPlan
import alarmclock.vanbaelen.dev.core.NightWidget
import alarmclock.vanbaelen.dev.core.QuickAlarm
import alarmclock.vanbaelen.dev.core.Schedule
import alarmclock.vanbaelen.dev.core.Sunrise
import alarmclock.vanbaelen.dev.core.Timeline
import alarmclock.vanbaelen.dev.core.signedOffset
import alarmclock.vanbaelen.dev.data.AlarmSoundRow
import alarmclock.vanbaelen.dev.data.LocalSettings
import alarmclock.vanbaelen.dev.data.SaveResult
import alarmclock.vanbaelen.dev.data.ScriptRow
import alarmclock.vanbaelen.dev.data.problemOf
import alarmclock.vanbaelen.dev.ui.AlarmItem
import alarmclock.vanbaelen.dev.ui.AppIcons
import alarmclock.vanbaelen.dev.ui.Format
import alarmclock.vanbaelen.dev.ui.LocalAppColors
import alarmclock.vanbaelen.dev.ui.MainViewModel
import alarmclock.vanbaelen.dev.ui.NightBright
import alarmclock.vanbaelen.dev.ui.NightGlow
import alarmclock.vanbaelen.dev.ui.NightSelected
import alarmclock.vanbaelen.dev.ui.NightTokens
import alarmclock.vanbaelen.dev.ui.SuperdimGlow
import alarmclock.vanbaelen.dev.ui.SuperdimInk
import alarmclock.vanbaelen.dev.ui.tokens
import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.BatteryManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.min
import kotlin.random.Random

/** Night display state the ringing screen reads (same process). */
object NightDisplay {
    /** Alarm id and ring time whose sunrise the night display showed: the ringing screen then starts bright. */
    @Volatile
    var sunriseShown: Pair<String, Long>? = null

    /** When the checklist was put away ("Dim the screen"); it opens by itself again after 04:00. */
    val checklistClosedAt = MutableStateFlow<Long?>(null)
}

/** Resting clock, widgets open, choosing widgets, display settings, the checklist, or the quick alarm (docs/design.md, Night display). */
enum class NightMode { IDLE, WIDGETS, EDIT, DISPLAY, CHECKLIST, QUICK }

/**
 * A quick alarm that was saved, the repeating alarm skipped along with it and the still planned
 * quick alarms it replaced, with their sound choice (for the undo).
 */
class QuickSet(val alarmId: String, val skipped: String?, val replaced: List<Pair<Alarm, AlarmSoundRow?>>)

class NightViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    val mode = MutableStateFlow(NightMode.IDLE)
    /** A short message at the bottom of the screen, cleared after a moment. */
    val flash = MutableStateFlow<String?>(null)
    val scripts: StateFlow<List<ScriptRow>> = app.repository.scripts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val weather = app.night.weather
    val home = app.night.home
    val agenda = app.night.agenda
    val checklist = app.night.checklist
    val problem = app.night.problem

    /** A tap on the screen: open the widgets, hide them, or leave the widget choice. */
    fun tap() {
        mode.value = when (val m = mode.value) {
            NightMode.IDLE -> NightMode.WIDGETS
            NightMode.WIDGETS -> NightMode.IDLE
            NightMode.EDIT -> NightMode.WIDGETS
            NightMode.DISPLAY, NightMode.CHECKLIST, NightMode.QUICK -> m
        }
    }

    /** A swipe up shows the widgets, a swipe down hides them or puts the checklist away. */
    fun swipe(up: Boolean) {
        when {
            mode.value == NightMode.DISPLAY || mode.value == NightMode.QUICK -> Unit
            up -> mode.value = NightMode.WIDGETS
            mode.value == NightMode.CHECKLIST -> closeChecklist()
            else -> mode.value = NightMode.IDLE
        }
    }

    /** "Dim the screen": the resting clock, and the checklist stays away until after 04:00. */
    fun closeChecklist() {
        NightDisplay.checklistClosedAt.value = System.currentTimeMillis()
        mode.value = NightMode.IDLE
    }

    fun tick(uid: String, done: Boolean) {
        viewModelScope.launch { app.night.tick(uid, done)?.let { flash.value = Format.problem(app, it) } }
    }

    suspend fun refresh(date: LocalDate) = app.night.refresh(date, ZoneId.systemDefault())

    fun updateSettings(transform: (LocalSettings) -> LocalSettings) = app.prefs.updateSettings(transform)

    /** What "All lights off" turned off, while it can be undone. */
    val lightsOff = MutableStateFlow<List<String>?>(null)
    private var undoEnds: Job? = null

    fun setLamp(entityId: String, percent: Int) {
        viewModelScope.launch { app.night.setLamp(entityId, percent)?.let { flash.value = Format.problem(app, it) } }
    }

    fun setHeating(entityId: String, target: Double) {
        viewModelScope.launch { app.night.setHeating(entityId, target)?.let { flash.value = Format.problem(app, it) } }
    }

    /** A heating preset; a thermostat that is off is turned on first. */
    fun setHeatingPreset(heating: HaState, target: Double) {
        viewModelScope.launch {
            val problem = if (heating.state == "off") app.night.setHeatingMode(heating.entityId, Bedroom.onMode(heating)) else null
            (problem ?: app.night.setHeating(heating.entityId, target))?.let { flash.value = Format.problem(app, it) }
        }
    }

    /** The mode the thermostat was in before "Heating off", for the undo. */
    private var heatingWas: String? = null

    /** "Heating off", or back on in the mode it was in. */
    fun toggleHeatingOff(heating: HaState) {
        viewModelScope.launch {
            val problem = if (heating.state == "off") {
                app.night.setHeatingMode(heating.entityId, heatingWas ?: Bedroom.onMode(heating))
            } else {
                heatingWas = heating.state
                app.night.setHeatingMode(heating.entityId, "off")
            }
            problem?.let { flash.value = Format.problem(app, it) }
        }
    }

    /** What the quick alarm screen needs: the rings that are planned and the alarms they belong to. */
    val scheduled = app.engine.scheduled
    val alarms: StateFlow<Map<String, Alarm>> = app.repository.alarms
        .map { list -> list.associate { it.alarm.id to it.alarm } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /**
     * Saves the quick alarm: a one-time alarm with the actions of [draft] and this phone's sound,
     * vibration and sunrise. With [skip] (a repeating alarm's id) that alarm's next ring is skipped
     * too. Earlier quick alarms are removed once the new one is saved. Null when saving failed (the
     * reason is flashed).
     */
    suspend fun saveQuick(draft: Draft, sound: String?, vibrate: Boolean, sunrise: Boolean, skip: String?): QuickSet? {
        val id = saveWithSound(draft, sound, vibrate, if (sunrise) Sunrise.DEFAULT_MINUTES else 0, 100) ?: return null
        val skipped = skip?.let { alarmId -> alarms.value[alarmId] }?.takeIf { app.repository.setSkip(it, true) !is SaveResult.Failed }?.id
        // Read before deleting: what was still going to ring, and its sound choice.
        val planned = app.engine.scheduled.value.filterNot { it.snooze }.map { it.alarmId }.toSet()
        val local = app.repository.local.first()
        val replaced = QuickAlarm.earlier(app.repository.effectiveAlarms().map { it.alarm }, draft.label, id)
            .filter { app.repository.delete(it) !is SaveResult.Failed && it.id in planned }
            .map { it to local[it.id] }
        return QuickSet(id, skipped, replaced)
    }

    /** Saves [draft] with this phone's sound choice; the alarm's id, or null when saving failed. */
    private suspend fun saveWithSound(draft: Draft, sound: String?, vibrate: Boolean, sunrise: Int, bright: Int): String? {
        val id = when (val result = app.repository.save(draft)) {
            is SaveResult.Saved -> result.alarm.id
            is SaveResult.Queued -> result.alarmId
            is SaveResult.Failed -> {
                flash.value = Format.problem(app, result.problem, result.message)
                return null
            }
        }
        app.repository.setLocal(id, sound, vibrate, sunrise, bright)
        return id
    }

    /** Undo of [saveQuick]: the quick alarm is deleted, the skipped and replaced alarms ring again. */
    suspend fun undoQuick(set: QuickSet) {
        app.repository.effectiveAlarms().firstOrNull { it.alarm.id == set.alarmId }?.let { app.repository.delete(it.alarm) }
        set.skipped?.let { id -> app.repository.effectiveAlarms().firstOrNull { it.alarm.id == id }?.let { app.repository.setSkip(it.alarm, false) } }
        set.replaced.forEach { (alarm, local) ->
            saveWithSound(Drafts.copy(Drafts.fromAlarm(alarm)), local?.soundUri, local?.vibrate ?: true, local?.sunrise ?: 0, local?.sunriseBright ?: 100)
        }
    }

    /** All lights off, or its undo while the button offers it. */
    fun toggleAllOff(lamp: String?) {
        val undo = lightsOff.value
        undoEnds?.cancel()
        lightsOff.value = null
        viewModelScope.launch {
            if (undo != null) {
                app.night.turnOn(undo, lamp)?.let { flash.value = Format.problem(app, it) }
                return@launch
            }
            app.night.allLightsOff(lamp)
                .onSuccess { off ->
                    lightsOff.value = off
                    undoEnds = launch {
                        delay(UNDO_MS)
                        lightsOff.value = null
                    }
                }
                .onFailure { flash.value = Format.problem(app, problemOf(it)) }
        }
    }

    /** Do Not Disturb on (the phone's own priority rules, so alarms still ring) or off. */
    fun setDnd(on: Boolean) {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        flash.value = app.getString(if (on) R.string.night_dnd_set_on else R.string.night_dnd_set_off)
    }

    fun setSkip(alarm: Alarm, skip: Boolean) {
        viewModelScope.launch {
            val result = app.repository.setSkip(alarm, skip)
            flash.value = if (result is SaveResult.Failed) {
                Format.problem(app, result.problem, result.message)
            } else {
                app.getString(if (skip) R.string.skipped else R.string.skip_undone)
            }
        }
    }

    /** Alarm id to the time its "Skip next" skips, for enabled repeating alarms. */
    fun skippedTimes(items: List<AlarmItem>, zone: ZoneId, now: Instant): Map<String, Long> {
        val marks = app.engine.store.skips
        return items.mapNotNull { item ->
            val a = item.alarm
            if (!a.enabled || !a.skipNext || !a.repeating || !Schedule.isValidTime(a.time)) return@mapNotNull null
            val date = marks[a.id]?.takeIf { it.revision == a.revision }?.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: Schedule.skippedDate(a.time, a.days, true, zone, now)
                ?: return@mapNotNull null
            NightPlan.skippedAt(a.time, date, zone)?.let { a.id to it.toEpochMilli() }
        }.toMap()
    }

    private companion object {
        /** How long "All lights off" can be undone. */
        const val UNDO_MS = 6_000L
    }
}

/** The mockup's 844 × 390 landscape frame, scaled to the screen; sizes ignore the font scale so the layout holds. */
internal class NightFrame(val scale: Float, private val density: Density) {
    fun dp(v: Number): Dp = (v.toFloat() * scale).dp
    fun sp(v: Number): TextUnit = with(density) { (v.toFloat() * scale).dp.toSp() }
}

/** Text style with tabular figures at a frame size. */
internal fun nightText(f: NightFrame, size: Number, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFeatureSettings = "tnum", fontSize = f.sp(size), lineHeight = f.sp(size.toFloat() * 1.4f), fontWeight = weight)

/** Charge level from the battery broadcast; [fullAt] when the phone expects to be full. */
data class BatteryState(val percent: Int, val plugged: Boolean, val full: Boolean, val fullAt: Long?)

private fun mix(a: Float, b: Float, p: Float) = a + (b - a) * p

/**
 * Bedside clock (AFR-NGT-01, docs/design.md, Night display): black, dim and landscape, the screen
 * kept on, the clock shifting a little against burn-in. A tap or swipe up shows widgets. A sunrise
 * alarm brightens the screen before it rings. A ringing alarm takes over; when it is stopped
 * (not snoozed) the night display closes.
 */
@Composable
fun NightScreen(vm: MainViewModel, onExit: () -> Unit, onRinging: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    val night: NightViewModel = viewModel()
    val ringing by vm.ringing.collectAsState()
    val scheduled by vm.scheduled.collectAsState()
    val items by vm.items.collectAsState()
    val settings by vm.settings.collectAsState()
    val mode by night.mode.collectAsState()
    val flash by night.flash.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    var rang by remember { mutableStateOf<String?>(null) }
    val battery = rememberBattery()
    val dnd = rememberDnd()
    val checklist by night.checklist.collectAsState()
    val checklistClosedAt by NightDisplay.checklistClosedAt.collectAsState()
    // Off until tapped: a tap shows the clock for a few seconds (peek counts the taps).
    var peek by remember { mutableIntStateOf(0) }
    var peeking by remember { mutableStateOf(false) }
    var touchedAt by remember { mutableLongStateOf(0L) }
    val zone = ZoneId.systemDefault()

    DisposableEffect(Unit) {
        val window = activity?.window
        val previous = window?.attributes?.screenBrightness
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            // Recreated for another configuration change: the new screen sets everything again.
            if (activity?.isChangingConfigurations == true) return@onDispose
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.attributes = window?.attributes?.apply {
                screenBrightness = previous ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            bars?.show(WindowInsetsCompat.Type.systemBars())
            // Not the value from before: after a recreation that is our own landscape.
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            if ((context.applicationContext as App).engine.ringing.value == null) NightDisplay.sunriseShown = null
        }
    }
    LaunchedEffect(Unit) {
        var ticks = 0
        while (true) {
            now = System.currentTimeMillis()
            if (++ticks % 180 == 0) shift = Offset(Random.nextInt(-10, 11).toFloat(), Random.nextInt(-6, 7).toFloat())
            delay(1_000)
        }
    }
    LaunchedEffect(ringing) {
        val ring = ringing
        if (ring != null) {
            rang = ring.alarmId
            onRinging()
        } else if (rang != null) {
            // Stopped means getting up; snoozed means back to sleep.
            delay(1_000)
            if (vm.scheduled.value.none { it.snooze && it.alarmId == rang }) onExit() else rang = null
        }
    }
    LaunchedEffect(flash) {
        if (flash != null) {
            delay(1_800)
            night.flash.value = null
        }
    }
    LaunchedEffect(peek) {
        if (peek == 0) return@LaunchedEffect
        peeking = true
        delay(PEEK_MS)
        peeking = false
    }
    BackHandler {
        when (mode) {
            NightMode.EDIT, NightMode.QUICK -> night.mode.value = NightMode.WIDGETS
            NightMode.DISPLAY -> night.mode.value = NightMode.EDIT
            else -> onExit()
        }
    }

    // The sunrise before an alarm: colours and window brightness follow its progress.
    val sunrise = Sunrise.running(scheduled, now)
    SideEffect { if (sunrise != null) NightDisplay.sunriseShown = sunrise.first.alarmId to sunrise.first.ringAt }
    // Superdim and Off until tapped are for the resting clock; widgets and settings show at normal brightness.
    val resting = sunrise == null && mode == NightMode.IDLE
    val superdim = resting && settings.nightBrightness == NightBrightness.SUPERDIM
    val dark = resting && settings.screenOffUntilTap
    val brightness = sunrise?.let { Sunrise.brightness(it.second) } ?: if (superdim) Sunrise.SUPERDIM_BRIGHTNESS else Sunrise.NIGHT_BRIGHTNESS
    LaunchedEffect(brightness) {
        activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = brightness } }
    }
    val bg by animateColorAsState(sunrise?.let { Color(Sunrise.background(it.second)) } ?: NightTokens.bg, tween(1_000), label = "bg")
    val ink by animateColorAsState(sunrise?.let { Color(Sunrise.ink(it.second)) } ?: NightTokens.ink, tween(1_000), label = "ink")
    val palette = if (sunrise == null) NightTokens else NightTokens.copy(
        bg = bg, surface = bg, ink = ink, muted = ink.copy(alpha = 0.75f), line = ink.copy(alpha = 0.3f), soft = ink.copy(alpha = 0.1f),
    )
    val glow = if (sunrise == null) NightGlow else ink

    // The alarm the screen is about, and the day the widgets look ahead to.
    val skipped = remember(items, scheduled) { night.skippedTimes(items, zone, Instant.now()) }
    val upcoming = NightPlan.upcoming(scheduled, skipped, now)
    val nextNormal = scheduled.firstOrNull { !it.snooze && it.ringAt > now }
    val snoozed = scheduled.filter { it.snooze && it.ringAt > now }.minByOrNull { it.ringAt }
    val planItem = upcoming?.let { u -> items.firstOrNull { it.alarm.id == u.alarmId } }
    val target = NightPlan.targetDate(nextNormal?.ringAt, ZonedDateTime.now(zone))
    val sources = listOf(
        settings.nightWidgets, settings.weatherEntity, settings.calendarEntities,
        settings.roomTemperatureEntity, settings.nightLightEntity, settings.heatingEntity, settings.homeEntities,
        settings.checklistEntity, settings.checklistActions, settings.checklistShow, settings.checklistSync,
    )
    LaunchedEffect(target, sources) {
        while (true) {
            night.refresh(target)
            delay(15 * 60_000L)
        }
    }

    // The checklist takes the place of the resting clock in the night window until all is ticked.
    val list = checklist
    val checklistOpens = sunrise == null && list != null && run {
        val start = runCatching { LocalTime.parse(settings.checklistFrom) }.getOrNull()
        val end = runCatching { LocalTime.parse(settings.nightEnd) }.getOrNull()
        start != null && end != null &&
            Checklist.opens(Instant.ofEpochMilli(now).atZone(zone), start, end, list.open, checklistClosedAt)
    }
    LaunchedEffect(checklistOpens, mode, list == null) {
        when {
            mode == NightMode.IDLE && checklistOpens -> night.mode.value = NightMode.CHECKLIST
            mode == NightMode.CHECKLIST && list == null -> night.mode.value = NightMode.IDLE
        }
    }
    // With Superdim the widgets show at normal brightness for a moment, then hide again.
    LaunchedEffect(mode, touchedAt, settings.nightBrightness) {
        if (mode == NightMode.WIDGETS && settings.nightBrightness == NightBrightness.SUPERDIM) {
            delay(SUPERDIM_WIDGETS_MS)
            night.mode.value = NightMode.IDLE
        }
    }
    val onTap by rememberUpdatedState {
        if (dark && !peeking) peek++ else night.tap()
    }
    val alarmLine = when {
        snoozed != null && (upcoming == null || snoozed.ringAt <= upcoming.ringAt) ->
            stringResource(R.string.snoozed_until, Format.time(context, snoozed.ringAt))
        upcoming == null -> stringResource(R.string.no_next_alarm)
        upcoming.skipped -> nextNormal?.let { stringResource(R.string.night_skipped_next, Format.ring(context, it.ringAt, now)) }
            ?: stringResource(R.string.night_skipped_none)
        else -> stringResource(R.string.night_alarm_line, Format.ring(context, upcoming.ringAt, now), Format.until(context, upcoming.ringAt, now))
    }
    val batteryLine = if (battery.plugged) stringResource(R.string.night_charging, battery.percent) else stringResource(R.string.night_battery, battery.percent)
    // The tiny sign while the screen is off: the next time anything rings.
    val signTime = listOfNotNull(snoozed, nextNormal).minByOrNull { it.ringAt }?.let { Format.time(context, it.ringAt) }

    CompositionLocalProvider(LocalAppColors provides palette) {
        Box(
            Modifier
                .fillMaxSize()
                .background(palette.bg)
                // Any touch, also on a widget, keeps the Superdim widgets up a while longer.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) touchedAt = System.currentTimeMillis()
                        }
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }
                .pointerInput(Unit) {
                    var dy = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dy = 0f },
                        onDragEnd = {
                            val limit = 70.dp.toPx()
                            if (dy < -limit) night.swipe(up = true) else if (dy > limit) night.swipe(up = false)
                        },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            dy += amount
                        },
                    )
                }
                .windowInsetsPadding(WindowInsets.displayCutout),
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val f = NightFrame(min(maxWidth / 844.dp, maxHeight / 390.dp), LocalDensity.current)
                val dim = when {
                    sunrise != null -> 1f
                    superdim -> 0.75f
                    settings.nightBrightness == NightBrightness.DIM -> 0.45f
                    else -> 0.9f
                }
                val contentAlpha by animateFloatAsState(dim, tween(250), label = "dim")
                Box(Modifier.size(f.dp(844), f.dp(390)).graphicsLayer { alpha = contentAlpha }) {
                    NightContent(
                        f = f,
                        night = night,
                        mode = mode,
                        settings = settings,
                        now = now,
                        zone = zone,
                        shift = shift,
                        glow = glow,
                        alarmLine = alarmLine,
                        batteryLine = batteryLine,
                        battery = battery,
                        dnd = dnd,
                        upcoming = upcoming,
                        planItem = planItem,
                        target = target,
                        flash = flash,
                        superdim = superdim,
                        dark = dark,
                        peek = peek,
                        peeking = peeking,
                        signTime = signTime,
                        onSettings = onSettings,
                    )
                }
            }
        }
    }
}

/** How long a tap shows the clock while the screen is off until tapped. */
private const val PEEK_MS = 5_000L

/** How long the widgets stay up untouched with Superdim. */
private const val SUPERDIM_WIDGETS_MS = 30_000L

@Composable
private fun NightContent(
    f: NightFrame,
    night: NightViewModel,
    mode: NightMode,
    settings: LocalSettings,
    now: Long,
    zone: ZoneId,
    shift: Offset,
    glow: Color,
    alarmLine: String,
    batteryLine: String,
    battery: BatteryState,
    dnd: DndState,
    upcoming: NightAlarm?,
    planItem: AlarmItem?,
    target: LocalDate,
    flash: String?,
    superdim: Boolean,
    dark: Boolean,
    peek: Int,
    peeking: Boolean,
    signTime: String?,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val t = tokens
    val idle = mode == NightMode.IDLE
    val widgets = mode == NightMode.WIDGETS || mode == NightMode.EDIT
    val w by animateFloatAsState(if (idle) 0f else 1f, tween(600, easing = EaseSoft), label = "clock")
    val idleA by animateFloatAsState(if (idle) 1f else 0f, tween(300), label = "idle")
    // Off until tapped: the resting clock fades in on a tap and slowly out again.
    val restA by animateFloatAsState(if (!dark || peeking) 1f else 0f, tween(if (!dark || peeking) 400 else 1_400), label = "rest")
    val clockA by animateFloatAsState(if (mode == NightMode.DISPLAY || mode == NightMode.QUICK) 0f else 1f, tween(300), label = "clockShown")
    val sideA by animateFloatAsState(if (widgets) 1f else 0f, tween(350, delayMillis = if (widgets) 200 else 0), label = "side")
    val cardsA by animateFloatAsState(if (mode == NightMode.WIDGETS) 1f else 0f, tween(350, delayMillis = if (mode == NightMode.WIDGETS) 150 else 0), label = "cards")
    val editA by animateFloatAsState(if (mode == NightMode.EDIT) 1f else 0f, tween(300), label = "edit")
    val displayA by animateFloatAsState(if (mode == NightMode.DISPLAY) 1f else 0f, tween(300), label = "display")
    val listA by animateFloatAsState(if (mode == NightMode.CHECKLIST) 1f else 0f, tween(350, delayMillis = if (mode == NightMode.CHECKLIST) 150 else 0), label = "list")
    var clockSize by remember { mutableStateOf(IntSize.Zero) }
    val shiftX = f.dp(shift.x)
    val shiftY = f.dp(shift.y)
    // Resting layout: the clock, the alarm line and the action line, centred together.
    val clockFrame = settings.clockSize.frame
    val clockTop = (390 - (clockFrame + 120)) / 2
    val lineY = clockTop + clockFrame + 20
    val restingInk = if (superdim) SuperdimInk else t.muted

    Box(Modifier.fillMaxSize()) {
        // The clock: big and centred while resting, small at the top left otherwise.
        Text(
            Format.clock(context, Instant.ofEpochMilli(now).atZone(zone).toLocalTime()),
            style = nightText(f, clockFrame, if (superdim) FontWeight.Thin else FontWeight.ExtraLight).copy(letterSpacing = (-0.045).em, lineHeight = f.sp(clockFrame)),
            color = if (superdim) SuperdimGlow else glow,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .onSizeChanged { clockSize = it }
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    val idleX = (f.dp(844).toPx() - clockSize.width) / 2f + shiftX.toPx()
                    val idleY = f.dp(clockTop).toPx() + shiftY.toPx()
                    translationX = mix(idleX, f.dp(32).toPx(), w)
                    translationY = mix(idleY, f.dp(30).toPx(), w)
                    scaleX = mix(1f, SMALL_CLOCK / clockFrame, w)
                    scaleY = scaleX
                    alpha = clockA * mix(restA, 1f, w)
                },
        )

        // Resting: next alarm, its actions on a line, and the hint (none of it with Superdim).
        Row(
            Modifier
                .fillMaxWidth()
                .offset(x = shiftX, y = f.dp(lineY) + shiftY)
                .graphicsLayer { alpha = idleA * restA },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.bell, null, tint = restingInk, modifier = Modifier.size(f.dp(16)))
            Spacer(Modifier.width(f.dp(8)))
            Text(alarmLine, style = nightText(f, 16), color = restingInk)
        }
        planItem?.let { item ->
            val offsets = item.alarm.actions.filter { it.enabled }.mapNotNull { it.signedOffset }
            if (offsets.isNotEmpty() && upcoming != null && !superdim) {
                NightTimeline(
                    f, offsets, upcoming.ringAt,
                    Modifier.offset(x = f.dp(222) + shiftX, y = f.dp(lineY + 56) + shiftY).graphicsLayer { alpha = idleA * restA * if (upcoming.skipped) 0.3f else 1f },
                )
            }
        }
        if (!superdim && !dark) {
            Text(
                stringResource(R.string.night_hint),
                style = nightText(f, 12),
                color = t.muted,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = -f.dp(24), y = f.dp(20)).graphicsLayer { alpha = 0.75f * idleA },
            )
        }

        // Screen off until tapped: only the alarm sign stays lit; a tap shows the clock with a bar running out.
        if (dark && signTime != null) {
            AlarmSign(
                f,
                signTime,
                color = if (superdim) SuperdimInk else DarkSign,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = -f.dp(22), y = -f.dp(18)).graphicsLayer { alpha = idleA * (1f - restA) },
            )
        }
        if (dark && peeking) {
            val bar = remember(peek) { Animatable(1f) }
            LaunchedEffect(peek) { bar.animateTo(0f, tween(PEEK_MS.toInt(), easing = LinearEasing)) }
            Box(
                Modifier
                    .offset(x = f.dp(322), y = f.dp(344))
                    .size(f.dp(200), f.dp(2))
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        scaleX = bar.value
                        alpha = idleA
                    }
                    .clip(RoundedCornerShape(f.dp(1)))
                    .background(t.line),
            )
        }

        // With the widgets: alarm and battery under the small clock, Do Not Disturb, the brightness, and the buttons.
        Column(
            Modifier.offset(x = f.dp(32), y = f.dp(112)).width(f.dp(230)).graphicsLayer { alpha = sideA },
            verticalArrangement = Arrangement.spacedBy(f.dp(8)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(f.dp(8))) {
                Icon(AppIcons.bell, null, tint = t.ink, modifier = Modifier.size(f.dp(15)))
                Text(alarmLine, style = nightText(f, 14), color = t.ink)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(f.dp(8))) {
                Icon(AppIcons.bolt, null, tint = t.muted, modifier = Modifier.size(f.dp(15)))
                Text(batteryLine, style = nightText(f, 13), color = t.muted)
            }
        }
        // With the checklist: the alarm and when the list shows.
        Column(
            Modifier.offset(x = f.dp(32), y = f.dp(112)).width(f.dp(220)).graphicsLayer { alpha = listA },
            verticalArrangement = Arrangement.spacedBy(f.dp(8)),
        ) {
            Text(alarmLine, style = nightText(f, 14), color = t.ink)
            Text(checklistIntro(settings.checklistFrom), style = nightText(f, 13).copy(lineHeight = f.sp(19.5f)), color = t.muted)
        }
        if (widgets) {
            QuickAlarmButton(f, Modifier.offset(x = f.dp(24), y = f.dp(176)).graphicsLayer { alpha = sideA }) { night.mode.value = NightMode.QUICK }
            // Resolved while composing, so they follow a configuration change (lint).
            val dndAccess = stringResource(R.string.night_dnd_access)
            val superdimFlash = stringResource(R.string.night_superdim_flash)
            NightPill(
                f,
                stringResource(if (dnd.on) R.string.night_dnd_on else R.string.night_dnd),
                icon = if (dnd.on) AppIcons.bellOff else AppIcons.bell,
                outlined = true,
                fill = if (dnd.on) t.soft else Color.Transparent,
                description = stringResource(R.string.night_dnd_hint),
                modifier = Modifier.offset(x = f.dp(24), y = f.dp(264)).graphicsLayer { alpha = sideA },
            ) {
                if (dnd.allowed) {
                    night.setDnd(!dnd.on)
                } else {
                    // Android only lets an app change Do Not Disturb after the user allows it once.
                    night.flash.value = dndAccess
                    runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                }
            }
            val level = settings.nightBrightness
            NightPill(
                f,
                brightnessName(level),
                icon = if (level == NightBrightness.NORMAL) AppIcons.eye else AppIcons.eyeClosed,
                outlined = true,
                fill = if (level != NightBrightness.NORMAL) t.soft else Color.Transparent,
                description = stringResource(R.string.night_brightness_hint),
                modifier = Modifier.offset(x = f.dp(24), y = f.dp(318)).graphicsLayer { alpha = sideA },
            ) {
                val next = level.next()
                night.updateSettings { it.copy(nightBrightness = next) }
                if (next == NightBrightness.SUPERDIM) night.flash.value = superdimFlash
            }
        }
        if (!idle && mode != NightMode.CHECKLIST && mode != NightMode.QUICK) {
            Row(
                Modifier.align(Alignment.TopEnd).offset(x = -f.dp(16), y = f.dp(10)),
                horizontalArrangement = Arrangement.spacedBy(f.dp(6)),
            ) {
                when (mode) {
                    NightMode.WIDGETS -> {
                        if (settings.checklistEntity != null && settings.checklistShow) {
                            NightPill(f, stringResource(R.string.checklist_title), icon = AppIcons.checklist, muted = true) { night.mode.value = NightMode.CHECKLIST }
                        }
                        NightPill(f, stringResource(R.string.night_edit_widgets), muted = true) { night.mode.value = NightMode.EDIT }
                        NightPill(f, stringResource(R.string.night_hide), icon = AppIcons.moon, outlined = true) { night.mode.value = NightMode.IDLE }
                    }
                    NightMode.EDIT -> {
                        NightPill(f, stringResource(R.string.night_display_settings), muted = true) { night.mode.value = NightMode.DISPLAY }
                        NightPill(f, stringResource(R.string.done), fill = t.accent, textColor = t.onAccent) { night.mode.value = NightMode.WIDGETS }
                    }
                    else -> NightPill(f, stringResource(R.string.done), fill = t.accent, textColor = t.onAccent) { night.mode.value = NightMode.EDIT }
                }
            }
        }
        if (mode == NightMode.WIDGETS || cardsA > 0f) {
            NightWidgets(
                f = f,
                night = night,
                settings = settings,
                battery = battery,
                upcoming = upcoming,
                planItem = planItem,
                target = target,
                zone = zone,
                onSettings = onSettings,
                modifier = Modifier
                    .offset(x = f.dp(280), y = f.dp(66))
                    .graphicsLayer {
                        alpha = cardsA
                        translationY = (1f - cardsA) * f.dp(16).toPx()
                    },
            )
        }
        if (mode == NightMode.EDIT || editA > 0f) {
            WidgetChoice(
                f = f,
                night = night,
                settings = settings,
                onSettings = onSettings,
                modifier = Modifier.offset(x = f.dp(280), y = f.dp(66)).graphicsLayer { alpha = editA },
            )
        }
        if (mode == NightMode.DISPLAY || displayA > 0f) {
            DisplaySettings(
                f = f,
                night = night,
                settings = settings,
                clock = Format.clock(context, Instant.ofEpochMilli(now).atZone(zone).toLocalTime()),
                alarm = upcoming?.takeIf { !it.skipped }?.let { Format.time(context, it.ringAt) },
                modifier = Modifier.graphicsLayer { alpha = displayA },
            )
        }
        if (mode == NightMode.CHECKLIST || listA > 0f) {
            val checklist by night.checklist.collectAsState()
            val problem by night.problem.collectAsState()
            ChecklistPanel(
                f = f,
                night = night,
                info = checklist,
                waiting = problem?.let { Format.problem(context, it) } ?: stringResource(R.string.loading),
                modifier = Modifier
                    .offset(x = f.dp(280), y = f.dp(20))
                    .graphicsLayer {
                        alpha = listA
                        translationY = (1f - listA) * f.dp(16).toPx()
                    },
            )
        }
        if (mode == NightMode.QUICK) {
            QuickAlarmPanel(f, night, settings, now, zone) { toClock -> night.mode.value = if (toClock) NightMode.IDLE else NightMode.WIDGETS }
        }
        Text(
            flash ?: "",
            style = nightText(f, 14),
            color = t.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().offset(y = f.dp(356)).graphicsLayer { alpha = if (flash != null) 1f else 0f },
        )
    }
}

/** "Quick alarm" under the small clock: a one-time alarm in two steps. */
@Composable
private fun QuickAlarmButton(f: NightFrame, modifier: Modifier, onClick: () -> Unit) {
    val t = tokens
    val shape = RoundedCornerShape(f.dp(36))
    Row(
        modifier
            .width(f.dp(212))
            .heightIn(min = maxOf(48.dp, f.dp(72)))
            .clip(shape)
            .border(1.dp, t.accent, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = f.dp(10), end = f.dp(14), top = f.dp(10), bottom = f.dp(10)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(f.dp(12)),
    ) {
        Box(Modifier.size(f.dp(50)).clip(CircleShape).background(NightSelected), contentAlignment = Alignment.Center) {
            Icon(AppIcons.plus, null, tint = t.accent, modifier = Modifier.size(f.dp(24)))
        }
        Column {
            Text(stringResource(R.string.quick_alarm), style = nightText(f, 16, FontWeight.SemiBold), color = NightBright)
            Text(stringResource(R.string.quick_alarm_sub), style = nightText(f, 12), color = t.muted)
        }
    }
}

/** The clock's size at the top left (with the widgets or the checklist), in frame units. */
private const val SMALL_CLOCK = 77.5f

/** The alarm sign while the screen is off until tapped. */
private val DarkSign = Color(0xFF6E4A2A)

/** The next alarm's actions as dots on a 400 wide line, with the first action, the alarm and the last action labelled. */
@Composable
private fun NightTimeline(f: NightFrame, offsets: List<Int>, ringAt: Long, modifier: Modifier) {
    val context = LocalContext.current
    val t = tokens
    val range = Timeline.range(offsets)
    Box(modifier.size(f.dp(400), f.dp(44))) {
        Canvas(Modifier.offset(y = f.dp(8)).size(f.dp(400), f.dp(1))) {
            drawLine(t.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
            offsets.forEach { o -> drawCircle(t.muted, f.dp(3).toPx(), Offset(Timeline.miniFraction(o, range) * size.width, 0f)) }
            drawCircle(t.accent, f.dp(5.5f).toPx(), Offset(size.width / 2f, 0f))
        }
        NightPlan.edgeLabels(offsets, range).forEach { o ->
            TimelineLabel(f, Format.time(context, ringAt + o * 60_000L), Timeline.miniFraction(o, range), accent = false)
        }
        TimelineLabel(f, Format.time(context, ringAt), 0.5f, accent = true)
    }
}

@Composable
private fun TimelineLabel(f: NightFrame, text: String, fraction: Float, accent: Boolean) {
    val t = tokens
    Text(
        text,
        style = nightText(f, 12, if (accent) FontWeight.SemiBold else FontWeight.Normal),
        color = if (accent) t.accent else t.muted,
        modifier = Modifier.centeredAt(f.dp(400 * fraction), f.dp(22)),
    )
}

/** Places the element with its horizontal centre at [x] and its top at [y]. */
internal fun Modifier.centeredAt(x: Dp, y: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0))
    layout(placeable.width, placeable.height) { placeable.place(x.roundToPx() - placeable.width / 2, y.roundToPx()) }
}

/** The night display's pill buttons (Dimmer, Edit widgets, Hide, Done); at least 44 high. */
@Composable
internal fun NightPill(
    f: NightFrame,
    text: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    outlined: Boolean = false,
    muted: Boolean = false,
    fill: Color = Color.Transparent,
    textColor: Color? = null,
    description: String? = null,
    onClick: () -> Unit,
) {
    val t = tokens
    val shape = RoundedCornerShape(f.dp(24))
    val color = textColor ?: if (muted) t.muted else t.ink
    Row(
        modifier
            .heightIn(min = maxOf(44.dp, f.dp(44)))
            .clip(shape)
            .background(fill)
            .then(if (outlined) Modifier.border(1.dp, t.line, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = f.dp(16)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(f.dp(6)),
    ) {
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(f.dp(16)))
        Text(text, style = nightText(f, 14, if (fill == t.accent) FontWeight.SemiBold else FontWeight.Medium), color = color)
    }
}

/** Charge level and charging state, kept up to date while shown. */
@Composable
private fun rememberBattery(): BatteryState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(readBattery(context, null)) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                state = readBattery(c, intent)
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return state
}

/** Do Not Disturb as the night display shows it; [allowed] once the user gave the app access to change it. */
data class DndState(val on: Boolean, val allowed: Boolean)

/** Do Not Disturb, kept up to date while shown (also after coming back from granting access). */
@Composable
private fun rememberDnd(): DndState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(readDnd(context)) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                state = readDnd(c)
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    LifecycleResumeEffect(Unit) {
        state = readDnd(context)
        onPauseOrDispose { }
    }
    return state
}

private fun readDnd(context: Context): DndState {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return DndState(on = false, allowed = false)
    val filter = nm.currentInterruptionFilter
    return DndState(
        on = filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN,
        allowed = nm.isNotificationPolicyAccessGranted,
    )
}

internal fun readBattery(context: Context, intent: Intent?): BatteryState {
    val i = intent ?: ContextCompat.registerReceiver(context, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
    val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val plugged = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    val remaining = if (plugged) context.getSystemService(BatteryManager::class.java)?.computeChargeTimeRemaining() ?: -1L else -1L
    return BatteryState(
        percent = if (level >= 0 && scale > 0) level * 100 / scale else 0,
        plugged = plugged,
        full = status == BatteryManager.BATTERY_STATUS_FULL,
        fullAt = remaining.takeIf { it > 0 }?.let { System.currentTimeMillis() + it },
    )
}

/** Widgets the user turned on, in the fixed order. */
internal fun enabledWidgets(settings: LocalSettings): List<NightWidget> = NightWidget.entries.filter { it in settings.nightWidgets }
