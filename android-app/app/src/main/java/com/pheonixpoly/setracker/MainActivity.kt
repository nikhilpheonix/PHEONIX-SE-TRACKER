package com.pheonixpoly.setracker

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.pheonixpoly.setracker.location.ShiftLocationService
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.*

// Embedded Google Apps Script Web App URL (5 TB Office Drive + Sheet Sync)
const val APPS_SCRIPT_URL = "https://script.google.com/macros/s/AKfycbzYre5EOPcKchVdM2vsQr4_MAmuXdVKIYpvpLuxd3zMQpVGGTQzxzHEPCVr6HVDsO2brA/exec"

// Professional Settled Dark Slate Palette
private val AppBg = Color(0xFF0B1120)
private val CardBg = Color(0xFF131D31)
private val AccentAmber = Color(0xFFF59E0B)
private val AccentCyan = Color(0xFF22D3EE)
private val AccentGreen = Color(0xFF10B981)
private val AccentRed = Color(0xFFEF4444)
private val MutedText = Color(0xFF94A3B8)

val EsriDarkGrayTileSource = object : OnlineTileSourceBase(
    "EsriDarkGray", 0, 16, 256, "",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        return baseUrl +
            MapTileIndex.getZoom(pMapTileIndex) + "/" +
            MapTileIndex.getY(pMapTileIndex) + "/" +
            MapTileIndex.getX(pMapTileIndex)
    }
}

data class AdminAccount(val username: String, val password: String)

data class PjpShop(
    val id: Int,
    val shopName: String,
    val location: String,
    val visitDay: String = "Thursday-2",
    val status: String = "PENDING",
    val photoBitmap: Bitmap? = null,
    val visitTime: String = "",
    val visitMillis: Long = 0L,
    val lat: Double? = null,
    val lng: Double? = null,
    val address: String = "",
    val description: String = ""
)

data class ExecutiveMember(
    val id: Int,
    val name: String,
    val password: String,
    val district: String,
    val stage: String,
    val routeDay: String = "Thursday-2",
    val active: Boolean = true,
    val pjpShops: List<PjpShop> = emptyList()
)

data class VisitRecord(
    val stopNumber: Int,
    val shopName: String,
    val time: String,
    val millis: Long,
    val lat: Double,
    val lng: Double,
    val address: String,
    val description: String,
    val photo: Bitmap? = null,
    val isNonPjp: Boolean = false,
    val gstNumber: String = ""
)

data class DailyExecutiveReport(
    val date: String,
    val executiveName: String,
    val district: String,
    val routeDay: String,
    val startOdo: Double,
    val startTime: String = "",
    val startLat: Double? = null,
    val startLng: Double? = null,
    val startAddress: String = "",
    val startPhoto: Bitmap? = null,
    val endOdo: Double? = null,
    val visits: List<VisitRecord> = emptyList(),
    val pendingShops: List<PjpShop> = emptyList(),
    val endLat: Double? = null,
    val endLng: Double? = null,
    val endAddress: String = "",
    val endTime: String = "",
    val endPhoto: Bitmap? = null,
    val lastLat: Double? = null,
    val lastLng: Double? = null,
    val lastAddress: String = "",
    val lastUpdatedTime: String = ""
) {
    val travelledKm: Double
        get() = if (endOdo != null && endOdo >= startOdo) {
            ((endOdo - startOdo) * 10.0).roundToInt() / 10.0
        } else 0.0
}

fun todayDateString(): String = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
fun currentTimeString(): String = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())

fun formatDurationGap(prevMillis: Long, currMillis: Long): String {
    if (prevMillis <= 0L || currMillis <= prevMillis) return ""
    val mins = ((currMillis - prevMillis) / 60000L).toInt()
    return if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
}

fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2).pow(2)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return ((r * c) * 10.0).roundToInt() / 10.0
}

// Fetch real road-by-road route from OSRM (Free, no API key)
fun fetchRoadRouteAsync(
    points: List<GeoPoint>,
    onResult: (List<GeoPoint>, Double) -> Unit
) {
    if (points.size < 2) {
        onResult(points, 0.0)
        return
    }
    thread {
        try {
            val coordsStr = points.joinToString(";") {
                String.format(Locale.US, "%.6f,%.6f", it.longitude, it.latitude)
            }
            val urlStr = "https://router.project-osrm.org/route/v1/driving/$coordsStr?overview=full&geometries=geojson"
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 7000
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val json = JSONObject(body)
            val routes = json.getJSONArray("routes")
            if (routes.length() > 0) {
                val routeObj = routes.getJSONObject(0)
                val distKm = ((routeObj.getDouble("distance") / 1000.0) * 10.0).roundToInt() / 10.0
                val geomCoords = routeObj.getJSONObject("geometry").getJSONArray("coordinates")
                val roadPoints = mutableListOf<GeoPoint>()
                for (i in 0 until geomCoords.length()) {
                    val pair = geomCoords.getJSONArray(i)
                    roadPoints.add(GeoPoint(pair.getDouble(1), pair.getDouble(0)))
                }
                onResult(roadPoints, distKm)
                return@thread
            }
        } catch (_: Exception) { }

        // Fallback to straight segments if offline
        var sum = 0.0
        for (i in 1 until points.size) {
            sum += haversineKm(points[i - 1].latitude, points[i - 1].longitude, points[i].latitude, points[i].longitude)
        }
        onResult(points, (sum * 10.0).roundToInt() / 10.0)
    }
}

// Custom Pin + Dark Label Callout rendered cleanly directly on the map
fun createLabeledPinDrawable(
    context: Context,
    fillColor: Int,
    badgeText: String,
    titleLine: String,
    subLine: String
): BitmapDrawable {
    val labelWidth = 310
    val labelHeight = 76
    val pinRadius = 22f
    val totalHeight = (labelHeight + 8 + pinRadius * 2).toInt()
    val bmp = Bitmap.createBitmap(labelWidth, totalHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    // Floating dark pill label above pin
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(230, 11, 17, 32)
        style = Paint.Style.FILL
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    val rect = RectF(4f, 4f, (labelWidth - 4).toFloat(), labelHeight.toFloat())
    canvas.drawRoundRect(rect, 14f, 14f, bgPaint)
    canvas.drawRoundRect(rect, 14f, 14f, borderPaint)

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 22f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(34, 211, 238)
        textSize = 18f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }

    canvas.drawText(titleLine.take(24), 16f, 32f, titlePaint)
    canvas.drawText(subLine.take(29), 16f, 59f, subPaint)

    // Circular pin below pill
    val cx = labelWidth / 2f
    val cy = labelHeight + 8f + pinRadius
    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor; alpha = 95 }
    canvas.drawCircle(cx, cy, pinRadius + 5f, glowPaint)
    val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
    canvas.drawCircle(cx, cy, pinRadius, pinPaint)
    val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        textSize = 21f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val yPos = cy - (badgePaint.descent() + badgePaint.ascent()) / 2f
    canvas.drawText(badgeText, cx, yPos, badgePaint)

    return BitmapDrawable(context.resources, bmp)
}

fun syncToGoogleSheetAsync(
    date: String, time: String, executive: String, district: String,
    stop: String, shop: String, lat: Double, lng: Double,
    address: String, description: String, startOdo: String, endOdo: String,
    gstNumber: String, isNonPjp: Boolean, bitmap: Bitmap?
) {
    if (APPS_SCRIPT_URL.isBlank()) return
    thread {
        try {
            val payload = JSONObject().apply {
                put("date", date); put("time", time); put("executive", executive)
                put("district", district); put("stop", stop); put("shop", shop)
                put("lat", lat); put("lng", lng); put("address", address)
                put("description", if (isNonPjp) "[NON-PJP | GST: $gstNumber] $description" else description)
                put("startOdo", startOdo); put("endOdo", endOdo)
                if (bitmap != null) {
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
                    put("photoBase64", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
                }
            }
            val conn = (URL(APPS_SCRIPT_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 8000; readTimeout = 8000
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            conn.responseCode
            conn.disconnect()
        } catch (_: Exception) { }
    }
}

@SuppressLint("MissingPermission")
fun getBestLastLocation(context: Context): Location? {
    return try {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val gps = if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) else null
        val net = if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) else null
        when {
            gps != null && net != null -> if (gps.time >= net.time) gps else net
            gps != null -> gps
            else -> net
        }
    } catch (_: Exception) { null }
}

@Suppress("DEPRECATION")
fun getAddressFromLatLng(context: Context, lat: Double, lng: Double): String {
    return try {
        val geocoder = Geocoder(context, Locale.getDefault())
        val list = geocoder.getFromLocation(lat, lng, 1)
        if (!list.isNullOrEmpty()) {
            val addr = list[0]
            listOfNotNull(addr.subLocality, addr.locality, addr.subAdminArea, addr.postalCode)
                .distinct().joinToString(", ")
        } else "Karnataka, India"
    } catch (_: Exception) { "Karnataka, India" }
}

fun stampGpsOnBitmap(
    original: Bitmap, shopName: String, executiveName: String,
    lat: Double, lng: Double, address: String, gstLabel: String = ""
): Bitmap {
    val targetWidth = 1080
    val scale = targetWidth.toFloat() / original.width.coerceAtLeast(1)
    val scaledHeight = (original.height * scale).toInt().coerceAtLeast(720)
    val scaledPhoto = Bitmap.createScaledBitmap(original, targetWidth, scaledHeight, true)

    val barHeight = if (gstLabel.isNotBlank()) 290 else 250
    val finalBitmap = Bitmap.createBitmap(targetWidth, scaledHeight + barHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(finalBitmap)
    canvas.drawBitmap(scaledPhoto, 0f, 0f, null)

    val bgPaint = Paint().apply { color = android.graphics.Color.rgb(11, 17, 32); style = Paint.Style.FILL }
    canvas.drawRect(RectF(0f, scaledHeight.toFloat(), targetWidth.toFloat(), (scaledHeight + barHeight).toFloat()), bgPaint)

    val linePaint = Paint().apply { color = android.graphics.Color.rgb(34, 211, 238); strokeWidth = 6f }
    canvas.drawLine(0f, scaledHeight.toFloat(), targetWidth.toFloat(), scaledHeight.toFloat(), linePaint)

    val titlePaint = Paint().apply {
        color = android.graphics.Color.rgb(245, 158, 11); textSize = 42f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); isAntiAlias = true
    }
    val bodyPaint = Paint().apply { color = android.graphics.Color.WHITE; textSize = 31f; isAntiAlias = true }

    val ts = SimpleDateFormat("dd.MM.yyyy  hh:mm a", Locale.getDefault()).format(Date())
    val latStr = String.format(Locale.US, "%.5f", lat)
    val lngStr = String.format(Locale.US, "%.5f", lng)
    val x = 36f; var y = scaledHeight + 56f
    canvas.drawText(shopName.take(36), x, y, titlePaint); y += 50f
    canvas.drawText("SE: $executiveName   |   $ts", x, y, bodyPaint); y += 48f
    canvas.drawText("GPS: $latStr, $lngStr", x, y, bodyPaint); y += 48f
    canvas.drawText(address.take(48), x, y, bodyPaint)
    if (gstLabel.isNotBlank()) {
        y += 46f
        canvas.drawText("NON-PJP  |  GST: ${gstLabel.take(20)}", x, y, titlePaint)
    }
    return finalBitmap
}

fun parseExcelPjp(rawText: String, defaultDistrict: String, defaultDay: String): List<PjpShop> {
    val result = mutableListOf<PjpShop>()
    var counter = 1
    rawText.lines().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return@forEach
        if (trimmed.contains("COMPANY NAME", ignoreCase = true) || trimmed.contains("SL NO", ignoreCase = true)) return@forEach
        if (trimmed.contains("\t")) {
            val cols = trimmed.split("\t").map { it.trim() }
            val shopName: String; val taluk: String; val visitDay: String
            if (cols.size >= 7) {
                shopName = cols[4]; taluk = cols[5].ifBlank { cols[2].ifBlank { defaultDistrict } }; visitDay = cols[6].ifBlank { defaultDay }
            } else if (cols.size >= 3) {
                shopName = cols[0]; taluk = cols[1].ifBlank { defaultDistrict }; visitDay = cols[2].ifBlank { defaultDay }
            } else {
                shopName = cols[0]; taluk = cols.getOrNull(1)?.ifBlank { defaultDistrict } ?: defaultDistrict; visitDay = defaultDay
            }
            if (shopName.isNotBlank() && !shopName.equals("#N/A", ignoreCase = true)) {
                result.add(PjpShop(counter++, shopName, taluk, visitDay))
            }
        } else {
            val parts = trimmed.split(",", limit = 2)
            val shopName = parts[0].trim()
            val taluk = parts.getOrNull(1)?.trim()?.ifBlank { defaultDistrict } ?: defaultDistrict
            if (shopName.isNotBlank() && !shopName.equals("#N/A", ignoreCase = true)) {
                result.add(PjpShop(counter++, shopName, taluk, defaultDay))
            }
        }
    }
    return result
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().apply {
            osmdroidBasePath = cacheDir
            osmdroidTileCache = File(cacheDir, "tiles")
            userAgentValue = packageName
        }
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentAmber,
                    background = AppBg,
                    surface = CardBg
                )
            ) {
                PheonixAppRoot(
                    onStartShiftGps = {
                        try { startForegroundService(Intent(this, ShiftLocationService::class.java)) } catch (_: Exception) {}
                    },
                    onStopShiftGps = {
                        try {
                            val stopIntent = Intent(this, ShiftLocationService::class.java).apply { action = "STOP_SHIFT" }
                            startService(stopIntent)
                        } catch (_: Exception) {}
                    }
                )
            }
        }
    }
}

@Composable
fun PheonixAppRoot(onStartShiftGps: () -> Unit, onStopShiftGps: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("pheonix_store_v5", Context.MODE_PRIVATE) }

    val admins = remember {
        mutableStateListOf(
            AdminAccount("nikhil", prefs.getString("ADMIN_nikhil", "admin123") ?: "admin123"),
            AdminAccount("shravan", prefs.getString("ADMIN_shravan", "admin123") ?: "admin123")
        )
    }

    var loggedInUser by remember { mutableStateOf<String?>(null) }
    var userRole by remember { mutableStateOf("EXECUTIVE") }
    var shiftStarted by remember { mutableStateOf(false) }
    var startOdoSubmitted by remember { mutableStateOf(false) }
    var startOdoValue by remember { mutableStateOf("") }

    fun getSavedPass(name: String, fallback: String): String =
        prefs.getString("PASS_${name.lowercase()}", fallback) ?: fallback

    val executives = remember {
        mutableStateListOf(
            ExecutiveMember(1, "Ashok Kumar", getSavedPass("Ashok Kumar", "ashok123"), "Tumkur", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(2, "Guru", getSavedPass("Guru", "guru123"), "Dharwad", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(3, "Madhusudhan", getSavedPass("Madhusudhan", "madhu123"), "Tumkur", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(4, "Mallikarjun", getSavedPass("Mallikarjun", "malli123"), "Belgavi", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(5, "Maltesh", getSavedPass("Maltesh", "maltesh123"), "Dharwad", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(6, "Manjunath", getSavedPass("Manjunath", "manju123"), "Mysore", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(7, "Nanjundswamy", getSavedPass("Nanjundswamy", "nanj123"), "Mandya", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(8, "Prajwal", getSavedPass("Prajwal", "prajwal123"), "Chikkaballapur", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(9, "Ranjan", getSavedPass("Ranjan", "ranjan123"), "Bangalore Rural", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(10, "Santhosh", getSavedPass("Santhosh", "santhosh123"), "Kolar", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(11, "Ullas", getSavedPass("Ullas", "ullas123"), "Dakshina Kannada", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(12, "Vikas", getSavedPass("Vikas", "vikas123"), "Hassan", "ACTIVE_PJP", "Thursday-2"),
            ExecutiveMember(13, "Wali", getSavedPass("Wali", "wali123"), "Bagalkot", "ACTIVE_PJP", "Thursday-2")
        )
    }

    val dailyReports = remember {
        val base = System.currentTimeMillis() - 86400000L
        mutableStateListOf(
            DailyExecutiveReport(
                date = "16.12.2026",
                executiveName = "Ashok Kumar",
                district = "Tumakuru",
                routeDay = "Wednesday-2",
                startOdo = 122969.0,
                startTime = "09:31 AM",
                startLat = 13.3379,
                startLng = 77.1173,
                startAddress = "Tumakuru Town",
                endOdo = 123140.0,
                visits = listOf(
                    VisitRecord(1, "Sri Lakshmi Ranganatha Hardware", "11:21 AM", base + 6600000L, 13.5620, 76.9520, "Sira Taluk", "Order placed"),
                    VisitRecord(2, "Mathaji Electricals & Hardware", "11:55 AM", base + 8640000L, 13.6810, 76.8900, "Bukkapatna", "Payment follow-up"),
                    VisitRecord(3, "Siddu Electricals & Hardware", "12:40 PM", base + 11340000L, 13.7020, 76.8850, "Bukkapatna", "New display"),
                    VisitRecord(4, "Balaji Electricals", "01:29 PM", base + 14280000L, 13.7200, 76.8800, "Bukkapatna", "Stock check"),
                    VisitRecord(5, "Harsha Enterprises", "01:41 PM", base + 15000000L, 13.7450, 76.8980, "Maruthinagara, Sira", "Sample given")
                ),
                pendingShops = listOf(
                    PjpShop(99, "Sri Dhananjaya Traders", "Sira Taluk", "Wednesday-2", "MISSED")
                ),
                endLat = 13.3350, endLng = 77.1150, endAddress = "Tumakuru", endTime = "07:33 PM",
                lastLat = 13.3350, lastLng = 77.1150, lastAddress = "Tumakuru", lastUpdatedTime = "07:33 PM"
            )
        )
    }

    val currentExec = executives.find { it.name.equals(loggedInUser, ignoreCase = true) }

    Surface(modifier = Modifier.fillMaxSize(), color = AppBg) {
        when {
            loggedInUser == null -> LoginScreen(admins, executives) { username, isAdmin ->
                loggedInUser = username; userRole = if (isAdmin) "ADMIN" else "EXECUTIVE"
            }
            userRole == "ADMIN" -> AdminScaffoldScreen(
                admins, executives, dailyReports,
                onSaveAdmin = { u, p -> prefs.edit().putString("ADMIN_${u.lowercase()}", p).apply() },
                onSaveExecPass = { u, p -> prefs.edit().putString("PASS_${u.lowercase()}", p).apply() },
                onLogout = { loggedInUser = null }
            )
            !shiftStarted -> ShiftConsentScreen(loggedInUser!!, { onStartShiftGps(); shiftStarted = true }, { loggedInUser = null })
            !startOdoSubmitted -> CompulsoryOdometerScreen(
                title = "Starting Odometer (Compulsory)",
                subtitle = "Enter exact decimal reading & verify GPS photo preview",
                onConfirm = { reading, bmp, lat, lng, addr ->
                    startOdoValue = reading; startOdoSubmitted = true
                    val today = todayDateString(); val now = currentTimeString()
                    val todayPending = currentExec?.pjpShops?.filter { it.visitDay.equals(currentExec.routeDay, true) } ?: emptyList()
                    syncToGoogleSheetAsync(today, now, loggedInUser!!, currentExec?.district ?: "Karnataka", "START", "Starting Odometer", lat, lng, addr, "", reading, "", "", false, bmp)
                    dailyReports.removeAll { it.date == today && it.executiveName.equals(loggedInUser, true) }
                    dailyReports.add(
                        0,
                        DailyExecutiveReport(
                            date = today, executiveName = loggedInUser!!, district = currentExec?.district ?: "Karnataka",
                            routeDay = currentExec?.routeDay ?: "Thursday-2", startOdo = reading.toDoubleOrNull() ?: 0.0,
                            startTime = now, startLat = lat, startLng = lng, startAddress = addr, startPhoto = bmp,
                            pendingShops = todayPending, lastLat = lat, lastLng = lng, lastAddress = addr, lastUpdatedTime = now
                        )
                    )
                }
            )
            else -> ExecutivePjpWorkflowScreen(
                executive = currentExec ?: ExecutiveMember(0, loggedInUser!!, "", "Karnataka", "ACTIVE_PJP"),
                startOdometer = startOdoValue,
                onVisitComplete = { shopId, stampedPhoto, lat, lng, address, time, desc ->
                    val millis = System.currentTimeMillis()
                    val idx = executives.indexOfFirst { it.name.equals(loggedInUser, true) }
                    var visitedShopName = ""
                    if (idx >= 0) {
                        val exec = executives[idx]
                        executives[idx] = exec.copy(pjpShops = exec.pjpShops.map {
                            if (it.id == shopId) {
                                visitedShopName = it.shopName
                                it.copy(status = "VISITED", photoBitmap = stampedPhoto, lat = lat, lng = lng, address = address, visitTime = time, visitMillis = millis, description = desc)
                            } else it
                        })
                    }
                    val today = todayDateString()
                    val rIdx = dailyReports.indexOfFirst { it.date == today && it.executiveName.equals(loggedInUser, true) }
                    val stopNum = if (rIdx >= 0) dailyReports[rIdx].visits.size + 1 else 1
                    syncToGoogleSheetAsync(today, time, loggedInUser!!, currentExec?.district ?: "Karnataka", stopNum.toString(), visitedShopName, lat, lng, address, desc, startOdoValue, "", "", false, stampedPhoto)
                    if (rIdx >= 0) {
                        val r = dailyReports[rIdx]
                        dailyReports[rIdx] = r.copy(
                            visits = r.visits + VisitRecord(stopNum, visitedShopName.ifBlank { "Shop Visit" }, time, millis, lat, lng, address, desc, stampedPhoto, isNonPjp = false),
                            pendingShops = r.pendingShops.filterNot { it.id == shopId },
                            lastLat = lat, lastLng = lng, lastAddress = address, lastUpdatedTime = time
                        )
                    }
                },
                onNonPjpVisitComplete = { shopName, gstNumber, stampedPhoto, lat, lng, address, time, desc ->
                    val millis = System.currentTimeMillis()
                    val today = todayDateString()
                    val rIdx = dailyReports.indexOfFirst { it.date == today && it.executiveName.equals(loggedInUser, true) }
                    val stopNum = if (rIdx >= 0) dailyReports[rIdx].visits.size + 1 else 1
                    syncToGoogleSheetAsync(today, time, loggedInUser!!, currentExec?.district ?: "Karnataka", stopNum.toString(), shopName, lat, lng, address, desc, startOdoValue, "", gstNumber, true, stampedPhoto)
                    if (rIdx >= 0) {
                        val r = dailyReports[rIdx]
                        dailyReports[rIdx] = r.copy(
                            visits = r.visits + VisitRecord(stopNum, shopName, time, millis, lat, lng, address, desc, stampedPhoto, isNonPjp = true, gstNumber = gstNumber),
                            lastLat = lat, lastLng = lng, lastAddress = address, lastUpdatedTime = time
                        )
                    }
                },
                onEndShift = { endOdoStr, endBmp, endLat, endLng, endAddr ->
                    val endVal = endOdoStr.toDoubleOrNull(); val endTime = currentTimeString(); val today = todayDateString()
                    syncToGoogleSheetAsync(today, endTime, loggedInUser!!, currentExec?.district ?: "Karnataka", "END", "Ending Odometer", endLat, endLng, endAddr, "", startOdoValue, endOdoStr, "", false, endBmp)
                    val rIdx = dailyReports.indexOfFirst { it.date == today && it.executiveName.equals(loggedInUser, true) }
                    if (rIdx >= 0 && endVal != null) {
                        dailyReports[rIdx] = dailyReports[rIdx].copy(
                            endOdo = endVal, endLat = endLat, endLng = endLng, endAddress = endAddr,
                            endTime = endTime, endPhoto = endBmp, lastLat = endLat, lastLng = endLng, lastAddress = endAddr, lastUpdatedTime = endTime
                        )
                    }
                    onStopShiftGps(); shiftStarted = false; startOdoSubmitted = false; loggedInUser = null
                }
            )
        }
    }
}

@Composable
fun LoginScreen(admins: List<AdminAccount>, executives: List<ExecutiveMember>, onLogin: (String, Boolean) -> Unit) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    Column(modifier = Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Image(painter = painterResource(id = R.drawable.pheonix_logo), contentDescription = "Logo", modifier = Modifier.size(110.dp).clip(CircleShape))
        Spacer(Modifier.height(16.dp))
        Text("PHEONIX SE TRACKER", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = AccentAmber)
        Text("Phoenix Poly Products Pvt. Ltd.", fontSize = 13.sp, color = MutedText)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(value = username, onValueChange = { username = it; errorMsg = null }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(value = password, onValueChange = { password = it; errorMsg = null }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        if (errorMsg != null) { Spacer(Modifier.height(8.dp)); Text(errorMsg!!, color = AccentRed, fontSize = 12.sp) }
        Spacer(Modifier.height(20.dp))
        Button(onClick = {
            val u = username.trim(); val p = password.trim()
            val admin = admins.find { it.username.equals(u, true) && it.password == p }
            if (admin != null) onLogin(admin.username, true)
            else {
                val exec = executives.find { it.name.equals(u, true) && it.password == p && it.active }
                if (exec != null) onLogin(exec.name, false) else errorMsg = "Invalid Username or Password"
            }
        }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(10.dp)) {
            Text("LOGIN TO SHIFT", fontWeight = FontWeight.Bold, color = Color.Black)
        }
    }
}

@Composable
fun AdminScaffoldScreen(
    admins: MutableList<AdminAccount>, executives: MutableList<ExecutiveMember>, dailyReports: List<DailyExecutiveReport>,
    onSaveAdmin: (String, String) -> Unit, onSaveExecPass: (String, String) -> Unit, onLogout: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }

    if (showSettings) {
        AdminSettingsScreen(admins, executives, onSaveAdmin, onSaveExecPass, { showSettings = false }, onLogout)
        return
    }
    Scaffold(
        containerColor = AppBg,
        bottomBar = {
            NavigationBar(containerColor = CardBg) {
                NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Text("🟢", fontSize = 16.sp) }, label = { Text("Live Info", fontSize = 12.sp, color = if (selectedTab == 0) AccentCyan else MutedText) })
                NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Text("📋", fontSize = 17.sp) }, label = { Text("PJP", fontSize = 12.sp, color = if (selectedTab == 1) AccentAmber else MutedText) })
                NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Text("🗺️", fontSize = 17.sp) }, label = { Text("History", fontSize = 12.sp, color = if (selectedTab == 2) AccentCyan else MutedText) })
            }
        }
    ) { pv ->
        Box(modifier = Modifier.fillMaxSize().padding(pv)) {
            when (selectedTab) {
                0 -> AdminLiveInfoScreen(dailyReports) { showSettings = true }
                1 -> AdminPjpPanelScreen(executives) { showSettings = true }
                2 -> AdminHistoryScreen(dailyReports) { showSettings = true }
            }
        }
    }
}

@Composable
fun AdminTopHeader(title: String, subtitle: String, onOpenSettings: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = AccentAmber)
            Text(subtitle, fontSize = 11.sp, color = MutedText)
        }
        IconButton(onClick = onOpenSettings) { Text("⚙️", fontSize = 22.sp) }
    }
}

@Composable
fun AdminSettingsScreen(
    admins: MutableList<AdminAccount>, executives: MutableList<ExecutiveMember>,
    onSaveAdmin: (String, String) -> Unit, onSaveExecPass: (String, String) -> Unit,
    onBack: () -> Unit, onLogout: () -> Unit
) {
    var newAdminUser by remember { mutableStateOf("") }; var newAdminPass by remember { mutableStateOf("") }
    var newExecName by remember { mutableStateOf("") }; var newExecPass by remember { mutableStateOf("") }; var newExecDist by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().background(AppBg).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("← Back", color = AccentCyan) }
            Text("Settings", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AccentAmber, modifier = Modifier.weight(1f))
            TextButton(onClick = onLogout) { Text("Logout", color = AccentRed) }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Add / Update Admin", color = AccentCyan, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = newAdminUser, onValueChange = { newAdminUser = it }, label = { Text("Username") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = newAdminPass, onValueChange = { newAdminPass = it }, label = { Text("Password") }, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = {
                            if (newAdminUser.isNotBlank() && newAdminPass.isNotBlank()) {
                                val u = newAdminUser.trim(); val p = newAdminPass.trim()
                                val idx = admins.indexOfFirst { it.username.equals(u, true) }
                                if (idx >= 0) admins[idx] = AdminAccount(u, p) else admins.add(AdminAccount(u, p))
                                onSaveAdmin(u, p); newAdminUser = ""; newAdminPass = ""
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Save Admin", color = Color.Black, fontWeight = FontWeight.Bold) }
                        admins.forEach { a ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${a.username} (Admin)", color = Color.White, modifier = Modifier.weight(1f), fontSize = 13.sp)
                                if (admins.size > 1) TextButton(onClick = { admins.remove(a) }) { Text("Remove", color = AccentRed, fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Add New Sales Executive", color = AccentAmber, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = newExecName, onValueChange = { newExecName = it }, label = { Text("Full Name") }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = newExecPass, onValueChange = { newExecPass = it }, label = { Text("Password") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = newExecDist, onValueChange = { newExecDist = it }, label = { Text("District") }, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = {
                            if (newExecName.isNotBlank() && newExecPass.isNotBlank()) {
                                onSaveExecPass(newExecName.trim(), newExecPass.trim())
                                executives.add(ExecutiveMember(executives.size + 1, newExecName.trim(), newExecPass.trim(), newExecDist.ifBlank { "Karnataka" }, "ACTIVE_PJP"))
                                newExecName = ""; newExecPass = ""; newExecDist = ""
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("+ Add Executive", color = Color.Black, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminLiveInfoScreen(dailyReports: List<DailyExecutiveReport>, onOpenSettings: () -> Unit) {
    val today = todayDateString()
    val todayReports = dailyReports.filter { it.date == today }
    var selectedReport by remember { mutableStateOf<DailyExecutiveReport?>(null) }

    if (selectedReport != null) {
        NeonVisualRouteMapScreen(selectedReport!!) { selectedReport = null }
    } else {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            AdminTopHeader("LIVE INFO • $today", "Tap executive to open road map audit report", onOpenSettings)
            if (todayReports.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No executive logged in today yet.", color = MutedText) }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(todayReports) { report ->
                        val isEnded = report.endOdo != null
                        Card(colors = CardDefaults.cardColors(containerColor = CardBg), modifier = Modifier.fillMaxWidth().clickable { selectedReport = report }) {
                            Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(if (isEnded) AccentRed else AccentGreen))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(report.executiveName, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                                    Text("${report.district} • ${report.visits.size} visited • ${report.pendingShops.size} missed", fontSize = 12.sp, color = MutedText)
                                    if (report.lastAddress.isNotBlank()) Text("Now: ${report.lastAddress} (${report.lastUpdatedTime})", fontSize = 11.sp, color = AccentCyan)
                                }
                                Text(if (isEnded) "${report.travelledKm} km" else "LIVE", color = if (isEnded) AccentRed else AccentGreen, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminHistoryScreen(dailyReports: List<DailyExecutiveReport>, onOpenSettings: () -> Unit) {
    var selectedDate by remember { mutableStateOf<String?>(null) }
    var selectedReport by remember { mutableStateOf<DailyExecutiveReport?>(null) }
    val sdf = remember { SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()) }
    val dates = remember(dailyReports.size) {
        dailyReports.map { it.date }.distinct().sortedByDescending { try { sdf.parse(it)?.time ?: 0L } catch (_: Exception) { 0L } }
    }
    when {
        selectedReport != null -> NeonVisualRouteMapScreen(selectedReport!!) { selectedReport = null }
        selectedDate != null -> {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                AdminTopHeader("Audit Reports • $selectedDate", "Tap executive for full road map report", onOpenSettings)
                TextButton(onClick = { selectedDate = null }) { Text("← Back to Dates", color = AccentCyan) }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(dailyReports.filter { it.date == selectedDate }) { report ->
                        Card(colors = CardDefaults.cardColors(containerColor = CardBg), modifier = Modifier.fillMaxWidth().clickable { selectedReport = report }) {
                            Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(report.executiveName, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                                    Text("${report.district} • ${report.visits.size} visits", fontSize = 12.sp, color = MutedText)
                                }
                                Text(if (report.endOdo != null) "${report.travelledKm} km" else "LIVE", color = AccentAmber, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
        else -> {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                AdminTopHeader("REPORT HISTORY", "Select a date to view audit maps", onOpenSettings)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(dates) { dateStr ->
                        val count = dailyReports.count { it.date == dateStr }
                        Card(colors = CardDefaults.cardColors(containerColor = CardBg), modifier = Modifier.fillMaxWidth().clickable { selectedDate = dateStr }) {
                            Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(dateStr, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                                    Text("$count executive report(s)", fontSize = 12.sp, color = MutedText)
                                }
                                Text("→", color = AccentCyan, fontSize = 18.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NeonVisualRouteMapScreen(report: DailyExecutiveReport, onBack: () -> Unit) {
    val context = LocalContext.current
    var photoModalTitle by remember { mutableStateOf<String?>(null) }
    var photoModalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var photoModalSub by remember { mutableStateOf("") }

    var roadPolylinePoints by remember { mutableStateOf<List<GeoPoint>>(emptyList()) }
    var totalRoadKm by remember { mutableStateOf(0.0) }

    val waypoints = remember(report) {
        buildList {
            if (report.startLat != null && report.startLng != null) add(GeoPoint(report.startLat, report.startLng))
            report.visits.forEach { add(GeoPoint(it.lat, it.lng)) }
            if (report.endLat != null && report.endLng != null) add(GeoPoint(report.endLat, report.endLng))
        }
    }

    LaunchedEffect(waypoints) {
        if (waypoints.size >= 2) {
            fetchRoadRouteAsync(waypoints) { pts, distKm ->
                roadPolylinePoints = pts
                totalRoadKm = distKm
            }
        } else {
            roadPolylinePoints = waypoints
            totalRoadKm = 0.0
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(AppBg).padding(12.dp)) {
        // Screenshot-ready Header
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(painter = painterResource(id = R.drawable.pheonix_logo), contentDescription = "Logo", modifier = Modifier.size(44.dp).clip(CircleShape))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("FIELD ROUTE AUDIT | ${report.executiveName.uppercase()}", fontWeight = FontWeight.ExtraBold, color = AccentAmber, fontSize = 14.sp)
                Text("${report.district}, Karnataka • ${report.date}", color = MutedText, fontSize = 11.sp)
            }
            TextButton(onClick = onBack) { Text("Back", color = AccentCyan) }
        }
        Spacer(Modifier.height(8.dp))

        // Esri World Dark Gray Map + Real Road Route + Labeled Pins
        Box(
            modifier = Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(14.dp))
                .border(1.5.dp, AccentCyan.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    MapView(ctx).apply {
                        setTileSource(EsriDarkGrayTileSource)
                        setMultiTouchControls(true)
                        controller.setZoom(13.0)
                    }
                },
                update = { mapView ->
                    mapView.overlays.clear()

                    if (roadPolylinePoints.size >= 2) {
                        val glowLine = Polyline().apply {
                            setPoints(roadPolylinePoints)
                            outlinePaint.color = android.graphics.Color.argb(110, 34, 211, 238)
                            outlinePaint.strokeWidth = 18f
                        }
                        val coreLine = Polyline().apply {
                            setPoints(roadPolylinePoints)
                            outlinePaint.color = android.graphics.Color.rgb(34, 211, 238)
                            outlinePaint.strokeWidth = 7f
                        }
                        mapView.overlays.add(glowLine)
                        mapView.overlays.add(coreLine)
                    }

                    // START Pin
                    if (report.startLat != null && report.startLng != null) {
                        val sp = GeoPoint(report.startLat, report.startLng)
                        mapView.overlays.add(Marker(mapView).apply {
                            position = sp
                            title = "START (${report.startOdo} km)"
                            snippet = report.startTime
                            icon = createLabeledPinDrawable(
                                context,
                                android.graphics.Color.rgb(245, 158, 11),
                                "S",
                                "START: ${report.startOdo} km",
                                "${report.startTime} • Home/Start"
                            )
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        })
                    }

                    // Shop Stop Pins with exact Time + Distance from previous (1st = from Start/Home)
                    report.visits.forEachIndexed { idx, v ->
                        val vp = GeoPoint(v.lat, v.lng)
                        val prevLat = if (idx == 0) (report.startLat ?: v.lat) else report.visits[idx - 1].lat
                        val prevLng = if (idx == 0) (report.startLng ?: v.lng) else report.visits[idx - 1].lng
                        val distKm = haversineKm(prevLat, prevLng, v.lat, v.lng)
                        val distLabel = if (idx == 0) "+${distKm} km from Start" else "+${distKm} km from #${idx}"
                        val pinColor = if (v.isNonPjp) android.graphics.Color.rgb(148, 163, 184) else android.graphics.Color.rgb(16, 185, 129)

                        mapView.overlays.add(Marker(mapView).apply {
                            position = vp
                            title = "${v.stopNumber}. ${v.shopName}"
                            snippet = "${v.time} | $distLabel"
                            icon = createLabeledPinDrawable(
                                context,
                                pinColor,
                                "${v.stopNumber}",
                                "${v.stopNumber}. ${v.shopName}",
                                "${v.time} | +${distKm} km"
                            )
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        })
                    }

                    // END Pin
                    if (report.endLat != null && report.endLng != null) {
                        val ep = GeoPoint(report.endLat, report.endLng)
                        val lastLat = report.visits.lastOrNull()?.lat ?: (report.startLat ?: report.endLat)
                        val lastLng = report.visits.lastOrNull()?.lng ?: (report.startLng ?: report.endLng)
                        val endSegKm = haversineKm(lastLat, lastLng, report.endLat, report.endLng)
                        mapView.overlays.add(Marker(mapView).apply {
                            position = ep
                            title = "END (${report.endOdo} km)"
                            snippet = report.endTime
                            icon = createLabeledPinDrawable(
                                context,
                                android.graphics.Color.rgb(239, 68, 68),
                                "E",
                                "END: ${report.endOdo} km",
                                "${report.endTime} | +${endSegKm} km"
                            )
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        })
                    }

                    if (waypoints.size >= 2) {
                        val box = BoundingBox.fromGeoPoints(waypoints)
                        mapView.post { try { mapView.zoomToBoundingBox(box, true, 100) } catch (_: Exception) {} }
                    } else if (waypoints.size == 1) {
                        mapView.controller.setCenter(waypoints[0])
                        mapView.controller.setZoom(14.5)
                    }
                    mapView.invalidate()
                }
            )
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp)
                    .background(Color(0xE60B1120), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("● PJP", color = AccentGreen, fontSize = 10.sp)
                Text("● Non-PJP", color = MutedText, fontSize = 10.sp)
                Text("● Start", color = AccentAmber, fontSize = 10.sp)
                Text("● End", color = AccentRed, fontSize = 10.sp)
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0E261D)),
                    modifier = Modifier.fillMaxWidth().clickable {
                        photoModalTitle = "Starting Odometer (${report.startOdo} km)"
                        photoModalBitmap = report.startPhoto
                        photoModalSub = "${report.startTime} • ${report.startAddress}"
                    }
                ) {
                    Row(Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(26.dp).clip(CircleShape).background(AccentAmber), contentAlignment = Alignment.Center) {
                            Text("S", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("START ODO: ${report.startOdo} km", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${report.startTime} • ${report.startAddress}", color = MutedText, fontSize = 11.sp)
                        }
                        Text(if (report.startPhoto != null) "📷" else "•", fontSize = 16.sp)
                    }
                }
            }

            items(report.visits.size) { i ->
                val v = report.visits[i]
                val prevLat = if (i == 0) (report.startLat ?: v.lat) else report.visits[i - 1].lat
                val prevLng = if (i == 0) (report.startLng ?: v.lng) else report.visits[i - 1].lng
                val segKm = haversineKm(prevLat, prevLng, v.lat, v.lng)
                val segNote = if (i == 0) "+${segKm} km (from Start)" else "+${segKm} km (from #${i})"
                val timeGap = if (i > 0) formatDurationGap(report.visits[i - 1].millis, v.millis) else ""
                val badgeColor = if (v.isNonPjp) MutedText else AccentGreen

                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    modifier = Modifier.fillMaxWidth().clickable {
                        photoModalTitle = "${v.stopNumber}. ${v.shopName}"
                        photoModalBitmap = v.photo
                        photoModalSub = buildString {
                            append("${v.time} • $segNote\n${v.address}")
                            if (v.isNonPjp) append("\nNon-PJP Counter | GST: ${v.gstNumber}")
                            if (v.description.isNotBlank()) append("\nNote: ${v.description}")
                        }
                    }
                ) {
                    Row(Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(badgeColor), contentAlignment = Alignment.Center) {
                            Text("${v.stopNumber}", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (v.isNonPjp) "${v.shopName} (Non-PJP)" else v.shopName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${v.time}  |  $segNote${if (timeGap.isNotBlank()) "  |  ⏱ $timeGap" else ""}", color = AccentCyan, fontSize = 11.sp)
                            if (v.isNonPjp && v.gstNumber.isNotBlank()) Text("GST: ${v.gstNumber}", color = MutedText, fontSize = 10.sp)
                            if (v.description.isNotBlank()) Text("Note: ${v.description}", color = AccentAmber, fontSize = 11.sp)
                        }
                        Text(if (v.photo != null) "📷" else "•", fontSize = 16.sp)
                    }
                }
            }

            if (report.endOdo != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF2B1418)),
                        modifier = Modifier.fillMaxWidth().clickable {
                            photoModalTitle = "Ending Odometer (${report.endOdo} km)"
                            photoModalBitmap = report.endPhoto
                            photoModalSub = "${report.endTime} • ${report.endAddress}"
                        }
                    ) {
                        Row(Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(26.dp).clip(CircleShape).background(AccentRed), contentAlignment = Alignment.Center) {
                                Text("E", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("END ODO: ${report.endOdo} km", color = AccentRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("${report.endTime} • ${report.endAddress}", color = MutedText, fontSize = 11.sp)
                            }
                            Text(if (report.endPhoto != null) "📷" else "•", fontSize = 16.sp)
                        }
                    }
                }
            }

            if (report.pendingShops.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text("MISSED COUNTERS (${report.pendingShops.size})", color = AccentRed, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                items(report.pendingShops) { missed ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1014)), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(AccentRed))
                            Spacer(Modifier.width(10.dp))
                            Text("${missed.shopName}  •  ${missed.location}", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        // Screenshot-Ready Bottom Dual Total Bar
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardBg)
                .border(1.dp, AccentAmber.copy(alpha = 0.6f), RoundedCornerShape(12.dp)).padding(12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("TOTAL ODOMETER DISTANCE", color = MutedText, fontSize = 9.sp)
                Text(if (report.endOdo != null) "${report.travelledKm} km" else "LIVE", color = AccentAmber, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text("Start: ${report.startOdo} • End: ${report.endOdo ?: "-"}", color = Color.Gray, fontSize = 9.sp)
            }
            Box(Modifier.width(1.dp).height(44.dp).background(Color(0xFF334155)))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("ACTUAL ROUTE DISTANCE (GPS)", color = MutedText, fontSize = 9.sp)
                Text("$totalRoadKm km", color = AccentCyan, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text("${report.visits.size} Visits • ${report.pendingShops.size} Missed", color = Color.Gray, fontSize = 9.sp)
            }
        }
    }

    if (photoModalTitle != null) {
        AlertDialog(
            onDismissRequest = { photoModalTitle = null },
            title = { Text(photoModalTitle!!) },
            text = {
                Column {
                    if (photoModalBitmap != null) {
                        Image(bitmap = photoModalBitmap!!.asImageBitmap(), contentDescription = "Photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(8.dp)))
                    } else Text("No photo captured.", color = Color.Gray)
                    Spacer(Modifier.height(8.dp))
                    Text(photoModalSub, color = Color.LightGray, fontSize = 12.sp)
                }
            },
            confirmButton = { Button(onClick = { photoModalTitle = null }) { Text("Close", color = Color.Black) } }
        )
    }
}

@Composable
fun AdminPjpPanelScreen(executives: MutableList<ExecutiveMember>, onOpenSettings: () -> Unit) {
    var selectedExecForPjp by remember { mutableStateOf<ExecutiveMember?>(null) }
    var routeDayInput by remember { mutableStateOf("Thursday-2") }
    var shopsTextInput by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        AdminTopHeader("WEEKLY PJP UPLOAD", "Paste Excel rows (A–AL) per executive", onOpenSettings)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(executives) { exec ->
                Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
                    Row(Modifier.padding(14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(exec.name, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("${exec.district} • ${exec.routeDay} • ${exec.pjpShops.size} shops", fontSize = 12.sp, color = MutedText)
                        }
                        Button(onClick = { selectedExecForPjp = exec; routeDayInput = exec.routeDay; shopsTextInput = "" }) {
                            Text("Paste PJP", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
    if (selectedExecForPjp != null) {
        val count = remember(shopsTextInput, routeDayInput) { parseExcelPjp(shopsTextInput, selectedExecForPjp!!.district, routeDayInput).size }
        AlertDialog(
            onDismissRequest = { selectedExecForPjp = null },
            title = { Text("Paste Excel PJP: ${selectedExecForPjp!!.name}") },
            text = {
                Column {
                    OutlinedTextField(value = routeDayInput, onValueChange = { routeDayInput = it }, label = { Text("Route Day (e.g. Thursday-2)") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = shopsTextInput, onValueChange = { shopsTextInput = it }, label = { Text("Paste PHNX DEALER DATA rows") }, modifier = Modifier.fillMaxWidth().height(150.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("Detected $count valid shops", color = if (count > 0) AccentGreen else Color.Gray, fontSize = 12.sp)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val idx = executives.indexOfFirst { it.id == selectedExecForPjp!!.id }
                    if (idx >= 0) executives[idx] = executives[idx].copy(routeDay = routeDayInput.trim(), pjpShops = parseExcelPjp(shopsTextInput, selectedExecForPjp!!.district, routeDayInput.trim()))
                    selectedExecForPjp = null
                }) { Text("Save PJP", color = Color.Black) }
            },
            dismissButton = { TextButton(onClick = { selectedExecForPjp = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun ShiftConsentScreen(executiveName: String, onStartShift: () -> Unit, onLogout: () -> Unit) {
    val permissions = remember {
        mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.CAMERA).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onStartShift() }
    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("Welcome, $executiveName", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
            Text("GPS tracking & camera run ONLY during your active shift and stop automatically when you end your shift.", modifier = Modifier.padding(16.dp), color = Color.LightGray, fontSize = 13.sp)
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = { launcher.launch(permissions) }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Text("I AGREE & START WORKING SHIFT", color = Color.Black, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onLogout, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Logout") }
    }
}

@Composable
fun CompulsoryOdometerScreen(title: String, subtitle: String, onConfirm: (String, Bitmap, Double, Double, String) -> Unit) {
    val context = LocalContext.current
    var reading by remember { mutableStateOf("") }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val liveLoc = remember { getBestLastLocation(context) }
    var lat by remember { mutableStateOf(liveLoc?.latitude ?: 12.9716) }
    var lng by remember { mutableStateOf(liveLoc?.longitude ?: 77.5946) }
    var addr by remember { mutableStateOf(getAddressFromLatLng(context, lat, lng)) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            val loc = getBestLastLocation(context)
            lat = loc?.latitude ?: lat; lng = loc?.longitude ?: lng
            addr = getAddressFromLatLng(context, lat, lng)
            capturedBitmap = stampGpsOnBitmap(bitmap, "Starting Odometer", "Odometer", lat, lng, addr)
        }
    }

    val latStr = String.format(Locale.US, "%.5f", lat)
    val lngStr = String.format(Locale.US, "%.5f", lng)

    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AccentAmber)
        Text(subtitle, fontSize = 13.sp, color = Color.LightGray)
        Spacer(Modifier.height(10.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E261D)), modifier = Modifier.fillMaxWidth()) {
            Text("📍 Live GPS: $addr\n$latStr, $lngStr", color = AccentGreen, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(value = reading, onValueChange = { if (it.matches(Regex("^\\d*(\\.\\d?)?$"))) reading = it }, label = { Text("Odometer KM") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        if (capturedBitmap != null) {
            Image(bitmap = capturedBitmap!!.asImageBitmap(), contentDescription = "Odometer", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(10.dp)))
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(onClick = { cameraLauncher.launch(null) }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text(if (capturedBitmap != null) "Retake Photo (Not Clear)" else "Open HD GPS Camera")
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = { if (reading.isNotBlank() && capturedBitmap != null) onConfirm(reading, capturedBitmap!!, lat, lng, addr) }, enabled = reading.isNotBlank() && capturedBitmap != null, modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Text("CONFIRM & OPEN TODAY'S PJP", color = Color.Black, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ExecutivePjpWorkflowScreen(
    executive: ExecutiveMember, startOdometer: String,
    onVisitComplete: (Int, Bitmap, Double, Double, String, String, String) -> Unit,
    onNonPjpVisitComplete: (String, String, Bitmap, Double, Double, String, String, String) -> Unit,
    onEndShift: (String, Bitmap, Double, Double, String) -> Unit
) {
    val context = LocalContext.current
    var showAllDays by remember { mutableStateOf(false) }
    var showEndDialog by remember { mutableStateOf(false) }
    var showNonPjpDialog by remember { mutableStateOf(false) }

    var endOdo by remember { mutableStateOf("") }
    var endPhoto by remember { mutableStateOf<Bitmap?>(null) }
    val initLoc = remember { getBestLastLocation(context) }
    var endLat by remember { mutableStateOf(initLoc?.latitude ?: 12.9716) }
    var endLng by remember { mutableStateOf(initLoc?.longitude ?: 77.5946) }
    var endAddr by remember { mutableStateOf(getAddressFromLatLng(context, endLat, endLng)) }

    var activeShop by remember { mutableStateOf<PjpShop?>(null) }
    var pendingPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var pendingLat by remember { mutableStateOf(endLat) }
    var pendingLng by remember { mutableStateOf(endLng) }
    var pendingAddr by remember { mutableStateOf(endAddr) }
    var descInput by remember { mutableStateOf("") }

    var nonPjpName by remember { mutableStateOf("") }
    var nonPjpGst by remember { mutableStateOf("") }
    var nonPjpDesc by remember { mutableStateOf("") }
    var nonPjpPhoto by remember { mutableStateOf<Bitmap?>(null) }

    val shopCam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        val shop = activeShop
        if (bitmap != null && shop != null) {
            val loc = getBestLastLocation(context)
            pendingLat = loc?.latitude ?: pendingLat; pendingLng = loc?.longitude ?: pendingLng
            pendingAddr = getAddressFromLatLng(context, pendingLat, pendingLng)
            pendingPhoto = stampGpsOnBitmap(bitmap, shop.shopName, executive.name, pendingLat, pendingLng, pendingAddr)
            descInput = ""
        }
    }
    val nonPjpCam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            val loc = getBestLastLocation(context)
            pendingLat = loc?.latitude ?: pendingLat; pendingLng = loc?.longitude ?: pendingLng
            pendingAddr = getAddressFromLatLng(context, pendingLat, pendingLng)
            nonPjpPhoto = stampGpsOnBitmap(bitmap, nonPjpName.ifBlank { "Non-PJP Counter" }, executive.name, pendingLat, pendingLng, pendingAddr, nonPjpGst.trim())
        }
    }
    val endCam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            val loc = getBestLastLocation(context)
            endLat = loc?.latitude ?: endLat; endLng = loc?.longitude ?: endLng
            endAddr = getAddressFromLatLng(context, endLat, endLng)
            endPhoto = stampGpsOnBitmap(bitmap, "Ending Odometer", executive.name, endLat, endLng, endAddr)
        }
    }

    val displayed = remember(executive.pjpShops, showAllDays, executive.routeDay) {
        if (showAllDays) executive.pjpShops else executive.pjpShops.filter { it.visitDay.equals(executive.routeDay, true) }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("LIVE SHIFT • ${executive.name}", fontWeight = FontWeight.ExtraBold, color = AccentCyan, fontSize = 18.sp)
        Text("Start ODO: $startOdometer km • 📍 $endAddr", fontSize = 11.sp, color = AccentGreen)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Today's PJP (${displayed.count { it.status == "VISITED" }}/${displayed.size})", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { showAllDays = !showAllDays }) { Text(if (showAllDays) "Today Only" else "Show All", color = AccentAmber) }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(displayed) { shop ->
                Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
                    Row(Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (shop.photoBitmap != null) Image(bitmap = shop.photoBitmap.asImageBitmap(), contentDescription = "Photo", contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
                        else Box(Modifier.size(12.dp).clip(CircleShape).background(if (shop.status == "MISSED") AccentRed else Color(0xFF64748B)))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(shop.shopName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${shop.location} • ${shop.visitDay}", color = MutedText, fontSize = 11.sp)
                        }
                        if (shop.status == "VISITED") Text("✓ Visited", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        else Button(onClick = { activeShop = shop; shopCam.launch(null) }, modifier = Modifier.height(34.dp), contentPadding = PaddingValues(horizontal = 10.dp)) {
                            Text("GPS Cam", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { nonPjpName = ""; nonPjpGst = ""; nonPjpDesc = ""; nonPjpPhoto = null; showNonPjpDialog = true }, modifier = Modifier.fillMaxWidth().height(46.dp)) {
            Text("+ ADD NON-PJP COUNTER", color = AccentCyan, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { showEndDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = AccentRed), modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("END SHIFT & CAPTURE ENDING ODOMETER", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }

    if (pendingPhoto != null && activeShop != null) {
        AlertDialog(
            onDismissRequest = { pendingPhoto = null; activeShop = null },
            title = { Text("Preview & Confirm: ${activeShop!!.shopName}") },
            text = {
                Column {
                    Image(bitmap = pendingPhoto!!.asImageBitmap(), contentDescription = "GPS Preview", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = descInput, onValueChange = { descInput = it }, label = { Text("Description (Order / Payment / Note)") }, modifier = Modifier.fillMaxWidth().height(85.dp))
                }
            },
            confirmButton = {
                Button(onClick = {
                    onVisitComplete(activeShop!!.id, pendingPhoto!!, pendingLat, pendingLng, pendingAddr, currentTimeString(), descInput.trim())
                    pendingPhoto = null; activeShop = null
                }) { Text("Save Visit", color = Color.Black) }
            },
            dismissButton = { TextButton(onClick = { shopCam.launch(null) }) { Text("Retake Photo", color = AccentAmber) } }
        )
    }

    if (showNonPjpDialog) {
        AlertDialog(
            onDismissRequest = { showNonPjpDialog = false },
            title = { Text("Add Non-PJP Counter") },
            text = {
                Column {
                    OutlinedTextField(value = nonPjpName, onValueChange = { nonPjpName = it }, label = { Text("Shop Name") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = nonPjpGst, onValueChange = { nonPjpGst = it.uppercase() }, label = { Text("GST Number") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = nonPjpDesc, onValueChange = { nonPjpDesc = it }, label = { Text("Note / Description") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    if (nonPjpPhoto != null) {
                        Image(bitmap = nonPjpPhoto!!.asImageBitmap(), contentDescription = "Non-PJP Photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(8.dp)))
                        Spacer(Modifier.height(6.dp))
                    }
                    OutlinedButton(onClick = { nonPjpCam.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (nonPjpPhoto != null) "Retake GPS Photo" else "Capture GPS Photo")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onNonPjpVisitComplete(nonPjpName.trim(), nonPjpGst.trim(), nonPjpPhoto!!, pendingLat, pendingLng, pendingAddr, currentTimeString(), nonPjpDesc.trim())
                        showNonPjpDialog = false
                    },
                    enabled = nonPjpName.isNotBlank() && nonPjpPhoto != null
                ) { Text("Save Counter", color = Color.Black) }
            },
            dismissButton = { TextButton(onClick = { showNonPjpDialog = false }) { Text("Cancel") } }
        )
    }

    if (showEndDialog) {
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            title = { Text("Ending Odometer & HD GPS Photo") },
            text = {
                Column {
                    Text("📍 $endAddr", color = AccentGreen, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = endOdo, onValueChange = { if (it.matches(Regex("^\\d*(\\.\\d?)?$"))) endOdo = it }, label = { Text("Ending Odometer KM") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    if (endPhoto != null) Image(bitmap = endPhoto!!.asImageBitmap(), contentDescription = "End", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { endCam.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text(if (endPhoto != null) "Retake Photo" else "Capture Ending GPS Photo") }
                }
            },
            confirmButton = {
                Button(onClick = { if (endOdo.isNotBlank() && endPhoto != null) onEndShift(endOdo, endPhoto!!, endLat, endLng, endAddr) }, enabled = endOdo.isNotBlank() && endPhoto != null) {
                    Text("Close Shift & Lock", color = Color.Black)
                }
            },
            dismissButton = { TextButton(onClick = { showEndDialog = false }) { Text("Cancel") } }
        )
    }
}
