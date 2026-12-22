package com.seekit.siz

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

/** "weather today / tomorrow / in Delhi" and the manual-city fallback command. Pure parsing. */
internal data class WeatherRequest(val city: String?, val dayOffset: Int) {
    companion object {
        private val weatherWord = Regex("\\b(weather|forecast|temperature|rain|raining)\\b", RegexOption.IGNORE_CASE)
        private val cityPattern = Regex(
            "\\b(?:in|at|for)\\s+([a-z][a-z .'-]{1,40}?)(?:\\s+(?:today|tomorrow|now|please))?[?.!]*$",
            RegexOption.IGNORE_CASE,
        )
        private val setCity = Regex(
            "^(?:please\\s+)?(?:set\\s+(?:my\\s+)?(?:weather\\s+)?city\\s+to|my\\s+(?:weather\\s+)?city\\s+is)\\s+(.+?)[?.!]*$",
            RegexOption.IGNORE_CASE,
        )

        /** Returns the city to remember, for "set my weather city to Delhi". */
        fun parseSetCity(raw: String): String? =
            setCity.matchEntire(raw.trim())?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }

        fun parse(raw: String): WeatherRequest? {
            val text = raw.trim()
            if (parseSetCity(text) != null) return null
            if (!weatherWord.containsMatchIn(text)) return null
            // Actions mentioning weather ("open weather app") are not weather questions.
            if (Regex("^\\s*(open|launch|play|call|message|send)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) return null
            val offset = if (Regex("\\btomorrow\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) 1 else 0
            val city = cityPattern.find(text)?.groupValues?.get(1)?.trim()
                ?.takeUnless { it.equals("today", true) || it.equals("tomorrow", true) }
            return WeatherRequest(city?.takeIf { it.isNotBlank() }, offset)
        }
    }
}

internal object WeatherPrefs {
    const val CITY_KEY = "weatherCity"
    private const val LAT_KEY = "weatherLat"
    private const val LON_KEY = "weatherLon"

    fun manualCity(context: Context): String =
        context.getSharedPreferences("siz", Context.MODE_PRIVATE).getString(CITY_KEY, "").orEmpty().trim()

    fun setManualCity(context: Context, city: String) {
        context.getSharedPreferences("siz", Context.MODE_PRIVATE).edit().putString(CITY_KEY, city.trim()).apply()
    }

    /** Last coarse fix, rounded to ~1 km. Only ever written after the user grants coarse location. */
    fun cachedFix(context: Context): Pair<Double, Double>? {
        val prefs = context.getSharedPreferences("siz", Context.MODE_PRIVATE)
        if (!prefs.contains(LAT_KEY)) return null
        return prefs.getFloat(LAT_KEY, 0f).toDouble() to prefs.getFloat(LON_KEY, 0f).toDouble()
    }

    fun cacheFix(context: Context, lat: Double, lon: Double) {
        fun round(v: Double) = (v * 100).roundToInt() / 100f
        context.getSharedPreferences("siz", Context.MODE_PRIVATE).edit()
            .putFloat(LAT_KEY, round(lat)).putFloat(LON_KEY, round(lon)).apply()
    }
}

internal data class WeatherPlace(val label: String, val latitude: Double, val longitude: Double)

internal data class WeatherHour(val timeLabel: String, val tempC: Double, val rainChance: Int?, val code: Int)

internal data class WeatherReport(
    val placeLabel: String,
    val dayOffset: Int,
    val currentTempC: Double?,
    val currentCode: Int?,
    val highC: Double?,
    val lowC: Double?,
    val rainChance: Int?,
    val dayCode: Int?,
    val hours: List<WeatherHour>,
) {
    fun toCard(): SizListCard {
        val day = if (dayOffset == 1) "Tomorrow" else "Today"
        val headline = when {
            dayOffset == 0 && currentTempC != null ->
                "${currentTempC.roundToInt()}°C · ${WeatherClient.condition(currentCode)}"
            highC != null && lowC != null ->
                "${lowC.roundToInt()}–${highC.roundToInt()}°C · ${WeatherClient.condition(dayCode)}"
            else -> WeatherClient.condition(dayCode ?: currentCode)
        }
        val detail = buildList {
            if (highC != null && lowC != null) add("H ${highC.roundToInt()}° · L ${lowC.roundToInt()}°")
            rainChance?.let { add("Rain $it%") }
        }.joinToString(" · ")
        return SizListCard(
            title = "Weather · $placeLabel · $day",
            headline = if (detail.isBlank()) headline else "$headline\n$detail",
            rows = hours.map { hour ->
                SizListRow(
                    id = "hour-${hour.timeLabel}",
                    title = "${hour.timeLabel} · ${hour.tempC.roundToInt()}°C",
                    subtitle = listOfNotNull(
                        WeatherClient.condition(hour.code),
                        hour.rainChance?.let { "rain $it%" },
                    ).joinToString(" · "),
                )
            },
            emptyText = "No hourly forecast returned.",
            footer = "Open-Meteo · keyless forecast",
        )
    }
}

/** Open-Meteo (keyless) geocoding + forecast. Parsing/URL building are pure and unit-tested. */
internal object WeatherClient {
    fun geocodeUrl(city: String): String =
        "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(city, "UTF-8")}" +
            "&count=1&language=en&format=json"

    fun forecastUrl(latitude: Double, longitude: Double): String =
        "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude" +
            "&current=temperature_2m,weather_code" +
            "&hourly=temperature_2m,precipitation_probability,weather_code" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code" +
            "&forecast_days=3&timezone=auto"

    fun parseGeocode(json: String): WeatherPlace? {
        val results = JSONObject(json).optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.getJSONObject(0)
        val label = listOf(first.optString("name"), first.optString("admin1"), first.optString("country"))
            .filter { it.isNotBlank() }.distinct().joinToString(", ")
        if (label.isBlank() || !first.has("latitude") || !first.has("longitude")) return null
        return WeatherPlace(label, first.getDouble("latitude"), first.getDouble("longitude"))
    }

    fun parseForecast(json: String, placeLabel: String, dayOffset: Int): WeatherReport {
        val root = JSONObject(json)
        val current = root.optJSONObject("current")
        val daily = root.optJSONObject("daily")
        fun dailyDouble(key: String): Double? =
            daily?.optJSONArray(key)?.takeIf { it.length() > dayOffset && !it.isNull(dayOffset) }
                ?.getDouble(dayOffset)
        fun dailyInt(key: String): Int? =
            daily?.optJSONArray(key)?.takeIf { it.length() > dayOffset && !it.isNull(dayOffset) }
                ?.getInt(dayOffset)
        val dayDate = daily?.optJSONArray("time")?.optString(dayOffset).orEmpty()
        val currentTime = current?.optString("time").orEmpty()
        val hours = mutableListOf<WeatherHour>()
        val hourly = root.optJSONObject("hourly")
        val times = hourly?.optJSONArray("time")
        if (hourly != null && times != null && dayDate.isNotBlank()) {
            val temps = hourly.optJSONArray("temperature_2m")
            val rain = hourly.optJSONArray("precipitation_probability")
            val codes = hourly.optJSONArray("weather_code")
            for (i in 0 until times.length()) {
                val time = times.optString(i) // "2026-12-22T14:00" in the place's timezone
                if (!time.startsWith(dayDate)) continue
                if (dayOffset == 0 && currentTime.isNotBlank() && time < currentTime) continue
                if (temps == null || temps.isNull(i)) continue
                hours += WeatherHour(
                    timeLabel = time.substringAfter('T').take(5),
                    tempC = temps.getDouble(i),
                    rainChance = rain?.takeIf { !it.isNull(i) }?.getInt(i),
                    code = codes?.takeIf { !it.isNull(i) }?.getInt(i) ?: -1,
                )
                if (hours.size >= 6) break
            }
        }
        return WeatherReport(
            placeLabel = placeLabel,
            dayOffset = dayOffset,
            currentTempC = current?.takeIf { !it.isNull("temperature_2m") }?.getDouble("temperature_2m"),
            currentCode = current?.takeIf { !it.isNull("weather_code") }?.getInt("weather_code"),
            highC = dailyDouble("temperature_2m_max"),
            lowC = dailyDouble("temperature_2m_min"),
            rainChance = dailyInt("precipitation_probability_max"),
            dayCode = dailyInt("weather_code"),
            hours = hours,
        )
    }

    /** WMO weather-code labels (Open-Meteo). */
    fun condition(code: Int?): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61, 63, 65 -> "Rain"
        66, 67 -> "Freezing rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "Conditions unavailable"
    }

    fun fetchPlace(city: String): WeatherPlace? = parseGeocode(get(geocodeUrl(city)))

    fun fetchReport(place: WeatherPlace, dayOffset: Int): WeatherReport =
        parseForecast(get(forecastUrl(place.latitude, place.longitude)), place.label, dayOffset)

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 6_000
            connection.readTimeout = 9_000
            connection.setRequestProperty("User-Agent", "Siz/0.9 (Android; Open-Meteo weather)")
            require(connection.responseCode in 200..299) { "Weather service returned ${connection.responseCode}" }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

/** Coarse location only, opt-in. Never requests permission itself; MainActivity owns the prompt. */
internal object CoarseLocation {
    fun granted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Last-known coarse fix (network/passive), falling back to the cached rounded fix. */
    fun lastKnown(context: Context): Pair<Double, Double>? {
        if (granted(context)) {
            val manager = context.getSystemService(LocationManager::class.java)
            val fix = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .firstNotNullOfOrNull { provider ->
                    runCatching { manager?.getLastKnownLocation(provider) }.getOrNull()
                }
            if (fix != null) {
                WeatherPrefs.cacheFix(context, fix.latitude, fix.longitude)
                return fix.latitude to fix.longitude
            }
        }
        return WeatherPrefs.cachedFix(context)
    }
}
