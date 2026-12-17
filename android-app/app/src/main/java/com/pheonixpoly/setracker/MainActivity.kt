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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

data class PjpShop(
    val id: Int,
    val shopName: String,
    val location: String,
    val visitDay: String = "Thursday-2",
    val status: String = "PENDING", // PENDING, VISITED, MISSED
    val photoBitmap: Bitmap? = null,
    val visitTime: String = "",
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
    val lat: Double,
    val lng: Double,
    val address: String,
    val description: String,
    val photo: Bitmap? = null
)

data class DailyExecutiveReport(
    val date: String, // dd.MM.yyyy
    val executiveName: String,
    val district: String,
    val routeDay: String,
    val startOdo: Double,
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

fun todayDateString(): String {
    return SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
}

fun currentTimeString(): String {
    return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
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
                .distinct()
                .joinToString(", ")
        } else {
            "Karnataka, India"
        }
    } catch (_: Exception) {
        "Karnataka, India"
    }
}

fun stampGpsOnBitmap(
    original: Bitmap,
    shopName: String,
    executiveName: String,
    lat: Double,
    lng: Double,
    address: String
): Bitmap {
    val mutable = original.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(mutable)
    val w = mutable.width.toFloat()
    val h = mutable.height.toFloat()

    val barHeight = (h * 0.28f).coerceAtLeast(60f)
    val bgPaint = Paint().apply {
        color = android.graphics.Color.argb(195, 11, 15, 23)
        style = Paint.Style.FILL
    }
    canvas.drawRect(RectF(0f, h - barHeight, w, h), bgPaint)

    val textSize = (h * 0.042f).coerceIn(10f, 34f)
    val titlePaint = Paint().apply {
        color = android.graphics.Color.rgb(245, 158, 11)
        this.textSize = textSize * 1.1f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        isAntiAlias = true
    }
    val bodyPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        this.textSize = textSize * 0.85f
        isAntiAlias = true
    }

    val ts = SimpleDateFormat("dd.MM.yyyy hh:mm a", Locale.getDefault()).format(Date())
    val x = w * 0.04f
    var y = h - barHeight + textSize * 1.3f
    canvas.drawText(shopName.take(28), x, y, titlePaint)
    y += textSize * 1.15f
    canvas.drawText("SE: $executiveName  |  $ts", x, y, bodyPaint)
    y += textSize * 1.1f
    canvas.drawText("GPS: ${"%.5f".format(lat)}, ${"%.5f".format(lng)}", x, y, bodyPaint)
    y += textSize * 1.1f
    canvas.drawText(address.take(36), x, y, bodyPaint)
    return mutable
}

fun parseExcelPjp(rawText: String, defaultDistrict: String, defaultDay: String): List<PjpShop> {
    val result = mutableListOf<PjpShop>()
    var counter = 1
    rawText.lines().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return@forEach
        if (trimmed.contains("COMPANY NAME", ignoreCase = true) ||
            trimmed.contains("SL NO", ignoreCase = true)
        ) return@forEach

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
                    background = Color(0xFF0B0F17),
                    surface = Color(0xFF111827)
                )
            ) {
                PheonixAppRoot(
                    onStartShiftGps = {
                        try {
                            startForegroundService(Intent(this, ShiftLocationService::class.java))
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    },
                    onStopShiftGps = {
                        try {
                            val stopIntent = Intent(this, ShiftLocationService::class.java).apply {
                                action = "STOP_SHIFT"
                            }
                            startService(stopIntent)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun PheonixAppRoot(onStartShiftGps: () -> Unit, onStopShiftGps: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("pheonix_passwords", Context.MODE_PRIVATE) }

    var adminPassword by remember {
        mutableStateOf(prefs.getString("ADMIN_PASS", "admin123") ?: "admin123")
    }
    var loggedInUser by remember { mutableStateOf<String?>(null) }
    var userRole by remember { mutableStateOf("EXECUTIVE") }
    var shiftStarted by remember { mutableStateOf(false) }
    var startOdoSubmitted by remember { mutableStateOf(false) }
    var startOdoValue by remember { mutableStateOf("") }

    fun getSavedPass(name: String, fallback: String): String {
        return prefs.getString("PASS_${name.lowercase()}", fallback) ?: fallback
    }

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
        mutableStateListOf(
            DailyExecutiveReport(
                date = "16.12.2026",
                executiveName = "Madhusudhan",
                district = "Tumkur",
                routeDay = "Wednesday-2",
                startOdo = 8000.0,
                endOdo = 8128.9,
                visits = listOf(
                    VisitRecord(1, "S.L.N.C. Metal Shop", "09:42 AM", 13.3392, 77.1140, "Tumkur Town", "Order collected"),
                    VisitRecord(2, "K.S. Nagamanikya", "10:55 AM", 13.0258, 77.0247, "Kunigal", "Payment follow-up"),
                    VisitRecord(3, "Jai Maruthi Agro", "12:18 PM", 12.9800, 77.0100, "Kunigal Main", "New display discussed")
                ),
                endLat = 13.3350,
                endLng = 77.1100,
                endAddress = "Tumkur Home",
                endTime = "06:15 PM",
                lastLat = 13.3350,
                lastLng = 77.1100,
                lastAddress = "Tumkur Home",
                lastUpdatedTime = "06:15 PM"
            ),
            DailyExecutiveReport(
                date = "16.12.2026",
                executiveName = "Santhosh",
                district = "Kolar",
                routeDay = "Wednesday-2",
                startOdo = 14210.0,
                endOdo = 14339.4,
                visits = listOf(
                    VisitRecord(1, "Sri Vinayaka Hardware", "09:30 AM", 13.1363, 78.1292, "Kolar Town", "Stock checked"),
                    VisitRecord(2, "Balaji Electricals", "11:10 AM", 13.1710, 78.1800, "Bangarapet Rd", "Pending payment")
                ),
                endLat = 13.1300,
                endLng = 78.1250,
                endAddress = "Kolar Town",
                endTime = "06:00 PM",
                lastLat = 13.1300,
                lastLng = 78.1250,
                lastAddress = "Kolar Town",
                lastUpdatedTime = "06:00 PM"
            )
        )
    }

    val currentExec = executives.find { it.name.equals(loggedInUser, ignoreCase = true) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            loggedInUser == null -> LoginScreen(
                executives = executives,
                adminPassword = adminPassword,
                onLogin = { username, isAdmin ->
                    loggedInUser = username
                    userRole = if (isAdmin) "ADMIN" else "EXECUTIVE"
                }
            )
            userRole == "ADMIN" -> AdminScaffoldScreen(
                executives = executives,
                dailyReports = dailyReports,
                adminPassword = adminPassword,
                onChangeAdminPassword = { newPass ->
                    adminPassword = newPass
                    prefs.edit().putString("ADMIN_PASS", newPass).apply()
                },
                onChangeExecPassword = { execName, newPass ->
                    prefs.edit().putString("PASS_${execName.lowercase()}", newPass).apply()
                },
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
                subtitle = "Enter exact decimal reading (e.g. 19450.3) and click real odometer photo",
                onConfirm = { reading, _, lat, lng, addr ->
                    startOdoValue = reading
                    startOdoSubmitted = true
                    val today = todayDateString()
                    val odoDouble = reading.toDoubleOrNull() ?: 0.0
                    val nowTime = currentTimeString()
                    val todayPending = currentExec?.pjpShops?.filter {
                        it.visitDay.equals(currentExec.routeDay, ignoreCase = true)
                    } ?: emptyList()

                    val existingIdx = dailyReports.indexOfFirst {
                        it.date == today && it.executiveName.equals(loggedInUser, ignoreCase = true)
                    }
                    if (existingIdx == -1) {
                        dailyReports.add(
                            0,
                            DailyExecutiveReport(
                                date = today,
                                executiveName = loggedInUser!!,
                                district = currentExec?.district ?: "Karnataka",
                                routeDay = currentExec?.routeDay ?: "Thursday-2",
                                startOdo = odoDouble,
                                endOdo = null,
                                pendingShops = todayPending,
                                lastLat = lat,
                                lastLng = lng,
                                lastAddress = addr,
                                lastUpdatedTime = nowTime
                            )
                        )
                    } else {
                        dailyReports[existingIdx] = dailyReports[existingIdx].copy(
                            lastLat = lat,
                            lastLng = lng,
                            lastAddress = addr,
                            lastUpdatedTime = nowTime
                        )
                    }
                }
            )
            else -> ExecutivePjpWorkflowScreen(
                executive = currentExec ?: ExecutiveMember(0, loggedInUser!!, "", "Karnataka", "ACTIVE_PJP"),
                startOdometer = startOdoValue,
                onVisitComplete = { shopId, stampedPhoto, lat, lng, address, time, desc ->
                    val idx = executives.indexOfFirst { it.name.equals(loggedInUser, ignoreCase = true) }
                    var visitedShopName = ""
                    if (idx >= 0) {
                        val exec = executives[idx]
                        val updatedShops = exec.pjpShops.map {
                            if (it.id == shopId) {
                                visitedShopName = it.shopName
                                it.copy(
                                    status = "VISITED",
                                    photoBitmap = stampedPhoto,
                                    lat = lat,
                                    lng = lng,
                                    address = address,
                                    visitTime = time,
                                    description = desc
                                )
                            } else it
                        }
                        executives[idx] = exec.copy(pjpShops = updatedShops)
                    }
                    val today = todayDateString()
                    val rIdx = dailyReports.indexOfFirst {
                        it.date == today && it.executiveName.equals(loggedInUser, ignoreCase = true)
                    }
                    if (rIdx >= 0) {
                        val report = dailyReports[rIdx]
                        val newVisit = VisitRecord(
                            stopNumber = report.visits.size + 1,
                            shopName = visitedShopName.ifBlank { "Shop Visit" },
                            time = time,
                            lat = lat,
                            lng = lng,
                            address = address,
                            description = desc,
                            photo = stampedPhoto
                        )
                        val remainingPending = report.pendingShops.filterNot { it.id == shopId }
                        dailyReports[rIdx] = report.copy(
                            visits = report.visits + newVisit,
                            pendingShops = remainingPending,
                            lastLat = lat,
                            lastLng = lng,
                            lastAddress = address,
                            lastUpdatedTime = time
                        )
                    }
                },
                onEndShift = { endOdoStr, endLat, endLng, endAddr ->
                    val endVal = endOdoStr.toDoubleOrNull()
                    val endTime = currentTimeString()
                    val today = todayDateString()
                    val rIdx = dailyReports.indexOfFirst {
                        it.date == today && it.executiveName.equals(loggedInUser, ignoreCase = true)
                    }
                    if (rIdx >= 0 && endVal != null) {
                        dailyReports[rIdx] = dailyReports[rIdx].copy(
                            endOdo = endVal,
                            endLat = endLat,
                            endLng = endLng,
                            endAddress = endAddr,
                            endTime = endTime,
                            lastLat = endLat,
                            lastLng = endLng,
                            lastAddress = endAddr,
                            lastUpdatedTime = endTime
                        )
                    }
                    val idx = executives.indexOfFirst { it.name.equals(loggedInUser, ignoreCase = true) }
                    if (idx >= 0) {
                        val exec = executives[idx]
                        val finalizedShops = exec.pjpShops.map {
                            if (it.status == "PENDING") it.copy(status = "MISSED") else it
                        }
                        executives[idx] = exec.copy(pjpShops = finalizedShops)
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
fun LoginScreen(
    executives: List<ExecutiveMember>,
    adminPassword: String,
    onLogin: (String, Boolean) -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.pheonix_logo),
            contentDescription = "Pheonix Poly Logo",
            modifier = Modifier.size(110.dp).clip(CircleShape)
        )
        Spacer(Modifier.height(16.dp))
        Text("PHEONIX SE TRACKER", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFF59E0B))
        Text("Phoenix Poly Products Pvt. Ltd.", fontSize = 13.sp, color = Color.Gray)
        Spacer(Modifier.height(28.dp))

        OutlinedTextField(
            value = username,
            onValueChange = { username = it; errorMsg = null },
            label = { Text("Username") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; errorMsg = null },
            label = { Text("Password") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        if (errorMsg != null) {
            Spacer(Modifier.height(8.dp))
            Text(errorMsg!!, color = Color(0xFFEF4444), fontSize = 12.sp)
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                val cleanUser = username.trim()
                val cleanPass = password.trim()
                if ((cleanUser.equals("nikhil", true) || cleanUser.equals("shravan", true)) && cleanPass == adminPassword) {
                    onLogin(cleanUser, true)
                } else {
                    val matched = executives.find {
                        it.name.equals(cleanUser, true) && it.password == cleanPass && it.active
                    }
                    if (matched != null) {
                        onLogin(matched.name, false)
                    } else {
                        errorMsg = "Invalid Username or Password (or Account Deactivated)"
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("LOGIN TO SHIFT", fontWeight = FontWeight.Bold, color = Color.Black)
        }
    }
}

@Composable
fun AdminScaffoldScreen(
    executives: MutableList<ExecutiveMember>,
    dailyReports: List<DailyExecutiveReport>,
    adminPassword: String,
    onChangeAdminPassword: (String) -> Unit,
    onChangeExecPassword: (String, String) -> Unit,
    onLogout: () -> Unit
) {
    // 0 = Left (Live Info), 1 = Center (Admin Panel), 2 = Right (History)
    var selectedTab by remember { mutableStateOf(1) }

    Scaffold(
        containerColor = Color(0xFF0B0F17),
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF111827)) {
                // Left: Live Info (Today's logged-in executives only)
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Text("🟢", fontSize = 16.sp) },
                    label = { Text("Live Info", color = if (selectedTab == 0) Color(0xFFF59E0B) else Color.Gray, fontSize = 12.sp) }
                )
                // Center: Admin Panel
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Text("⚙️", fontSize = 18.sp) },
                    label = { Text("Admin", color = if (selectedTab == 1) Color(0xFFF59E0B) else Color.Gray, fontSize = 12.sp) }
                )
                // Right: History
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Text("🗺️", fontSize = 18.sp) },
                    label = { Text("History", color = if (selectedTab == 2) Color(0xFFF59E0B) else Color.Gray, fontSize = 12.sp) }
                )
            }
        }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            when (selectedTab) {
                0 -> AdminLiveInfoScreen(dailyReports = dailyReports)
                1 -> ManagerTeamControlScreen(
                    executives = executives,
                    adminPassword = adminPassword,
                    onChangeAdminPassword = onChangeAdminPassword,
                    onChangeExecPassword = onChangeExecPassword,
                    onLogout = onLogout
                )
                2 -> AdminHistoryScreen(dailyReports = dailyReports)
            }
        }
    }
}

@Composable
fun AdminLiveInfoScreen(dailyReports: List<DailyExecutiveReport>) {
    val today = todayDateString()
    val todayReports = dailyReports.filter { it.date == today }
    var selectedReport by remember { mutableStateOf<DailyExecutiveReport?>(null) }

    if (selectedReport != null) {
        VisualRouteMapReportScreen(
            report = selectedReport!!,
            onBack = { selectedReport = null }
        )
    } else {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text("Live Info • Today ($today)", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
            Text("Only executives who logged in today appear here", fontSize = 12.sp, color = Color(0xFF94A3B8))
            Spacer(Modifier.height(14.dp))

            if (todayReports.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No executive has logged in today yet.",
                        color = Color.Gray,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(todayReports) { report ->
                        val isEnded = report.endOdo != null
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().clickable { selectedReport = report }
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(if (isEnded) Color(0xFFEF4444) else Color(0xFF10B981))
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(report.executiveName, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                                    Text(
                                        "${report.district} • ${report.visits.size} visited • ${report.pendingShops.size} pending",
                                        fontSize = 12.sp,
                                        color = Color(0xFF94A3B8)
                                    )
                                    if (report.lastAddress.isNotBlank()) {
                                        Text(
                                            "Last seen: ${report.lastAddress} (${report.lastUpdatedTime})",
                                            fontSize = 11.sp,
                                            color = Color(0xFF38BDF8)
                                        )
                                    }
                                }
                                Text(
                                    text = if (isEnded) "${report.travelledKm} km\nEnded" else "LIVE",
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isEnded) Color(0xFFEF4444) else Color(0xFF10B981),
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminHistoryScreen(dailyReports: List<DailyExecutiveReport>) {
    var selectedDate by remember { mutableStateOf<String?>(null) }
    var selectedReport by remember { mutableStateOf<DailyExecutiveReport?>(null) }

    val sdf = remember { SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()) }
    val uniqueDatesDescending = remember(dailyReports.size) {
        dailyReports.map { it.date }.distinct().sortedByDescending { dateStr ->
            try { sdf.parse(dateStr)?.time ?: 0L } catch (_: Exception) { 0L }
        }
    }

    when {
        selectedReport != null -> {
            VisualRouteMapReportScreen(
                report = selectedReport!!,
                onBack = { selectedReport = null }
            )
        }
        selectedDate != null -> {
            val reportsForDate = dailyReports.filter { it.date == selectedDate }
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { selectedDate = null }) { Text("← Dates") }
                    Text(
                        "Reports • $selectedDate",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF59E0B)
                    )
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(reportsForDate) { report ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().clickable { selectedReport = report }
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(report.executiveName, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                                    Text(
                                        "${report.district} • ${report.visits.size} visits • ${if (report.endOdo == null) "Running..." else "Completed"}",
                                        fontSize = 12.sp,
                                        color = if (report.endOdo == null) Color(0xFF38BDF8) else Color(0xFF94A3B8)
                                    )
                                }
                                Text(
                                    text = if (report.endOdo != null) "${report.travelledKm} km" else "Live",
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (report.endOdo != null) Color(0xFFF59E0B) else Color(0xFF10B981),
                                    fontSize = 15.sp
                                )
                            }
                        }
                    }
                }
            }
        }
        else -> {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Text("Report History", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B))
                Text("Tap a date to view live or completed visual map reports", fontSize = 12.sp, color = Color(0xFF94A3B8))
                Spacer(Modifier.height(14.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(uniqueDatesDescending) { dateStr ->
                        val count = dailyReports.count { it.date == dateStr }
                        val isToday = dateStr == todayDateString()
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().clickable { selectedDate = dateStr }
                        ) {
                            Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (isToday) "$dateStr (Today • Live)" else dateStr,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isToday) Color(0xFF10B981) else Color.White,
                                        fontSize = 16.sp
                                    )
                                    Text("$count executives active/reported", fontSize = 12.sp, color = Color(0xFF94A3B8))
                                }
                                Text("→", color = Color(0xFFF59E0B), fontSize = 18.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VisualRouteMapReportScreen(report: DailyExecutiveReport, onBack: () -> Unit) {
    val totalGpsKm = remember(report.visits.size, report.endLat, report.endLng) {
        var sum = 0.0
        for (i in 1 until report.visits.size) {
            sum += haversineKm(
                report.visits[i - 1].lat, report.visits[i - 1].lng,
                report.visits[i].lat, report.visits[i].lng
            )
        }
        if (report.visits.isNotEmpty() && report.endLat != null && report.endLng != null) {
            sum += haversineKm(
                report.visits.last().lat, report.visits.last().lng,
                report.endLat, report.endLng
            )
        }
        ((sum) * 10.0).roundToInt() / 10.0
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B12))
            .padding(14.dp)
    ) {
        // Header with Phoenix Logo (Screenshot-ready)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.pheonix_logo),
                contentDescription = "Phoenix Logo",
                modifier = Modifier.size(44.dp).clip(CircleShape)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("${report.executiveName} • ${report.district}", fontWeight = FontWeight.ExtraBold, color = Color.White, fontSize = 16.sp)
                Text("${report.date} • ${report.routeDay}", color = Color(0xFF94A3B8), fontSize = 12.sp)
            }
            TextButton(onClick = onBack) { Text("Back", color = Color(0xFFF59E0B)) }
        }

        Spacer(Modifier.height(8.dp))

        // KPI Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF111827))
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("ODO TOTAL", fontSize = 10.sp, color = Color(0xFF94A3B8))
                Text(
                    if (report.endOdo != null) "${report.travelledKm} km" else "Running",
                    fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("GPS EST.", fontSize = 10.sp, color = Color(0xFF94A3B8))
                Text("$totalGpsKm km", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("GREEN / GREY", fontSize = 10.sp, color = Color(0xFF94A3B8))
                Text("${report.visits.size} / ${report.pendingShops.size}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
            }
        }

        Spacer(Modifier.height(10.dp))

        // Dark-Mode Visual Route Map Canvas (Green = Visited, Red = End Point)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0E1626))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
        ) {
            val allCoords = buildList {
                report.visits.forEach { add(Pair(it.lat, it.lng)) }
                if (report.endLat != null && report.endLng != null) {
                    add(Pair(report.endLat, report.endLng))
                }
            }

            if (allCoords.isEmpty()) {
                Text(
                    "No GPS visits logged yet",
                    color = Color.Gray,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                ComposeCanvas(modifier = Modifier.fillMaxSize().padding(28.dp)) {
                    val lats = allCoords.map { it.first }
                    val lngs = allCoords.map { it.second }
                    val minLat = lats.minOrNull() ?: 0.0
                    val maxLat = lats.maxOrNull() ?: 1.0
                    val minLng = lngs.minOrNull() ?: 0.0
                    val maxLng = lngs.maxOrNull() ?: 1.0
                    val latRange = (maxLat - minLat).takeIf { it > 0.0001 } ?: 0.01
                    val lngRange = (maxLng - minLng).takeIf { it > 0.0001 } ?: 0.01

                    val points = allCoords.map { (la, ln) ->
                        val x = (((ln - minLng) / lngRange) * size.width).toFloat()
                        val y = (size.height - (((la - minLat) / latRange) * size.height)).toFloat()
                        Offset(x, y)
                    }

                    // Dashed route line
                    for (i in 0 until points.size - 1) {
                        drawLine(
                            color = Color(0xFF38BDF8),
                            start = points[i],
                            end = points[i + 1],
                            strokeWidth = 6f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f), 0f)
                        )
                    }
                    // Visited Green Pins
                    val visitedCount = report.visits.size
                    points.forEachIndexed { idx, pt ->
                        val isEndPoint = (report.endLat != null && idx == points.lastIndex && idx >= visitedCount)
                        val pinColor = if (isEndPoint) Color(0xFFEF4444) else Color(0xFF10B981)
                        drawCircle(color = pinColor, radius = if (isEndPoint) 16f else 13f, center = pt)
                        drawCircle(color = Color(0xFF070B12), radius = 5f, center = pt)
                    }
                }
            }
            // Map legend
            Row(
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                    .background(Color(0xCC070B12), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("● Visited", color = Color(0xFF10B981), fontSize = 10.sp)
                Text("● Pending", color = Color(0xFF64748B), fontSize = 10.sp)
                Text("● End", color = Color(0xFFEF4444), fontSize = 10.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        // Chronological List: Green (Visited) + Grey (Pending) + Red (End Point)
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(report.visits.size) { i ->
                val v = report.visits[i]
                val segKm = if (i > 0) haversineKm(
                    report.visits[i - 1].lat, report.visits[i - 1].lng, v.lat, v.lng
                ) else 0.0
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF111827))) {
                    Row(Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(26.dp).clip(CircleShape).background(Color(0xFF10B981)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${v.stopNumber}", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(v.shopName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${v.time} • ${if (i > 0) "+${segKm} km • " else ""}${v.address}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            if (v.description.isNotBlank()) {
                                Text("Note: ${v.description}", color = Color(0xFFF59E0B), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Grey points for Unvisited / Left behind shops
            items(report.pendingShops) { pending ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))) {
                    Row(Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(16.dp).clip(CircleShape).background(Color(0xFF64748B))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pending.shopName, color = Color(0xFF94A3B8), fontWeight = FontWeight.Medium, fontSize = 13.sp)
                            Text("Pending / Not Visited • ${pending.location}", color = Color(0xFF64748B), fontSize = 11.sp)
                        }
                    }
                }
            }

            // Red End Point (Home / Ending Odometer)
            if (report.endLat != null && report.endLng != null) {
                val endSegKm = if (report.visits.isNotEmpty()) {
                    haversineKm(report.visits.last().lat, report.visits.last().lng, report.endLat, report.endLng)
                } else 0.0
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2D1618))) {
                        Row(Modifier.padding(10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(26.dp).clip(CircleShape).background(Color(0xFFEF4444)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("E", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("END POINT (Ending Odometer: ${report.endOdo} km)", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("${report.endTime} • +${endSegKm} km • ${report.endAddress}", color = Color(0xFFE2E8F0), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ManagerTeamControlScreen(
    executives: MutableList<ExecutiveMember>,
    adminPassword: String,
    onChangeAdminPassword: (String) -> Unit,
    onChangeExecPassword: (String, String) -> Unit,
    onLogout: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var newDistrict by remember { mutableStateOf("") }
    var selectedExecForPjp by remember { mutableStateOf<ExecutiveMember?>(null) }
    var selectedExecForPass by remember { mutableStateOf<ExecutiveMember?>(null) }
    var showAdminPassDialog by remember { mutableStateOf(false) }
    var passInput by remember { mutableStateOf("") }
    var routeDayInput by remember { mutableStateOf("Thursday-2") }
    var shopsTextInput by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Admin Control Panel", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B), modifier = Modifier.weight(1f))
            TextButton(onClick = { passInput = adminPassword; showAdminPassDialog = true }) { Text("Admin Pass", fontSize = 12.sp) }
            TextButton(onClick = onLogout) { Text("Logout") }
        }
        Spacer(Modifier.height(6.dp))

        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Add New Sales Executive", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Full Name") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newPass, onValueChange = { newPass = it }, label = { Text("Custom Password") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = newDistrict, onValueChange = { newDistrict = it }, label = { Text("District") }, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (newName.isNotBlank() && newPass.isNotBlank()) {
                            onChangeExecPassword(newName.trim(), newPass.trim())
                            executives.add(
                                ExecutiveMember(
                                    executives.size + 1,
                                    newName.trim(),
                                    newPass.trim(),
                                    newDistrict.ifBlank { "Karnataka" },
                                    "ACTIVE_PJP"
                                )
                            )
                            newName = ""
                            newPass = ""
                            newDistrict = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("+ CREATE EXECUTIVE", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(executives) { exec ->
                Card(colors = CardDefaults.cardColors(containerColor = if (exec.active) Color(0xFF111827) else Color(0xFF2D1618))) {
                    Column(Modifier.padding(12.dp).fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(exec.name, fontWeight = FontWeight.Bold, color = Color.White)
                                Text("${exec.district} • ${exec.routeDay} • ${exec.pjpShops.size} shops", fontSize = 12.sp, color = Color(0xFF94A3B8))
                            }
                            OutlinedButton(onClick = {
                                val idx = executives.indexOf(exec)
                                if (idx >= 0) executives[idx] = exec.copy(active = !exec.active)
                            }) {
                                Text(if (exec.active) "Deactivate" else "Activate", fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    selectedExecForPjp = exec
                                    routeDayInput = exec.routeDay
                                    shopsTextInput = ""
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                                modifier = Modifier.weight(1f).height(38.dp)
                            ) {
                                Text("Paste Excel PJP", fontSize = 12.sp, color = Color(0xFFF59E0B))
                            }
                            OutlinedButton(
                                onClick = {
                                    selectedExecForPass = exec
                                    passInput = exec.password
                                },
                                modifier = Modifier.height(38.dp)
                            ) {
                                Text("Password", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (selectedExecForPass != null) {
        AlertDialog(
            onDismissRequest = { selectedExecForPass = null },
            title = { Text("Change Password: ${selectedExecForPass!!.name}") },
            text = {
                OutlinedTextField(
                    value = passInput,
                    onValueChange = { passInput = it },
                    label = { Text("New Unique Password") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = passInput.trim()
                    if (clean.isNotEmpty()) {
                        val idx = executives.indexOfFirst { it.id == selectedExecForPass!!.id }
                        if (idx >= 0) executives[idx] = executives[idx].copy(password = clean)
                        onChangeExecPassword(selectedExecForPass!!.name, clean)
                    }
                    selectedExecForPass = null
                }) {
                    Text("Save Password", color = Color.Black)
                }
            },
            dismissButton = { TextButton(onClick = { selectedExecForPass = null }) { Text("Cancel") } }
        )
    }

    if (showAdminPassDialog) {
        AlertDialog(
            onDismissRequest = { showAdminPassDialog = false },
            title = { Text("Change Admin Password") },
            text = {
                OutlinedTextField(
                    value = passInput,
                    onValueChange = { passInput = it },
                    label = { Text("New Admin Password") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (passInput.trim().isNotEmpty()) onChangeAdminPassword(passInput.trim())
                    showAdminPassDialog = false
                }) {
                    Text("Save", color = Color.Black)
                }
            },
            dismissButton = { TextButton(onClick = { showAdminPassDialog = false }) { Text("Cancel") } }
        )
    }

    if (selectedExecForPjp != null) {
        val previewCount = remember(shopsTextInput, routeDayInput) {
            parseExcelPjp(shopsTextInput, selectedExecForPjp!!.district, routeDayInput).size
        }
        AlertDialog(
            onDismissRequest = { selectedExecForPjp = null },
            title = { Text("Paste Excel PJP: ${selectedExecForPjp!!.name}") },
            text = {
                Column {
                    OutlinedTextField(
                        value = routeDayInput,
                        onValueChange = { routeDayInput = it },
                        label = { Text("Today's Route Day (e.g. Thursday-2)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = shopsTextInput,
                        onValueChange = { shopsTextInput = it },
                        label = { Text("Paste rows from PHNX DEALER DATA") },
                        placeholder = { Text("Copy rows A–AL from Google Sheets / Excel & paste here...") },
                        modifier = Modifier.fillMaxWidth().height(160.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Detected $previewCount valid shops ready to save",
                        fontSize = 12.sp,
                        color = if (previewCount > 0) Color(0xFF10B981) else Color.Gray
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val idx = executives.indexOfFirst { it.id == selectedExecForPjp!!.id }
                    if (idx >= 0) {
                        val parsed = parseExcelPjp(shopsTextInput, selectedExecForPjp!!.district, routeDayInput.trim())
                        executives[idx] = executives[idx].copy(routeDay = routeDayInput.trim(), pjpShops = parsed)
                    }
                    selectedExecForPjp = null
                }) {
                    Text("Save PJP", color = Color.Black)
                }
            },
            dismissButton = { TextButton(onClick = { selectedExecForPjp = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun ShiftConsentScreen(executiveName: String, onStartShift: () -> Unit, onLogout: () -> Unit) {
    val permissions = remember {
        val list = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.CAMERA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        list.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onStartShift()
    }

    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("Welcome, $executiveName", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))) {
            Text(
                "Location & Camera Notice: GPS route tracking and camera operate ONLY while your working shift is active and stop automatically when you end your shift.",
                modifier = Modifier.padding(16.dp),
                color = Color.LightGray,
                fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { permissionLauncher.launch(permissions) },
            modifier = Modifier.fillMaxWidth().height(54.dp)
        ) {
            Text("I AGREE & START WORKING SHIFT", color = Color.Black, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onLogout, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Logout") }
    }
}

@Composable
fun CompulsoryOdometerScreen(
    title: String,
    subtitle: String,
    onConfirm: (String, Bitmap, Double, Double, String) -> Unit
) {
    val context = LocalContext.current
    var reading by remember { mutableStateOf("") }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var capturedLat by remember { mutableStateOf(12.9716) }
    var capturedLng by remember { mutableStateOf(77.5946) }
    var capturedAddr by remember { mutableStateOf("Karnataka, India") }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            val loc = getBestLastLocation(context)
            val lat = loc?.latitude ?: 12.9716
            val lng = loc?.longitude ?: 77.5946
            val addr = getAddressFromLatLng(context, lat, lng)
            capturedLat = lat
            capturedLng = lng
            capturedAddr = addr
            capturedBitmap = stampGpsOnBitmap(bitmap, "Starting Odometer", "Odometer", lat, lng, addr)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B))
        Text(subtitle, fontSize = 13.sp, color = Color.LightGray)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = reading,
            onValueChange = { input ->
                if (input.matches(Regex("^\\d*(\\.\\d?)?$"))) reading = input
            },
            label = { Text("Odometer KM (e.g. 19450.3)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        if (capturedBitmap != null) {
            Image(
                bitmap = capturedBitmap!!.asImageBitmap(),
                contentDescription = "Captured Odometer Photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(
            onClick = { cameraLauncher.launch(null) },
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Text(if (capturedBitmap != null) "Retake GPS Odometer Photo" else "Open GPS Camera & Capture")
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                if (reading.isNotBlank() && capturedBitmap != null) {
                    onConfirm(reading, capturedBitmap!!, capturedLat, capturedLng, capturedAddr)
                }
            },
            enabled = reading.isNotBlank() && capturedBitmap != null,
            modifier = Modifier.fillMaxWidth().height(54.dp)
        ) {
            Text("SUBMIT & OPEN TODAY'S PJP", color = Color.Black, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ExecutivePjpWorkflowScreen(
    executive: ExecutiveMember,
    startOdometer: String,
    onVisitComplete: (Int, Bitmap, Double, Double, String, String, String) -> Unit,
    onEndShift: (String, Double, Double, String) -> Unit
) {
    val context = LocalContext.current
    var showPjpList by remember { mutableStateOf(true) }
    var showAllDays by remember { mutableStateOf(false) }
    var showEndDialog by remember { mutableStateOf(false) }
    var endOdo by remember { mutableStateOf("") }
    var endPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var endLat by remember { mutableStateOf(12.9716) }
    var endLng by remember { mutableStateOf(77.5946) }
    var endAddr by remember { mutableStateOf("Karnataka, India") }

    var activeShopForCamera by remember { mutableStateOf<PjpShop?>(null) }
    var pendingStampedPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var pendingLat by remember { mutableStateOf(12.9716) }
    var pendingLng by remember { mutableStateOf(77.5946) }
    var pendingAddress by remember { mutableStateOf("") }
    var descriptionInput by remember { mutableStateOf("") }

    val shopCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        val shop = activeShopForCamera
        if (bitmap != null && shop != null) {
            val loc = getBestLastLocation(context)
            val lat = loc?.latitude ?: 12.9716
            val lng = loc?.longitude ?: 77.5946
            val addr = getAddressFromLatLng(context, lat, lng)
            val stamped = stampGpsOnBitmap(bitmap, shop.shopName, executive.name, lat, lng, addr)
            pendingLat = lat
            pendingLng = lng
            pendingAddress = addr
            pendingStampedPhoto = stamped
            descriptionInput = ""
        }
    }

    val endOdoCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            val loc = getBestLastLocation(context)
            val lat = loc?.latitude ?: 12.9716
            val lng = loc?.longitude ?: 77.5946
            val addr = getAddressFromLatLng(context, lat, lng)
            endLat = lat
            endLng = lng
            endAddr = addr
            endPhoto = stampGpsOnBitmap(bitmap, "Ending Odometer", executive.name, lat, lng, addr)
        }
    }

    val displayedShops = remember(executive.pjpShops, showAllDays, executive.routeDay) {
        if (showAllDays) executive.pjpShops
        else executive.pjpShops.filter { it.visitDay.equals(executive.routeDay, ignoreCase = true) }
    }

    val visitedCount = displayedShops.count { it.status == "VISITED" }
    val totalCount = displayedShops.size

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Active Shift • ${executive.name}", fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B), fontSize = 18.sp)
        Text("Start ODO: $startOdometer km • Route: ${executive.routeDay}", fontSize = 12.sp, color = Color(0xFF38BDF8))
        Spacer(Modifier.height(12.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().clickable { showPjpList = !showPjpList }
        ) {
            Row(Modifier.padding(14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (showAllDays) "All PJP Shops (${executive.pjpShops.size})" else "Today's PJP (${executive.routeDay})",
                        fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp
                    )
                    Text("$visitedCount / $totalCount visited", fontSize = 12.sp, color = Color(0xFF94A3B8))
                }
                TextButton(onClick = { showAllDays = !showAllDays }) {
                    Text(if (showAllDays) "Today Only" else "Show All", fontSize = 11.sp, color = Color(0xFFF59E0B))
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (showPjpList) {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(displayedShops) { shop ->
                    val statusColor = when (shop.status) {
                        "VISITED" -> Color(0xFF10B981)
                        "MISSED" -> Color(0xFFEF4444)
                        else -> Color(0xFF64748B)
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (shop.photoBitmap != null) {
                                Image(
                                    bitmap = shop.photoBitmap.asImageBitmap(),
                                    contentDescription = "GPS Shop Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp))
                                )
                            } else {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(statusColor))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(shop.shopName, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                                Text("${shop.location} • ${shop.visitDay}", fontSize = 11.sp, color = Color(0xFF94A3B8))
                                if (shop.description.isNotBlank()) {
                                    Text("Note: ${shop.description}", fontSize = 11.sp, color = Color(0xFFF59E0B))
                                }
                            }
                            if (shop.status == "VISITED") {
                                Text("✓ Visited", color = Color(0xFF10B981), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            } else {
                                Button(
                                    onClick = {
                                        activeShopForCamera = shop
                                        shopCameraLauncher.launch(null)
                                    },
                                    modifier = Modifier.height(34.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                ) {
                                    Text("GPS Cam", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { showEndDialog = true },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text("END SHIFT & CAPTURE ENDING ODOMETER", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }

    if (pendingStampedPhoto != null && activeShopForCamera != null) {
        AlertDialog(
            onDismissRequest = { pendingStampedPhoto = null; activeShopForCamera = null },
            title = { Text("Visit Note: ${activeShopForCamera!!.shopName}") },
            text = {
                Column {
                    Image(
                        bitmap = pendingStampedPhoto!!.asImageBitmap(),
                        contentDescription = "GPS Stamped Preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = descriptionInput,
                        onValueChange = { descriptionInput = it },
                        label = { Text("Description (Payment / Order / Note)") },
                        modifier = Modifier.fillMaxWidth().height(90.dp)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onVisitComplete(
                        activeShopForCamera!!.id,
                        pendingStampedPhoto!!,
                        pendingLat,
                        pendingLng,
                        pendingAddress,
                        currentTimeString(),
                        descriptionInput.trim()
                    )
                    pendingStampedPhoto = null
                    activeShopForCamera = null
                }) {
                    Text("Save Visit & Update Map", color = Color.Black)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingStampedPhoto = null; activeShopForCamera = null }) { Text("Cancel") }
            }
        )
    }

    if (showEndDialog) {
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            title = { Text("Ending Odometer & GPS Photo") },
            text = {
                Column {
                    OutlinedTextField(
                        value = endOdo,
                        onValueChange = { if (it.matches(Regex("^\\d*(\\.\\d?)?$"))) endOdo = it },
                        label = { Text("Ending Odometer KM (e.g. 19512.8)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    if (endPhoto != null) {
                        Image(
                            bitmap = endPhoto!!.asImageBitmap(),
                            contentDescription = "Ending Odometer Photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    OutlinedButton(
                        onClick = { endOdoCameraLauncher.launch(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (endPhoto != null) "Retake Ending Photo" else "Capture Ending GPS Photo")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { if (endOdo.isNotBlank() && endPhoto != null) onEndShift(endOdo, endLat, endLng, endAddr) },
                    enabled = endOdo.isNotBlank() && endPhoto != null
                ) {
                    Text("Close Shift & Lock Report", color = Color.Black)
                }
            },
            dismissButton = { TextButton(onClick = { showEndDialog = false }) { Text("Cancel") } }
        )
    }
}
