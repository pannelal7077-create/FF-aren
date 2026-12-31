package com.ffarena.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore

private val auth get() = FirebaseAuth.getInstance()
private val db get() = FirebaseFirestore.getInstance()

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFFFB300))) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding().padding(16.dp)) { App() }
                }
            }
        }
    }
}

@Composable
fun App() {
    var uid by remember { mutableStateOf(auth.currentUser?.uid) }
    var open by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        val l = FirebaseAuth.AuthStateListener { uid = it.currentUser?.uid }
        auth.addAuthStateListener(l)
        onDispose { auth.removeAuthStateListener(l) }
    }
    val me = uid
    val tid = open
    when {
        me == null -> Login()
        tid == null -> TournamentList { open = it }
        else -> {
            BackHandler { open = null }
            key(tid) { Details(tid, me) }
        }
    }
}

@Composable
fun Field(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) =
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) },
        visualTransformation = if (secret) PasswordVisualTransformation()
            else androidx.compose.ui.text.input.VisualTransformation.None
    )

@Composable
fun Login() {
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("FF Arena", style = MaterialTheme.typography.headlineLarge)
        Field("Email", email) { email = it }
        Field("Password", pass, true) { pass = it }
        fun run(signUp: Boolean) {
            if (email.isBlank() || pass.length < 6) { msg = "Enter email and a 6+ character password"; return }
            val task = if (signUp) auth.createUserWithEmailAndPassword(email.trim(), pass)
                else auth.signInWithEmailAndPassword(email.trim(), pass)
            task.addOnFailureListener { msg = it.localizedMessage ?: "Failed" }
        }
        Button({ run(false) }, Modifier.fillMaxWidth()) { Text("Log in") }
        OutlinedButton({ run(true) }, Modifier.fillMaxWidth()) { Text("Create account") }
        Text(msg)
    }
}

@Composable
fun TournamentList(onOpen: (String) -> Unit) {
    var docs by remember { mutableStateOf<List<DocumentSnapshot>?>(null) }
    var msg by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("all") }
    DisposableEffect(Unit) {
        val l = db.collection("tournaments").whereEqualTo("published", true)
            .addSnapshotListener { s, e ->
                if (s != null) docs = s.documents
                msg = e?.localizedMessage ?: if (s?.metadata?.isFromCache == true) "Offline or syncing" else ""
            }
        onDispose { l.remove() }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Tournaments", style = MaterialTheme.typography.headlineMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("all", "classic", "lonewolf", "craftland").forEach {
                FilterChip(mode == it, { mode = it }, { Text(it) })
            }
        }
        if (msg.isNotEmpty()) Text(msg)
        val shown = docs?.filter { mode == "all" || it.getString("mode") == mode }
        if (shown == null) CircularProgressIndicator()
        else if (shown.isEmpty()) Text("No tournaments yet")
        shown?.forEach { d ->
            Card(Modifier.fillMaxWidth().clickable { onOpen(d.id) }) {
                Column(Modifier.padding(16.dp)) {
                    Text(d.getString("title") ?: d.getString("map") ?: "Tournament", style = MaterialTheme.typography.titleLarge)
                    Text("${d.getString("mode")} · ${d.getString("status")} · ${d.getLong("approvedCount") ?: 0}/${d.getLong("slots") ?: 0} slots")
                }
            }
        }
        TextButton({ auth.signOut() }) { Text("Log out") }
    }
}

@Composable
fun Details(tid: String, uid: String) {
    var t by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var board by remember { mutableStateOf(listOf<DocumentSnapshot>()) }
    var team by remember { mutableStateOf("") }
    var mates by remember { mutableStateOf("") }
    var room by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val ref = db.collection("tournaments").document(tid)
    DisposableEffect(tid) {
        val a = ref.addSnapshotListener { s, e -> t = s; e?.let { msg = it.localizedMessage ?: "Error" } }
        val b = db.collection("registrations").document("${tid}_$uid")
            .addSnapshotListener { s, _ -> status = s?.getString("status") }
        val c = db.collection("leaderboards").document(tid).collection("entries")
            .addSnapshotListener { s, _ -> board = s?.documents.orEmpty() }
        onDispose { a.remove(); b.remove(); c.remove() }
    }
    val d = t ?: return CircularProgressIndicator()
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(d.getString("title") ?: "Tournament", style = MaterialTheme.typography.headlineMedium)
        Text("Mode: ${d.getString("mode")}\nMap: ${d.getString("map")}\nStarts: ${d.get("startAt")?.let { if (it is com.google.firebase.Timestamp) it.toDate().toString() else it.toString() } ?: "TBA"}")
        Text(d.getString("rules") ?: "")
        val size = (d.getLong("teamSize") ?: 1).toInt()
        if (status != null) {
            Text("Registration: $status", style = MaterialTheme.typography.titleMedium)
        } else if (d.getString("status") == "upcoming") {
            Field(if (size > 1) "Team name" else "In-game name", team) { team = it }
            if (size > 1) Field("Teammates, one per line: IGN, UID", mates) { mates = it }
            Button(enabled = !busy && team.isNotBlank(), onClick = {
                val lines = mates.lines().filter { it.isNotBlank() }
                if (lines.any { !it.contains(",") } || lines.size > size - 1) {
                    msg = "Use IGN, UID on each line (max ${size - 1})"
                } else {
                    busy = true
                    val list = lines.map { mapOf("ign" to it.substringBeforeLast(",").trim(), "gameUid" to it.substringAfterLast(",").trim()) }
                    db.collection("registrations").document("${tid}_$uid").set(mapOf(
                        "uid" to uid, "tournamentId" to tid, "status" to "pending",
                        "teamName" to team.trim(), "teammates" to list,
                        "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    ))
                        .addOnSuccessListener { msg = "Registration sent" }
                        .addOnFailureListener { msg = it.localizedMessage ?: "Failed" }
                        .addOnCompleteListener { busy = false }
                }
            }) { Text("Register") }
        }
        if (status == "approved") {
            Button({
                ref.collection("private").document("room").get()
                    .addOnSuccessListener { room = "Room ID: ${it.getString("roomId")}\nPassword: ${it.getString("password")}" }
                    .addOnFailureListener { room = "Room not released yet, or you are offline" }
            }) { Text("Check room details") }
            Text(room)
        }
        if (msg.isNotEmpty()) Text(msg)
        Text("Leaderboard", style = MaterialTheme.typography.titleLarge)
        if (board.isEmpty()) Text("No results yet")
        board.sortedByDescending { it.getLong("points") ?: 0 }.forEachIndexed { i, e ->
            Text("${i + 1}. ${e.getString("teamName")}: ${e.getLong("points")} pts, ${e.getLong("kills")} kills")
        }
    }
}
