package alarmclock.vanbaelen.dev.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class NightTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val ringAt = Instant.parse("2026-10-30T05:30:00Z").toEpochMilli()

    private fun ring(sunrise: Int = 20, snooze: Boolean = false, alarmId: String = "a", at: Long = ringAt) =
        PlannedRing(alarmId, at, null, "", "06:30", 9, snooze = snooze, sunriseMinutes = sunrise)

    @Test
    fun ringPlanCarriesTheSunrise() {
        val now = Instant.parse("2026-10-14T10:16:00Z")
        val spec = RingSpec("a", 1, "Wake", "06:45", listOf("thu"), true, null, 9, sunriseMinutes = 20)
        assertEquals(20, RingPlanner.next(spec, null, zone, now)!!.sunriseMinutes)
        assertEquals(0, RingPlanner.next(spec.copy(sunriseMinutes = 0), null, zone, now)!!.sunriseMinutes)
    }

    @Test
    fun sunriseRunsOnlyBeforeTheRing() {
        val r = ring(sunrise = 20)
        assertNull(Sunrise.progress(r, ringAt - 21 * 60_000L))
        assertEquals(0f, Sunrise.progress(r, ringAt - 20 * 60_000L)!!, 0.0001f)
        assertEquals(0.5f, Sunrise.progress(r, ringAt - 10 * 60_000L)!!, 0.0001f)
        assertNull(Sunrise.progress(r, ringAt))
        assertNull(Sunrise.progress(ring(sunrise = 0), ringAt - 60_000L))
        assertNull(Sunrise.progress(ring(snooze = true), ringAt - 60_000L))
    }

    @Test
    fun runningSunrisePicksTheFurthestAlong() {
        val early = ring(alarmId = "early", sunrise = 30)
        val late = ring(alarmId = "late", sunrise = 10, at = ringAt + 5 * 60_000L)
        val now = ringAt - 2 * 60_000L
        assertEquals("early", Sunrise.running(listOf(late, early), now)!!.first.alarmId)
        assertNull(Sunrise.running(listOf(ring(sunrise = 0)), now))
    }

    @Test
    fun brightestPointStopsTheSunriseShort() {
        val now = Instant.parse("2026-10-14T10:16:00Z")
        val spec = RingSpec("a", 1, "Wake", "06:45", listOf("thu"), true, null, 9, sunriseMinutes = 20, sunriseBright = 60)
        assertEquals(60, RingPlanner.next(spec, null, zone, now)!!.sunriseBright)
        val half = ring(sunrise = 20).copy(sunriseBright = 50)
        // Halfway in time is 0.5 of the way, capped to half of that.
        assertEquals(0.25f, Sunrise.running(listOf(half), ringAt - 10 * 60_000L)!!.second, 0.0001f)
        assertEquals(1f, Sunrise.cap(ring()), 0.0001f)
        assertEquals(0.1f, Sunrise.cap(half.copy(sunriseBright = 0)), 0.0001f)
    }

    @Test
    fun sunriseColoursFollowTheKeyframes() {
        assertEquals(0xFF000000L, Sunrise.background(0f))
        assertEquals(0xFFFFFDF8L, Sunrise.background(1f))
        assertEquals(0xFF2E1607L, Sunrise.background(0.35f))
        assertEquals(0xFFE6B183L, Sunrise.ink(0f))
        assertEquals(0xFF2A1A0EL, Sunrise.ink(0.8f))
        // Half way between black and #2E1607.
        assertEquals(0xFF170B04L, Sunrise.background(0.175f))
        assertEquals(Sunrise.NIGHT_BRIGHTNESS, Sunrise.brightness(0f), 0.0001f)
        assertEquals(1f, Sunrise.brightness(1f), 0.0001f)
        assertTrue(Sunrise.brightness(0.5f) < 0.5f)
    }

    @Test
    fun upcomingIncludesASkippedOccurrence() {
        val normal = ring(alarmId = "b", at = ringAt + 86_400_000L)
        val now = ringAt - 3_600_000L
        assertEquals(NightAlarm("b", normal.ringAt, false), NightPlan.upcoming(listOf(normal), emptyMap(), now))
        assertEquals(NightAlarm("a", ringAt, true), NightPlan.upcoming(listOf(normal), mapOf("a" to ringAt), now))
        // Snoozes and passed skips do not count.
        assertNull(NightPlan.upcoming(listOf(ring(snooze = true)), mapOf("a" to now - 1), now))
    }

    @Test
    fun skippedOccurrenceIsAtTheAlarmTime() {
        assertEquals(Instant.parse("2026-10-30T05:30:00Z"), NightPlan.skippedAt("06:30", LocalDate.parse("2026-10-30"), zone))
        assertNull(NightPlan.skippedAt("6:30", LocalDate.parse("2026-10-30"), zone))
    }

    @Test
    fun targetDateLooksAheadToTheNextAlarm() {
        val evening = ZonedDateTime.parse("2026-10-29T23:00:00+01:00[Europe/Brussels]")
        assertEquals(LocalDate.parse("2026-10-30"), NightPlan.targetDate(ringAt, evening))
        assertEquals(LocalDate.parse("2026-10-30"), NightPlan.targetDate(null, evening))
        val night = ZonedDateTime.parse("2026-10-30T01:00:00+01:00[Europe/Brussels]")
        assertEquals(LocalDate.parse("2026-10-30"), NightPlan.targetDate(null, night))
        // An alarm more than a day away does not decide the day.
        assertEquals(LocalDate.parse("2026-10-30"), NightPlan.targetDate(ringAt + 3 * 86_400_000L, evening))
    }

    @Test
    fun edgeLabelsDoNotCrowdTheAlarm() {
        assertEquals(listOf(-30, 55), NightPlan.edgeLabels(listOf(-30, -20, -5, 5, 55), 60))
        assertEquals(emptyList<Int>(), NightPlan.edgeLabels(listOf(-5, 5), 60))
        assertEquals(listOf(-45), NightPlan.edgeLabels(listOf(-45, -10), 60))
    }

    @Test
    fun widgetsParseInTheirOwnOrder() {
        assertEquals(setOf(NightWidget.BATTERY, NightWidget.PLAN), NightWidget.parse(listOf("battery", "plan", "sky")))
        assertTrue(NightWidget.parse(emptyList()).isEmpty())
    }

    @Test
    fun forecastFromHomeAssistant() {
        val json = """
            [{"datetime":"2026-10-30T07:00:00+00:00","condition":"rainy","temperature":7.2,"precipitation_probability":70},
             {"datetime":"2026-10-30T08:00:00+00:00","condition":"rainy","temperature":8,"precipitation_probability":60},
             {"datetime":"2026-10-30T09:00:00+00:00","condition":"cloudy","temperature":10,"precipitation_probability":20,"unknown":1}]
        """.trimIndent()
        val hourly = HaJson.decodeFromString(ListSerializer(Forecast.serializer()), json)
        assertEquals(3, hourly.size)
        val date = LocalDate.parse("2026-10-30")
        assertEquals(Instant.parse("2026-10-30T07:00:00Z"), WeatherPlan.rainFrom(hourly, date, zone))
        assertEquals(Instant.parse("2026-10-30T09:00:00Z"), WeatherPlan.dryAgain(hourly, Instant.parse("2026-10-30T07:00:00Z")))
        assertEquals(2, WeatherPlan.hoursAfter(hourly, Instant.parse("2026-10-30T07:30:00Z"), 6).size)
        assertTrue(WeatherPlan.rainy(Forecast(condition = "pouring")))
        assertFalse(WeatherPlan.rainy(Forecast(condition = "rainy", precipitationProbability = 10.0)))
    }

    @Test
    fun coldDependsOnTheUnit() {
        assertTrue(WeatherPlan.cold(5.0, "°C"))
        assertFalse(WeatherPlan.cold(12.0, "°C"))
        assertFalse(WeatherPlan.cold(50.0, "°F"))
        assertTrue(WeatherPlan.cold(40.0, "°F"))
        assertFalse(WeatherPlan.cold(null, "°C"))
    }

    @Test
    fun calendarAndStatesFromHomeAssistant() {
        val events = HaJson.decodeFromString(
            ListSerializer(CalendarEvent.serializer()),
            """[{"summary":"Stand-up","start":{"dateTime":"2026-10-30T09:30:00+01:00"},"end":{"dateTime":"2026-10-30T09:45:00+01:00"}},
                {"summary":"Holiday","start":{"date":"2026-10-30"},"end":{"date":"2026-10-31"}}]""",
        )
        assertEquals(Instant.parse("2026-10-30T08:30:00Z"), events[0].startsAt)
        assertNull(events[1].startsAt)
        val state = HaJson.decodeFromString(
            HaState.serializer(),
            """{"entity_id":"sensor.bedroom","state":"19.5","attributes":{"friendly_name":"Bedroom","unit_of_measurement":"°C","list":[1]}}""",
        )
        assertEquals("Bedroom", state.name)
        assertEquals("sensor", state.domain)
        assertEquals("°C", state.text("unit_of_measurement"))
        assertNull(state.text("list"))
        assertNull(state.number("missing"))
    }

    private fun state(json: String) = HaJson.decodeFromString(HaState.serializer(), json)

    @Test
    fun bedroomLampInFivePercentSteps() {
        val dim = state("""{"entity_id":"light.lamp","state":"on","attributes":{"brightness":102,"supported_color_modes":["brightness"]}}""")
        assertTrue(Bedroom.dimmable(dim))
        assertEquals(40, Bedroom.lampPercent(dim))
        assertEquals(0, Bedroom.lampPercent(state("""{"entity_id":"light.lamp","state":"off"}""")))
        // At its lowest brightness a lamp that is on never reads as off.
        assertEquals(5, Bedroom.lampPercent(state("""{"entity_id":"light.lamp","state":"on","attributes":{"brightness":1}}""")))
        assertEquals(70, Bedroom.lampAt(0.69f, dimmable = true))
        assertEquals(0, Bedroom.lampAt(-0.2f, dimmable = true))
        assertEquals(100, Bedroom.lampAt(1.3f, dimmable = true))

        val onOff = state("""{"entity_id":"light.lamp","state":"on","attributes":{"supported_color_modes":["onoff"]}}""")
        val plug = state("""{"entity_id":"switch.lamp","state":"on"}""")
        assertFalse(Bedroom.dimmable(onOff))
        assertFalse(Bedroom.dimmable(plug))
        assertEquals(100, Bedroom.lampPercent(plug))
        assertEquals(0, Bedroom.lampAt(0.4f, dimmable = false))
        assertEquals(100, Bedroom.lampAt(0.6f, dimmable = false))
    }

    @Test
    fun bedroomHeatingRangeAndSteps() {
        val celsius = state("""{"entity_id":"climate.bedroom","state":"heat","attributes":{"temperature":19.5,"min_temp":7,"max_temp":35,"current_temperature":19.1}}""")
        assertEquals(19.5, Bedroom.target(celsius)!!, 0.0)
        val range = Bedroom.heatRange(celsius, 19.5)
        assertEquals(15.0, range.start, 0.0)
        assertEquals(24.0, range.endInclusive, 0.0)
        assertEquals(0.5f, Bedroom.heatFraction(19.5, range), 0.0001f)
        assertEquals(19.5, Bedroom.heatAt(0.5f, range, 0.5), 0.0)
        assertEquals(17.0, Bedroom.heatAt(0.22f, range, 0.5), 0.0)
        assertEquals(24.0, Bedroom.heatAt(2f, range, 0.5), 0.0)
        // A target outside 15–24 widens the range so the slider can show it.
        assertEquals(26.0, Bedroom.heatRange(celsius, 26.0).endInclusive, 0.0)
        // Fahrenheit thermostats, and their own step.
        val fahrenheit = state("""{"entity_id":"climate.bedroom","state":"heat","attributes":{"temperature":68,"min_temp":45,"max_temp":95,"target_temp_step":1}}""")
        assertEquals(59.0..76.0, Bedroom.heatRange(fahrenheit, 68.0))
        assertEquals(1.0, Bedroom.step(fahrenheit), 0.0)
        assertEquals(0.5, Bedroom.step(celsius), 0.0)
        // Range mode (heat_cool) has no single target.
        assertNull(Bedroom.target(state("""{"entity_id":"climate.bedroom","state":"heat_cool","attributes":{"target_temp_low":18,"target_temp_high":24}}""")))
    }

    @Test
    fun brightnessStepsAroundAndParses() {
        assertEquals(NightBrightness.DIM, NightBrightness.NORMAL.next())
        assertEquals(NightBrightness.SUPERDIM, NightBrightness.DIM.next())
        assertEquals(NightBrightness.NORMAL, NightBrightness.SUPERDIM.next())
        assertEquals(NightBrightness.SUPERDIM, NightBrightness.parse("superdim"))
        assertNull(NightBrightness.parse("bright"))
        assertEquals(ClockSize.L, ClockSize.parse("l"))
        assertEquals(listOf(64, 96, 132, 168), ClockSize.entries.map { it.frame })
    }

    @Test
    fun checklistDayStartsAtFour() {
        val evening = ZonedDateTime.of(2026, 11, 3, 22, 30, 0, 0, zone)
        val night = ZonedDateTime.of(2026, 11, 4, 2, 0, 0, 0, zone)
        val morning = ZonedDateTime.of(2026, 11, 4, 4, 0, 0, 0, zone)
        val fourToday = ZonedDateTime.of(2026, 11, 3, 4, 0, 0, 0, zone).toInstant()
        assertEquals(fourToday, Checklist.dayStart(evening))
        assertEquals(fourToday, Checklist.dayStart(night))
        assertEquals(morning.toInstant(), Checklist.dayStart(morning))
        // Ticked at 22:30: still that day at 02:00, a new day from 04:00.
        val ticked = evening.toInstant().toEpochMilli()
        assertFalse(Checklist.resetDue(ticked, night))
        assertTrue(Checklist.resetDue(ticked, morning))
    }

    @Test
    fun checklistTicksFromHomeAssistantOrThePhone() {
        val item = TodoItem("1", "Take medication", "completed")
        assertTrue(Checklist.done(item, sync = true, local = emptySet()))
        assertFalse(Checklist.done(item, sync = false, local = emptySet()))
        assertTrue(Checklist.done(item.copy(status = "needs_action"), sync = false, local = setOf("1")))
    }

    @Test
    fun checklistOpensInTheNightWindowUntilDoneOrPutAway() {
        val start = java.time.LocalTime.of(22, 0)
        val end = java.time.LocalTime.of(7, 0)
        val at = ZonedDateTime.of(2026, 11, 3, 22, 30, 0, 0, zone)
        assertTrue(Checklist.opens(at, start, end, open = 2, closedAt = null))
        assertFalse(Checklist.opens(at, start, end, open = 0, closedAt = null))
        assertFalse(Checklist.opens(at.withHour(20), start, end, open = 2, closedAt = null))
        // "Dim the screen" at 22:40 keeps it away that night, also after midnight, not the next evening.
        val closed = at.plusMinutes(10).toInstant().toEpochMilli()
        assertFalse(Checklist.opens(at.plusMinutes(20), start, end, 2, closed))
        assertFalse(Checklist.opens(at.plusHours(4), start, end, 2, closed))
        assertTrue(Checklist.opens(at.plusDays(1), start, end, 2, closed))
        // The 04:00 reset unticks the list, but it must not light the screen up again then.
        assertTrue(Checklist.opens(at.plusHours(5), start, end, 2, null)) // 03:30
        assertFalse(Checklist.opens(at.plusHours(6), start, end, 2, null)) // 04:30
        assertFalse(Checklist.opens(at.plusHours(8), start, end, 2, null)) // 06:30, still in the night window
    }

    private fun thermostat(state: String, target: Double?, now: Double? = null, modes: List<String> = listOf("off", "heat")) = HaState(
        "climate.bedroom",
        state,
        JsonObject(
            buildMap<String, JsonElement> {
                target?.let { put("temperature", JsonPrimitive(it)) }
                now?.let { put("current_temperature", JsonPrimitive(it)) }
                put("hvac_modes", JsonArray(modes.map { JsonPrimitive(it) }))
            },
        ),
    )

    @Test
    fun heatingPresetsTrendAndMode() {
        assertEquals(1, Bedroom.preset(thermostat("heat", 18.5), Bedroom.PRESETS))
        assertNull(Bedroom.preset(thermostat("off", 18.5), Bedroom.PRESETS))
        assertNull(Bedroom.preset(thermostat("heat", 21.0), Bedroom.PRESETS))
        assertEquals(HeatTrend.HEATING, Bedroom.trend(thermostat("heat", 19.5, now = 17.0)))
        assertEquals(HeatTrend.COOLING, Bedroom.trend(thermostat("heat", 17.0, now = 19.5)))
        assertEquals(HeatTrend.HOLDING, Bedroom.trend(thermostat("heat", 17.0, now = 17.0)))
        assertEquals(HeatTrend.OFF, Bedroom.trend(thermostat("off", 17.0, now = 19.5)))
        assertEquals(HeatTrend.TARGET, Bedroom.trend(thermostat("heat", 17.0)))
        assertEquals("heat", Bedroom.onMode(thermostat("off", null)))
        assertEquals("auto", Bedroom.onMode(thermostat("off", null, modes = listOf("off", "auto"))))
    }

    @Test
    fun quickAlarmSliderStepsFromTheNextFiveMinutes() {
        val now = ZonedDateTime.of(2026, 11, 3, 23, 18, 30, 0, zone)
        assertEquals(ZonedDateTime.of(2026, 11, 3, 23, 20, 0, 0, zone), QuickAlarm.first(now))
        assertEquals(ZonedDateTime.of(2026, 11, 3, 23, 25, 0, 0, zone), QuickAlarm.first(now.withMinute(20)))
        assertEquals(0, QuickAlarm.stepAt(0f))
        assertEquals(QuickAlarm.STEPS, QuickAlarm.stepAt(1f))
        assertEquals(0.5f, QuickAlarm.fraction(QuickAlarm.STEPS / 2), 0.01f)
        // 375 minutes is the end of the fourth sleep cycle (15 + 4 × 90); the dot is easier to hit than to miss by 10.
        assertEquals(4, QuickAlarm.nearCycle(375))
        assertEquals(4, QuickAlarm.nearCycle(380))
        assertNull(QuickAlarm.nearCycle(330))
    }

    @Test
    fun quickAlarmActionsSitOnTheLine() {
        assertEquals(-15, QuickAlarm.freeSlot(-15, listOf(0)))
        assertEquals(-10, QuickAlarm.freeSlot(-15, listOf(-15)))
        assertEquals(25, QuickAlarm.freeSlot(30, listOf(30)))
        assertEquals(-55, QuickAlarm.freeSlot(-60, listOf(-60)))
        val before = QuickAlarm.action("script.a", -30)
        assertEquals(Timing.BEFORE, before.timing)
        assertEquals(30, before.offsetMinutes)
        val with = QuickAlarm.action("script.a", 0)
        assertEquals(Timing.AT, with.timing)
        assertNull(with.offsetMinutes)
        val after = QuickAlarm.action("script.a", 15)
        assertEquals(Timing.AFTER, after.timing)
        assertEquals(15, after.offsetMinutes)
    }

    @Test
    fun quickAlarmCanSkipANearbyRepeatingAlarm() {
        val now = ringAt - 8 * 3_600_000L
        val workday = Alarm(id = "w", time = "06:30", repeatDays = listOf("mon", "tue", "wed", "thu", "fri"))
        val once = Alarm(id = "o", time = "06:30")
        val alarms = mapOf("w" to workday, "o" to once)
        val rings = listOf(ring(alarmId = "w"), ring(alarmId = "o", at = ringAt + 60_000L))
        // A quick alarm an hour later: the workday alarm is close; the one-time alarm is not repeating.
        assertEquals("w", QuickAlarm.skippable(rings, alarms, ringAt + 3_600_000L, now)!!.alarmId)
        // Five hours later is too far, and an alarm that is already skipped is not offered again.
        assertNull(QuickAlarm.skippable(rings, alarms, ringAt + 5 * 3_600_000L, now))
        assertNull(QuickAlarm.skippable(rings, alarms + ("w" to workday.copy(skipNext = true)), ringAt + 3_600_000L, now))
    }

    @Test
    fun quickAlarmReplacesEarlierQuickAlarms() {
        val old = Alarm(id = "old", time = "07:00", label = "Quick alarm")
        val new = old.copy(id = "new")
        val repeating = old.copy(id = "r", repeatDays = listOf("mon"))
        val other = old.copy(id = "o", label = "Nap")
        assertEquals(listOf("old"), QuickAlarm.earlier(listOf(old, new, repeating, other), "Quick alarm", "new").map { it.id })
    }

    @Test
    fun todoItemsDecode() {
        val items = HaJson.decodeFromString(
            ListSerializer(TodoItem.serializer()),
            """[{"summary":"Front door locked","uid":"a1","status":"needs_action","description":"x"},{"summary":"Water","uid":"b2","status":"completed","due":"2026-11-03"}]""",
        )
        assertEquals(listOf("a1", "b2"), items.map { it.uid })
        assertFalse(items[0].completed)
        assertTrue(items[1].completed)
    }
}
