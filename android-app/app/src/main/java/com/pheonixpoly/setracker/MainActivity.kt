package com.pheonixpoly.setracker

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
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
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.*

// Embedded Google Apps Script Web App URL (5 TB Office Drive + Sheet Sync)
const val APPS_SCRIPT_URL = "https://script.google.com/macros/s/AKfycbzYre5EOPcKchVdM2vsQr4_MAmuXdVKIYpvpLuxd3zMQpVGGTQzxzHEPCVr6HVDsO2brA/exec"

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
    return if (mins >= 60) "${mins / 60}h ${mins \% 60}m" else "${mins}m"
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

fun createNeonPinDrawable(context: Context, fillColor: Int, label: String): BitmapDrawable {
    val size = 76
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor; alpha = 95 }
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 2f, glowPaint)
    val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 10f, circlePaint)
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(7, 11, 18); style = Paint.Style.STROKE; strokeWidth = 5f
    }
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 10f, borderPaint)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK; textSize = 26f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER
    }
    val yPos = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(label, size / 2f, yPos, textPaint)
    return BitmapDrawable(context.resources, bmp)
}

fun applyDarkNeonMapFilter(mapView: MapView) {
    val matrix = ColorMatrix(
        floatArrayOf(
            -0.85f, 0f, 0f, 0f, 225f,
            0f, -0.78f, 0f, 0f, 232f,
            0f, 0f, -0.65f, 0f, 245f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    mapView.overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(matrix))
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
                put("description", if (isNonPjp) "[NON-PJP | GST: $gstNumber]$description" else description)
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

    val bgPaint = Paint().apply { color = android.graphics.Color.rgb(7, 11, 18); style = Paint.Style.FILL }
    canvas.drawRect(RectF(0f, scaledHeight.toFloat(), targetWidth.toFloat(), (scaledHeight + barHeight).toFloat()), bgPaint)

    val linePaint = Paint().apply { color = android.graphics.Color.rgb(34, 211, 238); strokeWidth = 6f }
    canvas.drawLine(0f, scaledHeight.toFloat(), targetWidth.toFloat(), scaledHeight.toFloat(), linePaint)

    val titlePaint = Paint().apply {
        color = android.graphics.Color.rgb(245, 158, 11); textSize = 42f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); isAntiAlias = true
    }
    val bodyPaint = Paint().apply { color = android.graphics.Color.WHITE; textSize = 31f; isAntiAlias = true }

    val ts = SimpleDateFormat("dd.MM.yyyy  hh:mm a", Locale.getDefault()).format(Date())
    val x = 36f; var y = scaledHeight + 56f
    canvas.drawText(shopName.take(36), x, y, titlePaint); y += 50f
    canvas.drawText("SE: $executiveName   \vert{}$ts", x, y, bodyPaint); y += 48f
    canvas.drawText("GPS: ${"\%.5f".format(lat)}, ${"%.5f".format(lng)}", x, y, bodyPaint); y += 48f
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
        Configuration.getInstance().userAgentValue = "PheonixSETracker/1.0 (Android)"
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFF59E0B),
                    background = Color(0xFF070B12),
                    surface = Color(0xFF0F172A)
                )
            ) {
                PheonixAppRoot(
                    onStartShiftGps = {
                        try { startForegroundService(Intent(this, ShiftLocationService::class.java)) } catch (_: Exception) {}
                    },
                    [ ( onStopShiftGps = [
                        try {
                            val stopIntent = Intent(this, ShiftLocationService::class.java).apply { action = "STOP_SHIFT" }
                            startService(stopIntent)
                        } catch (_: Exception) {}
                    ]
                )
            }
        }
    }
}

@Composable
fun PheonixAppRoot(onStartShiftGps: () -> Unit,
