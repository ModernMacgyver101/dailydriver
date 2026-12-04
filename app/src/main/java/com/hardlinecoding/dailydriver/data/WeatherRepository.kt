package com.hardlinecoding.dailydriver.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class WeatherInfo(
    val temperatureF: Int? = null,
    val condition: String = "",
    val updatedAtMs: Long? = null,
) {
    val hudText: String
        get() = when {
            temperatureF == null -> "--F"
            condition.isNotBlank() -> "${temperatureF}F $condition"
            else -> "${temperatureF}F"
        }

    val displayTemp: String
        get() = temperatureF?.let { "$it°F" } ?: "--°F"

    val displayCondition: String
        get() = condition.ifBlank { if (temperatureF == null) "Unavailable" else "Clear" }
}

object WeatherRepository {
    private const val TAG = "WeatherRepository"
    private const val REFRESH_INTERVAL_MS = 10 * 60 * 1000L // 10 minutes

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _weatherInfoFlow = MutableStateFlow(WeatherInfo())
    val weatherInfoFlow: StateFlow<WeatherInfo> = _weatherInfoFlow.asStateFlow()

    private val _weatherFlow = MutableStateFlow("--F")
    val weatherFlow: StateFlow<String> = _weatherFlow.asStateFlow()

    val weatherString: String
        get() = _weatherFlow.value

    val currentWeatherInfo: WeatherInfo
        get() = _weatherInfoFlow.value

    @Volatile
    private var lastFetchMs: Long = 0L

    @Volatile
    private var isFetching: Boolean = false

    @SuppressLint("MissingPermission")
    fun updateWeather(
        context: Context,
        force: Boolean = false,
        onUpdated: (() -> Unit)? = null,
    ) {
        val now = System.currentTimeMillis()
        if (!force && (isFetching || (now - lastFetchMs) < REFRESH_INTERVAL_MS && _weatherFlow.value != "--F")) {
            return
        }
        isFetching = true

        val appContext = context.applicationContext
        scope.launch {
            try {
                val hasLocationPermission =
                    ContextCompat.checkSelfPermission(
                        appContext,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ) == PackageManager.PERMISSION_GRANTED ||
                        ContextCompat.checkSelfPermission(
                            appContext,
                            Manifest.permission.ACCESS_FINE_LOCATION,
                        ) == PackageManager.PERMISSION_GRANTED

                val location: Location? = if (hasLocationPermission) {
                    val locationManager =
                        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                    runCatching {
                        locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                            ?: locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    }.getOrNull()
                } else {
                    null
                }

                val lat = location?.latitude ?: 40.7128 // Default NYC fallback
                val lon = location?.longitude ?: -74.0060

                val url = URL(
                    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current_weather=true&temperature_unit=fahrenheit",
                )
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5_000
                    readTimeout = 5_000
                    requestMethod = "GET"
                }
                val response = try {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    conn.disconnect()
                }

                val json = JSONObject(response)
                val current = json.getJSONObject("current_weather")
                val temp = current.getDouble("temperature").toInt()
                val weatherCode = current.optInt("weathercode", 0)
                val condition = weatherCodeToLabel(weatherCode)
                val updatedAt = System.currentTimeMillis()

                val info = WeatherInfo(
                    temperatureF = temp,
                    condition = condition,
                    updatedAtMs = updatedAt,
                )
                _weatherInfoFlow.value = info
                _weatherFlow.value = info.hudText
                lastFetchMs = updatedAt
                onUpdated?.invoke()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to refresh weather: ${e.message}")
            } finally {
                isFetching = false
            }
        }
    }

    internal fun weatherCodeToLabel(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly Clear"
        2 -> "Partly Cloudy"
        3 -> "Cloudy"
        45, 48 -> "Foggy"
        51 -> "Light Drizzle"
        53, 55 -> "Drizzle"
        56, 57 -> "Freezing Drizzle"
        61 -> "Light Rain"
        63 -> "Rain"
        65 -> "Heavy Rain"
        66, 67 -> "Freezing Rain"
        71 -> "Light Snow"
        73 -> "Snow"
        75 -> "Heavy Snow"
        77 -> "Snow Grains"
        80, 81, 82 -> "Rain Showers"
        85, 86 -> "Snow Showers"
        95 -> "Thunderstorm"
        96, 99 -> "Severe Thunderstorm"
        else -> "Unknown"
    }
}
