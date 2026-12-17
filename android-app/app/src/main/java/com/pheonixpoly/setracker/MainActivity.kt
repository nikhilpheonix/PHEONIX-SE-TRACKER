package com.pheonixpoly.setracker

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import com.pheonixpoly.setracker.location.ShiftLocationService

data class PjpShop(
    val id: Int,
    val shopName: String,
    val location: String,
    val visitDay: String = "Thursday-2",
    val status: String = "PENDING", // PENDING, VISITED (Green), MISSED (Red)
    val photoBitmap: Bitmap? = null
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
            userRole == "ADMIN" -> ManagerTeamControlScreen(
                executives = executives,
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
                onConfirm = { reading, _ ->
                    startOdoValue = reading
                    startOdoSubmitted = true
                }
            )
            else -> ExecutivePjpWorkflowScreen(
                executive = currentExec ?: ExecutiveMember(0, loggedInUser!!, "", "Karnataka", "ACTIVE_PJP"),
                startOdometer = startOdoValue,
                onVisitWithPhoto = { shopId, photo ->
                    val idx = executives.indexOfFirst { it.name.equals(loggedInUser, ignoreCase = true) }
                    if (idx >= 0) {
                        val exec = executives[idx]
                        val updatedShops = exec.pjpShops.map {
                            if (it.id == shopId) it.copy(status = "VISITED", photoBitmap = photo) else it
                        }
                        executives[idx] = exec.copy(pjpShops = updatedShops)
                    }
                },
                onEndShift = {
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
                        label = { Text("Default Route Day (e.g. Thursday-2)") },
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
    onConfirm: (String, Bitmap) -> Unit
) {
    var reading by remember { mutableStateOf("") }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            capturedBitmap = bitmap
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
            Text(if (capturedBitmap != null) "Retake Odometer Photo" else "Open Camera & Capture Odometer")
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                if (reading.isNotBlank() && capturedBitmap != null) {
                    onConfirm(reading, capturedBitmap!!)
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
    onVisitWithPhoto: (Int, Bitmap) -> Unit,
    onEndShift: () -> Unit
) {
    var showPjpList by remember { mutableStateOf(false) }
    var showEndDialog by remember { mutableStateOf(false) }
    var endOdo by remember { mutableStateOf("") }
    var endPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var activeShopIdForCamera by remember { mutableStateOf<Int?>(null) }

    val shopCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        val shopId = activeShopIdForCamera
        if (bitmap != null && shopId != null) {
            onVisitWithPhoto(shopId, bitmap)
        }
        activeShopIdForCamera = null
    }

    val endOdoCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) endPhoto = bitmap
    }

    val visitedCount = executive.pjpShops.count { it.status == "VISITED" }
    val totalCount = executive.pjpShops.size

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Active Shift • ${executive.name}", fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B), fontSize = 18.sp)
        Text("Start ODO: $startOdometer km • Route: ${executive.routeDay}", fontSize = 12.sp, color = Color(0xFF38BDF8))
        Spacer(Modifier.height(14.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().clickable { showPjpList = !showPjpList }
        ) {
            Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Today's PJP (${executive.routeDay})", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                    Text("$visitedCount / $totalCount shops visited • Tap to ${if (showPjpList) "hide" else "open"}", fontSize = 12.sp, color = Color(0xFF94A3B8))
                }
                Text(if (showPjpList) "▲" else "▼", color = Color(0xFFF59E0B), fontSize = 16.sp)
            }
        }

        Spacer(Modifier.height(12.dp))

        if (showPjpList) {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(executive.pjpShops) { shop ->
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
                                    contentDescription = "Shop Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp))
                                )
                            } else {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(statusColor))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(shop.shopName, fontWeight = FontWeight.Bold, color = Color.White)
                                Text("${shop.location} • ${shop.visitDay}", fontSize = 12.sp, color = Color(0xFF94A3B8))
                            }
                            if (shop.status == "VISITED") {
                                Text("✓ Visited", color = Color(0xFF10B981), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            } else {
                                Button(
                                    onClick = {
                                        activeShopIdForCamera = shop.id
                                        shopCameraLauncher.launch(null)
                                    },
                                    modifier = Modifier.height(34.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                ) {
                                    Text("Open Camera", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { showEndDialog = true },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text("END SHIFT & CAPTURE ENDING ODOMETER", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }

    if (showEndDialog) {
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            title = { Text("Ending Odometer & Photo") },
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
                        Text(if (endPhoto != null) "Retake Ending Photo" else "Capture Ending Odometer Photo")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { if (endOdo.isNotBlank() && endPhoto != null) onEndShift() },
                    enabled = endOdo.isNotBlank() && endPhoto != null
                ) {
                    Text("Close Shift & Lock Report", color = Color.Black)
                }
            },
            dismissButton = { TextButton(onClick = { showEndDialog = false }) { Text("Cancel") } }
        )
    }
}
