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
import androidx.compose.foundation.Canvas as ComposeCanvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.pheonixpoly.setracker.location.ShiftLocationService
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.*

// Step 1 wala Google Apps Script Web App URL yahan paste karein:
const val APPS_SCRIPT_URL = "https://script.google.com/macros/s/AKfycbyGhvcjlCsNsGvarG1I-M3BAndwJjZWpsFpjvtW7UeUC4Qf3ri4VkhgwvUQ7N2DaJ_f2w/exec"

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
    val photo: Bitmap? = null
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
    val endOdo: Double?,
    val visits: List<VisitRecord> = emptyList(),
    val pendingShops: List<PjpShop> = emptyList(),
    val endLat: Double? = null,
    val endLng: Double? = null,
    val endAddress: String = "",
    val endTime: String = "",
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

fun syncToGoogleSheetAsync(
    date: String,
    time: String,
    executive: String,
    district: String,
    stop: String,
    shop: String,
    lat: Double,
    lng: Double,
    address: String,
    description: String,
    startOdo: String,
    endOdo: String,
    bitmap: Bitmap?
) {
    if (APPS_SCRIPT_URL.isBlank()) return
    thread {
        try {
            val payload = JSONObject().apply {
                put("date", date)
                put("time", time)
                put("executive", executive)
                put("district", district)
                put("stop", stop)
                put("shop", shop)
                put("lat", lat)
                put("lng", lng)
                put("address", address)
                put("description", description)
                put("startOdo", startOdo)
                put("endOdo", endOdo)
                if (bitmap != null) {
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
                    put("photoBase64", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
                }
            }
            val conn = (URL(APPS_SCRIPT_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 8000
                readTimeout = 8000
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
    } catch (_: Exception) {
        null
    }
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
    original: Bitmap,
    shopName: String,
    executiveName: String,
    lat: Double,
    lng: Double,
    address: String
): Bitmap {
    val targetWidth = 1080
    val scale = targetWidth.toFloat() / original.width.coerceAtLeast(1)
    val scaledHeight = (original.height * scale).toInt().coerceAtLeast(720)
    val scaledPhoto = Bitmap.createScaledBitmap(original, targetWidth, scaledHeight, true)

    val barHeight = 250
    val finalBitmap = Bitmap.createBitmap(targetWidth, scaledHeight + barHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(finalBitmap)
    canvas.drawBitmap(scaledPhoto, 0f, 0f, null)

    val bgPaint = Paint().apply {
        color = android.graphics.Color.rgb(7, 11, 18)
        style = Paint.Style.FILL
    }
    canvas.drawRect(RectF(0f, scaledHeight.toFloat(), targetWidth.toFloat(), (scaledHeight + barHeight).toFloat()), bgPaint)

    val linePaint = Paint().apply {
        color = android.graphics.Color.rgb(34, 211, 238)
        strokeWidth = 6f
    }
    canvas.drawLine(0f, scaledHeight.toFloat(), targetWidth.toFloat(), scaledHeight.toFloat(), linePaint)

    val titlePaint = Paint().apply {
        color = android.graphics.Color.rgb(245, 158, 11)
        textSize = 42f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        isAntiAlias = true
    }
    val bodyPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        textSize = 31f
        isAntiAlias = true
    }

    val ts = SimpleDateFormat("dd.MM.yyyy  hh:mm a", Locale.getDefault()).format(Date())
    val x = 36f
    var y = scaledHeight + 56f
    canvas.drawText(shopName.take(36), x, y, titlePaint)
    y += 50f
    canvas.drawText("SE: $executiveName   |   $ts", x, y, bodyPaint)
    y += 48f
    canvas.drawText("GPS: ${"%.5f".format(lat)}, ${"%.5f".format(lng)}", x, y, bodyPaint)
    y += 48f
    canvas.drawText(address.take(48), x, y, bodyPaint)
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
            val shopName: String
            val taluk: String
            val visitDay: String
            if (cols.size >= 7) {
                shopName = cols[4]
                taluk = cols[5].ifBlank { cols[2].ifBlank { defaultDistrict } }
                visitDay = cols[6].ifBlank { defaultDay }
            } else if (cols.size >= 3) {
                shopName = cols[0]
                taluk = cols[1].ifBlank { defaultDistrict }
                visitDay = cols[2].ifBlank { defaultDay }
            } else {
                shopName = cols[0]
                taluk = cols.getOrNull(1)?.ifBlank { defaultDistrict } ?: defaultDistrict
                visitDay = defaultDay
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
    val prefs = remember { context.getSharedPreferences("pheonix_store_v2", Context.MODE_PRIVATE) }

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
                endOdo = 123140.0,
                visits = listOf(
                    VisitRecord(1, "Sri Lakshmi Ranganatha Hardware", "11:21 AM", base + 6600000L, 13.5620, 76.9520, "Sira Taluk", "Order placed"),
                    VisitRecord(2, "Mathaji Electricals & Hardware", "11:55 AM", base + 8640000L, 13.6810, 76.8900, "Bukkapatna", "Payment follow-up"),
                    VisitRecord(3, "Siddu Electricals & Hardware", "12:40 PM", base + 11340000L, 13.7020, 76.8850, "Bukkapatna", "New display"),
                    VisitRecord(4, "Balaji Electricals", "01:29 PM", base + 14280000L, 13.7200, 76.8800, "Bukkapatna", "Stock check"),
                    VisitRecord(5, "Harsha Enterprises", "01:41 PM", base + 15000000L, 13.7450, 76.8980, "Maruthinagara, Sira", "Sample given")
                ),
                endLat = 13.3350,
                endLng = 77.1150,
                endAddress = "Tumakuru",
                endTime = "07:33 PM",
                lastLat = 13.3350,
                lastLng = 77.1150,
                lastAddress = "Tumakuru",
                lastUpdatedTime = "07:33 PM"
            )
        )
    }

    val currentExec = executives.find { it.name.equals(loggedInUser, ignoreCase = true) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            loggedInUser == null -> LoginScreen(
                admins = admins,
                executives = executives,
                onLogin = { username, isAdmin ->
                    loggedInUser = username
                    userRole = if (isAdmin) "ADMIN" else "EXECUTIVE"
                }
            )
            userRole == "ADMIN" -> AdminScaffoldScreen(
                admins = admins,
                executives = executives,
                dailyReports = dailyReports,
                onSaveAdmin = { u, p -> prefs.edit().putString("ADMIN_${u.lowercase()}", p).apply() },
                onSaveExecPass = { u, p -> prefs.edit().putString("PASS_${u.lowercase()}", p).apply() },
                onLogout = { loggedInUser = null }
            )
            !shiftStarted -> ShiftConsentScreen(
                executiveName = loggedInUser!!,
                onStartShift = {
                    onStartShiftGps()
                    shiftStarted = true
                },
                onLogout = { loggedInUser = null }
            )
            !startOdoSubmitted -> CompulsoryOdometerScreen(
                title = "Starting Odometer (Compulsory)",
                subtitle = "Enter exact decimal reading & capture HD GPS odometer photo",
                onConfirm = { reading, bmp, lat, lng, addr ->
                    startOdoValue = reading
                    startOdoSubmitted = true
                    val today = todayDateString()
                    val now = currentTimeString()
                    val odoDouble = reading.toDoubleOrNull() ?: 0.0
                    val todayPending = currentExec?.pjpShops?.filter {
                        it.visitDay.equals(currentExec.routeDay, ignoreCase = true)
                    } ?: emptyList()

                    syncToGoogleSheetAsync(today, now, loggedInUser!!, currentExec?.district ?: "Karnataka", "START", "Starting Odometer", lat, lng, addr, "", reading, "", bmp)

                    val existingIdx = dailyReports.indexOfFirst {
                        it.date == today && it.executiveName.equals(loggedInUser, ignoreCase = true)
                    }
                    if (existingIdx == -1) {
                        dailyReports.add(
                            0,
                            DailyExecutiveReport(
                                date = today, executiveName = loggedInUser!!, district = currentExec?.district ?: "Karnataka",
                                routeDay = currentExec?.routeDay ?: "Thursday-2", startOdo = odoDouble,
                                startTime = now, startLat = lat, startLng = lng, endOdo = null,
                                pendingShops = todayPending, lastLat = lat, lastLng = lng, lastAddress = addr, lastUpdatedTime = now
                            )
                        )
                    }
                }
            )
            else -> ExecutivePjpWorkflowScreen(
                executive = currentExec ?: ExecutiveMember(0, loggedInUser!!, "", "Karnataka", "ACTIVE_PJP"),
                startOdometer = startOdoValue,
                onVisitComplete = { shopId, stampedPhoto, lat, lng, address, time, desc ->
                    val millis = System.currentTimeMillis()
                    val idx = executives.indexOfFirst { it.name.equals(loggedInUser, ignoreCase = true) }
                    var visitedShopName = ""
                    if (idx >= 0) {
                        val exec = executives[idx]
                        val updatedShops = exec.pjpShops.map {
                            if (it.id == shopId) {
                                visitedShopName = it.shopName
                                it.copy(status = "VISITED", photoBitmap = stampedPhoto, lat = lat, lng = lng, address = address, visitTime = time, visitMillis = millis, description = desc)
                            } else it
                        }
                        executives[idx] = exec.copy(pjpShops = updatedShops)
                    }
                    val today = todayDateString()
                    val rIdx = dailyReports.indexOfFirst {
                        it.date == today && it.executiveName.equals(loggedInUser, ignoreCase = true)
                    }
                    val stopNum = if (rIdx >= 0) dailyReports[rIdx].visits.size + 1 else 1
                    syncToGoogleSheetAsync(today, time, loggedInUser!!, currentExec?.district ?: "Karnataka", stopNum.toString(), visitedShopName, lat, lng, address, desc, startOdoValue, "", stampedPhoto)
                    if (rIdx >= 0) {
                        val report = dailyReports[rIdx]
                        val newVisit = VisitRecord(stopNum, visitedShopName.ifBlank { "Shop Visit" }, time, millis, lat, lng, address, desc, stampedPhoto)
                        dailyReports[rIdx] = report.copy(
                            visits = report.visits + newVisit,
                            pendingShops = report.pendingShops.filterNot { it.id == shopId },
                            lastLat = lat, lastLng = lng, lastAddress = address, lastUpdatedTime = time
                        )
                    }
                },
                onEndShift = { endOdoStr, endBmp, endLat, endLng, endAddr ->
                    val endVal = endOdoStr.toDoubleOrNull()
                    val endTime = currentTimeString()
                    val today = todayDateString()
                    syncToGoogleSheetAsync(today, endTime, loggedInUser!!, currentExec?.district ?: "Karnataka", "END", "Ending Odometer", endLat, endLng, endAddr, "", startOdoValue, endOdoStr, endBmp)
                    val rIdx = dailyReports.indexOfFirst {
                        it.date == today && it.executiveName.equals(loggedInUser, ignoreCase = true)
                    }
                    if (rIdx >= 0 && endVal != null) {
                        dailyReports[rIdx] = dailyReports[rIdx].copy(
                            endOdo = endVal, endLat = endLat, endLng = endLng, endAddress = endAddr,
                            endTime = endTime, lastLat = endLat, lastLng = endLng, lastAddress = endAddr, lastUpdatedTime = endTime
                        )
                    }
                    val idx = executives.indexOfFirst { it.name.equals(loggedInUser, ignoreCase = true) }
                    if (idx >= 0) {
                        val exec = executives[idx]
                        executives[idx] = exec.copy(pjpShops = exec.pjpShops.map { if (it.status == "PENDING") it.copy(status = "MISSED") else it })
                    }
                    onStopShiftGps()
                    shiftStarted = false
                    startOdoSubmitted = false
                    loggedInUser = null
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

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(painter = painterResource(id = R.drawable.pheonix_logo), contentDescription = "Logo", modifier = Modifier.size(110.dp).clip(CircleShape))
        Spacer(Modifier.height(16.dp))
        Text("PHEONIX SE TRACKER", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFF59E0B))
        Text("Phoenix Poly Products Pvt. Ltd.", fontSize = 13.sp, color = Color.Gray)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(value = username, onValueChange = { username = it; errorMsg = null }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(value = password, onValueChange = { password = it; errorMsg = null }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        if (errorMsg != null) { Spacer(Modifier.height(8.dp)); Text(errorMsg!!, color = Color(0xFFEF4444), fontSize = 12.sp) }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                val u = username.trim()
                val p = password.trim()
                val matchedAdmin = admins.find { it.username.equals(u, true) && it.password == p }
                if (matchedAdmin != null) {
                    onLogin(matchedAdmin.username, true)
                } else {
                    val matchedExec = executives.find { it.name.equals(u, true) && it.password == p && it.active }
                    if (matchedExec != null) onLogin(matchedExec.name, false)
                    else errorMsg = "Invalid Username or Password"
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(10.dp)
        ) { Text("LOGIN TO SHIFT", fontWeight = FontWeight.Bold, color = Color.Black) }
    }
}

@Composable
fun AdminScaffoldScreen(
    admins: MutableList<AdminAccount>,
    executives: MutableList<ExecutiveMember>,
    dailyReports: List<DailyExecutiveReport>,
    onSaveAdmin: (String, String) -> Unit,
    onSaveExecPass: (String, String) -> Unit,
    onLogout: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) } // Default to Live Info Neon Map view
    var showSettings by remember { mutableStateOf(false) }

    if (showSettings) {
        AdminSettingsScreen(
            admins = admins,
            executives = executives,
            onSaveAdmin = onSaveAdmin,
            onSaveExecPass = onSaveExecPass,
            onBack = { showSettings = false },
            onLogout = onLogout
        )
        return
    }

    Scaffold(
        containerColor = Color(0xFF070B12),
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF0F172A)) {
                NavigationBarItem(
                    selected = selectedTab == 0, onClick = { selectedTab = 0 },
                    icon = { Text("🟢", fontSize = 16.sp) },
                    label = { Text("Live Info", color = if (selectedTab == 0) Color(0xFF22D3EE) else Color.Gray, fontSize = 12.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1, onClick = { selectedTab = 1 },
                    icon = { Text("📋", fontSize = 17.sp) },
                    label = { Text("PJP", color = if (selectedTab == 1) Color(0xFFF59E0B) else Color.Gray, fontSize = 12.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2, onClick = { selectedTab = 2 },
                    icon = { Text("🗺️", fontSize = 17.sp) },
                    label = { Text("History", color = if (selectedTab == 2) Color(0xFF22D3EE) else Color.Gray, fontSize = 12.sp) }
                )
            }
        }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            when (selectedTab) {
                0 -> AdminLiveInfoScreen(dailyReports = dailyReports, onOpenSettings = { showSettings = true })
                1 -> AdminPjpPanelScreen(executives = executives, onOpenSettings = { showSettings = true })
                2 -> AdminHistoryScreen(dailyReports = dailyReports, onOpenSettings = { showSettings = true })
            }
        }
    }
}

@Composable
fun AdminTopHeader(title: String, subtitle: String, onOpenSettings: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFF59E0B))
            Text(subtitle, fontSize = 11.sp, color = Color(0xFF94A3B8))
        }
        IconButton(onClick = onOpenSettings) {
            Text("⚙️", fontSize = 22.sp)
        }
    }
}

@Composable
fun AdminSettingsScreen(
    admins: MutableList<AdminAccount>,
    executives: MutableList<ExecutiveMember>,
    onSaveAdmin: (String, String) -> Unit,
    onSaveExecPass: (String, String) -> Unit,
    onBack: () -> Unit,
    onLogout: () -> Unit
) {
    var newAdminUser by remember { mutableStateOf("") }
    var newAdminPass by remember { mutableStateOf("") }
    var newExecName by remember { mutableStateOf("") }
    var newExecPass by remember { mutableStateOf("") }
    var newExecDist by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF070B12)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("← Back", color = Color(0xFF22D3EE)) }
            Text("Settings & Access Control", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B), modifier = Modifier.weight(1f))
            TextButton(onClick = onLogout) { Text("Logout", color = Color(0xFFEF4444)) }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Add / Update Admin Account", color = Color(0xFF22D3EE), fontWeight = FontWeight.Bold)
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
                                onSaveAdmin(u, p)
                                newAdminUser = ""; newAdminPass = ""
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Save Admin", color = Color.Black, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.height(8.dp))
                        admins.forEach { a ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${a.username} (Admin)", color = Color.White, modifier = Modifier.weight(1f), fontSize = 13.sp)
                                if (admins.size > 1) {
                                    TextButton(onClick = { admins.remove(a) }) { Text("Remove", color = Color(0xFFEF4444), fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Add New Sales Executive", color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold)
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
                                val u = newExecName.trim(); val p = newExecPass.trim()
                                onSaveExecPass(u, p)
                                executives.add(ExecutiveMember(executives.size + 1, u, p, newExecDist.ifBlank { "Karnataka" }, "ACTIVE_PJP"))
                                newExecName = ""; newExecPass = ""; newExecDist = ""
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("+ Add Executive", color = Color.Black, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            items(executives) { exec ->
                Card(colors = CardDefaults.cardColors(containerColor = if (exec.active) Color(0xFF111827) else Color(0xFF2D1618))) {
                    Row(Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(exec.name, color = Color.White, fontWeight = FontWeight.Bold)
                            Text("${exec.district} • Pass: ${exec.password}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = {
                            val idx = executives.indexOf(exec)
                            if (idx >= 0) executives[idx] = exec.copy(active = !exec.active)
                        }) { Text(if (exec.active) "Deactivate" else "Activate", fontSize = 11.sp) }
                        TextButton(onClick = { executives.remove(exec) }) { Text("Remove", color = Color(0xFFEF4444), fontSize = 11.sp) }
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
        NeonVisualRouteMapScreen(report = selectedReport!!, onBack = { selectedReport = null })
    } else {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            AdminTopHeader("LIVE INFO • $today", "Tap any active executive to monitor live neon route map", onOpenSettings)
            if (todayReports.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No executive logged in today yet.", color = Color.Gray)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(todayReports) { report ->
                        val isEnded = report.endOdo != null
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                            modifier = Modifier.fillMaxWidth().clickable { selectedReport = report }
                        ) {
                            Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(if (isEnded) Color(0xFFEF4444) else Color(0xFF10B981)))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(report.executiveName, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                                    Text("${report.district} • ${report.visits.size} visited • ${report.pendingShops.size} pending", fontSize = 12.sp, color = Color(0xFF94A3B8))
                                    if (report.lastAddress.isNotBlank()) Text("Now: ${report.lastAddress} (${report.lastUpdatedTime})", fontSize = 11.sp, color = Color(0xFF22D3EE))
                                }
                                Text(if (isEnded) "${report.travelledKm} km" else "LIVE", color = if (isEnded) Color(0xFFEF4444) else Color(0xFF10B981), fontWeight = FontWeight.ExtraBold)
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
        dailyReports.map { it.date }.distinct().sortedByDescending {
            try { sdf.parse(it)?.time ?: 0L } catch (_: Exception) { 0L }
        }
    }

    when {
        selectedReport != null -> NeonVisualRouteMapScreen(report = selectedReport!!, onBack = { selectedReport = null })
        selectedDate != null -> {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                AdminTopHeader("Audit Reports • $selectedDate", "Tap executive to open interactive neon route map", onOpenSettings)
                TextButton(onClick = { selectedDate = null }) { Text("← Back to Dates", color = Color(0xFF22D3EE)) }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(dailyReports.filter { it.date == selectedDate }) { report ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                            modifier = Modifier.fillMaxWidth().clickable { selectedReport = report }
                        ) {
                            Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(report.executiveName, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                                    Text("${report.district} • ${report.visits.size} visits", fontSize = 12.sp, color = Color(0xFF94A3B8))
                                }
                                Text(if (report.endOdo != null) "${report.travelledKm} km" else "LIVE", color = Color(0xFFF59E0B), fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
        else -> {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                AdminTopHeader("REPORT HISTORY", "Select a date to view official neon audit maps", onOpenSettings)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(dates) { dateStr ->
                        val count = dailyReports.count { it.date == dateStr }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                            modifier = Modifier.fillMaxWidth().clickable { selectedDate = dateStr }
                        ) {
                            Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(dateStr, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                                    Text("$count executive report(s)", fontSize = 12.sp, color = Color(0xFF94A3B8))
                                }
                                Text("→", color = Color(0xFF22D3EE), fontSize = 18.sp)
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
    var selectedVisitPhoto by remember { mutableStateOf<VisitRecord?>(null) }

    val totalGpsKm = remember(report.visits.size, report.endLat, report.endLng) {
        var sum = 0.0
        for (i in 1 until report.visits.size) {
            sum += haversineKm(report.visits[i - 1].lat, report.visits[i - 1].lng, report.visits[i].lat, report.visits[i].lng)
        }
        if (report.visits.isNotEmpty() && report.endLat != null && report.endLng != null) {
            sum += haversineKm(report.visits.last().lat, report.visits.last().lng, report.endLat, report.endLng)
        }
        ((sum) * 10.0).roundToInt() / 10.0
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF060A10)).padding(14.dp)
    ) {
        // Official Phoenix Header (matching Ashok Kumar report layout)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(painter = painterResource(id = R.drawable.pheonix_logo), contentDescription = "Phoenix Logo", modifier = Modifier.size(46.dp).clip(CircleShape))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("FIELD ROUTE AUDIT | ${report.executiveName.uppercase()}", fontWeight = FontWeight.ExtraBold, color = Color(0xFFF59E0B), fontSize = 14.sp)
                Text("${report.district}, Karnataka • ${report.date} • Two-Wheeler", color = Color(0xFF94A3B8), fontSize = 11.sp)
            }
            TextButton(onClick = onBack) { Text("Back", color = Color(0xFF22D3EE)) }
        }

        Spacer(Modifier.height(10.dp))

        // Neon Dark Route Map Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0A101D))
                .border(1.dp, Color(0xFF22D3EE).copy(alpha = 0.5f), RoundedCornerShape(14.dp))
        ) {
            val allCoords = buildList {
                if (report.startLat != null && report.startLng != null) add(Pair(report.startLat, report.startLng))
                report.visits.forEach { add(Pair(it.lat, it.lng)) }
                if (report.endLat != null && report.endLng != null) add(Pair(report.endLat, report.endLng))
            }

            if (allCoords.isEmpty()) {
                Text("Waiting for live GPS points...", color = Color.Gray, modifier = Modifier.align(Alignment.Center))
            } else {
                ComposeCanvas(modifier = Modifier.fillMaxSize().padding(30.dp)) {
                    // Subtle grid lines like a modern night map
                    val stepX = size.width / 4f
                    val stepY = size.height / 4f
                    for (i in 0..4) {
                        drawLine(Color(0x18FFFFFF), Offset(i * stepX, 0f), Offset(i * stepX, size.height), strokeWidth = 1f)
                        drawLine(Color(0x18FFFFFF), Offset(0f, i * stepY), Offset(size.width, i * stepY), strokeWidth = 1f)
                    }

                    val lats = allCoords.map { it.first }
                    val lngs = allCoords.map { it.second }
                    val minLat = lats.minOrNull() ?: 0.0
                    val maxLat = lats.maxOrNull() ?: 1.0
                    val minLng = lngs.minOrNull() ?: 0.0
                    val maxLng = lngs.maxOrNull() ?: 1.0
                    val latRange = (maxLat - minLat).takeIf { it > 0.0001 } ?: 0.01
                    val lngRange = (maxLng - minLng).takeIf { it > 0.0001 } ?: 0.01

                    val pts = allCoords.map { (la, ln) ->
                        Offset(
                            (((ln - minLng) / lngRange) * size.width).toFloat(),
                            (size.height - (((la - minLat) / latRange) * size.height)).toFloat()
                        )
                    }

                    // Outer Neon Cyan Glow Path
                    for (i in 0 until pts.size - 1) {
                        drawLine(Color(0xFF22D3EE).copy(alpha = 0.35f), pts[i], pts[i + 1], strokeWidth = 18f, cap = StrokeCap.Round)
                        drawLine(Color(0xFF22D3EE), pts[i], pts[i + 1], strokeWidth = 5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 10f), 0f), cap = StrokeCap.Round)
                    }

                    val hasStart = report.startLat != null && report.startLng != null
                    pts.forEachIndexed { idx, pt ->
                        val isStart = hasStart && idx == 0
                        val isEnd = report.endLat != null && idx == pts.lastIndex && idx > 0
                        val pinColor = when {
                            isStart -> Color(0xFF10B981) // Green START
                            isEnd -> Color(0xFFEF4444)   // Red END
                            else -> Color(0xFFF59E0B)    // Gold Stop Pin
                        }
                        drawCircle(pinColor.copy(alpha = 0.35f), radius = 22f, center = pt)
                        drawCircle(pinColor, radius = 12f, center = pt)
                        drawCircle(Color(0xFF060A10), radius = 5f, center = pt)
                    }
                }
            }
            Text("Tap any stop below to view GPS photo", color = Color(0xFF22D3EE), fontSize = 10.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp))
        }

        Spacer(Modifier.height(10.dp))

        // Chronological Stops with Distance & Travel Time Gap
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(report.visits.size) { i ->
                val v = report.visits[i]
                val segKm = if (i > 0) haversineKm(report.visits[i - 1].lat, report.visits[i - 1].lng, v.lat, v.lng) else 0.0
                val timeGap = if (i > 0) formatDurationGap(report.visits[i - 1].millis, v.millis) else ""
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                    modifier = Modifier.fillMaxWidth().clickable { selectedVisitPhoto = v }
                ) {
                    Row(Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xFFF59E0B)), contentAlignment = Alignment.Center) {
                            Text("${v.stopNumber}", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(v.shopName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                "${v.time}${if (i > 0) "  |  +${segKm} km" else ""}${if (timeGap.isNotBlank()) "  |  ⏱ $timeGap" else ""}",
                                color = Color(0xFF22D3EE), fontSize = 11.sp, fontWeight = FontWeight.Medium
                            )
                            Text(v.address, color = Color(0xFF94A3B8), fontSize = 10.sp)
                            if (v.description.isNotBlank()) Text("Note: ${v.description}", color = Color(0xFFF59E0B), fontSize = 11.sp)
                        }
                        Text(if (v.photo != null) "📷" else "•", fontSize = 16.sp)
                    }
                }
            }
            items(report.pendingShops) { pending ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1220))) {
                    Row(Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(0xFF64748B)))
                        Spacer(Modifier.width(12.dp))
                        Text("${pending.shopName} (Pending • ${pending.location})", color = Color(0xFF64748B), fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Bottom Dual KPI Card (Matching Ashok Kumar Report)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("TOTAL ODOMETER DISTANCE", color = Color(0xFF94A3B8), fontSize = 9.sp)
                Text(if (report.endOdo != null) "${report.travelledKm} km" else "LIVE", color = Color(0xFFF59E0B), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text("Start: ${report.startOdo} • End: ${report.endOdo ?: "-"}", color = Color.Gray, fontSize = 9.sp)
            }
            Box(Modifier.width(1.dp).height(44.dp).background(Color(0xFF334155)))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("ACTUAL ROAD DISTANCE (GPS)", color = Color(0xFF94A3B8), fontSize = 9.sp)
                Text("$totalGpsKm km", color = Color(0xFF22D3EE), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text("${report.visits.size} Shop Visits Verified", color = Color.Gray, fontSize = 9.sp)
            }
        }
    }

    // Photo Lightbox Popup on tapping any stop
    if (selectedVisitPhoto != null) {
        val v = selectedVisitPhoto!!
        AlertDialog(
            onDismissRequest = { selectedVisitPhoto = null },
            title = { Text("${v.stopNumber}. ${v.shopName}") },
            text = {
                Column {
                    if (v.photo != null) {
                        Image(
                            bitmap = v.photo.asImageBitmap(),
                            contentDescription = "Shop GPS Photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(8.dp))
                        )
                    } else {
                        Text("No photo attached to this sample stop.", color = Color.Gray)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Time: ${v.time}", color = Color(0xFF22D3EE), fontSize = 12.sp)
                    Text("GPS: ${"%.5f".format(v.lat)}, ${"%.5f".format(v.lng)}", color = Color.LightGray, fontSize = 12.sp)
                    Text("Address: ${v.address}", color = Color.LightGray, fontSize = 12.sp)
                    if (v.description.isNotBlank()) Text("Note: ${v.description}", color = Color(0xFFF59E0B), fontSize = 12.sp)
                }
            },
            confirmButton = { Button(onClick = { selectedVisitPhoto = null }) { Text("Close", color = Color.Black) } }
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
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))) {
                    Row(Modifier.padding(14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(exec.name, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("${exec.district} • ${exec.routeDay} • ${exec.pjpShops.size} shops", fontSize = 12.sp, color = Color(0xFF94A3B8))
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
                    Text("Detected $count valid shops", color = if (count > 0) Color(0xFF10B981) else Color.Gray, fontSize = 12.sp)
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
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))) {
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
    var lat by remember { mutableStateOf(12.9716) }
    var lng by remember { mutableStateOf(77.5946) }
    var addr by remember { mutableStateOf("Karnataka, India") }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            val loc = getBestLastLocation(context)
            lat = loc?.latitude ?: 12.9716
            lng = loc?.longitude ?: 77.5946
            addr = getAddressFromLatLng(context, lat, lng)
            capturedBitmap = stampGpsOnBitmap(bitmap, "Starting Odometer", "Odometer", lat, lng, addr)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B))
        Text(subtitle, fontSize = 13.sp, color = Color.LightGray)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(value = reading, onValueChange = { if (it.matches(Regex("^\\d*(\\.\\d?)?$"))) reading = it }, label = { Text("Odometer KM") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        if (capturedBitmap != null) {
            Image(bitmap = capturedBitmap!!.asImageBitmap(), contentDescription = "Odometer", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(10.dp)))
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(onClick = { cameraLauncher.launch(null) }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text(if (capturedBitmap != null) "Retake HD GPS Photo" else "Open HD GPS Camera")
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = { if (reading.isNotBlank() && capturedBitmap != null) onConfirm(reading, capturedBitmap!!, lat, lng, addr) }, enabled = reading.isNotBlank() && capturedBitmap != null, modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Text("SUBMIT & OPEN TODAY'S PJP", color = Color.Black, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ExecutivePjpWorkflowScreen(
    executive: ExecutiveMember,
    startOdometer: String,
    onVisitComplete: (Int, Bitmap, Double, Double, String, String, String) -> Unit,
    onEndShift: (String, Bitmap, Double, Double, String) -> Unit
) {
    val context = LocalContext.current
    var showAllDays by remember { mutableStateOf(false) }
    var showEndDialog by remember { mutableStateOf(false) }
    var endOdo by remember { mutableStateOf("") }
    var endPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var endLat by remember { mutableStateOf(12.9716) }
    var endLng by remember { mutableStateOf(77.5946) }
    var endAddr by remember { mutableStateOf("Karnataka, India") }

    var activeShop by remember { mutableStateOf<PjpShop?>(null) }
    var pendingPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var pendingLat by remember { mutableStateOf(12.9716) }
    var pendingLng by remember { mutableStateOf(77.5946) }
    var pendingAddr by remember { mutableStateOf("") }
    var descInput by remember { mutableStateOf("") }

    val shopCam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        val shop = activeShop
        if (bitmap != null && shop != null) {
            val loc = getBestLastLocation(context)
            pendingLat = loc?.latitude ?: 12.9716
            pendingLng = loc?.longitude ?: 77.5946
            pendingAddr = getAddressFromLatLng(context, pendingLat, pendingLng)
            pendingPhoto = stampGpsOnBitmap(bitmap, shop.shopName, executive.name, pendingLat, pendingLng, pendingAddr)
            descInput = ""
        }
    }

    val endCam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            val loc = getBestLastLocation(context)
            endLat = loc?.latitude ?: 12.9716
            endLng = loc?.longitude ?: 77.5946
            endAddr = getAddressFromLatLng(context, endLat, endLng)
            endPhoto = stampGpsOnBitmap(bitmap, "Ending Odometer", executive.name, endLat, endLng, endAddr)
        }
    }

    val displayed = remember(executive.pjpShops, showAllDays, executive.routeDay) {
        if (showAllDays) executive.pjpShops else executive.pjpShops.filter { it.visitDay.equals(executive.routeDay, true) }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("LIVE SHIFT • ${executive.name}", fontWeight = FontWeight.ExtraBold, color = Color(0xFF22D3EE), fontSize = 18.sp)
        Text("Start ODO: $startOdometer km • Route: ${executive.routeDay}", fontSize = 12.sp, color = Color(0xFFF59E0B))
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Today's PJP (${displayed.count { it.status == "VISITED" }}/${displayed.size})", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { showAllDays = !showAllDays }) { Text(if (showAllDays) "Today Only" else "Show All", color = Color(0xFFF59E0B)) }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(displayed) { shop ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))) {
                    Row(Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (shop.photoBitmap != null) Image(bitmap = shop.photoBitmap.asImageBitmap(), contentDescription = "Photo", contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
                        else Box(Modifier.size(12.dp).clip(CircleShape).background(if (shop.status == "MISSED") Color(0xFFEF4444) else Color(0xFF64748B)))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(shop.shopName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${shop.location} • ${shop.visitDay}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                        }
                        if (shop.status == "VISITED") Text("✓ Visited", color = Color(0xFF10B981), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        else Button(onClick = { activeShop = shop; shopCam.launch(null) }, modifier = Modifier.height(34.dp), contentPadding = PaddingValues(horizontal = 10.dp)) {
                            Text("GPS Cam", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(onClick = { showEndDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)), modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("END SHIFT & CAPTURE ENDING ODOMETER", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }

    if (pendingPhoto != null && activeShop != null) {
        AlertDialog(
            onDismissRequest = { pendingPhoto = null; activeShop = null },
            title = { Text("Visit Note: ${activeShop!!.shopName}") },
            text = {
                Column {
                    Image(bitmap = pendingPhoto!!.asImageBitmap(), contentDescription = "GPS Preview", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = descInput, onValueChange = { descInput = it }, label = { Text("Description (Order / Payment / Note)") }, modifier = Modifier.fillMaxWidth().height(85.dp))
                }
            },
            confirmButton = {
                Button(onClick = {
                    onVisitComplete(activeShop!!.id, pendingPhoto!!, pendingLat, pendingLng, pendingAddr, currentTimeString(), descInput.trim())
                    pendingPhoto = null; activeShop = null
                }) { Text("Save & Update Map", color = Color.Black) }
            },
            dismissButton = { TextButton(onClick = { pendingPhoto = null; activeShop = null }) { Text("Cancel") } }
        )
    }

    if (showEndDialog) {
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            title = { Text("Ending Odometer & HD GPS Photo") },
            text = {
                Column {
                    OutlinedTextField(value = endOdo, onValueChange = { if (it.matches(Regex("^\\d*(\\.\\d?)?$"))) endOdo = it }, label = { Text("Ending Odometer KM") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    if (endPhoto != null) Image(bitmap = endPhoto!!.asImageBitmap(), contentDescription = "End", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(8.dp)))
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
