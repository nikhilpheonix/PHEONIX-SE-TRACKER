package com.pheonixpoly.setracker

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pheonixpoly.setracker.location.ShiftLocationService

data class ExecutiveMember(
    val id: Int,
    val name: String,
    val district: String,
    val stage: String, // ACTIVE_PJP, PJP_PREPARED, FOLLOWING_PROCESS, MARKET_SCOUTING, LEFT_JOB
    val active: Boolean = true
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFFF59E0B),
                background = Color(0xFF0B0F17),
                surface = Color(0xFF111827)
            )) {
                PheonixAppRoot(
                    onStartShiftGps = {
                        startForegroundService(Intent(this, ShiftLocationService::class.java))
                    },
                    onStopShiftGps = {
                        val stopIntent = Intent(this, ShiftLocationService::class.java).apply { action = "STOP_SHIFT" }
                        startService(stopIntent)
                    }
                )
            }
        }
    }
}

@Composable
fun PheonixAppRoot(onStartShiftGps: () -> Unit, onStopShiftGps: () -> Unit) {
    var loggedInUser by remember { mutableStateOf<String?>(null) }
    var userRole by remember { mutableStateOf("EXECUTIVE") } // ADMIN or EXECUTIVE
    var shiftStarted by remember { mutableStateOf(false) }
    var startOdoSubmitted by remember { mutableStateOf(false) }
    var startOdoValue by remember { mutableStateOf("") }

    // Pre-loaded 13 active + 4 newer executives (editable directly inside the app by Manager/Admin)
    val executives = remember {
        mutableStateListOf(
            ExecutiveMember(1, "Ashok Kumar", "Tumkur", "ACTIVE_PJP"),
            ExecutiveMember(2, "Guru", "Dharwad", "ACTIVE_PJP"),
            ExecutiveMember(3, "Madhusudhan", "Tumkur", "ACTIVE_PJP"),
            ExecutiveMember(4, "Mallikarjun", "Belgavi", "ACTIVE_PJP"),
            ExecutiveMember(5, "Maltesh", "Dharwad", "ACTIVE_PJP"),
            ExecutiveMember(6, "Manjunath", "Mysore", "ACTIVE_PJP"),
            ExecutiveMember(7, "Nanjundswamy", "Mandya", "ACTIVE_PJP"),
            ExecutiveMember(8, "Prajwal", "Chikkaballapur", "ACTIVE_PJP"),
            ExecutiveMember(9, "Ranjan", "Bangalore Rural", "ACTIVE_PJP"),
            ExecutiveMember(10, "Santhosh", "Kolar", "ACTIVE_PJP"),
            ExecutiveMember(11, "Ullas", "Dakshina Kannada", "ACTIVE_PJP"),
            ExecutiveMember(12, "Vikas", "Hassan", "ACTIVE_PJP"),
            ExecutiveMember(13, "Wali", "Bagalkot", "ACTIVE_PJP"),
            ExecutiveMember(14, "New Executive 1", "Pending Folder", "PJP_PREPARED"),
            ExecutiveMember(15, "New Executive 2", "Pending Folder", "PJP_PREPARED"),
            ExecutiveMember(16, "New Executive 3", "Assigned Process", "FOLLOWING_PROCESS"),
            ExecutiveMember(17, "New Executive 4", "Market Scouting", "MARKET_SCOUTING")
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            loggedInUser == null -> LoginScreen(
                onLogin = { username, isAdmin ->
                    loggedInUser = username
                    userRole = if (isAdmin) "ADMIN" else "EXECUTIVE"
                }
            )
            userRole == "ADMIN" -> ManagerTeamControlScreen(
                executives = executives,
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
                subtitle = "Enter exact decimal reading (e.g. 19450.3) and capture odometer photo",
                onConfirm = { reading ->
                    startOdoValue = reading
                    startOdoSubmitted = true
                }
            )
            else -> ExecutivePjpWorkflowScreen(
                executiveName = loggedInUser!!,
                startOdometer = startOdoValue,
                onEndShift = {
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
fun LoginScreen(onLogin: (String, Boolean) -> Unit) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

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
            onValueChange = { username = it },
            label = { Text("Username (e.g. Guru or nikhil)") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                val clean = username.trim()
                if (clean.isNotEmpty()) {
                    val isAdmin = clean.equals("nikhil", true) || clean.equals("shravan", true) || clean.contains("nikhilsharmasmt143")
                    onLogin(clean, isAdmin)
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
fun ManagerTeamControlScreen(executives: MutableList<ExecutiveMember>, onLogout: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    var newDistrict by remember { mutableStateOf("") }
    var newStage by remember { mutableStateOf("MARKET_SCOUTING") }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Admin Team & PJP Folders", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B), modifier = Modifier.weight(1f))
            TextButton(onClick = onLogout) { Text("Logout") }
        }
        Text("Add new staff, upload individual PJP Excel to their folder, or deactivate staff who left.", fontSize = 12.sp, color = Color.LightGray)
        Spacer(Modifier.height(12.dp))

        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Add New Sales Executive", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Full Name") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = newDistrict, onValueChange = { newDistrict = it }, label = { Text("District / Folder Name") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            executives.add(ExecutiveMember(executives.size + 1, newName.trim(), newDistrict.ifBlank { "Karnataka" }, newStage, true))
                            newName = ""
                            newDistrict = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("+ CREATE EXECUTIVE & PJP FOLDER", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(executives) { exec ->
                Card(colors = CardDefaults.cardColors(containerColor = if (exec.active) Color(0xFF111827) else Color(0xFF2D1618))) {
                    Row(Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(exec.name, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("${exec.district} • ${exec.stage}", fontSize = 12.sp, color = Color(0xFF94A3B8))
                        }
                        OutlinedButton(onClick = {
                            val idx = executives.indexOf(exec)
                            if (idx >= 0) executives[idx] = exec.copy(active = !exec.active, stage = if (exec.active) "LEFT_JOB" else "ACTIVE_PJP")
                        }) {
                            Text(if (exec.active) "Deactivate (Left)" else "Re-Activate", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ShiftConsentScreen(executiveName: String, onStartShift: () -> Unit, onLogout: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("Welcome, $executiveName", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))) {
            Text(
                "Location Tracking Notice: GPS route tracking operates ONLY while your working shift is active and stops automatically when you end your shift or log out.",
                modifier = Modifier.padding(16.dp),
                color = Color.LightGray,
                fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = onStartShift, modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Text("I AGREE & START WORKING SHIFT", color = Color.Black, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onLogout, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Logout") }
    }
}

@Composable
fun CompulsoryOdometerScreen(title: String, subtitle: String, onConfirm: (String) -> Unit) {
    var reading by remember { mutableStateOf("") }
    var photoTaken by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B))
        Text(subtitle, fontSize = 13.sp, color = Color.LightGray)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = reading,
            onValueChange = { input ->
                // Preserve exact decimal digit (e.g. 19450.3) and reject invalid characters
                if (input.matches(Regex("^\d*(\.\d?)?$"))) reading = input
            },
            label = { Text("Odometer KM (e.g. 19450.3)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { photoTaken = true }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text(if (photoTaken) "✓ Odometer Photo Captured" else "Capture Odometer Photo (Camera)")
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { if (reading.isNotBlank() && photoTaken) onConfirm(reading) },
            enabled = reading.isNotBlank() && photoTaken,
            modifier = Modifier.fillMaxWidth().height(54.dp)
        ) {
            Text("SUBMIT & OPEN TODAY'S PJP", color = Color.Black, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ExecutivePjpWorkflowScreen(executiveName: String, startOdometer: String, onEndShift: () -> Unit) {
    var showEndDialog by remember { mutableStateOf(false) }
    var endOdo by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Active Shift • $executiveName", fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B), fontSize = 18.sp)
        Text("Start ODO: $startOdometer km • Offline Sync Ready", fontSize = 12.sp, color = Color(0xFF38BDF8))
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Assigned PJP Shops Synced", fontWeight = FontWeight.Bold, color = Color.White)
                Text("Tap any shop to open In-App GPS Camera (captures Shop Name, Lat/Lng, Timestamp, Pincode/Taluk & Visit Memo).", fontSize = 12.sp, color = Color.LightGray)
            }
        }
        Spacer(Modifier.weight(1f))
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
            title = { Text("Ending Odometer Required") },
            text = {
                OutlinedTextField(
                    value = endOdo,
                    onValueChange = { if (it.matches(Regex("^\d*(\.\d?)?$"))) endOdo = it },
                    label = { Text("Ending Odometer KM (e.g. 19512.8)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            },
            confirmButton = {
                Button(onClick = { if (endOdo.isNotBlank()) onEndShift() }) {
                    Text("Close Shift & Sync", color = Color.Black)
                }
            }
        )
    }
}
