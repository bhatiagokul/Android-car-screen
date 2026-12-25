package com.dipesh.carlauncher

import android.content.Intent
import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

// Change these to make it yours
const val DRIVER = "Dipesh"
const val CAR = "Honda City"
const val HOME_LAT = 28.61   // used until GPS has a fix (Delhi)
const val HOME_LON = 77.21
val Accent = Color(0xFF1E9E73)

var night by mutableStateOf(false)
val Ink get() = if (night) Color(0xFFF0F3F2) else Color(0xFF111414)
val Soft get() = if (night) Color(0xFF9AA5A1) else Color(0xFF5F6865)
val CardColor get() = if (night) Color(0xE61B2220) else Color(0xE6F7F9F8)

class MainActivity : ComponentActivity() {
    private var speed by mutableStateOf(0)
    private var metres by mutableStateOf(0f)
    private var here by mutableStateOf<Location?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // Scales the whole design to fit any head unit screen
            BoxWithConstraints {
                val scale = minOf(constraints.maxHeight / 480f, constraints.maxWidth / 900f)
                CompositionLocalProvider(LocalDensity provides Density(scale, 1f)) { Home() }
            }
        }
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent) }
    }
    private fun category(name: String) =
        Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, name)

    private fun media(key: Int) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }

    @SuppressLint("MissingPermission")
    @Composable
    fun Gps() {
        val fine = Manifest.permission.ACCESS_FINE_LOCATION
        var allowed by remember {
            mutableStateOf(checkCallingOrSelfPermission(fine) == PackageManager.PERMISSION_GRANTED)
        }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            allowed = it[fine] == true
        }
        LaunchedEffect(Unit) {
            if (!allowed) ask.launch(arrayOf(fine, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        DisposableEffect(allowed) {
            val manager = getSystemService(LOCATION_SERVICE) as LocationManager
            val listener = object : LocationListener {
                override fun onLocationChanged(l: Location) {
                    val moving = l.hasSpeed() && l.speed > 1.4f
                    speed = if (moving) (l.speed * 3.6f).toInt() else 0
                    here?.let { if (moving) metres += it.distanceTo(l) }
                    here = l
                }
                @Deprecated("Needed on old Android")
                override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                override fun onProviderEnabled(p: String) {}
                override fun onProviderDisabled(p: String) { speed = 0 }
            }
            if (allowed) runCatching {
                manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener)
            }
            onDispose { manager.removeUpdates(listener) }
        }
    }

    private fun fetchWeather(lat: Double, lon: Double): Pair<String, String> {
        val json = JSONObject(URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min" +
            "&timezone=auto&forecast_days=1").readText())
        val current = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        val sky = when (current.getInt("weather_code")) {
            0 -> "Clear"
            1, 2 -> "Partly cloudy"
            3 -> "Cloudy"
            45, 48 -> "Fog"
            in 51..67, in 80..82 -> "Rain"
            in 95..99 -> "Thunderstorm"
            else -> "Snow"
        }
        val high = daily.getJSONArray("temperature_2m_max").getDouble(0).toInt()
        val low = daily.getJSONArray("temperature_2m_min").getDouble(0).toInt()
        return "${current.getDouble("temperature_2m").toInt()}°" to "$sky, $high° / $low°"
    }

    @Composable
    fun Home() {
        var showApps by remember { mutableStateOf(false) }
        var now by remember { mutableStateOf(Date()) }
        var weather by remember { mutableStateOf("--" to "Waiting for internet") }
        LaunchedEffect(Unit) {
            while (true) {
                now = Date()
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                night = hour >= 19 || hour < 6
                delay(1000)
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                val result = withContext(Dispatchers.IO) {
                    runCatching { fetchWeather(here?.latitude ?: HOME_LAT, here?.longitude ?: HOME_LON) }
                }
                result.onSuccess { weather = it }
                delay(if (result.isSuccess) 1_800_000L else 60_000L)
            }
        }
        Gps()
        BackHandler { showApps = false }

        val wall = if (night) listOf(Color(0xFF0B1211), Color(0xFF17302A))
                   else listOf(Color(0xFFE9ECEB), Color(0xFFBFD8CF))
        Row(Modifier.fillMaxSize().background(Brush.verticalGradient(wall)).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.width(72.dp).fillMaxHeight()
                .border(1.dp, Accent, RoundedCornerShape(18.dp)),
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally) {
                Dock(Icons.Rounded.Home, "Home") { showApps = false }
                Dock(Icons.Rounded.Apps, "Apps") { showApps = true }
                Dock(Icons.Rounded.VolumeUp, "Volume") {
                    (getSystemService(AUDIO_SERVICE) as AudioManager).adjustVolume(
                        AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
                }
                Dock(Icons.Rounded.MusicNote, "Music") { open(category(Intent.CATEGORY_APP_MUSIC)) }
                Dock(Icons.Rounded.Navigation, "Maps") { open(category(Intent.CATEGORY_APP_MAPS)) }
                Dock(Icons.Rounded.Bluetooth, "Bluetooth") { open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            }
            if (showApps) Apps() else {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Panel(Modifier.weight(1.2f).fillMaxWidth()) {
                        Text(SimpleDateFormat("h:mm", Locale.getDefault()).format(now), fontSize = 64.sp, color = Ink)
                        Text(SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now), fontSize = 16.sp, color = Soft)
                        Text("Hello, $DRIVER", fontSize = 16.sp, color = Accent)
                    }
                    Panel(Modifier.weight(1f).fillMaxWidth()) {
                        Text(weather.first, fontSize = 44.sp, color = Ink)
                        Text(weather.second, fontSize = 16.sp, color = Soft)
                    }
                    Panel(Modifier.weight(1f).fillMaxWidth().clickable { metres = 0f }) {
                        Text("$speed km/h", fontSize = 36.sp, color = Ink)
                        Text("Trip %.1f km. Tap to reset.".format(metres / 1000), fontSize = 15.sp, color = Soft)
                    }
                }
                Column(Modifier.weight(2f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Panel(Modifier.weight(1f).fillMaxWidth()) {
                        Car(Modifier.fillMaxWidth().weight(1f))
                        Text(CAR, fontSize = 24.sp, color = Soft,
                            modifier = Modifier.align(Alignment.CenterHorizontally))
                    }
                    Row(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(20.dp)).background(CardColor),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically) {
                        Dock(Icons.Rounded.SkipPrevious, "Previous") { media(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
                        Dock(Icons.Rounded.PlayArrow, "Play or pause") { media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
                        Dock(Icons.Rounded.SkipNext, "Next") { media(KeyEvent.KEYCODE_MEDIA_NEXT) }
                    }
                }
            }
        }
    }

    @Composable
    fun Dock(icon: ImageVector, label: String, onClick: () -> Unit) {
        Box(Modifier.size(64.dp).clickable(onClick = onClick), Alignment.Center) {
            Icon(icon, label, Modifier.size(36.dp), tint = Ink)
        }
    }

    @Composable
    fun Panel(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
        Column(modifier.clip(RoundedCornerShape(20.dp)).background(CardColor).padding(16.dp),
            verticalArrangement = Arrangement.Center, content = content)
    }

    @Composable
    fun Car(modifier: Modifier) {
        Canvas(modifier) {
            val w = size.width
            val h = minOf(size.height, w * 0.45f)
            val top = (size.height - h) / 2
            fun p(x: Float, y: Float) = Offset(w * x, top + h * y)
            fun shape(vararg pts: Offset) = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                pts.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            drawPath(shape(p(.03f, .55f), p(.25f, .42f), p(.45f, .15f), p(.70f, .15f),
                p(.93f, .40f), p(.97f, .72f), p(.04f, .72f)), Brush.verticalGradient(listOf(Color.White, Color(0xFFA9B1AE)), top, top + h))
            drawPath(shape(p(.36f, .39f), p(.47f, .21f), p(.69f, .21f), p(.82f, .39f)), Color(0xFF8E9693))
            listOf(.23f, .77f).forEach {
                drawCircle(Color(0xFF111414), h * .17f, p(it, .73f))
                drawCircle(Color.LightGray, h * .11f, p(it, .73f))
            }
        }
    }

    @Composable
    fun RowScope.Apps() {
        val apps = remember {
            val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            packageManager.queryIntentActivities(main, 0)
                .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
                .sortedBy { it.first.lowercase() }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(apps) { (name, pkg) ->
                Text(name, fontSize = 22.sp, color = Ink, modifier = Modifier.fillMaxWidth()
                    .clickable { packageManager.getLaunchIntentForPackage(pkg)?.let { open(it) } }
                    .padding(16.dp))
            }
        }
    }
}
