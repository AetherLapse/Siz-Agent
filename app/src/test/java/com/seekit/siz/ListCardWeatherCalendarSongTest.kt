package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ListCardWeatherCalendarSongTest {

    @Test fun commandBubbleTruncatesAndExpands() {
        val long = "play " + "a".repeat(120)
        assertTrue(CommandBubble.isTruncatable(long))
        assertTrue(CommandBubble.display(long, expanded = false).endsWith("…"))
        assertEquals(long, CommandBubble.display(long, expanded = true))
        assertEquals("weather today", CommandBubble.display("  weather   today ", expanded = false))
        assertFalse(CommandBubble.isTruncatable("weather today"))
    }

    @Test fun listCardSummaryIncludesRowsAndEmptyState() {
        val card = SizListCard(
            title = "Calendar · Today", headline = "1 event",
            rows = listOf(SizListRow("e1", "Dentist", "Tue 22 Dec · 4:00 PM")),
            footer = "Read on this phone",
        )
        assertTrue(card.summary().contains("· Dentist — Tue 22 Dec"))
        val empty = SizListCard(title = "Calendar · Today", emptyText = "Nothing on your calendar today.")
        assertTrue(empty.summary().contains("Nothing on your calendar today."))
    }

    @Test fun weatherRouting() {
        assertEquals(WeatherRequest(null, 0), WeatherRequest.parse("What's the weather today?"))
        assertEquals(WeatherRequest(null, 1), WeatherRequest.parse("weather tomorrow"))
        assertEquals(WeatherRequest("Delhi", 0), WeatherRequest.parse("weather in Delhi"))
        assertEquals(WeatherRequest("New York", 1), WeatherRequest.parse("forecast for New York tomorrow"))
        assertNull(WeatherRequest.parse("open weather app"))
        assertNull(WeatherRequest.parse("play Raabta"))
        assertEquals("Meerut", WeatherRequest.parseSetCity("set my weather city to Meerut"))
        assertNull(WeatherRequest.parse("set my weather city to Meerut"))
    }

    @Test fun weatherParsingAndCard() {
        val place = WeatherClient.parseGeocode(
            """{"results":[{"name":"Delhi","admin1":"Delhi","country":"India","latitude":28.65,"longitude":77.23}]}""",
        )
        assertEquals("Delhi, India", place?.label)
        assertNull(WeatherClient.parseGeocode("""{"results":[]}"""))
        assertTrue(WeatherClient.forecastUrl(28.65, 77.23).contains("api.open-meteo.com"))
        assertTrue(WeatherClient.geocodeUrl("New York").contains("name=New+York"))

        val json = """
            {"current":{"time":"2026-12-22T14:30","temperature_2m":21.4,"weather_code":1},
             "hourly":{"time":["2026-12-22T13:00","2026-12-22T15:00","2026-12-22T16:00","2026-12-23T09:00"],
                       "temperature_2m":[20.0,22.0,21.0,15.0],
                       "precipitation_probability":[0,10,20,60],
                       "weather_code":[0,1,2,61]},
             "daily":{"time":["2026-12-22","2026-12-23"],
                      "temperature_2m_max":[24.0,19.0],"temperature_2m_min":[11.0,9.0],
                      "precipitation_probability_max":[20,60],"weather_code":[1,61]}}
        """.trimIndent()
        val today = WeatherClient.parseForecast(json, "Delhi, India", 0)
        assertEquals(21.4, today.currentTempC!!, 0.001)
        assertEquals(listOf("15:00", "16:00"), today.hours.map { it.timeLabel }) // past hour dropped
        val card = today.toCard()
        assertTrue(card.headline.contains("21°C"))
        assertTrue(card.headline.contains("Rain 20%"))
        assertEquals(2, card.rows.size)

        val tomorrow = WeatherClient.parseForecast(json, "Delhi, India", 1).toCard()
        assertTrue(tomorrow.title.contains("Tomorrow"))
        assertTrue(tomorrow.headline.contains("9–19°C"))
        assertTrue(tomorrow.headline.contains("Rain"))
        assertEquals("Thunderstorm", WeatherClient.condition(95))
    }

    @Test fun calendarRoutingAndWindow() {
        assertEquals(CalendarRange.TODAY, CalendarReadRequest.parse("What's on my calendar today?"))
        assertEquals(CalendarRange.TOMORROW, CalendarReadRequest.parse("show my schedule tomorrow"))
        assertEquals(CalendarRange.WEEK, CalendarReadRequest.parse("what events do I have this week"))
        assertEquals(CalendarRange.TOMORROW, CalendarReadRequest.parse("do I have anything plan for tomorrow"))
        assertEquals(CalendarRange.TOMORROW, CalendarReadRequest.parse("do I have anything planned tomorrow?"))
        assertEquals(CalendarRange.TODAY, CalendarReadRequest.parse("anything planned today"))
        assertEquals(CalendarRange.TOMORROW, CalendarReadRequest.parse("what are my plans tomorrow"))
        assertEquals(CalendarRange.TOMORROW, CalendarReadRequest.parse("am I free tomorrow"))
        assertNull(CalendarReadRequest.parse("plan a trip tomorrow"))
        assertNull(CalendarReadRequest.parse("do I have anything to eat"))
        assertNull(CalendarReadRequest.parse("add lunch to my calendar tomorrow"))
        assertNull(CalendarReadRequest.parse("play Raabta"))

        val zone = ZoneId.of("Asia/Kolkata")
        val (begin, end) = CalendarReadRequest.window(CalendarRange.TOMORROW, LocalDate.of(2026, 12, 22), zone)
        assertEquals(24 * 60 * 60 * 1000L, end - begin)
        val (weekBegin, weekEnd) = CalendarReadRequest.window(CalendarRange.WEEK, LocalDate.of(2026, 12, 22), zone)
        assertEquals(7 * 24 * 60 * 60 * 1000L, weekEnd - weekBegin)
        assertTrue(begin > weekBegin)
    }

    @Test fun calendarCardEmptyAndRows() {
        val zone = ZoneId.of("Asia/Kolkata")
        val empty = CalendarCards.card(CalendarRange.TODAY, emptyList(), zone)
        assertEquals("Nothing on your calendar today.", empty.emptyText)
        assertTrue(empty.rows.isEmpty())

        val begin = LocalDate.of(2026, 12, 22).atTime(16, 0).atZone(zone).toInstant().toEpochMilli()
        val card = CalendarCards.card(
            CalendarRange.TODAY,
            listOf(CalendarEventItem(42, "Dentist", begin, begin + 3_600_000, false, "Clinic")),
            zone,
        )
        assertEquals("Open", card.rows.single().actionLabel)
        assertEquals(SizRowAction.OpenCalendarEvent(42, begin), card.rows.single().action)
        assertTrue(card.rows.single().subtitle.contains("Clinic"))
    }

    @Test fun songSuggestionRoutingAndParsing() {
        assertEquals("songs", SongSuggestionRequest.parse("suggest me some songs")?.topic)
        assertTrue(SongSuggestionRequest.parse("recommend some Hindi songs for a workout")!!.topic.contains("Hindi"))
        assertNull(SongSuggestionRequest.parse("play some songs"))
        assertNull(SongSuggestionRequest.parse("play Raabta"))

        val songs = SongSuggestions.parse(
            """```json
               [{"title":"Raabta","artist":"Arijit Singh","reason":"soft"},
                {"title":"Raabta","artist":"Arijit Singh","reason":"dupe"},
                {"title":"","artist":"Nobody"},
                {"title":"Tum Hi Ho","artist":"Arijit Singh"}]
               ```""",
        )
        assertEquals(2, songs.size)
        assertEquals("Raabta Arijit Singh", songs.first().playQuery)
        assertTrue(SongSuggestions.parse("not json").isEmpty())
        assertEquals(1, SongSuggestions.parse("""{"songs":[{"title":"X","artist":"Y"}]}""").size)

        val card = SongSuggestions.card("songs", songs)
        assertEquals("▶ Play", card.rows.first().actionLabel)
        assertEquals(SizRowAction.Play("Raabta Arijit Singh"), card.rows.first().action)
        assertTrue(SongSuggestions.prompt("hindi songs").contains("real"))
    }
}
