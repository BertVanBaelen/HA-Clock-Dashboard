package alarmclock.vanbaelen.dev.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Sunrise of an alarm, set per alarm on this phone (docs/design.md, Night display). With the night
 * display open, the screen brightens from black to warm white over the chosen minutes before the
 * ring; without it, a short sunrise plays on the ringing screen.
 */
object Sunrise {
    /** Choices in the alarm detail: minutes before the alarm, 0 = off. */
    val CHOICES = listOf(0, 10, 20, 30)
    /** Where the sunrise switch starts when it goes on. */
    const val DEFAULT_MINUTES = 20
    /** The sunrise on the ringing screen when the night display did not show one. */
    const val SHORT_MS = 30_000L
    /** Window brightness of the night display, where every sunrise starts. */
    const val NIGHT_BRIGHTNESS = 0.02f
    /** Window brightness with Superdim: the lowest the phone allows (a black layer dims it further). */
    const val SUPERDIM_BRIGHTNESS = 0f

    // Keyframes of the mockup's wake-up screen (ARGB): background and text colour.
    private val BACKGROUND = listOf(0f to 0xFF000000L, 0.35f to 0xFF2E1607L, 0.55f to 0xFFC77632L, 0.78f to 0xFFFFDDB5L, 1f to 0xFFFFFDF8L)
    private val INK = listOf(0f to 0xFFE6B183L, 0.35f to 0xFFF2C79CL, 0.55f to 0xFFFFF3E6L, 0.62f to 0xFF2A1A0EL, 1f to 0xFF2A1A0EL)

    /** Progress 0..1 of the sunrise before [ring] at [now]; null outside it or without a sunrise. */
    fun progress(ring: PlannedRing, now: Long): Float? {
        if (ring.snooze || ring.sunriseMinutes <= 0) return null
        val start = ring.ringAt - ring.sunriseMinutes * 60_000L
        if (now < start || now >= ring.ringAt) return null
        return (now - start).toFloat() / (ring.ringAt - start)
    }

    /** Brightest point choices in the alarm detail, in percent of the way to white. */
    const val BRIGHT_MIN = 10
    const val BRIGHT_MAX = 100
    const val BRIGHT_STEP = 5

    /** The share of the way to white where [ring]'s sunrise stops (0.1–1). */
    fun cap(ring: PlannedRing): Float = ring.sunriseBright.coerceIn(BRIGHT_MIN, BRIGHT_MAX) / 100f

    /** The sunrise running at [now] (the brightest when several overlap) and how far towards white it is, up to its [cap]. */
    fun running(rings: List<PlannedRing>, now: Long): Pair<PlannedRing, Float>? =
        rings.mapNotNull { r -> progress(r, now)?.let { r to it * cap(r) } }.maxByOrNull { it.second }

    fun background(p: Float): Long = interpolate(BACKGROUND, p)

    fun ink(p: Float): Long = interpolate(INK, p)

    /** Window brightness: from the night level up to full, slowly at first like daylight. */
    fun brightness(p: Float): Float {
        val x = p.coerceIn(0f, 1f)
        return NIGHT_BRIGHTNESS + (1f - NIGHT_BRIGHTNESS) * x * x
    }

    /** Colour at [p] between the keyframes [stops], per ARGB channel. */
    internal fun interpolate(stops: List<Pair<Float, Long>>, p: Float): Long {
        val x = p.coerceIn(0f, 1f)
        val i = stops.indexOfLast { it.first <= x }.coerceIn(0, stops.size - 2)
        val (p0, c0) = stops[i]
        val (p1, c1) = stops[i + 1]
        val f = if (p1 > p0) ((x - p0) / (p1 - p0)).coerceIn(0f, 1f) else 1f
        var out = 0L
        for (shift in intArrayOf(24, 16, 8, 0)) {
            val a = (c0 shr shift) and 0xFF
            val b = (c1 shr shift) and 0xFF
            out = out or (Math.round(a + (b - a) * f).toLong() shl shift)
        }
        return out
    }
}

/** The alarm the night display is about; [skipped] when it is skipped with "Skip next". */
data class NightAlarm(val alarmId: String, val ringAt: Long, val skipped: Boolean)

/** Widgets of the night display, in the order they appear (docs/design.md, Night display). */
enum class NightWidget(val id: String) {
    HOME("home"),
    WEATHER("weather"),
    PLAN("plan"),
    CALENDAR("calendar"),
    BATTERY("battery");

    companion object {
        val DEFAULT: Set<NightWidget> = setOf(WEATHER, PLAN, HOME, CALENDAR)

        fun parse(ids: Collection<String>): Set<NightWidget> = entries.filter { it.id in ids }.toSet()
    }
}

/** Brightness of the night display (docs/design.md, Night display); the eye pill steps through them. */
enum class NightBrightness(val id: String) {
    NORMAL("normal"),
    DIM("dim"),
    SUPERDIM("superdim");

    /** The eye pill's next level: Normal → Dim → Superdim → Normal. */
    fun next(): NightBrightness = entries[(ordinal + 1) % entries.size]

    companion object {
        fun parse(id: String?): NightBrightness? = entries.firstOrNull { it.id == id }
    }
}

/** Size of the resting clock, in units of the 844 × 390 night display frame. */
enum class ClockSize(val id: String, val frame: Int) {
    S("s", 64),
    M("m", 96),
    L("l", 132),
    XL("xl", 168);

    companion object {
        fun parse(id: String?): ClockSize? = entries.firstOrNull { it.id == id }
    }
}

/** One item of a Home Assistant to-do list (`todo.get_items`). */
@Serializable
data class TodoItem(
    val uid: String = "",
    val summary: String = "",
    val status: String = "needs_action",
) {
    val completed: Boolean get() = status == "completed"
}

/**
 * The bedtime checklist (docs/design.md, Night display): one Home Assistant to-do list per phone,
 * shown instead of the resting clock in the night window until everything is ticked.
 */
object Checklist {
    /** "Start fresh every day" unticks the list at this hour; it also starts a new checklist day. */
    const val RESET_HOUR = 4

    /** The latest 04:00 at or before [now]. */
    fun dayStart(now: ZonedDateTime): Instant {
        val today = now.toLocalDate().atTime(RESET_HOUR, 0).atZone(now.zone)
        return (if (now.isBefore(today)) today.minusDays(1) else today).toInstant()
    }

    /** The list is due to be unticked: it was last reset before the latest 04:00. */
    fun resetDue(lastReset: Long, now: ZonedDateTime): Boolean = lastReset < dayStart(now).toEpochMilli()

    /** Ticked: Home Assistant's status when ticks go there too, else the ticks kept on this phone. */
    fun done(item: TodoItem, sync: Boolean, local: Set<String>): Boolean = if (sync) item.completed else item.uid in local

    /**
     * The night display opens on the checklist: inside the night window, something left to tick,
     * and not put away ("Dim the screen") since the latest 04:00. Only in the part of the window
     * before 04:00: the reset unticks everything, but nobody is going to bed at 05:00.
     */
    fun opens(now: ZonedDateTime, start: LocalTime, end: LocalTime, open: Int, closedAt: Long?): Boolean {
        val day = dayStart(now).toEpochMilli()
        val startToday = now.toLocalDate().atTime(start).atZone(now.zone)
        val windowStart = (if (now.isBefore(startToday)) startToday.minusDays(1) else startToday).toInstant().toEpochMilli()
        return open > 0 && NightWindow.contains(now.toLocalTime(), start, end) && windowStart >= day && (closedAt == null || closedAt < day)
    }
}

/**
 * The Bedroom widget's two sliders (docs/design.md, Night display): the night lamp in 5 % steps
 * and the heating's target in its own steps, both set by sliding anywhere on the bar.
 */
object Bedroom {
    const val LAMP_STEP = 5

    /** Heating range of the slider in °C, widened to the thermostat's target when it is outside. */
    private const val HEAT_LOW_C = 15.0
    private const val HEAT_HIGH_C = 24.0

    /** A light that takes a brightness; a switch or an on/off light only goes on or off. */
    fun dimmable(s: HaState): Boolean {
        if (s.domain != "light") return false
        val modes = (s.attributes["supported_color_modes"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        return modes == null || modes.any { it != "onoff" }
    }

    /** The lamp in percent (0 = off), on the slider's 5 % steps; an on switch is 100. */
    fun lampPercent(s: HaState): Int {
        if (s.state != "on") return 0
        val brightness = s.number("brightness") ?: return 100
        return (Math.round(brightness / 255.0 * 100 / LAMP_STEP) * LAMP_STEP).toInt().coerceIn(LAMP_STEP, 100)
    }

    /** The lamp at slider position [fraction] (0 at the bottom): 5 % steps, or off / on for a lamp without dimming. */
    fun lampAt(fraction: Float, dimmable: Boolean): Int {
        val f = fraction.coerceIn(0f, 1f)
        return if (dimmable) Math.round(f * 100 / LAMP_STEP) * LAMP_STEP else if (f >= 0.5f) 100 else 0
    }

    /** The thermostat's single target; null in heat/cool range mode or when it is off. */
    fun target(s: HaState): Double? = s.number("temperature")

    fun step(s: HaState): Double = s.number("target_temp_step")?.takeIf { it > 0 } ?: 0.5

    /**
     * The slider's range: 15–24 °C (59–76 °F) inside the thermostat's limits, widened to include
     * [target]. A thermostat with a maximum above 40 counts as Fahrenheit.
     */
    fun heatRange(s: HaState, target: Double?): ClosedFloatingPointRange<Double> {
        val max = s.number("max_temp")
        val fahrenheit = max != null && max > 40
        var low = maxOf(s.number("min_temp") ?: Double.NEGATIVE_INFINITY, if (fahrenheit) 59.0 else HEAT_LOW_C)
        var high = minOf(max ?: Double.POSITIVE_INFINITY, if (fahrenheit) 76.0 else HEAT_HIGH_C)
        if (high <= low) high = low + 1
        if (target != null) {
            low = minOf(low, target)
            high = maxOf(high, target)
        }
        return low..high
    }

    /** The target at slider position [fraction], on [step]. */
    fun heatAt(fraction: Float, range: ClosedFloatingPointRange<Double>, step: Double): Double {
        val raw = range.start + fraction.coerceIn(0f, 1f) * (range.endInclusive - range.start)
        return (Math.round(raw / step) * step).coerceIn(range.start, range.endInclusive)
    }

    fun heatFraction(target: Double, range: ClosedFloatingPointRange<Double>): Float =
        ((target - range.start) / (range.endInclusive - range.start)).toFloat().coerceIn(0f, 1f)

    /** Targets of the heating presets Night, Sleep and Comfort until the user changes them in Settings. */
    val PRESETS = listOf(17.0, 18.5, 19.5)

    /** The preset the thermostat is on (its target); null when it is off or on none of them. */
    fun preset(s: HaState, presets: List<Double>): Int? {
        if (s.state == "off") return null
        val t = target(s) ?: return null
        return presets.indexOfFirst { abs(it - t) < 0.05 }.takeIf { it >= 0 }
    }

    /** The mode that turns a thermostat that is off back on: heat, else auto, else the first mode that is not off. */
    fun onMode(s: HaState): String {
        val modes = (s.attributes["hvac_modes"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        return listOf("heat", "auto", "heat_cool").firstOrNull { it in modes } ?: modes.firstOrNull { it != "off" } ?: "heat"
    }

    /** What the thermostat is doing, from its target and the room temperature it reads. */
    fun trend(s: HaState): HeatTrend {
        if (s.state == "off") return HeatTrend.OFF
        val t = target(s) ?: return HeatTrend.NONE
        val now = s.number("current_temperature") ?: return HeatTrend.TARGET
        return when {
            now < t - 0.05 -> HeatTrend.HEATING
            now > t + 0.05 -> HeatTrend.COOLING
            else -> HeatTrend.HOLDING
        }
    }
}

enum class HeatTrend { NONE, OFF, TARGET, HEATING, COOLING, HOLDING }

/**
 * The Quick alarm's slider (docs/design.md, Night display): a one-time alarm somewhere in the
 * next hours in 5-minute steps, and its actions on a line from an hour before to half an hour after.
 */
object QuickAlarm {
    const val STEP = 5

    /** How far ahead the slider reaches, in minutes. */
    const val RANGE = 13 * 60
    const val STEPS = RANGE / STEP

    /** Falling asleep takes 15 minutes, then sleep cycles of 90. */
    private const val FALL_ASLEEP = 15
    private const val CYCLE = 90
    private const val CYCLES = 7

    /** A repeating alarm this close to the quick one (either side) can be skipped along with it. */
    const val SKIP_WINDOW = 3 * 60

    /** The actions' line, in minutes around the alarm. */
    const val OFFSET_FROM = -60
    const val OFFSET_TO = 30
    const val DEFAULT_OFFSET = -15

    /** The first choice: the next 5-minute mark after [now]. */
    fun first(now: ZonedDateTime): ZonedDateTime {
        val t = now.truncatedTo(ChronoUnit.MINUTES)
        return t.plusMinutes((STEP - t.minute % STEP).toLong())
    }

    fun stepAt(fraction: Float): Int = Math.round(fraction.coerceIn(0f, 1f) * STEPS)

    fun fraction(step: Int): Float = step.coerceIn(0, STEPS).toFloat() / STEPS

    /** Minutes from now to the end of each sleep cycle of someone going to sleep now. */
    val CYCLE_ENDS: List<Int> = (1..CYCLES).map { FALL_ASLEEP + it * CYCLE }

    /** The sleep cycle (1-based) that ends within 10 minutes of [minutes] from now, if any. */
    fun nearCycle(minutes: Int): Int? = CYCLE_ENDS.indexOfFirst { abs(it - minutes) <= 10 }.takeIf { it >= 0 }?.plus(1)

    /** [offset] if it is free on the line, else the nearest free 5-minute slot. */
    fun freeSlot(offset: Int, taken: Collection<Int>): Int {
        for (d in 0..(OFFSET_TO - OFFSET_FROM) step STEP) {
            for (c in intArrayOf(offset + d, offset - d)) if (c in OFFSET_FROM..OFFSET_TO && c !in taken) return c
        }
        return offset
    }

    /** An action of the quick alarm: before, with or after the alarm by [offset] minutes. */
    fun action(script: String, offset: Int): DraftAction = when {
        offset < 0 -> DraftAction(scriptEntityId = script, timing = Timing.BEFORE, offsetMinutes = -offset, delayMinutes = null)
        offset == 0 -> DraftAction(scriptEntityId = script, timing = Timing.AT, offsetMinutes = null, delayMinutes = null)
        else -> DraftAction(scriptEntityId = script, timing = Timing.AFTER, offsetMinutes = offset, delayMinutes = null)
    }

    /** Earlier quick alarms that the new one replaces: the list keeps only the last one. */
    fun earlier(alarms: List<Alarm>, label: String, newId: String): List<Alarm> =
        alarms.filter { it.id != newId && !it.repeating && it.label == label }

    /** The regular ring to skip along with a quick alarm at [ringAt]: an enabled, repeating alarm ringing close to it. */
    fun skippable(rings: List<PlannedRing>, alarms: Map<String, Alarm>, ringAt: Long, now: Long): PlannedRing? =
        rings.filter { !it.snooze && it.ringAt > now }.sortedBy { it.ringAt }.firstOrNull { r ->
            val a = alarms[r.alarmId]
            a != null && a.enabled && a.repeating && !a.skipNext && abs(r.ringAt - ringAt) <= SKIP_WINDOW * 60_000L
        }
}

object NightPlan {
    /** How many status entities the Bedroom widget lists beside its title. */
    const val HOME_ROWS = 3
    /** How many calendars the calendar widget reads. */
    const val CALENDARS = 6
    /** How many script buttons the morning screen offers. */
    const val MORNING_BUTTONS = 3

    /**
     * The soonest of the normal rings and the occurrences skipped with "Skip next" ([skipped]:
     * alarm id to skipped time). A skipped one stays in view, dimmed, so the skip can be undone.
     */
    fun upcoming(rings: List<PlannedRing>, skipped: Map<String, Long>, now: Long): NightAlarm? {
        val normal = rings.filter { !it.snooze && it.ringAt > now }.map { NightAlarm(it.alarmId, it.ringAt, false) }
        val skips = skipped.filter { it.value > now }.map { NightAlarm(it.key, it.value, true) }
        return (normal + skips).minByOrNull { it.ringAt }
    }

    /** Time of the occurrence on [skippedDate] that `skip_next` skips, in [zone]. */
    fun skippedAt(time: String, skippedDate: LocalDate, zone: ZoneId): Instant? {
        if (!Schedule.isValidTime(time)) return null
        val t = Schedule.parseTime(time)
        return Schedule.resolveLocal(skippedDate, t.hour, t.minute, zone)
    }

    /**
     * The day the widgets look ahead to: the next alarm's day when it rings within a day, else
     * tomorrow in the afternoon and evening, today after midnight.
     */
    fun targetDate(nextRingAt: Long?, now: ZonedDateTime): LocalDate {
        val ms = now.toInstant().toEpochMilli()
        if (nextRingAt != null && nextRingAt - ms in 0..86_400_000L) {
            return Instant.ofEpochMilli(nextRingAt).atZone(now.zone).toLocalDate()
        }
        return if (now.hour >= 12) now.toLocalDate().plusDays(1) else now.toLocalDate()
    }

    /** Edge labels of the mini timeline that do not crowd the alarm label (fractions 0..1). */
    fun edgeLabels(offsets: List<Int>, range: Int, minGap: Float = 0.15f): List<Int> {
        val first = offsets.minOrNull()
        val last = offsets.maxOrNull()
        return listOfNotNull(first?.takeIf { it < 0 }, last?.takeIf { it > 0 })
            .filter { kotlin.math.abs(Timeline.miniFraction(it, range) - 0.5f) >= minGap }
    }
}

/** JSON of Home Assistant's own REST API (plain names, unlike the add-on API). */
val HaJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

/** One entity from `GET /api/states`. */
@Serializable
data class HaState(
    @SerialName("entity_id") val entityId: String,
    val state: String = "",
    val attributes: JsonObject = JsonObject(emptyMap()),
) {
    val domain: String get() = entityId.substringBefore('.')
    val name: String get() = text("friendly_name")?.takeIf { it.isNotBlank() } ?: entityId
    val available: Boolean get() = state != "unavailable" && state != "unknown"

    fun text(key: String): String? = (attributes[key] as? JsonPrimitive)?.contentOrNull

    fun number(key: String): Double? = (attributes[key] as? JsonPrimitive)?.doubleOrNull
}

/** One entry of `weather.get_forecasts` (daily or hourly). */
@Serializable
data class Forecast(
    val datetime: String = "",
    val condition: String? = null,
    val temperature: Double? = null,
    val templow: Double? = null,
    @SerialName("precipitation_probability") val precipitationProbability: Double? = null,
    val precipitation: Double? = null,
    @SerialName("wind_speed") val windSpeed: Double? = null,
) {
    val at: Instant? get() = runCatching { OffsetDateTime.parse(datetime).toInstant() }.getOrNull()
}

/** One event of `GET /api/calendars/{entity_id}`. */
@Serializable
data class CalendarEvent(
    val summary: String = "",
    val start: EventTime = EventTime(),
    val end: EventTime = EventTime(),
    val location: String? = null,
) {
    /** Start of a timed event; null for an all-day event. */
    val startsAt: Instant? get() = start.dateTime?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

    /** End of a timed event; null for an all-day event. */
    val endsAt: Instant? get() = end.dateTime?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
}

@Serializable
data class EventTime(val dateTime: String? = null, val date: String? = null)

/** Reading the forecast for the weather widget and the good-morning screen. */
object WeatherPlan {
    /** Rain is likely from this precipitation probability (%). */
    const val RAIN_LIKELY = 50.0
    /** Dry again below this probability (%). */
    const val DRY = 30.0
    private val RAIN_CONDITIONS = setOf("rainy", "pouring", "lightning-rainy", "snowy-rainy", "hail")

    /** The daily forecast of [date] in [zone]. */
    fun day(daily: List<Forecast>, date: LocalDate, zone: ZoneId): Forecast? =
        daily.firstOrNull { it.at?.atZone(zone)?.toLocalDate() == date }

    /** Hourly forecasts after [from], at most [count]. */
    fun hoursAfter(hourly: List<Forecast>, from: Instant, count: Int): List<Forecast> =
        hourly.filter { it.at?.isAfter(from) == true }.take(count)

    fun rainy(f: Forecast): Boolean {
        val p = f.precipitationProbability
        return if (p != null) p >= RAIN_LIKELY else f.condition in RAIN_CONDITIONS || (f.precipitation ?: 0.0) >= 0.2
    }

    /** First hour of [date] between 06:00 and 22:00 when rain is likely. */
    fun rainFrom(hourly: List<Forecast>, date: LocalDate, zone: ZoneId): Instant? = hourly.firstNotNullOfOrNull { f ->
        val at = f.at ?: return@firstNotNullOfOrNull null
        val local = at.atZone(zone)
        at.takeIf { local.toLocalDate() == date && local.hour in 6..21 && rainy(f) }
    }

    /** First hour after [from] when it is dry again. */
    fun dryAgain(hourly: List<Forecast>, from: Instant): Instant? = hourly.firstNotNullOfOrNull { f ->
        val at = f.at ?: return@firstNotNullOfOrNull null
        at.takeIf { it.isAfter(from) && !rainy(f) && (f.precipitationProbability ?: 0.0) < DRY }
    }

    /** Coat weather: a low of 8 °C (46 °F) or less. */
    fun cold(low: Double?, unit: String?): Boolean {
        if (low == null) return false
        return if (unit?.contains('F') == true) low <= 46.0 else low <= 8.0
    }
}
