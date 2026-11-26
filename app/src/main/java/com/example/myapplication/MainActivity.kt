package com.example.myapplication

import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.delay
import java.net.URLEncoder
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.IOException

import androidx.compose.ui.graphics.nativeCanvas
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow

private val Ink = Color(0xFF071027)
private val Blue = Color(0xFF1264F5)
private val LightBlue = Color(0xFFE8F1FF)
private val Muted = Color(0xFF596B8D)
private val Field = Color(0xFFF3F6FB)
private val Green = Color(0xFF09A87B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ServerConfig.load(this)
        BackendSession.load(this)
        AccessibilityPrefs.load(this)
        UnitPrefs.load(this)
        NavPrefs.load(this)
        LiveRelay.load(this)
        TripStore.load(this)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Blue)) { AirportApp() } }
    }
}
private enum class Page { Welcome, Login, Register, Home, Places, Navigation, Technician, LiveSignals, BeaconTest, Profile, Restoring, Guide, Trip }
private enum class AccountType { User, Administrator }
private enum class PlaceType(val label: String, val icon: ImageVector, val color: Color) {
    Gate("Gates", Icons.Default.Flight, Blue),
    Baggage("Baggage\nClaim", Icons.Outlined.Luggage, Blue),
    Restaurant("Restaurants", Icons.Default.Restaurant, Green),
    Shop("Shops", Icons.Outlined.ShoppingBag, Color(0xFFB36528)),
    More("More", Icons.Default.MoreHoriz, Muted)
}
private data class AirportPlace(val name: String, val detail: String, val type: PlaceType)
@Composable
private fun AirportApp() {
    LaunchedEffect(Unit) { LiveRelay.sendLoop() }
    var page by remember { mutableStateOf(if (BackendSession.token != null) Page.Restoring else Page.Welcome) }
    var registeredEmail by remember { mutableStateOf("") }
    var registrationNotice by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(AccountType.User) }
    var destination by remember { mutableStateOf("Gate C7") }
    var selectedDestination by remember { mutableStateOf<ServerDestination?>(null) }
    var destinationCategory by remember { mutableStateOf<PlaceType?>(null) }
    var selectedBeaconId by remember { mutableStateOf<Long?>(null) }
    var placesQuery by remember { mutableStateOf("") }
    var searchCategory by remember { mutableStateOf(PlaceCategory.All) }
    val appScope = rememberCoroutineScope()
    val context = LocalContext.current

    fun signOut() {
        val oldToken = BackendSession.token
        BackendSession.clear(context)
        registeredEmail = ""; registrationNotice = ""; type = AccountType.User
        selectedDestination = null; destinationCategory = null; selectedBeaconId = null; placesQuery = ""; destination = "Gate C7"
        page = Page.Welcome
        if (oldToken != null) appScope.launch {
            try { technicianRequest("/auth/logout", oldToken, JSONObject()) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Local sign-out completes even if server is offline. */ }
        }
    }
    // On app start: if a session was saved, check it with the server and open the right app.
    LaunchedEffect(Unit) {
        if (page != Page.Restoring) return@LaunchedEffect
        val token = BackendSession.token ?: run { page = Page.Welcome; return@LaunchedEffect }
        registeredEmail = BackendSession.email.orEmpty()
        page = try {
            val me = technicianRequest("/auth/me", token)
            me.optString("email").takeIf { it.isNotBlank() }?.let { BackendSession.email = it }
            if (BackendSession.technician &&
                technicianRequest("/technician/access", token).optBoolean("authorized", false)) {
                type = AccountType.Administrator
                Page.Technician
            } else {
                BackendSession.technician = false
                BackendSession.save(context)
                Page.Home
            }
        } catch (e: CancellationException) { throw e }
        catch (e: LoginRejected) {
            BackendSession.clear(context)
            registrationNotice = "Your session expired. Please sign in again."
            Page.Login
        } catch (e: Exception) {
            registrationNotice = "Can't reach the server. Check the server address below, then sign in."
            Page.Login
        }
    }
    BackHandler(page != Page.Welcome) {
        page = when (page) {
            Page.BeaconTest -> Page.Home
            Page.Navigation -> Page.Places
            Page.Guide -> Page.Navigation
            Page.Places, Page.LiveSignals, Page.Profile, Page.Trip -> Page.Home
            Page.Home, Page.Technician -> { signOut(); Page.Welcome }
            Page.Register -> Page.Login
            Page.Login -> Page.Welcome
            else -> Page.Welcome
        }
    }

    val tabIndex = when (page) {
        Page.Home -> 0
        Page.Places -> 1
        Page.Trip -> 2
        Page.Profile -> 3
        else -> -1
    }

    Scaffold(
        containerColor = Color.White,
        bottomBar = {
            if (tabIndex >= 0) MainBottomBar(
                selected = tabIndex,
                onHome = { page = Page.Home },
                onSearch = { searchCategory = PlaceCategory.All; page = Page.Places },
                onLive = { page = Page.Trip },
                onProfile = { page = Page.Profile }
            )
        }
    ) { padding ->
        AnimatedContent(
            targetState = page,
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                (fadeIn(tween(250)) + slideInHorizontally(tween(250)) { w -> if (forward) w / 6 else -w / 6 }) togetherWith
                        fadeOut(tween(150))
            },
            label = "pages"
        ) { current ->
            when (current) {
                Page.Welcome -> WelcomeScreen({ page = Page.Login }, { page = Page.Login })
                Page.Restoring -> RestoringScreen()
                Page.Login -> LoginScreen(
                    type, { type = it }, { page = if (type == AccountType.Administrator) Page.Technician else Page.Home },
                    { registrationNotice = ""; page = Page.Register }, registeredEmail, registrationNotice
                )
                Page.Register -> RegistrationScreen(
                    technician = type == AccountType.Administrator,
                    onBack = { page = Page.Login },
                    onCreated = {
                        registeredEmail = it
                        registrationNotice = "Account created. Please sign in."
                        page = Page.Login
                    }
                )
                Page.Home -> HomeScreen(
                    onCategory = { destinationCategory = it; placesQuery = ""; page = Page.Places },
                    onSearch = { searchCategory = PlaceCategory.All; page = Page.Places },
                    onNavigate = { destination = it; selectedDestination = null; page = Page.Navigation },
                    onSignOut = { signOut() },
                    onLiveSignals = { page = Page.LiveSignals },
                    onBeacon = { selectedBeaconId = it.id; page = Page.BeaconTest },
                    onProfile = { page = Page.Profile },
                    onQuick = { searchCategory = it; page = Page.Places },
                    onGate = { selectedDestination = it; destination = it.name; page = Page.Guide },
                    onPlace = { selectedDestination = it; destination = it.name; page = Page.Navigation }
                )
                Page.Places -> DestinationSearchScreen(searchCategory, onBack = { page = Page.Home }) {
                    selectedDestination = it
                    destination = it.name
                    page = Page.Navigation
                }
                Page.BeaconTest -> UserBeaconHomeScreen(
                    onSignOut = { signOut() },
                    onDestinations = { page = Page.Places },
                    onRoutes = { page = Page.Navigation },
                    onDiagnostics = { page = Page.LiveSignals },
                    initialBeaconId = selectedBeaconId,
                    onBack = { page = Page.Home }
                )
                Page.LiveSignals -> LiveBeaconScreen(onBack = { page = Page.Home })
                Page.Trip -> TripScreen(
                    onOpen = { selectedDestination = it; destination = it.name; page = Page.Navigation },
                    onGuide = { selectedDestination = it; destination = it.name; page = Page.Guide }
                )
                Page.Profile -> ProfileScreen(onBack = { page = Page.Home }, onSignOut = { signOut() })
                Page.Technician -> TechnicianScreen(onSignOut = { signOut() })
                Page.Navigation -> DestinationScreen(selectedDestination, onBack = { page = Page.Places }, onStart = { page = Page.Guide })
                Page.Guide -> GuideScreen(selectedDestination, onBack = { page = Page.Navigation }, onDone = { page = Page.Home })
            }
        }
    }
}
@Composable
private fun RestoringScreen() {
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF3F7FF)),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(72.dp).background(LightBlue, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Flight, null, tint = Blue, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(18.dp))
        CircularProgressIndicator(color = Blue, modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
        Spacer(Modifier.height(12.dp))
        Text("Signing you in…", color = Muted)
    }
}
@Composable
private fun WelcomeScreen(onStart: () -> Unit, onSignIn: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.White)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.linearGradient(
                    listOf(Color(0xFFD9E9FF), Color.White),
                    Offset(size.width * .5f, 0f),
                    Offset(size.width, size.height * .8f)
                )
            )
            drawRect(Color(0xFF99A6B8), Offset(size.width * .49f, 0f), androidx.compose.ui.geometry.Size(12f, size.height * .48f))
            drawLine(Color(0xFFA9B4C4), Offset(0f, size.height * .19f), Offset(size.width, size.height * .16f), 8f)
            drawLine(Color(0xFFC7D0DD), Offset(size.width * .62f, size.height * .68f), Offset(size.width, size.height * .57f), 30f)
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 28.dp)) {
            TextButton(onSignIn, Modifier.align(Alignment.End)) { Text("Skip", color = Blue) }
            Spacer(Modifier.height(24.dp))
            Text("Hello!", fontSize = 46.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Text("Welcome to\nBeirut Hariri\nInternational Airport", fontSize = 31.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Spacer(Modifier.height(12.dp))
            Text("Your smart companion\nto a smoother journey.", fontSize = 18.sp, color = Muted)
            Spacer(Modifier.height(28.dp))
            WelcomeFeature(Icons.Default.Navigation, "Find Your Way", "Get directions to gates, services and facilities.")
            WelcomeFeature(Icons.Outlined.Schedule, "Save Time", "Explore the fastest and most accessible routes.")
            WelcomeFeature(Icons.Outlined.Luggage, "A Better Airport Experience", "All the information you need, right at your fingertips.")
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                repeat(3) { Box(Modifier.padding(5.dp).size(if (it == 0) 11.dp else 9.dp).background(if (it == 0) Blue else Color(0xFFD3DDEA), CircleShape)) }
            }
            Spacer(Modifier.height(18.dp))
            Button(onStart, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) {
                Text("Get Started", fontSize = 17.sp); Spacer(Modifier.width(12.dp)); Icon(Icons.Default.ArrowForward, null)
            }
        }
    }
}

@Composable
private fun WelcomeFeature(icon: ImageVector, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(58.dp).background(LightBlue, CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Blue, modifier = Modifier.size(29.dp)) }
        Spacer(Modifier.width(17.dp))
        Column { Text(title, fontWeight = FontWeight.Bold, color = Ink); Text(detail, color = Muted, fontSize = 13.sp, lineHeight = 18.sp) }
    }
}

@Composable
private fun LoginScreen(type: AccountType, onType: (AccountType) -> Unit, onSignIn: () -> Unit, onRegister: () -> Unit, initialEmail: String, notice: String) {
    val loginContext = LocalContext.current
    val remembered = remember { SavedLogin.load(loginContext) }
    val useSaved = remembered != null && (initialEmail.isBlank() || initialEmail.equals(remembered.first, ignoreCase = true))
    var email by remember(initialEmail) { mutableStateOf(if (useSaved) remembered!!.first else initialEmail) }
    var password by remember { mutableStateOf(if (useSaved) remembered!!.second else "") }
    var rememberMe by remember { mutableStateOf(remembered != null) }
    LaunchedEffect(Unit) { if (useSaved && remembered!!.third && type != AccountType.Administrator) onType(AccountType.Administrator) }
    var visible by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showServer by remember { mutableStateOf(false) }

    fun submitLogin() {
        if (loading) return
        loginError = null

        if (email.isBlank() || password.isEmpty()) {
            loginError = "Enter your email and password."
            return
        }
        loading = true
        scope.launch {
            try {
                val token = requestLogin(email.trim(), password)
                if (type == AccountType.Administrator) {
                    val access = technicianRequest("/technician/access", token)
                    if (!access.optBoolean("authorized", false)) throw LoginRejected("This account does not have technician access.")
                }
                BackendSession.token = token
                BackendSession.email = email.trim()
                BackendSession.technician = type == AccountType.Administrator
                BackendSession.save(context)
                if (rememberMe) SavedLogin.save(context, email.trim(), password, type == AccountType.Administrator)
                else SavedLogin.clear(context)
                password = ""
                onSignIn()
            } catch (e: CancellationException) {
                throw e
            } catch (e: LoginRejected) {
                loginError = e.message
            } catch (e: IOException) {
                loginError = "Cannot reach the server. Check Wi-Fi and that Go is running."
            } catch (e: Exception) {
                loginError = "Login failed. Check the server address and network permissions."
            } finally {
                loading = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) submitLogin()
        else loginError = "Local network access is required to connect to your backend laptop."
    }


    Box(Modifier.fillMaxSize().background(Color(0xFFF3F7FF)).safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.fillMaxWidth().shadow(10.dp, RoundedCornerShape(26.dp)).background(Color.White, RoundedCornerShape(26.dp)).padding(horizontal = 22.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(64.dp).background(LightBlue, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Flight, null, tint = Blue, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("Sign in", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
            Text("Beirut Hariri International Airport", color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, bottom = 22.dp))

            Row(
                Modifier.fillMaxWidth().background(Field, RoundedCornerShape(14.dp)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TypeButton("User", type == AccountType.User, Modifier.weight(1f), Icons.Outlined.Person) { onType(AccountType.User) }
                TypeButton("Technician", type == AccountType.Administrator, Modifier.weight(1f), Icons.Outlined.Build) { onType(AccountType.Administrator) }
            }

            Spacer(Modifier.height(20.dp))
            AirportField(email, { email = it }, "Email", Icons.Outlined.Email, KeyboardType.Email)
            Spacer(Modifier.height(12.dp))
            AirportField(password, { password = it }, "Password", Icons.Outlined.Lock, KeyboardType.Password, {
                IconButton({ visible = !visible }) { Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Show password") }
            }, if (visible) VisualTransformation.None else PasswordVisualTransformation())
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(10.dp)).clickable { rememberMe = !rememberMe },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = rememberMe, onCheckedChange = { rememberMe = it })
                Text("Remember me", color = Ink)
            }

            if (notice.isNotBlank()) Text(notice, color = if (notice.startsWith("Account created")) Green else Color(0xFFB36528),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            if (loginError != null) Text(loginError!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 37 &&
                        context.checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") != PackageManager.PERMISSION_GRANTED) {
                        permissionLauncher.launch("android.permission.ACCESS_LOCAL_NETWORK")
                    } else submitLogin()
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Blue)
            ) {
                if (loading) { CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)) }
                Text(if (loading) "Signing in..." else "Sign In", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(10.dp))
            Text("New here?", color = Muted)
            TextButton(onClick = onRegister, enabled = !loading) { Text("Create an account", fontWeight = FontWeight.SemiBold) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color(0xFFE5EAF2))
            TextButton(onClick = { showServer = true }, enabled = !loading) {
                Icon(Icons.Outlined.Storage, null, Modifier.size(16.dp), tint = Muted)
                Spacer(Modifier.width(6.dp))
                Text("Server: ${BACKEND_URL.removePrefix("http://")}", color = Muted, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (showServer) ServerSettingsDialog { showServer = false }
        }
    }
}


@Composable private fun Label(text: String) = Text(text, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
@Composable
private fun TypeButton(text: String, selected: Boolean, modifier: Modifier, icon: ImageVector? = null, click: () -> Unit) {
    val fg = if (selected) Color.White else Muted
    Box(
        modifier.height(46.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) Blue else Color.Transparent)
            .clickable(onClick = click),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
            if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
            Text(text, color = fg, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AirportField(
    value: String,
    change: (String) -> Unit,
    hint: String,
    icon: ImageVector,
    keyboard: KeyboardType,
    trailing: (@Composable () -> Unit)? = null,
    transform: VisualTransformation = VisualTransformation.None
) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(icon, null) },
        trailingIcon = trailing,
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = transform,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Blue,
            unfocusedBorderColor = Color(0xFFDCE3EE),
            focusedContainerColor = Color.White,
            unfocusedContainerColor = Field,
            focusedLeadingIconColor = Blue,
            unfocusedLeadingIconColor = Muted,
            unfocusedPlaceholderColor = Muted,
            focusedPlaceholderColor = Muted
        )
    )
}

// ═══════════════════════════════════════════════════════════════════════════
//  Turn-by-turn guidance: compass, walking detection, turn & wrong-way tracking
// ═══════════════════════════════════════════════════════════════════════════

private fun normDeg(a: Double): Double { var x = a % 360.0; if (x < 0) x += 360.0; return x }

// Signed difference target − current in −180..180 (positive = target is to the right)
private fun relDeg(target: Double, current: Double): Double {
    var d = normDeg(target - current); if (d > 180.0) d -= 360.0; return d
}

// Map vector (dx, dy) in metres -> compass bearing, given the bearing of the map's +x axis.
// Default map frame: y is to the LEFT of x (standard maths axes). "mirrored" flips that.
private fun mapToBearing(dx: Double, dy: Double, mapHeading: Double, mirrored: Boolean): Double {
    val angle = Math.toDegrees(kotlin.math.atan2(if (mirrored) -dy else dy, dx))
    return normDeg(mapHeading - angle)
}

// Compass bearing -> unit vector in map coordinates (inverse of mapToBearing)
private fun bearingToMap(bearing: Double, mapHeading: Double, mirrored: Boolean): Pair<Double, Double> {
    val a = Math.toRadians(mapHeading - bearing)
    val dy = kotlin.math.sin(a)
    return kotlin.math.cos(a) to (if (mirrored) -dy else dy)
}

private fun segBearing(a: RoutingNode, b: RoutingNode, mirrored: Boolean) =
    mapToBearing(b.x - a.x, b.y - a.y, 0.0, mirrored)

// Saved per floor: which compass direction the map's +x axis points to.
private object MapHeading {
    private const val PREFS = "airnav_map_heading"
    private fun p(c: android.content.Context) = c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    fun heading(c: android.content.Context, floorId: Long): Double? =
        p(c).getFloat("heading_$floorId", -1f).takeIf { it >= 0f }?.toDouble()
    fun mirrored(c: android.content.Context, floorId: Long): Boolean = p(c).getBoolean("mirror_$floorId", false)
    fun save(c: android.content.Context, floorId: Long, heading: Double, mirrored: Boolean) {
        p(c).edit().putFloat("heading_$floorId", heading.toFloat()).putBoolean("mirror_$floorId", mirrored).apply()
    }
    fun clear(c: android.content.Context, floorId: Long) {
        p(c).edit().remove("heading_$floorId").remove("mirror_$floorId").apply()
    }
    fun clearAll(c: android.content.Context) { p(c).edit().clear().apply() }
}

// Phone sensors, all used together when the phone has them:
//  • heading  = gyroscope (smooth, fast) continuously corrected by the compass
//               (rotation-vector sensor, or magnetometer + accelerometer)
//  • steps    = hardware step detector, or step peaks from the accelerometer
//  • walking  = steps + linear acceleration (motion without gravity)
//  • floors   = barometer (air pressure changes ≈ 0.12 hPa per metre)
private class MotionTracker(context: android.content.Context) : android.hardware.SensorEventListener {
    private val appContext = context.applicationContext
    private val sm = context.getSystemService(android.content.Context.SENSOR_SERVICE) as android.hardware.SensorManager
    private fun sensor(type: Int) = sm.getDefaultSensor(type)
    private val rotVec = sensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR)
        ?: sensor(android.hardware.Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    private val magnet = sensor(android.hardware.Sensor.TYPE_MAGNETIC_FIELD)
    private val accel = sensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
    private val gyro = sensor(android.hardware.Sensor.TYPE_GYROSCOPE)
    private val gravitySensor = sensor(android.hardware.Sensor.TYPE_GRAVITY)
    private val linear = sensor(android.hardware.Sensor.TYPE_LINEAR_ACCELERATION)
    private val stepDetector = sensor(android.hardware.Sensor.TYPE_STEP_DETECTOR)
    private val barometer = sensor(android.hardware.Sensor.TYPE_PRESSURE)

    private val useMagnet = rotVec == null && magnet != null && accel != null
    private val hasAbsolute = rotVec != null || useMagnet
    val hasCompass = hasAbsolute || gyro != null
    val relativeOnly = !hasAbsolute && gyro != null          // turns are right, but there is no real north

    // What this phone has (shown in Profile → Motion sensors)
    val sensors: List<Pair<String, Boolean>> = listOf(
        "Accelerometer" to (accel != null),
        "Gyroscope" to (gyro != null),
        "Magnetometer (compass)" to (magnet != null),
        "Rotation sensor" to (rotVec != null),
        "Gravity sensor" to (gravitySensor != null),
        "Linear acceleration" to (linear != null),
        "Step detector" to (stepDetector != null),
        "Barometer (floors)" to (barometer != null)
    )
    val sensorSummary: String = sensors.joinToString(" · ") { (n, ok) -> "${n.substringBefore(" (")} ${if (ok) "✓" else "✗"}" }
    val headingSource: String = when {
        hasAbsolute && gyro != null -> "Compass + gyroscope"
        rotVec != null -> "Rotation sensor"
        useMagnet -> "Magnetometer"
        gyro != null -> "Gyroscope only (no north)"
        else -> "None"
    }
    var stepSource by mutableStateOf("Accelerometer")
        private set

    var heading by mutableStateOf<Double?>(null)     // degrees clockwise from north
        private set
    var lowAccuracy by mutableStateOf(false)
        private set
    var walking by mutableStateOf(false)
        private set
    var turnSign by mutableStateOf(0)                 // -1 left, +1 right, 2 turned around
        private set
    var turnAt by mutableStateOf(0L)                  // elapsedRealtime of the last detected turn
        private set
    var steps by mutableStateOf(0)                    // steps since start()
        private set
    var altitudeChange by mutableStateOf<Double?>(null)   // metres up (+) / down (−) since start(), from the barometer
        private set

    private var running = false
    private val matrix = FloatArray(9)
    private val remapped = FloatArray(9)
    private val orientation = FloatArray(3)
    private val gravity = FloatArray(3)
    private val geomag = FloatArray(3)
    private var hasGravity = false
    private var hasGeomag = false
    private var fused: Double? = null                 // the fused heading
    private var upright: Boolean? = null
    private var lastGyroNs = 0L
    private var lastPublish = 0L
    private val history = ArrayDeque<Pair<Long, Double>>()
    private var motion = 0.0
    private var lastMovingAt = 0L
    private var lastStepAt = 0L
    // software step detector
    private var accMag = 9.81
    private var armed = true
    private var hwSteps = false
    // barometer
    private var p0: Double? = null
    private var pSum = 0.0
    private var pCount = 0
    private var altSmooth = 0.0

    fun start() {
        if (running) return
        running = true
        val rate = android.hardware.SensorManager.SENSOR_DELAY_GAME
        rotVec?.let { sm.registerListener(this, it, rate) }
        if (useMagnet) magnet?.let { sm.registerListener(this, it, rate) }
        accel?.let { sm.registerListener(this, it, rate) }
        gyro?.let { sm.registerListener(this, it, rate) }
        gravitySensor?.let { sm.registerListener(this, it, rate) }
        linear?.let { sm.registerListener(this, it, rate) }
        barometer?.let { sm.registerListener(this, it, android.hardware.SensorManager.SENSOR_DELAY_NORMAL) }
        // Hardware step detector needs the "Physical activity" permission on Android 10+
        val allowed = Build.VERSION.SDK_INT < 29 ||
                appContext.checkSelfPermission(android.Manifest.permission.ACTIVITY_RECOGNITION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        hwSteps = stepDetector != null && allowed && sm.registerListener(this, stepDetector, rate)
        stepSource = if (hwSteps) "Step detector" else "Accelerometer"
        steps = 0; p0 = null; pSum = 0.0; pCount = 0; altitudeChange = null
        lastGyroNs = 0L; upright = null
    }

    fun stop() {
        if (!running) return
        running = false
        sm.unregisterListener(this)
        walking = false
    }

    fun restart() { stop(); start() }

    override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) {
        if (useMagnet && sensor?.type == android.hardware.Sensor.TYPE_MAGNETIC_FIELD)
            lowAccuracy = accuracy <= android.hardware.SensorManager.SENSOR_STATUS_ACCURACY_LOW
    }

    private fun countStep(now: Long) {
        steps += 1
        lastStepAt = now
        lastMovingAt = now
    }

    override fun onSensorChanged(e: android.hardware.SensorEvent) {
        val now = android.os.SystemClock.elapsedRealtime()
        when (e.sensor.type) {
            android.hardware.Sensor.TYPE_STEP_DETECTOR -> { countStep(now); updateWalking(now); return }

            android.hardware.Sensor.TYPE_PRESSURE -> {
                val p = e.values[0].toDouble()
                if (p0 == null) {
                    pSum += p; pCount++
                    if (pCount >= 8) { p0 = pSum / pCount; altSmooth = 0.0 }
                } else {
                    val alt = android.hardware.SensorManager.getAltitude(p0!!.toFloat(), p.toFloat()).toDouble()
                    altSmooth = altSmooth * 0.9 + alt * 0.1
                    altitudeChange = altSmooth
                }
                return
            }

            android.hardware.Sensor.TYPE_LINEAR_ACCELERATION -> {
                val m = kotlin.math.sqrt((e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble())
                motion = motion * 0.92 + m * 0.08
                if (motion > 0.45) lastMovingAt = now
                updateWalking(now)
                return
            }

            android.hardware.Sensor.TYPE_GRAVITY -> {
                for (k in 0..2) gravity[k] = e.values[k]
                hasGravity = true
                return
            }

            android.hardware.Sensor.TYPE_ACCELEROMETER -> {
                val m = kotlin.math.sqrt((e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble())
                if (linear == null) {
                    motion = motion * 0.92 + kotlin.math.abs(m - 9.81) * 0.08
                    if (motion > 0.55) lastMovingAt = now
                }
                // Software step detector: a peak above 1 g + 1.1 m/s², at least 300 ms after the last step
                if (!hwSteps) {
                    accMag = accMag * 0.75 + m * 0.25
                    if (armed && accMag > 10.9 && now - lastStepAt > 300) { countStep(now); armed = false }
                    else if (accMag < 9.9) armed = true
                }
                if (gravitySensor == null) {
                    for (k in 0..2) gravity[k] = if (hasGravity) gravity[k] * 0.8f + e.values[k] * 0.2f else e.values[k]
                    hasGravity = true
                }
                updateWalking(now)
                if (!useMagnet || !hasGeomag) return
                if (!android.hardware.SensorManager.getRotationMatrix(matrix, null, gravity, geomag)) return
                absoluteHeading(now, 0.03)
                return
            }

            android.hardware.Sensor.TYPE_MAGNETIC_FIELD -> {
                for (k in 0..2) geomag[k] = if (hasGeomag) geomag[k] * 0.7f + e.values[k] * 0.3f else e.values[k]
                hasGeomag = true
                if (!hasGravity) return
                if (!android.hardware.SensorManager.getRotationMatrix(matrix, null, gravity, geomag)) return
                absoluteHeading(now, 0.03)
                return
            }

            android.hardware.Sensor.TYPE_GYROSCOPE -> {
                // Turn rate around the vertical axis = gyro vector · "up" (from gravity)
                if (lastGyroNs != 0L && hasGravity) {
                    val dt = (e.timestamp - lastGyroNs) / 1e9
                    if (dt in 0.0..0.2) {
                        val g = kotlin.math.sqrt((gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2]).toDouble())
                        if (g > 1.0) {
                            val yawRate = (e.values[0] * gravity[0] + e.values[1] * gravity[1] + e.values[2] * gravity[2]) / g
                            val base = fused ?: if (hasAbsolute) null else 0.0
                            if (base != null) {
                                fused = normDeg(base - Math.toDegrees(yawRate * dt))   // counter-clockwise turn = heading goes down
                                publish(now)
                            }
                        }
                    }
                }
                lastGyroNs = e.timestamp
                return
            }

            else -> {   // rotation vector
                android.hardware.SensorManager.getRotationMatrixFromVector(matrix, e.values)
                if (e.values.size > 4 && e.values[4] >= 0f) lowAccuracy = e.values[4] > Math.toRadians(35.0)
                absoluteHeading(now, if (gyro != null) 0.06 else 0.15)
            }
        }
    }

    // Compass reading from `matrix` → pull the fused heading towards it
    private fun absoluteHeading(now: Long, gain: Double) {
        android.hardware.SensorManager.getOrientation(matrix, orientation)
        // Phone held upright in front of you: use the back of the phone as "forward"
        val up = kotlin.math.abs(orientation[1]) > Math.PI / 4
        if (up) {
            android.hardware.SensorManager.remapCoordinateSystem(
                matrix, android.hardware.SensorManager.AXIS_X, android.hardware.SensorManager.AXIS_Z, remapped)
            android.hardware.SensorManager.getOrientation(remapped, orientation)
        }
        val abs = normDeg(Math.toDegrees(orientation[0].toDouble()))
        val f = fused
        fused = when {
            f == null || upright != up -> abs                       // first reading, or the phone changed grip
            gyro == null -> normDeg(f + relDeg(abs, f) * gain)      // no gyro: just smooth the compass
            else -> normDeg(f + relDeg(abs, f) * (if (lowAccuracy) gain * 0.2 else gain))   // gyro leads, compass corrects drift
        }
        upright = up
        publish(now)
    }

    private fun updateWalking(now: Long) {
        val w = now - lastMovingAt < 1500 || now - lastStepAt < 1500
        if (w != walking) walking = w
    }

    private fun publish(now: Long) {
        val h = fused ?: return
        // Turn detection: heading changed by 70°+ within 2 seconds
        history.addLast(now to h)
        while (history.isNotEmpty() && now - history.first().first > 2000) history.removeFirst()
        val change = relDeg(h, history.first().second)
        if (now - turnAt > 2500 && history.size > 5 && kotlin.math.abs(change) >= 70.0) {
            turnSign = when {
                kotlin.math.abs(change) >= 150.0 -> 2
                change > 0 -> 1
                else -> -1
            }
            turnAt = now
            history.clear()
        }
        if (now - lastPublish >= 80) { heading = h; lastPublish = now }   // ~12 updates/s for the UI
    }
}

// Weighted average of the (up to) 3 closest beacons
private fun estimatePosition(readings: List<Pair<RegisteredBeacon, Double>>): Pair<Double, Double>? {
    if (readings.isEmpty()) return null
    var sw = 0.0; var sx = 0.0; var sy = 0.0
    readings.sortedBy { it.second }.take(3).forEach { (b, d) ->
        val dd = d.coerceAtLeast(0.5)
        val w = 1.0 / (dd * dd)
        sw += w; sx += w * b.x; sy += w * b.y
    }
    return (sx / sw) to (sy / sw)
}

private data class RouteProgress(val segment: Int, val offRoute: Double, val remaining: Double)

// Where you are along the route: closest segment, distance off it, metres left
private fun routeProgress(nodes: List<RoutingNode>, x: Double, y: Double): RouteProgress {
    if (nodes.size == 1) return RouteProgress(0, 0.0, kotlin.math.hypot(nodes[0].x - x, nodes[0].y - y))
    val lengths = (0 until nodes.lastIndex).map { kotlin.math.hypot(nodes[it + 1].x - nodes[it].x, nodes[it + 1].y - nodes[it].y) }
    var best = 0; var bestDist = Double.MAX_VALUE; var bestT = 0.0
    for (i in 0 until nodes.lastIndex) {
        val ax = nodes[i].x; val ay = nodes[i].y
        val vx = nodes[i + 1].x - ax; val vy = nodes[i + 1].y - ay
        val len2 = vx * vx + vy * vy
        val t = if (len2 == 0.0) 0.0 else (((x - ax) * vx + (y - ay) * vy) / len2).coerceIn(0.0, 1.0)
        val d = kotlin.math.hypot(ax + t * vx - x, ay + t * vy - y)
        if (d <= bestDist + 0.05) { best = i; bestDist = d; bestT = t }   // prefer later segments on ties
    }
    val remaining = (1 - bestT) * lengths[best] + lengths.drop(best + 1).sum()
    return RouteProgress(best, bestDist, remaining)
}

private fun guideNodeName(n: RoutingNode, dest: ServerDestination): String =
    if (n.id == dest.navigationNodeId) dest.name
    else routingNodeLabel(n).lowercase().replaceFirstChar { it.uppercase() }

private data class RouteStep(val nodeIndex: Int, val icon: ImageVector, val text: String)

private fun buildSteps(nodes: List<RoutingNode>, dest: ServerDestination, mirrored: Boolean): List<RouteStep> {
    if (nodes.size < 2) return emptyList()
    val out = mutableListOf<RouteStep>()
    var walked = 0.0
    for (i in 1 until nodes.size) {
        walked += kotlin.math.hypot(nodes[i].x - nodes[i - 1].x, nodes[i].y - nodes[i - 1].y)
        if (i == nodes.lastIndex) {
            out += RouteStep(i, Icons.Default.ArrowUpward, "Walk ${corridorDistanceText(walked)}")
            out += RouteStep(i, Icons.Default.Flag, "Arrive at ${dest.name}")
        } else {
            val t = relDeg(segBearing(nodes[i], nodes[i + 1], mirrored), segBearing(nodes[i - 1], nodes[i], mirrored))
            if (kotlin.math.abs(t) >= 30.0) {
                out += RouteStep(i, Icons.Default.ArrowUpward, "Walk ${corridorDistanceText(walked)}")
                out += RouteStep(i, if (t > 0) Icons.Default.TurnRight else Icons.Default.TurnLeft,
                    "Turn ${if (t > 0) "right" else "left"} at ${guideNodeName(nodes[i], dest)}")
                walked = 0.0
            }
        }
    }
    return out
}

private enum class GuideState { Locating, Straight, Turn, TurnAround, WrongWay, Arrived, NoRoute }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuideScreen(dest: ServerDestination?, onBack: () -> Unit, onDone: () -> Unit) {
    if (dest == null) { LaunchedEffect(Unit) { onBack() }; return }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    // ── Map data ──
    var graph by remember { mutableStateOf(AppCache.peekGraph()) }
    var beacons by remember { mutableStateOf(AppCache.peekBeacons() ?: emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        loadError = null
        try {
            beacons = AppCache.beacons(force = reload > 0)
            graph = AppCache.graph(force = reload > 0)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { loadError = "Couldn't load the map. Check the connection." }
    }

    // ── Bluetooth scanner + motion sensors ──
    val controller = remember(context, beacons) { ForegroundBeaconScanner(context, beacons) }
    val tracker = remember(context) { MotionTracker(context) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (controller.hasPermissions()) controller.start() else controller.permissionDenied()
    }
    fun startScan() {
        if (controller.hasPermissions()) controller.start() else permissionLauncher.launch(controller.neededPermissions())
    }
    LaunchedEffect(controller) { if (beacons.isNotEmpty() && controller.hasPermissions()) controller.start() }
    val stepPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tracker.restart() }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 29 &&
            context.checkSelfPermission(android.Manifest.permission.ACTIVITY_RECOGNITION) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            stepPermission.launch(android.Manifest.permission.ACTIVITY_RECOGNITION)
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(controller, tracker, owner) {
        tracker.start()
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) { controller.stop(); tracker.stop() }
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                tracker.start()
                if (!controller.scanning && beacons.isNotEmpty() && controller.hasPermissions()) controller.start()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); controller.stop(); tracker.stop() }
    }

    // ── Voice ──
    val tts = remember { mutableStateOf<android.speech.tts.TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        var engine: android.speech.tts.TextToSpeech? = null
        engine = android.speech.tts.TextToSpeech(context) { status ->
            if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                engine?.language = java.util.Locale.US
                tts.value = engine
            }
        }
        onDispose { engine?.shutdown(); tts.value = null }
    }

    // ── Map direction (compass calibration) ──
    var mapHeading by remember { mutableStateOf(MapHeading.heading(context, dest.floorId)) }
    var mirrored by remember { mutableStateOf(MapHeading.mirrored(context, dest.floorId)) }
    var showCalibrate by remember { mutableStateOf(false) }

    // ── Live navigation state ──
    var pos by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var routeNodes by remember { mutableStateOf<List<RoutingNode>>(emptyList()) }
    var progress by remember { mutableStateOf<RouteProgress?>(null) }
    var aim by remember { mutableStateOf<Pair<Double, Double>?>(null) }   // map vector from you to where you should head
    var wrongWay by remember { mutableStateOf(false) }
    var arrived by remember { mutableStateOf(false) }
    var noRoute by remember { mutableStateOf<String?>(null) }
    var rerouting by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf(0) }
    var liveIds by remember { mutableStateOf(setOf<Long>()) }
    var liveDist by remember { mutableStateOf(mapOf<Long, Double>()) }
    var walkedMetres by remember { mutableStateOf(0.0) }

    LaunchedEffect(controller, graph) {
        val g = graph ?: return@LaunchedEffect
        val byId = g.nodes.associateBy { it.id }
        val connected = g.edges.map { it.from }.toSet()
        val candidates = g.nodes.filter { it.floorId == dest.floorId && it.id in connected }
        val remHistory = ArrayDeque<Pair<Long, Double>>()
        var offTicks = 0
        var awayTicks = 0
        var lastTurnSeen = tracker.turnAt
        var smooth: Pair<Double, Double>? = null
        var lastSteps = tracker.steps

        fun plan(x: Double, y: Double) {
            val start = candidates.minByOrNull { kotlin.math.hypot(it.x - x, it.y - y) } ?: return
            val r = runCatching { shortestRoute(g, start.id, dest.navigationNodeId, AccessibilityPrefs.stepFree) }.getOrNull()
            if (r == null) {
                noRoute = if (AccessibilityPrefs.stepFree) "No step-free route to ${dest.name}." else "No route to ${dest.name}."
                routeNodes = emptyList()
            } else {
                noRoute = null
                routeNodes = r.nodeIds.map { byId.getValue(it) }
            }
            remHistory.clear()
        }

        while (true) {
            controller.checkWhileScanning()
            val now = android.os.SystemClock.elapsedRealtime()
            val snap = controller.snapshot()
            val readings = if (!controller.scanning) emptyList() else beacons.filter { it.floorId == dest.floorId }.mapNotNull { b ->
                snap[liveIdentity(b)]?.takeIf { isLiveReadingFresh(now, it.seenAt) }?.let { b to corridorMetres(it.filtered, b.txPower) }
            }
            heard = readings.size
            liveIds = readings.map { it.first.id }.toSet()
            liveDist = readings.associate { it.first.id to it.second }
            // 1) Steps × step length in the compass direction move you on the map (dead reckoning)
            val newSteps = (tracker.steps - lastSteps).coerceIn(0, 6)
            lastSteps = tracker.steps
            val hNow = tracker.heading
            val mhNow = mapHeading
            val stepLen = NavPrefs.walkSpeed * 0.6                 // ≈ 0.72 m per step at normal speed
            val cur = smooth
            if (cur != null && newSteps > 0 && hNow != null && mhNow != null) {
                val (ux, uy) = bearingToMap(hNow, mhNow, mirrored)
                smooth = (cur.first + ux * stepLen * newSteps) to (cur.second + uy * stepLen * newSteps)
                walkedMetres += stepLen * newSteps
            } else if (newSteps > 0) walkedMetres += stepLen * newSteps
            // 2) Beacons pull the position back (they don't drift; steps are smoother between readings)
            estimatePosition(readings)?.let { raw ->
                val s0 = smooth
                smooth = if (s0 == null || kotlin.math.hypot(raw.first - s0.first, raw.second - s0.second) > 4.0) raw
                else {
                    val k = if (newSteps > 0 && hNow != null && mhNow != null) 0.2 else 0.35
                    (s0.first * (1 - k) + raw.first * k) to (s0.second * (1 - k) + raw.second * k)
                }
            }
            pos = smooth

            // A sharp turn resets the "getting further away" history
            if (tracker.turnAt != lastTurnSeen) { lastTurnSeen = tracker.turnAt; remHistory.clear(); awayTicks = 0 }

            val p = smooth
            if (p != null && !arrived && noRoute == null) {
                if (routeNodes.isEmpty()) plan(p.first, p.second)
                val nodes = routeNodes
                if (nodes.isNotEmpty()) {
                    val pr = routeProgress(nodes, p.first, p.second)
                    progress = pr

                    // Far from the route for 1.5 s -> recalculate from where you are
                    offTicks = if (pr.offRoute > 2.5) offTicks + 1 else 0
                    if (offTicks >= 3) { rerouting = true; plan(p.first, p.second); offTicks = 0 }
                    else if (offTicks == 0) rerouting = false

                    // Head for the next point (or the one after, if you're already on top of it)
                    var target = (pr.segment + 1).coerceAtMost(nodes.lastIndex)
                    if (target < nodes.lastIndex &&
                        kotlin.math.hypot(nodes[target].x - p.first, nodes[target].y - p.second) < 1.0) target++
                    val aimVec = (nodes[target].x - p.first) to (nodes[target].y - p.second)
                    aim = aimVec

                    val toDest = kotlin.math.hypot(nodes.last().x - p.first, nodes.last().y - p.second)
                    if (pr.remaining < 1.0 || toDest < 1.0) {
                        arrived = true
                        wrongWay = false
                    } else {
                        // Signal 1: while walking, the distance left keeps growing
                        remHistory.addLast(now to pr.remaining)
                        while (remHistory.isNotEmpty() && now - remHistory.first().first > 5000) remHistory.removeFirst()
                        val bestRemaining = remHistory.minOf { it.second }
                        val growing = tracker.walking && remHistory.size >= 6 && pr.remaining - bestRemaining > 1.0

                        // Signal 2: walking while the phone faces away from the route (needs the compass)
                        val h = tracker.heading
                        val mh = mapHeading
                        val facingAway = h != null && mh != null && !tracker.lowAccuracy &&
                                kotlin.math.abs(relDeg(mapToBearing(aimVec.first, aimVec.second, mh, mirrored), h)) > 135.0
                        awayTicks = if (tracker.walking && facingAway) awayTicks + 1 else 0

                        wrongWay = growing || awayTicks >= 4
                    }
                }
            }
            delay(500)
        }
    }

    // ── What to tell the user right now ──
    val nodes = routeNodes
    val pr = progress
    val h = tracker.heading
    val mh = mapHeading
    val compassOk = h != null && mh != null && !tracker.lowAccuracy
    val rel: Double? = aim?.let { (ax, ay) -> if (compassOk) relDeg(mapToBearing(ax, ay, mh!!, mirrored), h!!) else null }

    // Next corner on the route (node index, turn angle; + = right)
    val nextTurn: Pair<Int, Double>? = if (pr != null && nodes.size >= 3) {
        ((pr.segment + 1) until nodes.lastIndex).firstNotNullOfOrNull { i ->
            val t = relDeg(segBearing(nodes[i], nodes[i + 1], mirrored), segBearing(nodes[i - 1], nodes[i], mirrored))
            if (kotlin.math.abs(t) >= 30.0) i to t else null
        }
    } else null
    val distToTurn: Double? = nextTurn?.let { (i, _) -> pos?.let { (x, y) -> kotlin.math.hypot(nodes[i].x - x, nodes[i].y - y) } }

    val state = when {
        loadError != null || noRoute != null -> GuideState.NoRoute
        arrived -> GuideState.Arrived
        pos == null || nodes.isEmpty() -> GuideState.Locating
        wrongWay -> GuideState.WrongWay
        rel != null && kotlin.math.abs(rel) > 135.0 -> GuideState.TurnAround
        rel != null && kotlin.math.abs(rel) > 35.0 -> GuideState.Turn
        rel == null && nextTurn != null && (distToTurn ?: 99.0) < 1.5 -> GuideState.Turn
        else -> GuideState.Straight
    }
    val turnRight = if (rel != null && kotlin.math.abs(rel) > 35.0) rel > 0 else (nextTurn?.second ?: 0.0) > 0
    val remaining = pr?.remaining ?: 0.0

    val (title, subtitle) = when (state) {
        GuideState.Locating -> "Finding your position…" to
                (if (!controller.scanning) "Tap here to turn on Bluetooth scanning" else "Walk a few steps so nearby beacons can find you")
        GuideState.NoRoute -> "Can't guide you there" to (loadError ?: noRoute.orEmpty())
        GuideState.Arrived -> "You've arrived" to dest.name
        GuideState.WrongWay -> "Wrong way" to "Turn around — ${dest.name} is behind you"
        GuideState.TurnAround -> "Turn around" to "${dest.name} is behind you"
        GuideState.Turn -> (if (turnRight) "Turn right" else "Turn left") to
                (if (nextTurn != null && distToTurn != null && (rel == null || kotlin.math.abs(rel) <= 35.0))
                    "in ${corridorDistanceText(distToTurn)} · at ${guideNodeName(nodes[nextTurn.first], dest)}"
                else "then walk straight")
        GuideState.Straight -> "Go straight" to
                (if (nextTurn != null && distToTurn != null)
                    "${corridorDistanceText(distToTurn)}, then turn ${if (nextTurn.second > 0) "right" else "left"}"
                else "${corridorDistanceText(remaining)} to ${dest.name}")
    }

    // Arrow angle: live compass when calibrated, otherwise the next manoeuvre from the map
    val arrowTarget = when {
        rel != null -> rel
        state == GuideState.Turn -> if (turnRight) 90.0 else -90.0
        else -> 0.0
    }
    val arrowDeg by animateFloatAsState(arrowTarget.toFloat(), tween(250), label = "arrow")
    val cardColor by animateColorAsState(when (state) {
        GuideState.Straight -> Blue
        GuideState.Turn -> Color(0xFF7C5CFC)
        GuideState.TurnAround, GuideState.WrongWay -> Color(0xFFE5484D)
        GuideState.Arrived -> Green
        else -> Ink
    }, label = "guideCard")

    // Keep the screen on during directions (Profile setting)
    val hostView = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(NavPrefs.keepScreenOn) {
        hostView.keepScreenOn = NavPrefs.keepScreenOn
        onDispose { hostView.keepScreenOn = false }
    }

    // Beacons and the destination placed along the road (left / right of the route)
    val roadItems: List<RoadSideItem> = run {
        val p0 = pos ?: return@run emptyList()
        val a0 = aim ?: return@run emptyList()
        val len = kotlin.math.hypot(a0.first, a0.second).coerceAtLeast(0.01)
        val dx = a0.first / len; val dy = a0.second / len
        val turnNode = nextTurn?.let { nodes[it.first] }
        val nextDir = nextTurn?.let { (i, _) ->
            val n1 = nodes[i]; val n2 = nodes[i + 1]
            val l = kotlin.math.hypot(n2.x - n1.x, n2.y - n1.y).coerceAtLeast(0.01)
            ((n2.x - n1.x) / l) to ((n2.y - n1.y) / l)
        }
        val list = mutableListOf<RoadSideItem>()
        fun place(id: Long, label: String, badge: String, bx: Double, by: Double, color: Color, live: Boolean, onRoad: Boolean) {
            val vx = bx - p0.first; val vy = by - p0.second
            var s = vx * dx + vy * dy
            var lat = dx * vy - dy * vx                         // + = left
            if (turnNode != null && nextDir != null && distToTurn != null && s > distToTurn) {
                val wx = bx - turnNode.x; val wy = by - turnNode.y
                val a2 = wx * nextDir.first + wy * nextDir.second
                if (a2 > 0) { s = distToTurn + 1.8 * Math.PI / 2 + a2; lat = nextDir.first * wy - nextDir.second * wx }
            }
            if (mirrored) lat = -lat
            if (s < 0.3 || s > 40.0 || (!onRoad && kotlin.math.abs(lat) > 8.0)) return
            list += RoadSideItem(id, label, badge, s, if (onRoad) 0 else if (lat >= 0) -1 else 1, color, live)
        }
        if (NavPrefs.roadBeacons) beacons.filter { it.floorId == dest.floorId }.forEach { b ->
            val live = b.id in liveIds
            place(b.id, b.label, "${b.minor}", b.x, b.y, if (live) Green else Color(0xFF8C99B0), live, false)
        }
        nodes.lastOrNull()?.let { n -> place(-1L, dest.name, "★", n.x, n.y, placeColor(dest.type), true, true) }
        list
    }
    val bannerIcon: ImageVector? = when (state) {
        GuideState.Straight -> Icons.Default.ArrowUpward
        GuideState.Turn -> if (turnRight) Icons.Default.TurnRight else Icons.Default.TurnLeft
        GuideState.TurnAround, GuideState.WrongWay -> Icons.Default.UTurnLeft
        GuideState.Arrived -> Icons.Default.CheckCircle
        GuideState.NoRoute -> Icons.Default.Close
        GuideState.Locating -> null
    }

    // Presenter mode: share the navigation exactly as this screen shows it
    LaunchedEffect(liveDist, state, title, subtitle) {
        if (!LiveRelay.enabled) return@LaunchedEffect
        val snap = controller.snapshot()
        val raw = beacons.mapNotNull { b -> snap[liveIdentity(b)]?.let { b.id to it.raw } }.toMap()
        LiveRelay.publish(JSONObject().put("screen", "guide").put("floor_id", dest.floorId)
            .put("beacons", liveBeaconsJson(beacons, liveDist, raw, controller.telemetrySnapshot()))
            .putOrNull("position", pos?.let { JSONObject().put("x", it.first).put("y", it.second) })
            .putOrNull("heading", tracker.heading).put("low_accuracy", tracker.lowAccuracy)
            .putOrNull("map_heading", mapHeading).put("mirrored", mirrored)
            .put("walking", tracker.walking).put("steps", tracker.steps)
            .put("road", roadJson(
                if (state == GuideState.Locating || state == GuideState.NoRoute) null else rel?.toFloat(),
                if (state == GuideState.Arrived) null else distToTurn,
                if (state == GuideState.Arrived) 0 else nextTurn?.let { if (it.second > 0) 1 else -1 } ?: 0,
                roadItems, null))
            .put("behind", org.json.JSONArray())
            .put("nav", JSONObject().put("dest_id", dest.id).put("dest_kind", dest.kind).put("dest_name", dest.name)
                .put("state", state.name).put("title", title).put("subtitle", subtitle)
                .putOrNull("remaining", remaining).putOrNull("dist_to_turn", distToTurn)
                .put("route", org.json.JSONArray(routeNodes.map { it.id }))))
    }

    // Vibrate + speak when the instruction really changes (stable for 0.7 s)
    val cue = if (state == GuideState.Turn) "turn-$turnRight" else state.name
    LaunchedEffect(cue) {
        if (state == GuideState.Locating) return@LaunchedEffect
        delay(700)
        if (AccessibilityPrefs.vibrate && state in setOf(GuideState.Turn, GuideState.TurnAround, GuideState.WrongWay, GuideState.Arrived)) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            if (state == GuideState.WrongWay || state == GuideState.Arrived) {
                delay(200); haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }
        if (AccessibilityPrefs.speak) {
            tts.value?.speak("$title. $subtitle", android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "nav")
        }
    }

    val steps = remember(nodes, mirrored) { buildSteps(nodes, dest, mirrored) }
    val currentStep = steps.indexOfFirst { it.nodeIndex > (pr?.segment ?: -1) }
    val justTurned = android.os.SystemClock.elapsedRealtime() - tracker.turnAt < 2500 && tracker.turnAt > 0

    Column(
        Modifier.fillMaxSize().background(Color(0xFFF6F8FC)).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text(dest.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (pr != null && !arrived) "${corridorDistanceText(remaining)} left · about ${kotlin.math.max(1, (remaining / NavPrefs.walkSpeed).toInt())} s"
                    else placeTypeLabel(dest.type),
                    color = Muted, fontSize = 13.sp
                )
            }
            IconButton(onClick = { showCalibrate = true }) {
                Icon(Icons.Default.Explore, "Set map direction", tint = if (mapHeading != null) Blue else Muted)
            }
        }

        // Instruction above the road, then the 3D road with you as the arrow
        RoadBanner(bannerIcon, title, subtitle, cardColor, loading = state == GuideState.Locating,
            onClick = if (state == GuideState.Locating && !controller.scanning) ({ startScan() }) else null)
        if (rerouting) Text("Recalculating route…", color = Muted, fontSize = 13.sp)
        Box(Modifier.fillMaxWidth().height(360.dp).clip(RoundedCornerShape(24.dp))) {
            RoadView(
                arrowDeg = if (state == GuideState.Locating || state == GuideState.NoRoute) null else rel?.toFloat(),
                turnAt = if (state == GuideState.Arrived) null else distToTurn,
                turnDir = if (state == GuideState.Arrived) 0 else nextTurn?.let { if (it.second > 0) 1 else -1 } ?: 0,
                items = roadItems, walking = tracker.walking, accent = cardColor
            )
            MarkerToggle(Modifier.align(Alignment.TopEnd).padding(10.dp))
        }

        // Turn detected by the sensors
        if (justTurned && !arrived) {
            InfoChip(
                when (tracker.turnSign) { 2 -> "↩ You turned around"; 1 -> "↱ You turned right"; else -> "↰ You turned left" },
                Color(0xFF7C5CFC)
            )
        }

        // Status chips
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            InfoChip(if (tracker.walking) "🚶 Walking" else "🧍 Standing", Ink)
            when {
                !tracker.hasCompass -> InfoChip("🧭 No compass sensor on this phone", Muted)
                tracker.relativeOnly && mapHeading == null -> Box(Modifier.clickable { showCalibrate = true }) { InfoChip("🧭 Gyroscope · tap to set direction", Color(0xFFB36528)) }
                mapHeading == null -> Box(Modifier.clickable { showCalibrate = true }) { InfoChip("🧭 Tap to set direction", Color(0xFFB36528)) }
                tracker.lowAccuracy -> InfoChip("🧭 Low accuracy · move phone in a figure-8", Color(0xFFB36528))
                else -> InfoChip("🧭 Compass on", Green)
            }
            InfoChip("📡 $heard beacon${if (heard == 1) "" else "s"}", if (heard > 0) Green else Muted)
            if (tracker.steps > 0) InfoChip("👣 ${tracker.steps} steps · ${corridorDistanceText(walkedMetres)}", Ink)
            tracker.altitudeChange?.let { a ->
                if (kotlin.math.abs(a) > 2.5) InfoChip(if (a > 0) "⬆ You went up ~${kotlin.math.round(a / 3.5).toInt().coerceAtLeast(1)} floor" else "⬇ You went down ~${kotlin.math.round(-a / 3.5).toInt().coerceAtLeast(1)} floor", Color(0xFF7C5CFC))
            }
            if (AccessibilityPrefs.stepFree) InfoChip("♿ Step-free route", Blue)
        }

        // Route steps
        if (steps.isNotEmpty() && !arrived) {
            SectionHeader("Route")
            steps.forEachIndexed { i, s ->
                val current = i == currentStep
                val done = currentStep >= 0 && i < currentStep
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (current) LightBlue else Color.White).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(s.icon, null, tint = if (done) Muted else Blue)
                    Spacer(Modifier.width(12.dp))
                    Text(s.text, color = if (done) Muted else Ink,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }

        Button(
            onClick = if (arrived) onDone else onBack,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (arrived) Green else Ink)
        ) { Text(if (arrived) "Done" else "End navigation", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }

        if (loadError != null) OutlinedButton(onClick = { reload++ }, modifier = Modifier.fillMaxWidth()) { Text("Retry") }
    }

    if (showCalibrate) {
        CompassCalibrationDialog(
            tracker = tracker,
            mirrored = mirrored,
            onSave = { heading, mirror ->
                MapHeading.save(context, dest.floorId, heading, mirror)
                mapHeading = heading; mirrored = mirror; showCalibrate = false
            },
            onReset = {
                MapHeading.clear(context, dest.floorId)
                mapHeading = null; mirrored = false; showCalibrate = false
            },
            onDismiss = { showCalibrate = false }
        )
    }
}

@Composable
private fun CompassCalibrationDialog(
    tracker: MotionTracker, mirrored: Boolean,
    onSave: (Double, Boolean) -> Unit, onReset: () -> Unit, onDismiss: () -> Unit
) {
    var mirror by remember { mutableStateOf(mirrored) }
    val h = tracker.heading
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Explore, null) },
        title = { Text("Set map direction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("1. Stand at the entrance.\n2. Face along the corridor, towards the emergency exit at the far end.\n3. Hold the phone in front of you and tap Set.",
                    color = Ink)
                Text(
                    if (h == null) "No compass reading yet. Turn the phone a little.\n${tracker.sensorSummary}"
                    else "Compass: ${h.toInt()}°" + (if (tracker.lowAccuracy) " · low accuracy, move the phone in a figure-8" else "") +
                            (if (tracker.relativeOnly) "\nThis phone has no magnetic compass: set the direction again each time you start navigating." else ""),
                    color = Muted, fontSize = 13.sp
                )
                Row(Modifier.fillMaxWidth().clickable { mirror = !mirror }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = mirror, onCheckedChange = { mirror = it })
                    Text("Swap left and right (use if the arrows point to the wrong side)", fontSize = 13.sp, color = Ink)
                }
            }
        },
        confirmButton = { Button(onClick = { h?.let { onSave(it, mirror) } }, enabled = h != null) { Text("Set") } },
        dismissButton = {
            Row {
                TextButton(onClick = onReset) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
// ───────────── Passenger: my trip, saved places, recents ─────────────

private fun destKey(d: ServerDestination) = "${d.kind}:${d.id}"

private fun ServerDestination.toJson(): JSONObject = JSONObject()
    .put("id", id).put("name", name).put("type", type).put("floor_id", floorId)
    .put("floor_name", floorName).put("node_id", navigationNodeId).put("kind", kind)

private fun JSONObject.toDestination() = ServerDestination(
    getLong("id"), getString("name"), getString("type"), getLong("floor_id"),
    optString("floor_name", ""), getLong("node_id"), optString("kind", "facility")
)

// Stored on the phone: the user's flight, saved places and recent destinations.
private object TripStore {
    private const val PREFS = "airnav_trip"
    var flight by mutableStateOf("")
        private set
    var gate by mutableStateOf<ServerDestination?>(null)
        private set
    var boardingAt by mutableStateOf<Long?>(null)
        private set
    var saved by mutableStateOf<List<ServerDestination>>(emptyList())
        private set
    var recent by mutableStateOf<List<ServerDestination>>(emptyList())
        private set

    private fun p(c: android.content.Context) = c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    private fun listFrom(json: String?): List<ServerDestination> = runCatching {
        val a = org.json.JSONArray(json ?: "[]")
        List(a.length()) { a.getJSONObject(it).toDestination() }
    }.getOrDefault(emptyList())
    private fun listTo(l: List<ServerDestination>): String =
        org.json.JSONArray().apply { l.forEach { put(it.toJson()) } }.toString()

    fun load(c: android.content.Context) {
        val p = p(c)
        flight = p.getString("flight", "") ?: ""
        gate = p.getString("gate", null)?.let { runCatching { JSONObject(it).toDestination() }.getOrNull() }
        boardingAt = p.getLong("boarding_at", -1L).takeIf { it > 0 }
        saved = listFrom(p.getString("saved", null))
        recent = listFrom(p.getString("recent", null))
    }

    fun saveTrip(c: android.content.Context, flight: String, gate: ServerDestination, boardingAt: Long) {
        this.flight = flight; this.gate = gate; this.boardingAt = boardingAt
        p(c).edit().putString("flight", flight).putString("gate", gate.toJson().toString())
            .putLong("boarding_at", boardingAt).apply()
    }

    fun setGate(c: android.content.Context, d: ServerDestination) {
        gate = d
        p(c).edit().putString("gate", d.toJson().toString()).apply()
    }

    fun clearTrip(c: android.content.Context) {
        flight = ""; gate = null; boardingAt = null
        p(c).edit().remove("flight").remove("gate").remove("boarding_at").apply()
    }

    fun isSaved(d: ServerDestination) = saved.any { destKey(it) == destKey(d) }

    fun toggleSaved(c: android.content.Context, d: ServerDestination) {
        saved = if (isSaved(d)) saved.filterNot { destKey(it) == destKey(d) } else listOf(d) + saved
        p(c).edit().putString("saved", listTo(saved)).apply()
    }

    fun addRecent(c: android.content.Context, d: ServerDestination) {
        recent = (listOf(d) + recent.filterNot { destKey(it) == destKey(d) }).take(5)
        p(c).edit().putString("recent", listTo(recent)).apply()
    }

    fun clearRecent(c: android.content.Context) {
        recent = emptyList()
        p(c).edit().remove("recent").apply()
    }
}

private fun formatCountdown(ms: Long): String {
    val totalMin = kotlin.math.ceil(ms / 60_000.0).toLong()
    return when {
        totalMin <= 0 -> "now"
        totalMin < 60 -> "$totalMin min"
        else -> "${totalMin / 60} h ${totalMin % 60} min"
    }
}

private fun formatClock(ms: Long): String {
    val text = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))
    val today = java.util.Calendar.getInstance()
    val that = java.util.Calendar.getInstance().apply { timeInMillis = ms }
    val sameDay = today.get(java.util.Calendar.YEAR) == that.get(java.util.Calendar.YEAR) &&
            today.get(java.util.Calendar.DAY_OF_YEAR) == that.get(java.util.Calendar.DAY_OF_YEAR)
    return if (sameDay) text else "$text tomorrow"
}

// The next time the clock shows hour:minute (today, or tomorrow if that was more than an hour ago)
private fun nextOccurrence(hour: Int, minute: Int): Long {
    val cal = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, hour); set(java.util.Calendar.MINUTE, minute)
        set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    }
    if (cal.timeInMillis < System.currentTimeMillis() - 60 * 60_000L) cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
    return cal.timeInMillis
}

private data class TripStatus(val title: String, val hint: String, val color: Color)

private fun tripStatus(msLeft: Long): TripStatus = when {
    msLeft > 45 * 60_000L -> TripStatus("Boarding in ${formatCountdown(msLeft)}",
        "Plenty of time. Grab a coffee or visit the restrooms.", Green)
    msLeft > 15 * 60_000L -> TripStatus("Boarding in ${formatCountdown(msLeft)}",
        "Start heading to your gate soon.", Color(0xFFD97706))
    msLeft > 0 -> TripStatus("Boarding in ${formatCountdown(msLeft)}",
        "Go to your gate now.", Color(0xFFE5484D))
    msLeft > -30 * 60_000L -> TripStatus("Boarding now", "Go to your gate immediately.", Color(0xFFE5484D))
    else -> TripStatus("Boarding closed", "Update or remove this flight.", Muted)
}

private fun tripProgress(msLeft: Long): Float = (1f - msLeft / (120 * 60_000f)).coerceIn(0f, 1f)

@Composable
private fun TripScreen(onOpen: (ServerDestination) -> Unit, onGuide: (ServerDestination) -> Unit) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(5_000) } }
    val gate = TripStore.gate
    val boarding = TripStore.boardingAt

    Column(
        Modifier.fillMaxSize().background(Color(0xFFF6F8FC)).verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("My trip", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Ink)

        if (gate == null || boarding == null) {
            Column(
                Modifier.fillMaxWidth().shadow(1.dp, RoundedCornerShape(22.dp))
                    .background(Color.White, RoundedCornerShape(22.dp)).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(Modifier.size(64.dp).background(LightBlue, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Flight, null, tint = Blue, modifier = Modifier.size(32.dp))
                }
                Text("Add your flight", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Get a boarding countdown, a heads-up when it's time to go, and one-tap directions to your gate.",
                    color = Muted, textAlign = TextAlign.Center)
                Button(onClick = { editing = true }, modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)) { Text("Add flight", fontWeight = FontWeight.SemiBold) }
            }
        } else {
            val st = tripStatus(boarding - now)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(st.color).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Flight, null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text(TripStore.flight.ifBlank { "My flight" }, color = Color.White, fontWeight = FontWeight.Bold,
                        fontSize = 18.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(gate.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Text(st.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text("Boarding at ${formatClock(boarding)}", color = Color.White.copy(alpha = .9f))
                LinearProgressIndicator(
                    progress = { tripProgress(boarding - now) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = Color.White, trackColor = Color.White.copy(alpha = .3f)
                )
                Text(st.hint, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            }
            Button(onClick = { onGuide(gate) }, modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Navigation, null); Spacer(Modifier.width(8.dp))
                Text("Take me to ${gate.name}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { editing = true }, modifier = Modifier.weight(1f)) { Text("Edit") }
                OutlinedButton(onClick = { TripStore.clearTrip(context) }, modifier = Modifier.weight(1f)) {
                    Text("Remove", color = Color(0xFFE5484D))
                }
            }
        }

        SectionHeader("Saved places")
        if (TripStore.saved.isEmpty()) Text("Tap ☆ on any place to save it here.", color = Muted)
        else TripStore.saved.forEach { d -> PlaceRow(d) { onOpen(d) } }

        if (TripStore.recent.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionHeader("Recent") }
                TextButton(onClick = { TripStore.clearRecent(context) }) { Text("Clear") }
            }
            TripStore.recent.forEach { d -> PlaceRow(d) { onOpen(d) } }
        }
    }

    if (editing) TripEditorDialog(onDismiss = { editing = false })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TripEditorDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var flight by remember { mutableStateOf(TripStore.flight) }
    var gate by remember { mutableStateOf(TripStore.gate) }
    var time by remember {
        mutableStateOf(TripStore.boardingAt?.let { ms ->
            val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
            c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
        })
    }
    var gates by remember { mutableStateOf(AppCache.peekPlaces()?.filter { it.type == "GATE" }?.sortedBy { it.name } ?: emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try { gates = AppCache.places().filter { it.type == "GATE" }.sortedBy { it.name } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { loadError = "Couldn't load gates. Check the connection." }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Flight, null) },
        title = { Text("My flight") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    flight, { flight = it.uppercase().filter { c -> c.isLetterOrDigit() || c == ' ' }.take(10) },
                    Modifier.fillMaxWidth(), label = { Text("Flight number") }, placeholder = { Text("ME 231") },
                    singleLine = true, shape = RoundedCornerShape(12.dp)
                )
                Text("Gate", fontWeight = FontWeight.SemiBold, color = Ink)
                when {
                    loadError != null -> Text(loadError!!, color = Color(0xFFE5484D), fontSize = 13.sp)
                    gates.isEmpty() -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        gates.forEach { g ->
                            FilterChip(
                                selected = gate?.let { destKey(it) == destKey(g) } == true,
                                onClick = { gate = g },
                                label = { Text(g.name) }
                            )
                        }
                    }
                }
                Text("Boarding time", fontWeight = FontWeight.SemiBold, color = Ink)
                OutlinedButton(
                    onClick = {
                        val nowCal = java.util.Calendar.getInstance()
                        val start = time ?: ((nowCal.get(java.util.Calendar.HOUR_OF_DAY) + 1) % 24) * 60
                        android.app.TimePickerDialog(context, { _, h, m -> time = h * 60 + m }, start / 60, start % 60, true).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Schedule, null); Spacer(Modifier.width(8.dp))
                    Text(time?.let { String.format(java.util.Locale.US, "%02d:%02d", it / 60, it % 60) } ?: "Choose time")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val g = gate ?: return@Button
                    val t = time ?: return@Button
                    TripStore.saveTrip(context, flight.trim(), g, nextOccurrence(t / 60, t % 60))
                    onDismiss()
                },
                enabled = gate != null && time != null
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// Small reminder on Home when boarding is within 3 hours
@Composable
private fun TripBanner(onGate: (ServerDestination) -> Unit) {
    val gate = TripStore.gate ?: return
    val boarding = TripStore.boardingAt ?: return
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
    val left = boarding - now
    if (left > 3 * 60 * 60_000L || left < -30 * 60_000L) return
    val st = tripStatus(left)
    Column {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(st.color)
                .clickable { onGate(gate) }.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Flight, null, tint = Color.White)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${TripStore.flight.ifBlank { "Your flight" }} · ${st.title}", color = Color.White,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Tap for directions to ${gate.name}", color = Color.White.copy(alpha = .9f), fontSize = 12.sp, maxLines = 1)
            }
            Icon(Icons.Default.ChevronRight, null, tint = Color.White)
        }
        Spacer(Modifier.height(10.dp))
    }
}

// "Test voice" button for the Profile screen
@Composable
private fun VoiceTestButton() {
    val context = LocalContext.current
    val tts = remember { mutableStateOf<android.speech.tts.TextToSpeech?>(null) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        var engine: android.speech.tts.TextToSpeech? = null
        engine = android.speech.tts.TextToSpeech(context) { status ->
            if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                engine?.language = java.util.Locale.US
                tts.value = engine
            } else failed = true
        }
        onDispose { engine?.shutdown(); tts.value = null }
    }
    OutlinedButton(
        onClick = {
            tts.value?.speak(if (UnitPrefs.feet) "Voice guidance is working. In 15 feet, turn left." else "Voice guidance is working. In 5 metres, turn left.",
                android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "voice-test")
        },
        enabled = tts.value != null,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(14.dp)
    ) {
        Icon(Icons.Default.RecordVoiceOver, null); Spacer(Modifier.width(8.dp))
        Text(when {
            failed -> "No voice engine on this phone"
            tts.value == null -> "Preparing voice…"
            else -> "Test voice"
        })
    }
}

@Composable
private fun DestinationScreen(d: ServerDestination?, onBack: () -> Unit, onStart: () -> Unit = {}) {
    if (d == null) { LaunchedEffect(Unit) { onBack() }; return }
    val context = LocalContext.current
    val color = placeColor(d.type)
    val saved = TripStore.isSaved(d)
    val isMyGate = TripStore.gate?.let { destKey(it) == destKey(d) } == true
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF6F8FC)).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) { Icon(Icons.Default.ArrowBack, "Back") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { TripStore.toggleSaved(context, d) }) {
                Icon(
                    if (saved) Icons.Default.Star else Icons.Default.StarBorder,
                    if (saved) "Remove from saved places" else "Save place",
                    tint = if (saved) Color(0xFFF5A524) else Muted
                )
            }
        }
        Box(Modifier.size(84.dp).background(color.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(placeIcon(d.type), null, tint = color, modifier = Modifier.size(42.dp))
        }
        Text(d.name, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text("${placeTypeLabel(d.type)} · ${d.floorName}", color = Muted, fontSize = 16.sp)
        if (d.name.contains("accessible", ignoreCase = true)) InfoChip("♿ Wheelchair accessible", Blue)
        if (d.type == "EXIT") InfoChip("🚪 Emergency exits never use elevators", Color(0xFFE5484D))
        if (saved) InfoChip("★ Saved", Color(0xFFD97706))
        PlaceDetailsSection(d)
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onStart,
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Default.Navigation, null); Spacer(Modifier.width(8.dp))
            Text("Start navigation", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        if (d.type == "GATE") {
            OutlinedButton(
                onClick = { if (!isMyGate) TripStore.setGate(context, d) },
                modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Flight, null); Spacer(Modifier.width(8.dp))
                Text(if (isMyGate) "This is my gate ✓" else "Set as my gate")
            }
        }
    }
}

// ───────────── Place details: contacts, opening hours, menus ─────────────

private data class OpenPeriod(val day: Int, val open: Int, val close: Int)   // day 0 = Monday; minutes from midnight
private data class MenuItem(
    val id: Long, val section: String, val name: String, val description: String,
    val price: Double, val currency: String, val vegetarian: Boolean, val spicy: Boolean, val available: Boolean
)
private data class PlaceDetails(
    val description: String = "", val phone: String = "", val website: String = "", val email: String = "",
    val instagram: String = "", val priceLevel: Int = 0, val tags: List<String> = emptyList(),
    val hours: List<OpenPeriod> = emptyList(), val menu: List<MenuItem> = emptyList()
) {
    val isEmpty get() = description.isBlank() && phone.isBlank() && website.isBlank() && email.isBlank() &&
            instagram.isBlank() && tags.isEmpty() && hours.isEmpty() && menu.isEmpty()
}

private fun hhmm(s: String): Int = s.split(":").let { (it[0].toIntOrNull() ?: 0) * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }

private val detailsCache = mutableMapOf<String, Pair<Long, PlaceDetails>>()

private suspend fun requestPlaceDetails(kind: String, id: Long, force: Boolean = false): PlaceDetails = withContext(Dispatchers.IO) {
    val key = "$kind:$id"
    val now = android.os.SystemClock.elapsedRealtime()
    detailsCache[key]?.takeIf { !force && now - it.first < 120_000 }?.let { return@withContext it.second }
    val connection = URL("$BACKEND_URL/places/details?kind=${URLEncoder.encode(kind, "UTF-8")}&id=$id")
        .openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Accept", "application/json")
        if (connection.responseCode == 404) return@withContext PlaceDetails()      // backend not updated yet
        if (connection.responseCode != 200) throw IOException("Details request failed")
        val j = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        val tags = j.optJSONArray("tags")
        val hours = j.optJSONArray("hours")
        val menu = j.optJSONArray("menu")
        val d = PlaceDetails(
            description = j.optString("description"), phone = j.optString("phone"), website = j.optString("website"),
            email = j.optString("email"), instagram = j.optString("instagram"), priceLevel = j.optInt("price_level"),
            tags = List(tags?.length() ?: 0) { tags!!.getString(it) },
            hours = List(hours?.length() ?: 0) { i ->
                val h = hours!!.getJSONObject(i)
                OpenPeriod(h.getInt("day"), hhmm(h.getString("open")), hhmm(h.getString("close")))
            },
            menu = List(menu?.length() ?: 0) { i ->
                val m = menu!!.getJSONObject(i)
                MenuItem(m.optLong("id"), m.optString("section", "Menu"), m.getString("name"), m.optString("description"),
                    m.optDouble("price", 0.0), m.optString("currency", "USD"), m.optBoolean("vegetarian"),
                    m.optBoolean("spicy"), m.optBoolean("available", true))
            }
        )
        detailsCache[key] = now to d
        d
    } finally {
        connection.disconnect()
    }
}

private fun timeText(min: Int): String {
    val m = ((min % 1440) + 1440) % 1440
    val h = m / 60; val mm = m % 60
    val h12 = if (h % 12 == 0) 12 else h % 12
    return if (mm == 0) "$h12 ${if (h < 12) "AM" else "PM"}" else "$h12:${"%02d".format(mm)} ${if (h < 12) "AM" else "PM"}"
}

private val DAY_NAMES = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

private data class OpenStatus(val open: Boolean, val text: String, val color: Color)

// Open now? Handles periods that run past midnight and "open 24 hours".
private fun openStatus(hours: List<OpenPeriod>, now: java.util.Calendar = java.util.Calendar.getInstance()): OpenStatus? {
    if (hours.isEmpty()) return null
    val today = (now.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7          // Calendar: Sunday = 1 → 6, Monday = 2 → 0
    val nowMin = today * 1440 + now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)
    val week = 7 * 1440
    // every period as [start, end) in "minutes since Monday 00:00"
    val spans = hours.map { p ->
        val s = p.day * 1440 + p.open
        val e = p.day * 1440 + (if (p.close <= p.open) p.close + 1440 else p.close)
        s to e
    }
    if (spans.sumOf { it.second - it.first } >= week - 7) return OpenStatus(true, "Open 24 hours", Green)
    fun contains(span: Pair<Int, Int>, t: Int) = (t in span.first until span.second) || (t + week in span.first until span.second)
    val current = spans.firstOrNull { contains(it, nowMin) }
    if (current != null) {
        // closing time, following periods that start exactly when this one ends
        var end = current.second
        while (true) { val next = spans.firstOrNull { it.first % week == end % week && it != current } ?: break; if (next.second <= end) break; end = next.second }
        val left = (end - nowMin + week) % week
        return if (left <= 60) OpenStatus(true, "Closes soon · ${timeText(end)}", Color(0xFFD97706))
        else OpenStatus(true, "Open · closes ${timeText(end)}", Green)
    }
    val next = spans.minByOrNull { (it.first - nowMin + week) % week } ?: return OpenStatus(false, "Closed", Color(0xFFE5484D))
    val wait = (next.first - nowMin + week) % week
    val dayIdx = (next.first / 1440) % 7
    val whenText = when {
        wait < 60 -> "opens in $wait min"
        dayIdx == today && wait < 1440 -> "opens ${timeText(next.first)}"
        dayIdx == (today + 1) % 7 -> "opens ${timeText(next.first)} tomorrow"
        else -> "opens ${DAY_NAMES[dayIdx].take(3)} ${timeText(next.first)}"
    }
    return OpenStatus(false, "Closed · $whenText", if (wait < 60) Color(0xFFD97706) else Color(0xFFE5484D))
}

private fun moneyText(price: Double, currency: String): String {
    val symbol = when (currency.uppercase()) { "USD" -> "$"; "EUR" -> "€"; "GBP" -> "£"; "LBP" -> "LBP "; else -> "$currency " }
    val n = if (price % 1.0 == 0.0) price.toInt().toString() else String.format(java.util.Locale.US, "%.2f", price)
    return symbol + n
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaceDetailsSection(d: ServerDestination) {
    val context = LocalContext.current
    var details by remember(d.kind, d.id) { mutableStateOf(detailsCache["${d.kind}:${d.id}"]?.second) }
    var failed by remember(d.kind, d.id) { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(d.kind, d.id, reload) {
        failed = false
        try { details = requestPlaceDetails(d.kind, d.id, force = reload > 0) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    fun open(intent: android.content.Intent) {
        runCatching { context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val info = details
    if (info == null) {
        if (failed) TextButton(onClick = { reload++ }) { Text("Couldn't load the details · Try again") }
        else Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp))
            Text("Loading details…", color = Muted, fontSize = 13.sp)
        }
        return
    }
    if (info.isEmpty) return

    // Live "Open / Closed" (re-checked every 30 s)
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
    val status = remember(info.hours, tick) { openStatus(info.hours) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            status?.let { InfoChip((if (it.open) "🟢 " else "🔴 ") + it.text, it.color) }
            if (info.priceLevel > 0) InfoChip("$".repeat(info.priceLevel.coerceAtMost(4)), Ink)
        }

        // Quick actions
        val actions = buildList<Triple<ImageVector, String, () -> Unit>> {
            if (info.phone.isNotBlank()) add(Triple(Icons.Default.Call, "Call") {
                open(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + info.phone.filter { it.isDigit() || it == '+' })))
            })
            if (info.website.isNotBlank()) add(Triple(Icons.Default.Language, "Website") {
                val url = if (info.website.startsWith("http")) info.website else "https://${info.website}"
                open(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
            })
            if (info.instagram.isNotBlank()) add(Triple(Icons.Default.PhotoCamera, "Instagram") {
                open(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://instagram.com/${info.instagram.removePrefix("@")}")))
            })
            if (info.email.isNotBlank()) add(Triple(Icons.Default.Email, "Email") {
                open(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:${info.email}")))
            })
            add(Triple(Icons.Default.Share, "Share") {
                val text = buildString {
                    append(d.name).append(" · ").append(d.floorName)
                    status?.let { append("\n").append(it.text) }
                    if (info.phone.isNotBlank()) append("\n").append(info.phone)
                    if (info.website.isNotBlank()) append("\n").append(info.website)
                }
                open(android.content.Intent.createChooser(
                    android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), "Share"))
            })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEach { (icon, label, action) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White).clickable(onClick = action).padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(icon, null, tint = Blue)
                    Spacer(Modifier.height(4.dp))
                    Text(label, fontSize = 12.sp, color = Ink, maxLines = 1)
                }
            }
        }

        if (info.description.isNotBlank() || info.tags.isNotEmpty()) {
            DetailCard("About") {
                if (info.description.isNotBlank()) Text(info.description, color = Ink, fontSize = 15.sp)
                if (info.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    info.tags.forEach { InfoChip(it, Muted) }
                }
                if (info.phone.isNotBlank()) Text("📞 ${info.phone}", color = Ink, fontSize = 14.sp)
                if (info.website.isNotBlank()) Text("🌐 ${info.website.removePrefix("https://").removePrefix("http://")}", color = Blue, fontSize = 14.sp)
            }
        }

        if (info.hours.isNotEmpty()) {
            val today = (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
            var showWeek by remember { mutableStateOf(false) }
            DetailCard("Opening hours", trailing = if (showWeek) "Hide" else "Whole week", onTrailing = { showWeek = !showWeek }) {
                val days = if (showWeek) (0..6).toList() else listOf(today)
                days.forEach { day ->
                    val periods = info.hours.filter { it.day == day }
                    val text = when {
                        periods.isEmpty() -> "Closed"
                        periods.any { it.open == 0 && it.close >= 1440 } -> "Open 24 hours"
                        else -> periods.joinToString(", ") { "${timeText(it.open)} – ${timeText(it.close)}" }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Text(if (day == today) "Today" else DAY_NAMES[day], Modifier.weight(1f),
                            fontWeight = if (day == today) FontWeight.Bold else FontWeight.Normal, color = Ink)
                        Text(text, fontWeight = if (day == today) FontWeight.Bold else FontWeight.Normal,
                            color = if (periods.isEmpty()) Color(0xFFE5484D) else Ink)
                    }
                }
            }
        }

        if (info.menu.isNotEmpty()) {
            val sections = remember(info.menu) { info.menu.map { it.section }.distinct() }
            var section by remember(sections) { mutableStateOf<String?>(null) }   // null = all
            var vegOnly by remember { mutableStateOf(false) }
            DetailCard("Menu", trailing = "${info.menu.size} items") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(selected = section == null, onClick = { section = null }, label = { Text("All") }) }
                    items(sections) { s -> FilterChip(selected = section == s, onClick = { section = s }, label = { Text(s) }) }
                    item { FilterChip(selected = vegOnly, onClick = { vegOnly = !vegOnly }, label = { Text("🌱 Vegetarian") }) }
                }
                val shown = info.menu.filter { (section == null || it.section == section) && (!vegOnly || it.vegetarian) }
                if (shown.isEmpty()) Text("Nothing here.", color = Muted)
                shown.groupBy { it.section }.forEach { (sec, items) ->
                    if (section == null) Text(sec, fontWeight = FontWeight.Bold, color = Blue, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    items.forEach { m ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    m.name + (if (m.vegetarian) "  🌱" else "") + (if (m.spicy) "  🌶" else ""),
                                    color = if (m.available) Ink else Muted, fontWeight = FontWeight.SemiBold,
                                    textDecoration = if (m.available) null else TextDecoration.LineThrough
                                )
                                if (m.description.isNotBlank()) Text(m.description, color = Muted, fontSize = 13.sp)
                                if (!m.available) Text("Not available right now", color = Color(0xFFE5484D), fontSize = 12.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(moneyText(m.price, m.currency), color = if (m.available) Ink else Muted, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailCard(title: String, trailing: String? = null, onTrailing: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 2.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Ink, modifier = Modifier.weight(1f))
                if (trailing != null) Text(trailing, color = if (onTrailing != null) Blue else Muted, fontSize = 13.sp,
                    modifier = if (onTrailing != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onTrailing).padding(4.dp) else Modifier)
            }
            content()
        }
    }
}

// ───────────── Units, saved login, data cache ─────────────

private const val FT_PER_M = 3.28084

// Metres or feet, for everything shown to users and technicians. Stored values stay in metres.
private object UnitPrefs {
    private const val PREFS = "airnav_units"
    var feet by mutableStateOf(false)
        private set
    fun load(c: android.content.Context) {
        feet = c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("feet", false)
    }
    fun update(c: android.content.Context, feet: Boolean) {
        this.feet = feet
        c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("feet", feet).apply()
    }
}

private fun lengthUnit(): String = if (UnitPrefs.feet) "ft" else "m"
private fun toDisplayLength(metres: Double): Double = if (UnitPrefs.feet) metres * FT_PER_M else metres
private fun fromDisplayLength(value: Double): Double = if (UnitPrefs.feet) value / FT_PER_M else value
// For editable fields: "2.5", "8.2" … in the chosen unit
private fun lengthField(metres: Double): String =
    String.format(java.util.Locale.US, "%.2f", toDisplayLength(metres)).trimEnd('0').trimEnd('.')

// "Remember me": email + password, the password encrypted with a key kept in the Android Keystore
private object SavedLogin {
    private const val PREFS = "airnav_login"
    private const val KEY_ALIAS = "airnav_login_key"
    private fun p(c: android.content.Context) = c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    private fun key(): javax.crypto.SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? javax.crypto.SecretKey)?.let { return it }
        val gen = javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun save(c: android.content.Context, email: String, password: String, technician: Boolean) {
        runCatching {
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key())
            val encrypted = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
            p(c).edit()
                .putString("email", email)
                .putString("iv", android.util.Base64.encodeToString(cipher.iv, android.util.Base64.NO_WRAP))
                .putString("pw", android.util.Base64.encodeToString(encrypted, android.util.Base64.NO_WRAP))
                .putBoolean("technician", technician)
                .apply()
        }
    }

    // email, password, technician — or null when nothing is saved
    fun load(c: android.content.Context): Triple<String, String, Boolean>? = runCatching {
        val p = p(c)
        val email = p.getString("email", null) ?: return null
        val iv = android.util.Base64.decode(p.getString("iv", null) ?: return null, android.util.Base64.NO_WRAP)
        val pw = android.util.Base64.decode(p.getString("pw", null) ?: return null, android.util.Base64.NO_WRAP)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, iv))
        Triple(email, String(cipher.doFinal(pw), Charsets.UTF_8), p.getBoolean("technician", false))
    }.getOrNull()

    fun clear(c: android.content.Context) { p(c).edit().clear().apply() }
}

// Keeps the last server answers in memory so screens open instantly; refreshes after 60 s.
private object AppCache {
    private const val FRESH_MS = 60_000L
    private var beacons: Pair<Long, List<RegisteredBeacon>>? = null
    private var places: Pair<Long, List<ServerDestination>>? = null
    private var graph: Pair<Long, RoutingGraph>? = null
    private fun now() = android.os.SystemClock.elapsedRealtime()

    fun peekBeacons() = beacons?.second
    fun peekPlaces() = places?.second
    fun peekGraph() = graph?.second

    suspend fun beacons(force: Boolean = false): List<RegisteredBeacon> {
        val c = beacons
        if (!force && c != null && now() - c.first < FRESH_MS) return c.second
        return requestRegisteredBeacons().also { beacons = now() to it }
    }
    suspend fun places(force: Boolean = false): List<ServerDestination> {
        val c = places
        if (!force && c != null && now() - c.first < FRESH_MS) return c.second
        return requestDestinations("").also { places = now() to it }
    }
    suspend fun graph(force: Boolean = false): RoutingGraph {
        val c = graph
        if (!force && c != null && now() - c.first < FRESH_MS) return c.second
        return requestRoutingGraph().also { graph = now() to it }
    }
    // Load everything in the background so Search and navigation open without waiting
    suspend fun prefetch() {
        runCatching { places() }
        runCatching { graph() }
        runCatching { beacons() }
    }
    fun clear() { beacons = null; places = null; graph = null }
}

// ───────────── Home: "around you" radar ─────────────
// You are in the middle. Rings show distance. When 2+ beacons are heard, beacons are drawn in
// their real direction (rotating with you once the compass is set); otherwise distance only.

@Composable
private fun RadarView(
    pins: List<CorridorPin>, arrivedId: Long?, selectedId: Long?,
    heading: Double?, mapHeading: Double?, mirrored: Boolean,
    onSelect: (Long) -> Unit, onOpen: (RegisteredBeacon) -> Unit
) {
    val heard = pins.filter { it.distance != null }
    val pos = if (heard.size >= 2) estimatePosition(heard.map { it.beacon to it.distance!! }) else null
    val mode = when {
        pos == null -> 0                                  // distance only
        heading != null && mapHeading != null -> 2        // rotates with you
        else -> 1                                         // map view
    }
    val maxMetres = 15.0
    val rings = if (UnitPrefs.feet) listOf(3.0, 10.0, 20.0, 40.0).map { it / FT_PER_M } else listOf(1.0, 3.0, 5.0, 10.0)
    val transition = rememberInfiniteTransition(label = "radar")
    val pulse by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "pulse")
    val ringPaint = remember {
        android.graphics.Paint().apply { isAntiAlias = true; color = 0xFF8C99B0.toInt(); textAlign = android.graphics.Paint.Align.LEFT }
    }
    val nearestId = heard.minByOrNull { it.distance!! }?.beacon?.id
    val order = pins.map { it.beacon.id }

    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val density = LocalDensity.current
            val wPx = constraints.maxWidth.toFloat()
            val hPx = constraints.maxHeight.toFloat()
            val cx = wPx / 2f
            val cy = hPx / 2f
            val margin = with(density) { 30.dp.toPx() }
            val radiusPx = (kotlin.math.min(wPx, hPx) / 2f - margin).coerceAtLeast(40f)
            val minR = with(density) { 40.dp.toPx() }          // keeps pins off the "you" dot
            fun rFor(d: Double): Float =
                (minR + (radiusPx - minR) * kotlin.math.sqrt(d.coerceIn(0.0, maxMetres) / maxMetres)).toFloat()

            Canvas(Modifier.fillMaxSize()) {
                ringPaint.textSize = 11.sp.toPx()
                if (mode == 2) {
                    val cone = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy)
                        arcTo(androidx.compose.ui.geometry.Rect(cx - radiusPx, cy - radiusPx, cx + radiusPx, cy + radiusPx), -115f, 50f, false)
                        close()
                    }
                    drawPath(cone, Blue.copy(alpha = 0.10f))
                }
                // solid background disc so the radar reads as one clear object
                drawCircle(Color(0xFFF3F6FB), radiusPx, Offset(cx, cy))
                rings.forEach { m ->
                    val r = rFor(m)
                    drawCircle(Color(0xFFCFD8E6), r, Offset(cx, cy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
                    val label = if (UnitPrefs.feet) "${kotlin.math.round(m * FT_PER_M).toInt()} ft" else "${m.toInt()} m"
                    // label on the lower-right of each ring, away from most pins
                    val lx = cx + r * 0.71f + 3.dp.toPx()
                    val ly = cy + r * 0.71f + 4.dp.toPx()
                    if (lx < size.width - 24.dp.toPx()) drawContext.canvas.nativeCanvas.drawText(label, lx, ly, ringPaint)
                }
                drawCircle(Blue.copy(alpha = 0.28f * (1f - pulse)), 14.dp.toPx() + 30.dp.toPx() * pulse, Offset(cx, cy))
                drawCircle(Color.White, 14.dp.toPx(), Offset(cx, cy))
                drawCircle(Blue, 10.dp.toPx(), Offset(cx, cy))
            }

            // 1) where each pin wants to be
            val targets = LinkedHashMap<Long, Pair<Float, Float>>()
            heard.forEach { p ->
                val angle: Double = when (mode) {
                    2 -> relDeg(mapToBearing(p.beacon.x - pos!!.first, p.beacon.y - pos.second, mapHeading!!, mirrored), heading!!)
                    1 -> {
                        val dx = p.beacon.x - pos!!.first
                        val dy = p.beacon.y - pos.second
                        90.0 - Math.toDegrees(kotlin.math.atan2(if (mirrored) -dy else dy, dx))
                    }
                    else -> order.indexOf(p.beacon.id) * 360.0 / order.size.coerceAtLeast(1) + 30.0
                }
                val r = rFor(p.distance!!)
                val rad = Math.toRadians(angle)
                targets[p.beacon.id] = (cx + r * kotlin.math.sin(rad)).toFloat() to (cy - r * kotlin.math.cos(rad)).toFloat()
            }
            // 2) push apart pins that would overlap (a few relaxation passes)
            val minGap = with(density) { 64.dp.toPx() }
            val ids = targets.keys.toList()
            repeat(6) {
                for (i in ids.indices) for (j in i + 1 until ids.size) {
                    val (ax0, ay0) = targets.getValue(ids[i])
                    val (bx0, by0) = targets.getValue(ids[j])
                    var dx = bx0 - ax0; var dy = by0 - ay0
                    var dist = kotlin.math.sqrt(dx * dx + dy * dy)
                    if (dist < 0.5f) { dx = 1f; dy = 0f; dist = 1f }
                    if (dist < minGap) {
                        val push = (minGap - dist) / 2f
                        val ux = dx / dist; val uy = dy / dist
                        targets[ids[i]] = (ax0 - ux * push) to (ay0 - uy * push)
                        targets[ids[j]] = (bx0 + ux * push) to (by0 + uy * push)
                    }
                }
            }

            val pinHalfW = with(density) { 48.dp.toPx() }
            val topLimit = with(density) { 18.dp.toPx() }
            val bottomLimit = hPx - with(density) { 46.dp.toPx() }
            heard.forEach { p ->
                key(p.beacon.id) {
                    val (tx0, ty0) = targets.getValue(p.beacon.id)
                    val tx = tx0.coerceIn(pinHalfW, (wPx - pinHalfW).coerceAtLeast(pinHalfW))
                    val ty = ty0.coerceIn(topLimit, bottomLimit.coerceAtLeast(topLimit))
                    val ax by animateFloatAsState(tx, spring(stiffness = Spring.StiffnessMediumLow), label = "pinX")
                    val ay by animateFloatAsState(ty, spring(stiffness = Spring.StiffnessMediumLow), label = "pinY")
                    RadarPin(
                        p, nearest = p.beacon.id == nearestId, arrived = p.beacon.id == arrivedId,
                        selected = p.beacon.id == selectedId,
                        modifier = Modifier.width(96.dp).offset(
                            x = with(density) { ax.toDp() } - 48.dp,
                            y = with(density) { ay.toDp() } - 15.dp
                        ),
                        onClick = { onSelect(p.beacon.id) }, onOpen = { onOpen(p.beacon) }
                    )
                }
            }
        }
        Text(
            when (mode) {
                2 -> "🧭 Rotates with you: the top is the way you're facing"
                1 -> "Map view · set the compass in navigation to rotate with you"
                else -> if (heard.isEmpty()) "Nearby beacons will appear around you"
                else "Distance only · directions appear with 2+ beacons in range"
            },
            color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun RadarPin(p: CorridorPin, nearest: Boolean, arrived: Boolean, selected: Boolean, modifier: Modifier,
                     onClick: () -> Unit, onOpen: () -> Unit) {
    val d = p.distance ?: return
    val dotColor by animateColorAsState(when { arrived -> Green; nearest -> Blue; else -> Color(0xFF6B7A94) }, label = "radarDot")
    val trend = when (p.trend) { -1 -> " ↓"; 1 -> " ↑"; else -> "" }
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        PinDot(p.beacon.minor, dotColor, nearest)
        Column(
            Modifier.padding(top = 3.dp).shadow(2.dp, RoundedCornerShape(8.dp))
                .background(if (selected) LightBlue else Color.White, RoundedCornerShape(8.dp))
                .border(1.dp, if (nearest) Blue else Color(0xFFE3E8F0), RoundedCornerShape(8.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(p.beacon.label, color = Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(corridorDistanceText(d) + trend, color = Muted, fontSize = 10.sp, maxLines = 1)
            if (selected) Text("Open ›", color = Blue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onOpen).padding(2.dp))
        }
    }
}

// Clear list under the radar: every beacon in range, nearest first
@Composable
private fun NearbyList(pins: List<CorridorPin>, arrivedId: Long?, onOpen: (RegisteredBeacon) -> Unit) {
    val heard = pins.filter { it.distance != null }.sortedBy { it.distance }
    if (heard.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Nearby")
        heard.forEachIndexed { i, p ->
            val d = p.distance!!
            val color = when { p.beacon.id == arrivedId -> Green; i == 0 -> Blue; else -> Color(0xFF6B7A94) }
            Row(
                Modifier.fillMaxWidth().shadow(1.dp, RoundedCornerShape(14.dp))
                    .background(Color.White, RoundedCornerShape(14.dp)).clickable { onOpen(p.beacon) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PinDot(p.beacon.minor, color, i == 0)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.beacon.label, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when (p.trend) { -1 -> "Getting closer"; 1 -> "Moving away"; else -> if (i == 0) "Closest to you" else "In range" },
                        color = Muted, fontSize = 12.sp
                    )
                }
                Text(corridorDistanceText(d), color = Ink, fontWeight = FontWeight.Bold)
                Icon(Icons.Default.ChevronRight, null, tint = Muted)
            }
        }
    }
}

// ───────────── Home: 3D map of the floor ─────────────
// A tilted 3D view of the room: floor, low walls, paths, places standing as pins, beacons,
// and YOU as an arrow on the floor. With the compass set, the map turns with you
// ("Follow"), like car navigation. Everything is drawn from the database coordinates.

private val map3dIconTypes = listOf(
    "GATE", "CHECK_IN", "WC", "ELEVATOR", "ESCALATOR", "STAIRS", "EXIT", "ENTRANCE", "INFORMATION",
    "FOOD", "SHOP", "ATM", "PARKING", "SECURITY", "BAGGAGE_CLAIM", "OTHER"
)

@Composable
private fun Map3DView(
    graph: RoutingGraph?, places: List<ServerDestination>, beacons: List<RegisteredBeacon>,
    pins: List<CorridorPin>, floorId: Long?, heading: Double?, mapHeading: Double?, mirrored: Boolean,
    onPlace: (ServerDestination) -> Unit
) {
    val painters = map3dIconTypes.associateWith { androidx.compose.ui.graphics.vector.rememberVectorPainter(placeIcon(it)) }
    val fallbackPainter = androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Default.Place)

    // ── data on this floor (y flipped once if the map is mirrored, so the maths stays standard) ──
    fun fy(y: Double) = if (mirrored) -y else y
    val nodes = graph?.nodes?.filter { floorId == null || it.floorId == floorId }.orEmpty()
    val nodeById = nodes.associateBy { it.id }
    val edges = graph?.edges.orEmpty()
        .filter { it.from in nodeById && it.to in nodeById }
        .distinctBy { minOf(it.from, it.to) to maxOf(it.from, it.to) }
    val floorBeacons = beacons.filter { floorId == null || it.floorId == floorId }
    val floorPlaces = places.filter { (floorId == null || it.floorId == floorId) && it.navigationNodeId in nodeById }

    val xs = nodes.map { it.x } + floorBeacons.map { it.x }
    val ys = nodes.map { fy(it.y) } + floorBeacons.map { fy(it.y) }
    if (xs.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading the map…", color = Muted) }
        return
    }
    val minX = xs.min() - 0.5; val maxX = xs.max() + 0.5
    val minY = ys.min() - 0.5; val maxY = ys.max() + 0.5

    // ── you: position and facing ──
    val heard = pins.filter { it.distance != null }
    val rawPos = when {
        heard.size >= 2 -> estimatePosition(heard.map { it.beacon to it.distance!! })
        heard.size == 1 && heard[0].distance!! < 1.5 -> heard[0].beacon.x to heard[0].beacon.y
        else -> null
    }
    val pos = rawPos?.let { (x, y) -> x.coerceIn(minX, maxX) to fy(y).coerceIn(minY, maxY) }
    val compassReady = heading != null && mapHeading != null
    var follow by remember { mutableStateOf(true) }
    val following = follow && compassReady && pos != null
    val facing: Double? = if (compassReady) normDeg(mapHeading!! - heading!!) else null   // degrees CCW from +x

    // view rotation: follow = the way you face points up; overview = from the entrance, looking along +x
    val targetRot = 90.0 - (if (following) facing!! else 0.0)
    var unwrapped by remember { mutableStateOf(targetRot.toFloat()) }
    LaunchedEffect(targetRot) { unwrapped += relDeg(targetRot, unwrapped.toDouble()).toFloat() }
    val rot by animateFloatAsState(unwrapped, tween(250), label = "mapRot")
    val px by animateFloatAsState((pos?.first ?: (minX + maxX) / 2).toFloat(), tween(450), label = "posX")
    val py by animateFloatAsState((pos?.second ?: (minY + maxY) / 2).toFloat(), tween(450), label = "posY")

    // pinch to zoom, drag to move, double-tap to reset
    var userZoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    val transition = rememberInfiniteTransition(label = "map3d")
    val pulse by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Restart), label = "pulse3d")
    val labelPaint = remember { android.graphics.Paint().apply { isAntiAlias = true; color = 0xFF071027.toInt(); isFakeBoldText = true } }
    val beaconPaint = remember {
        android.graphics.Paint().apply { isAntiAlias = true; color = android.graphics.Color.WHITE; textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true }
    }
    val heads = remember { ArrayList<Pair<Offset, ServerDestination>>() }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, panChange, zoomChange, _ ->
                            userZoom = (userZoom * zoomChange).coerceIn(0.6f, 4f)
                            pan += panChange
                        }
                    }
                    .pointerInput(floorPlaces) {
                        detectTapGestures(
                            onDoubleTap = { userZoom = 1f; pan = Offset.Zero },
                            onTap = { tap ->
                                val hit = heads.minByOrNull { (o, _) -> (o - tap).getDistance() }
                                if (hit != null && (hit.first - tap).getDistance() < 36.dp.toPx()) onPlace(hit.second)
                            }
                        )
                    }
            ) {
                // ── camera: tilted 3D view (orthographic, so the whole room stays large and undistorted) ──
                val elevation = Math.toRadians(52.0)
                val sinE = kotlin.math.sin(elevation); val cosE = kotlin.math.cos(elevation)
                val cxMap = if (following) px.toDouble() else (minX + maxX) / 2
                val cyMap = if (following) py.toDouble() else (minY + maxY) / 2
                val corners = listOf(minX to minY, maxX to minY, maxX to maxY, minX to maxY)
                val tallest = 1.3
                val pad = 12.dp.toPx()
                val rr = Math.toRadians(rot.toDouble())
                val cosR = kotlin.math.cos(rr); val sinR = kotlin.math.sin(rr)
                fun uv(x: Double, y: Double): Pair<Double, Double> {
                    val dx = x - cxMap; val dy = y - cyMap
                    return (dx * cosR - dy * sinR) to (dx * sinR + dy * cosR)      // right, forward
                }
                val scale: Double
                val originX: Float
                val originY: Float
                if (following) {
                    // navigation style: about 4.5 m around you, you in the middle
                    val viewR = 4.5
                    scale = kotlin.math.min(
                        (size.width - 2 * pad) / (2 * viewR),
                        (size.height - 2 * pad) / (2 * viewR * sinE + tallest * cosE)
                    ) * userZoom
                    originX = size.width / 2 + pan.x
                    originY = (size.height / 2 + tallest * cosE * scale / 2).toFloat() + pan.y
                } else {
                    // overview: the whole room fills the box, seen from the entrance
                    val us = corners.map { (x, y) -> uv(x, y).first }
                    val vs = corners.map { (x, y) -> uv(x, y).second }
                    scale = kotlin.math.min(
                        (size.width - 2 * pad) / (us.max() - us.min()),
                        (size.height - 2 * pad) / ((vs.max() - vs.min()) * sinE + tallest * cosE)
                    ) * userZoom
                    originX = (size.width / 2 - (us.max() + us.min()) / 2 * scale).toFloat() + pan.x
                    originY = (size.height / 2 + (vs.max() + vs.min()) / 2 * sinE * scale + tallest * cosE * scale / 2).toFloat() + pan.y
                }
                fun p(x: Double, y: Double, z: Double = 0.0): Offset {
                    val (u, v) = uv(x, y)
                    return Offset((originX + u * scale).toFloat(), (originY - (v * sinE + z * cosE) * scale).toFloat())
                }
                fun far(x: Double, y: Double) = uv(x, y).second
                fun floorPoly(pts: List<Pair<Double, Double>>, z: Double = 0.0) = androidx.compose.ui.graphics.Path().apply {
                    pts.forEachIndexed { i, (x, y) -> val o = p(x, y, z); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
                    close()
                }
                fun disk(x: Double, y: Double, r: Double, z: Double = 0.0) =
                    floorPoly((0 until 20).map { i -> val a = i * Math.PI * 2 / 20; (x + r * kotlin.math.cos(a)) to (y + r * kotlin.math.sin(a)) }, z)

                // ── floor slab with a soft shadow ──
                val slab = floorPoly(corners)
                translate(0f, 7.dp.toPx()) { drawPath(slab, Color(0xFF0B1B3A).copy(alpha = 0.10f)) }
                drawPath(slab, Color.White)
                var gx = kotlin.math.ceil(minX)
                while (gx < maxX) { drawLine(Color(0xFFEFF2F7), p(gx, minY), p(gx, maxY), 1f); gx += 1.0 }
                var gy = kotlin.math.ceil(minY)
                while (gy < maxY) { drawLine(Color(0xFFEFF2F7), p(minX, gy), p(maxX, gy), 1f); gy += 1.0 }

                // ── corridors: real-width bands on the floor ──
                val half = 0.55
                edges.forEach { e ->
                    val a = nodeById.getValue(e.from); val b = nodeById.getValue(e.to)
                    val ax = a.x; val ay = fy(a.y); val bx = b.x; val by = fy(b.y)
                    val len = kotlin.math.hypot(bx - ax, by - ay).coerceAtLeast(0.01)
                    val nx = -(by - ay) / len * half; val ny = (bx - ax) / len * half
                    val band = floorPoly(listOf(ax + nx to ay + ny, bx + nx to by + ny, bx - nx to by - ny, ax - nx to ay - ny))
                    drawPath(band, if (e.accessible) Color(0xFFE4EBF6) else Color(0xFFF7E6D6))
                }
                nodes.forEach { n -> drawPath(disk(n.x, fy(n.y), half), Color(0xFFE4EBF6)) }
                edges.filter { !it.accessible }.forEach { e ->                      // steps: little stripes
                    val a = nodeById.getValue(e.from); val b = nodeById.getValue(e.to)
                    for (i in 1..4) {
                        val t = i / 5.0
                        val x = a.x + (b.x - a.x) * t; val y = fy(a.y) + (fy(b.y) - fy(a.y)) * t
                        val len = kotlin.math.hypot(b.x - a.x, fy(b.y) - fy(a.y)).coerceAtLeast(0.01)
                        val nx = -(fy(b.y) - fy(a.y)) / len * half; val ny = (b.x - a.x) / len * half
                        drawLine(Color(0xFFE0B48F), p(x + nx, y + ny), p(x - nx, y - ny), 2.dp.toPx())
                    }
                }

                // ── walls: far walls solid, near walls see-through so they never hide anything ──
                val wallH = 0.9
                val cMid = uv((minX + maxX) / 2, (minY + maxY) / 2).second
                (0 until 4).map { i -> corners[i] to corners[(i + 1) % 4] }
                    .sortedByDescending { (a, b) -> far((a.first + b.first) / 2, (a.second + b.second) / 2) }
                    .forEach { (a, b) ->
                        val isFar = far((a.first + b.first) / 2, (a.second + b.second) / 2) > cMid
                        val face = androidx.compose.ui.graphics.Path().apply {
                            val p1 = p(a.first, a.second); val p2 = p(b.first, b.second)
                            val p3 = p(b.first, b.second, wallH); val p4 = p(a.first, a.second, wallH)
                            moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); lineTo(p4.x, p4.y); close()
                        }
                        drawPath(face, if (isFar) Color(0xFFDCE3EE) else Color(0xFFDCE3EE).copy(alpha = 0.25f))
                        drawLine(if (isFar) Color(0xFFAFBCD1) else Color(0xFFAFBCD1).copy(alpha = 0.5f),
                            p(a.first, a.second, wallH), p(b.first, b.second, wallH), 3.dp.toPx(), cap = StrokeCap.Round)
                    }

                // ── standing things, drawn far to near ──
                heads.clear()
                val headR = (scale * 0.30).toFloat().coerceIn(12.dp.toPx(), 21.dp.toPx())
                data class Item(val depth: Double, val draw: () -> Unit)
                val items = mutableListOf<Item>()

                floorPlaces.forEach { d ->
                    val n = nodeById.getValue(d.navigationNodeId)
                    val x = n.x; val y = fy(n.y)
                    items += Item(far(x, y)) {
                        val base = p(x, y); val top = p(x, y, 1.05)
                        val color = placeColor(d.type)
                        drawPath(disk(x, y, 0.22), Color.Black.copy(alpha = 0.12f))
                        drawLine(color, base, top, 3.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(Color.Black.copy(alpha = 0.12f), headR + 3.dp.toPx(), top + Offset(0f, 2.dp.toPx()))
                        drawCircle(Color.White, headR + 2.5.dp.toPx(), top)
                        drawCircle(color, headR, top)
                        val iconSize = headR * 1.15f
                        val painter = painters[d.type] ?: fallbackPainter
                        translate(top.x - iconSize / 2, top.y - iconSize / 2) {
                            with(painter) {
                                draw(androidx.compose.ui.geometry.Size(iconSize, iconSize),
                                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White))
                            }
                        }
                        heads += top to d
                    }
                }
                floorBeacons.forEach { b ->
                    val x = b.x; val y = fy(b.y)
                    val live = heard.any { it.beacon.id == b.id }
                    items += Item(far(x, y)) {
                        val top = p(x, y, 1.6)
                        val c = if (live) Green else Color(0xFFA3AFC2)
                        drawLine(c.copy(alpha = 0.5f), p(x, y), top, 1.5.dp.toPx())
                        val r = 8.dp.toPx()
                        if (live) drawCircle(c.copy(alpha = 0.25f * (1f - pulse)), r + 10.dp.toPx() * pulse, top)
                        drawCircle(Color.White, r + 2.dp.toPx(), top)
                        drawCircle(c, r, top)
                        beaconPaint.textSize = 9.sp.toPx()
                        drawContext.canvas.nativeCanvas.drawText("${b.minor}", top.x, top.y + 3.dp.toPx(), beaconPaint)
                    }
                }
                if (pos != null) {
                    val x = px.toDouble(); val y = py.toDouble()
                    items += Item(far(x, y) - 0.05) {
                        drawPath(disk(x, y, 0.4 + 0.9 * pulse), Blue.copy(alpha = 0.25f * (1f - pulse)))
                        drawPath(disk(x, y, 0.45), Blue.copy(alpha = 0.12f))
                        if (facing != null) {
                            val fa = Math.toRadians(facing)
                            val fx = kotlin.math.cos(fa); val fyv = kotlin.math.sin(fa)
                            val sx = -fyv; val sy = fx
                            val shape = listOf(
                                (x + fx * 0.75) to (y + fyv * 0.75),
                                (x - fx * 0.4 + sx * 0.45) to (y - fyv * 0.4 + sy * 0.45),
                                (x - fx * 0.15) to (y - fyv * 0.15),
                                (x - fx * 0.4 - sx * 0.45) to (y - fyv * 0.4 - sy * 0.45)
                            )
                            translate(0f, 3.dp.toPx()) { drawPath(floorPoly(shape, 0.02), Color.Black.copy(alpha = 0.18f)) }
                            val arrow = floorPoly(shape, 0.02)
                            drawPath(arrow, Color.White, style = androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx(),
                                join = androidx.compose.ui.graphics.StrokeJoin.Round))
                            drawPath(arrow, Blue)
                        } else {
                            val c = p(x, y)
                            drawCircle(Color.White, 12.dp.toPx(), c)
                            drawCircle(Blue, 9.dp.toPx(), c)
                        }
                    }
                }
                items.sortedByDescending { it.depth }.forEach { it.draw() }

                // ── labels on top; nearer places win when two would overlap ──
                labelPaint.textSize = 12.sp.toPx()
                val taken = mutableListOf<androidx.compose.ui.geometry.Rect>()
                val labels = mutableListOf<Triple<androidx.compose.ui.geometry.Rect, String, Color>>()
                floorPlaces.sortedBy { d -> nodeById.getValue(d.navigationNodeId).let { far(it.x, fy(it.y)) } }.forEach { d ->
                    val n = nodeById.getValue(d.navigationNodeId)
                    val top = p(n.x, fy(n.y), 1.05)
                    val w = labelPaint.measureText(d.name) + 14.dp.toPx()
                    val h = 20.dp.toPx()
                    val rect = androidx.compose.ui.geometry.Rect(top.x - w / 2, top.y - headR - h - 5.dp.toPx(), top.x + w / 2, top.y - headR - 5.dp.toPx())
                    if (taken.none { it.inflate(2.dp.toPx()).overlaps(rect) }) { taken += rect; labels += Triple(rect, d.name, placeColor(d.type)) }
                }
                labels.forEach { (rect, name, color) ->
                    drawRoundRect(Color.Black.copy(alpha = 0.10f), rect.topLeft + Offset(0f, 2.dp.toPx()), rect.size,
                        androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
                    drawRoundRect(Color.White, rect.topLeft, rect.size, androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
                    drawRoundRect(color, rect.topLeft, androidx.compose.ui.geometry.Size(4.dp.toPx(), rect.height),
                        androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                    drawContext.canvas.nativeCanvas.drawText(name, rect.left + 8.dp.toPx(), rect.bottom - 6.dp.toPx(), labelPaint)
                }
            }

            // ── controls ──
            Row(Modifier.align(Alignment.TopEnd).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (userZoom != 1f || pan != Offset.Zero) MapChip(Icons.Default.CenterFocusStrong, "Reset") { userZoom = 1f; pan = Offset.Zero }
                if (compassReady && pos != null) MapChip(if (follow) Icons.Default.Navigation else Icons.Default.Map,
                    if (follow) "Follow" else "Overview") { follow = !follow }
            }
            Column(Modifier.align(Alignment.BottomEnd).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MapRoundButton(Icons.Default.Add, "Zoom in") { userZoom = (userZoom * 1.3f).coerceAtMost(4f) }
                MapRoundButton(Icons.Default.Remove, "Zoom out") { userZoom = (userZoom / 1.3f).coerceAtLeast(0.6f) }
            }
        }
        Text(
            when {
                pos == null -> "Walk near the beacons to see where you are · tap a place to go there"
                !compassReady -> "Set the compass in navigation so the arrow shows your direction"
                following -> "The map turns with you · pinch to zoom · tap a place to go there"
                else -> "Overview · pinch to zoom · tap a place to go there"
            },
            color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun MapChip(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.shadow(2.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).background(Color.White)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Blue, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = Blue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MapRoundButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).shadow(3.dp, CircleShape).clip(CircleShape).background(Color.White).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, description, tint = Ink) }
}

// ───────────── 3D road view (Home and navigation) ─────────────
// A road in perspective going into the distance, you as a 3D arrow on it that turns with the
// compass, beacons/places standing on the left and right at their real distance, and the road
// bending where the next turn is.

private data class RoadSideItem(
    val id: Long, val label: String, val badge: String,
    val s: Double,          // metres along the road from you
    val side: Int,          // -1 left, +1 right, 0 on the road (destination)
    val color: Color, val live: Boolean = true
)

// Navigation settings, saved on the phone
private object NavPrefs {
    private const val PREFS = "airnav_nav"
    var keepScreenOn by mutableStateOf(true)
        private set
    var walkSpeed by mutableStateOf(1.2)            // metres per second, used for "about 20 s"
        private set
    var roadBeacons by mutableStateOf(true)         // show beacons along the road
        private set
    var marker by mutableStateOf("both")             // how "you" look on the road: both | arrow | dot
        private set
    fun setMarker(c: android.content.Context, m: String) { marker = m; p(c).edit().putString("marker", m).apply() }
    private fun p(c: android.content.Context) = c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    fun load(c: android.content.Context) {
        val p = p(c)
        keepScreenOn = p.getBoolean("keep_screen_on", true)
        walkSpeed = p.getFloat("walk_speed", 1.2f).toDouble()
        roadBeacons = p.getBoolean("road_beacons", true)
        marker = p.getString("marker", "both") ?: "both"
    }
    fun update(c: android.content.Context, keepScreenOn: Boolean = this.keepScreenOn,
               walkSpeed: Double = this.walkSpeed, roadBeacons: Boolean = this.roadBeacons) {
        this.keepScreenOn = keepScreenOn; this.walkSpeed = walkSpeed; this.roadBeacons = roadBeacons
        p(c).edit().putBoolean("keep_screen_on", keepScreenOn).putFloat("walk_speed", walkSpeed.toFloat())
            .putBoolean("road_beacons", roadBeacons).apply()
    }
}

@Composable
private fun RoadBanner(icon: ImageVector?, title: String, subtitle: String, color: Color,
                       loading: Boolean = false, onClick: (() -> Unit)? = null) {
    val bg by animateColorAsState(color, label = "bannerBg")
    Row(
        Modifier.fillMaxWidth().shadow(4.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(bg)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(60.dp).background(Color.White.copy(alpha = .18f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            if (loading) CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 3.dp)
            else if (icon != null) Icon(icon, null, tint = Color.White, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Color.White.copy(alpha = .92f), fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// Small switch on the road: Dot + arrow / Arrow / Dot
@Composable
private fun MarkerToggle(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(modifier.background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(50)).padding(3.dp)) {
        listOf("both" to "Dot + arrow", "arrow" to "Arrow", "dot" to "Dot").forEach { (key, label) ->
            val on = NavPrefs.marker == key
            Text(label, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                color = if (on) Color.White else Ink,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Blue else Color.Transparent)
                    .clickable { NavPrefs.setMarker(context, key) }.padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun RoadView(
    arrowDeg: Float?,          // your facing relative to the road (+ = right); null = no compass
    turnAt: Double?,           // metres ahead where the road bends
    turnDir: Int,              // -1 left, +1 right, 0 straight road
    items: List<RoadSideItem>,
    walking: Boolean,
    accent: Color,
    marker: String = NavPrefs.marker   // both = blue dot with an arrow, arrow, dot
) {
    val transition = rememberInfiniteTransition(label = "road")
    val flow by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "roadFlow")
    val pulse by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "roadPulse")
    var unwrapped by remember { mutableStateOf(arrowDeg ?: 0f) }
    LaunchedEffect(arrowDeg) { arrowDeg?.let { unwrapped += relDeg(it.toDouble(), unwrapped.toDouble()).toFloat() } }
    val arrow by animateFloatAsState(unwrapped, tween(180), label = "roadArrow")
    val turnS by animateFloatAsState((turnAt ?: 0.0).toFloat(), tween(400), label = "turnS")
    val labelPaint = remember { android.graphics.Paint().apply { isAntiAlias = true; color = 0xFF071027.toInt(); isFakeBoldText = true } }
    val subPaint = remember { android.graphics.Paint().apply { isAntiAlias = true; color = 0xFF5B6B85.toInt() } }
    val badgePaint = remember {
        android.graphics.Paint().apply { isAntiAlias = true; color = android.graphics.Color.WHITE; textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true }
    }
    val tickPaint = remember { android.graphics.Paint().apply { isAntiAlias = true; color = 0xFFFFFFFF.toInt(); textAlign = android.graphics.Paint.Align.CENTER } }
    val hasTurn = turnAt != null && turnDir != 0

    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        val horizon = h * 0.16f
        val pitch = Math.toRadians(30.0)
        val cosP = kotlin.math.cos(pitch); val sinP = kotlin.math.sin(pitch)
        val camBack = 2.6; val camH = 3.4
        val focal = w * 0.85
        val cy0 = horizon + focal * kotlin.math.tan(pitch)

        fun proj(x: Double, y: Double, z: Double = 0.0): Offset? {
            val dy = y + camBack; val dz = z - camH
            val depth = dy * cosP - dz * sinP
            if (depth < 0.4) return null
            val vert = dy * sinP + dz * cosP
            return Offset((w / 2 + focal * x / depth).toFloat(), (cy0 - focal * vert / depth).toFloat())
        }
        fun depthAt(y: Double) = (y + camBack) * cosP + camH * sinP

        // the road's centre line: straight, then (optionally) a 90° bend
        val radius = 1.8
        val ts = turnS.toDouble().coerceAtLeast(0.8)
        fun center(s: Double): Triple<Double, Double, Double> {            // x, y, heading (0 = forward, + = right)
            if (!hasTurn || s <= ts) return Triple(0.0, s, 0.0)
            val arc = radius * Math.PI / 2
            val dir = turnDir.toDouble()
            if (s <= ts + arc) {
                val a = (s - ts) / radius
                return Triple(dir * radius * (1 - kotlin.math.cos(a)), ts + radius * kotlin.math.sin(a), dir * a)
            }
            return Triple(dir * (radius + (s - ts - arc)), ts + radius, dir * Math.PI / 2)
        }
        fun at(s: Double, lateral: Double, z: Double = 0.0): Offset? {      // lateral + = left
            val (x, y, hd) = center(s)
            return proj(x - kotlin.math.cos(hd) * lateral, y + kotlin.math.sin(hd) * lateral, z)
        }

        // sky and ground
        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFCFE0FB), Color(0xFFF2F6FD)), 0f, horizon),
            size = androidx.compose.ui.geometry.Size(w, horizon))
        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFE3E9F2), Color(0xFFCCD6E4)), horizon, h),
            topLeft = Offset(0f, horizon), size = androidx.compose.ui.geometry.Size(w, h - horizon))

        // samples along the road
        val maxS = 45.0
        val samples = buildList {
            var s = -3.0
            while (s <= maxS) { add(s); s += if (s < 6) 0.2 else if (s < 20) 0.5 else 1.5 }
        }
        fun band(halfW: Double, color: Color) {
            val left = samples.mapNotNull { at(it, halfW) }
            val right = samples.mapNotNull { at(it, -halfW) }
            if (left.size < 2 || right.size < 2) return
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(left[0].x, left[0].y); left.drop(1).forEach { lineTo(it.x, it.y) }
                right.asReversed().forEach { lineTo(it.x, it.y) }; close()
            }
            drawPath(path, color)
        }
        fun edge(lateral: Double, color: Color, width: Float) {
            val pts = samples.mapNotNull { at(it, lateral) }
            if (pts.size < 2) return
            val path = androidx.compose.ui.graphics.Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
            drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width, cap = StrokeCap.Round))
        }
        val half = 1.3
        band(half + 0.45, Color(0xFFBFCADB))          // kerb
        band(half, Color(0xFF4E596D))                 // walkway
        edge(half, Color.White.copy(alpha = 0.9f), 3.dp.toPx())
        edge(-half, Color.White.copy(alpha = 0.9f), 3.dp.toPx())

        // dashed centre line: flows towards you while you walk
        val phase = if (walking) flow * 2.0 else 0.0
        var k = 0
        while (true) {
            val s0 = k * 2.0 - phase
            if (s0 > maxS) break
            if (s0 + 1.0 > 0.2) {
                val a = at(s0.coerceAtLeast(0.2), 0.0); val b = at(s0 + 1.0, 0.0)
                if (a != null && b != null) {
                    val wd = (focal * 0.10 / depthAt(center(s0 + 0.5).second)).toFloat().coerceIn(1.5f, 12f)
                    drawLine(Color.White.copy(alpha = 0.85f), a, b, wd, cap = StrokeCap.Round)
                }
            }
            k++
        }

        // distance marks on the right kerb (10 ft or 3 m steps)
        val stepM = if (UnitPrefs.feet) 10.0 / FT_PER_M else 3.0
        var mark = stepM
        while (mark < (if (hasTurn) ts else 18.0)) {
            at(mark, -(half + 0.22))?.let { o ->
                tickPaint.textSize = (focal * 0.22 / depthAt(mark)).toFloat().coerceIn(18f, 34f)
                tickPaint.color = 0xFF5B6B85.toInt()
                drawContext.canvas.nativeCanvas.drawText(
                    if (UnitPrefs.feet) "${kotlin.math.round(mark * FT_PER_M).toInt()} ft" else "${mark.toInt()} m",
                    o.x + 18.dp.toPx(), o.y, tickPaint)
            }
            mark += stepM
        }

        // things along the road, far ones first
        val placedTags = mutableListOf<androidx.compose.ui.geometry.Rect>()
        items.filter { it.s <= maxS }.sortedByDescending { it.s }.forEach { item ->
            val lateral = when (item.side) { -1 -> half + 1.0; 1 -> -(half + 1.0); else -> 0.0 }
            val base = at(item.s, lateral) ?: return@forEach
            val top0 = at(item.s, lateral, if (item.side == 0) 1.9 else 1.6) ?: return@forEach
            val kpm = (focal / depthAt(center(item.s).second)).toFloat()          // pixels per metre there
            val fade = (1f - (item.s / maxS).toFloat() * 0.6f).coerceIn(0.35f, 1f)
            val r = (kpm * 0.30f).coerceIn(9.dp.toPx(), 24.dp.toPx())
            val top = Offset(top0.x.coerceIn(r + 6.dp.toPx(), w - r - 6.dp.toPx()), top0.y)   // keep the badge on screen
            drawOval(Color.Black.copy(alpha = 0.15f * fade), Offset(base.x - r * 0.8f, base.y - r * 0.22f),
                androidx.compose.ui.geometry.Size(r * 1.6f, r * 0.44f))
            drawLine(item.color.copy(alpha = fade), base, top, (kpm * 0.05f).coerceIn(2f, 6f), cap = StrokeCap.Round)
            if (item.live && item.side != 0) drawCircle(item.color.copy(alpha = 0.25f * (1f - pulse) * fade), r + 14.dp.toPx() * pulse, top)
            drawCircle(Color.White.copy(alpha = fade), r + 2.5.dp.toPx(), top)
            drawCircle(item.color.copy(alpha = fade), r, top)
            badgePaint.textSize = r * (if (item.badge.length > 2) 0.62f else 0.95f)
            drawContext.canvas.nativeCanvas.drawText(item.badge, top.x, top.y + r * 0.34f, badgePaint)
            // name tag
            labelPaint.textSize = (r * 0.95f).coerceIn(11.sp.toPx(), 15.sp.toPx())
            subPaint.textSize = labelPaint.textSize * 0.82f
            val dist = corridorDistanceText(item.s)
            val tw = kotlin.math.max(labelPaint.measureText(item.label), subPaint.measureText(dist)) + 16.dp.toPx()
            val th = labelPaint.textSize + subPaint.textSize + 12.dp.toPx()
            val left = (top.x - tw / 2).coerceIn(4.dp.toPx(), w - tw - 4.dp.toPx())
            var tagTop = top.y - r - th - 6.dp.toPx()
            var guard = 0
            while (guard++ < 6) {
                val hit = placedTags.firstOrNull { it.overlaps(androidx.compose.ui.geometry.Rect(left, tagTop, left + tw, tagTop + th)) } ?: break
                tagTop = hit.top - th - 4.dp.toPx()                     // stack above the tag it would cover
            }
            tagTop = tagTop.coerceAtLeast(2.dp.toPx())
            placedTags += androidx.compose.ui.geometry.Rect(left, tagTop, left + tw, tagTop + th)
            if (tagTop + th < top.y - r - 8.dp.toPx())
                drawLine(item.color.copy(alpha = 0.5f * fade), Offset(top.x, top.y - r), Offset(top.x.coerceIn(left + 8.dp.toPx(), left + tw - 8.dp.toPx()), tagTop + th), 1.5.dp.toPx())
            drawRoundRect(Color.Black.copy(alpha = 0.10f * fade), Offset(left, tagTop + 2.dp.toPx()),
                androidx.compose.ui.geometry.Size(tw, th), androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
            drawRoundRect(Color.White.copy(alpha = fade), Offset(left, tagTop),
                androidx.compose.ui.geometry.Size(tw, th), androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
            drawRoundRect(item.color.copy(alpha = fade), Offset(left, tagTop),
                androidx.compose.ui.geometry.Size(4.dp.toPx(), th), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
            labelPaint.alpha = (255 * fade).toInt(); subPaint.alpha = (255 * fade).toInt()
            drawContext.canvas.nativeCanvas.drawText(item.label, left + 9.dp.toPx(), tagTop + labelPaint.textSize + 3.dp.toPx(), labelPaint)
            drawContext.canvas.nativeCanvas.drawText(dist, left + 9.dp.toPx(), tagTop + th - 6.dp.toPx(), subPaint)
            labelPaint.alpha = 255; subPaint.alpha = 255
        }

        // you: a 3D arrow lying on the road that turns with the compass
        val ax0 = 0.0; val ay0 = 1.4
        fun groundPoly(pts: List<Pair<Double, Double>>, z: Double): androidx.compose.ui.graphics.Path? {
            val o = pts.map { (x, y) -> proj(x, y, z) ?: return null }
            return androidx.compose.ui.graphics.Path().apply { moveTo(o[0].x, o[0].y); o.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        }
        val ring = (0 until 28).map { i -> val a = i * Math.PI * 2 / 28; (ax0 + (0.6 + 0.9 * pulse) * kotlin.math.cos(a)) to (ay0 + (0.6 + 0.9 * pulse) * kotlin.math.sin(a)) }
        groundPoly(ring, 0.0)?.let { drawPath(it, accent.copy(alpha = 0.30f * (1f - pulse))) }
        val th = Math.toRadians(if (arrowDeg != null) arrow.toDouble() else 0.0)
        val c = kotlin.math.cos(th); val sn = kotlin.math.sin(th)
        fun arrowShape(k: Double) = listOf(0.0 to 0.95, -0.62 to -0.62, 0.0 to -0.28, 0.62 to -0.62)
            .map { (x, y) -> (ax0 + k * (x * c + y * sn)) to (ay0 + k * (-x * sn + y * c)) }
        fun disk(rad: Double) = (0 until 32).map { i -> val a = i * Math.PI * 2 / 32; (ax0 + rad * kotlin.math.cos(a)) to (ay0 + rad * kotlin.math.sin(a)) }
        val dark = accent.copy(red = accent.red * 0.6f, green = accent.green * 0.6f, blue = accent.blue * 0.6f)
        val outline = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round)
        when (marker) {
            "dot" -> {
                groundPoly(disk(0.5), 0.0)?.let { drawPath(it, Color.Black.copy(alpha = 0.22f)) }
                groundPoly(disk(0.5), 0.08)?.let { drawPath(it, Color.White, style = outline); drawPath(it, accent) }
            }
            "arrow" -> {
                val shape = arrowShape(1.0)
                groundPoly(shape, 0.0)?.let { drawPath(it, Color.Black.copy(alpha = 0.25f)) }   // shadow
                groundPoly(shape, 0.10)?.let { drawPath(it, dark) }                              // side
                groundPoly(shape, 0.18)?.let { drawPath(it, Color.White, style = outline); drawPath(it, accent) }
            }
            else -> {   // blue dot with a direction arrow on it (like a maps app)
                if (arrowDeg != null) {
                    // light "beam" showing where you face
                    val beam = listOf(ax0 to ay0) + (0..10).map { i ->
                        val a = Math.toRadians(-28.0 + i * 5.6)
                        val ca = kotlin.math.cos(a); val sa = kotlin.math.sin(a)
                        val bx = 2.2 * sa; val by = 2.2 * ca
                        (ax0 + bx * c + by * sn) to (ay0 - bx * sn + by * c)
                    }
                    groundPoly(beam, 0.01)?.let { drawPath(it, accent.copy(alpha = 0.22f)) }
                }
                groundPoly(disk(0.62), 0.0)?.let { drawPath(it, Color.Black.copy(alpha = 0.22f)) }
                groundPoly(disk(0.62), 0.08)?.let { drawPath(it, Color.White, style = outline); drawPath(it, accent) }
                groundPoly(arrowShape(0.5), 0.14)?.let { drawPath(it, Color.White) }
            }
        }
    }
}

// ───────────── Presenter mode: share what this phone sees with the live web demo (/demo) ─────────────
private object LiveRelay {
    var enabled by mutableStateOf(false)
        private set
    var key by mutableStateOf("")
        private set
    var status by mutableStateOf<String?>(null)
        private set
    @Volatile private var latest: JSONObject? = null
    @Volatile private var latestAt = 0L

    private fun prefs(c: android.content.Context) = c.getSharedPreferences("live_relay", android.content.Context.MODE_PRIVATE)
    fun load(c: android.content.Context) {
        val p = prefs(c); enabled = p.getBoolean("enabled", false); key = p.getString("key", "") ?: ""
    }
    fun update(c: android.content.Context, enabled: Boolean? = null, key: String? = null) {
        enabled?.let { this.enabled = it }; key?.let { this.key = it.trim() }
        prefs(c).edit().putBoolean("enabled", this.enabled).putString("key", this.key).apply()
        if (!this.enabled) status = null
    }
    fun publish(o: JSONObject) { latest = o; latestAt = android.os.SystemClock.elapsedRealtime() }

    // Runs for the whole app: sends the latest snapshot once a second while Presenter mode is on
    suspend fun sendLoop() {
        while (true) {
            delay(1000)
            if (!enabled) continue
            if (key.isBlank()) { status = "Enter the presenter key"; continue }
            val o = latest
            if (o == null || android.os.SystemClock.elapsedRealtime() - latestAt > 5000) {
                status = "Open Home or start navigation to share"; continue
            }
            status = try { post(o); "Live · the audience sees this phone" }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { e.message ?: "Can't reach the server" }
        }
    }

    private suspend fun post(o: JSONObject) = withContext(Dispatchers.IO) {
        val c = URL("$BACKEND_URL/live/update").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.doOutput = true
            c.connectTimeout = 5000; c.readTimeout = 5000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("X-Demo-Key", key)
            c.outputStream.use { it.write(o.toString().toByteArray(Charsets.UTF_8)) }
            when (c.responseCode) {
                200, 204 -> Unit
                401 -> throw IOException("Wrong presenter key")
                404 -> throw IOException("Update the backend (live_demo.go)")
                503 -> throw IOException("Set DEMO_KEY on the server")
                else -> throw IOException("Server error ${c.responseCode}")
            }
        } finally { c.disconnect() }
    }
}

private fun JSONObject.putOrNull(k: String, v: Any?): JSONObject =
    put(k, when (v) { null -> JSONObject.NULL; is Double -> if (v.isFinite()) v else JSONObject.NULL
        is Float -> if (v.isFinite()) v.toDouble() else JSONObject.NULL; else -> v })

// Beacons this phone hears right now, with distance and the beacon's own health data
private fun liveBeaconsJson(beacons: List<RegisteredBeacon>, dist: Map<Long, Double>, raw: Map<Long, Int>,
                            tele: Map<LiveBeaconIdentity, BeaconTelemetry>): org.json.JSONArray =
    org.json.JSONArray().also { arr ->
        beacons.filter { it.id in dist }.forEach { b ->
            val t = tele[liveIdentity(b)]
            arr.put(JSONObject().put("id", b.id).put("minor", b.minor).put("label", b.label)
                .putOrNull("d", dist[b.id]).putOrNull("rssi", raw[b.id])
                .putOrNull("battery", t?.batteryPct).putOrNull("charging", t?.charging)
                .putOrNull("temp", t?.tempC).putOrNull("fan", t?.fanOn))
        }
    }

// The road exactly as this phone draws it
private fun roadJson(arrow: Float?, turnAt: Double?, turnDir: Int, items: List<RoadSideItem>, nearestId: Long?): JSONObject =
    JSONObject().putOrNull("arrow", arrow).putOrNull("turn_at", turnAt).put("turn_dir", turnDir)
        .put("items", org.json.JSONArray().also { arr ->
            items.forEach { i ->
                val kind = when { i.side == 0 -> "dest"; i.id == nearestId -> "nearest"; i.live -> "live"; else -> "off" }
                arr.put(JSONObject().put("label", i.label).put("badge", i.badge).put("s", i.s).put("side", i.side).put("kind", kind))
            }
        })

@Composable
private fun PresenterModeCard() {
    val context = LocalContext.current
    var keyText by remember { mutableStateOf(LiveRelay.key) }
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 2.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CastConnected, null, tint = Blue)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Presenter mode", color = Ink, fontWeight = FontWeight.Medium)
                    Text("Share this phone's beacons and directions live with the web demo", color = Muted, fontSize = 12.sp)
                }
                Switch(checked = LiveRelay.enabled, onCheckedChange = { LiveRelay.update(context, enabled = it, key = keyText) })
            }
            OutlinedTextField(
                value = keyText, onValueChange = { keyText = it; LiveRelay.update(context, key = it) },
                label = { Text("Presenter key") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
            )
            Text("Audience link: ${BACKEND_URL.removeSuffix("/")}/demo", color = Muted, fontSize = 12.sp)
            LiveRelay.status?.let {
                Text(it, color = if (it.startsWith("Live")) Green else Color(0xFFD97706), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}


// ───────────── Passenger: places & search ─────────────

private enum class PlaceCategory(val label: String, val icon: ImageVector, val color: Color, val types: Set<String>) {
    All("All", Icons.Default.Place, Ink, emptySet()),
    Gates("Gates", Icons.Default.Flight, Blue, setOf("GATE", "CHECK_IN", "BAGGAGE_CLAIM", "SECURITY")),
    Restrooms("Restrooms", Icons.Default.Wc, Color(0xFF0E9AA7), setOf("WC")),
    Elevators("Elevators & stairs", Icons.Default.Elevator, Color(0xFF7C5CFC), setOf("ELEVATOR", "ESCALATOR", "STAIRS")),
    Exits("Exits", Icons.Default.MeetingRoom, Color(0xFFE5484D), setOf("EXIT", "ENTRANCE")),
    Help("Help & info", Icons.Default.Info, Color(0xFF2E7D32), setOf("INFORMATION", "ATM", "PARKING", "ROOM", "OTHER")),
    Food("Food & shops", Icons.Default.Restaurant, Color(0xFFB36528), setOf("FOOD", "SHOP"))
}

private fun placeColor(type: String): Color =
    PlaceCategory.entries.firstOrNull { type in it.types }?.color ?: Muted

private fun placeIcon(type: String): ImageVector = when (type) {
    "GATE", "CHECK_IN" -> Icons.Default.Flight
    "WC" -> Icons.Default.Wc
    "ELEVATOR" -> Icons.Default.Elevator
    "ESCALATOR" -> Icons.Default.Escalator
    "STAIRS" -> Icons.Default.Stairs
    "EXIT" -> Icons.Default.MeetingRoom
    "ENTRANCE" -> Icons.Default.DoorFront
    "INFORMATION" -> Icons.Default.Info
    "FOOD" -> Icons.Default.Restaurant
    "SHOP" -> Icons.Outlined.ShoppingBag
    "ATM" -> Icons.Default.LocalAtm
    "PARKING" -> Icons.Default.LocalParking
    "SECURITY" -> Icons.Default.Security
    "BAGGAGE_CLAIM" -> Icons.Outlined.Luggage
    else -> Icons.Default.Place
}

private fun placeTypeLabel(type: String): String = when (type) {
    "WC" -> "Restroom"
    "INFORMATION" -> "Information"
    "FOOD" -> "Food & drink"
    "CHECK_IN" -> "Check-in"
    "BAGGAGE_CLAIM" -> "Baggage claim"
    else -> type.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}

// Everyday words people type, mapped to place types
private val placeSynonyms = mapOf(
    "WC" to listOf("restroom", "toilet", "bathroom", "washroom", "wc", "loo", "lavatory"),
    "ELEVATOR" to listOf("elevator", "lift"),
    "ESCALATOR" to listOf("escalator"),
    "STAIRS" to listOf("stairs", "stairway", "steps"),
    "EXIT" to listOf("exit", "way out", "emergency", "leave"),
    "ENTRANCE" to listOf("entrance", "entry", "door"),
    "INFORMATION" to listOf("information", "info", "help", "desk"),
    "FOOD" to listOf("food", "cafe", "café", "coffee", "restaurant", "eat", "drink"),
    "SHOP" to listOf("shop", "store", "duty free"),
    "GATE" to listOf("gate", "boarding", "flight")
)

private fun placeMatches(d: ServerDestination, q: String): Boolean {
    if (q.isEmpty()) return true
    val needle = q.lowercase()
    return d.name.lowercase().contains(needle) ||
            placeSynonyms[d.type].orEmpty().any { it.startsWith(needle) || needle.startsWith(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DestinationSearchScreen(initialCategory: PlaceCategory, onBack: () -> Unit, onPick: (ServerDestination) -> Unit) {
    var all by remember { mutableStateOf(AppCache.peekPlaces() ?: emptyList()) }
    var loading by remember { mutableStateOf(AppCache.peekPlaces() == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var category by remember(initialCategory) { mutableStateOf(initialCategory) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val context = LocalContext.current

    LaunchedEffect(retry) {
        if (all.isEmpty()) loading = true
        error = null
        try { all = AppCache.places(force = retry > 0) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Couldn't load places. Check the connection and try again." }
        finally { loading = false }
    }
    LaunchedEffect(Unit) { if (initialCategory == PlaceCategory.All) runCatching { focus.requestFocus() } }

    val q = query.trim()
    val results = all.filter { d -> (category == PlaceCategory.All || d.type in category.types) && placeMatches(d, q) }
        .sortedBy { it.name.lowercase() }

    Column(Modifier.fillMaxSize().background(Color(0xFFF6F8FC))) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back") }
            Text("Where to?", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        }
        OutlinedTextField(
            query, { query = it },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
            placeholder = { Text("Gate, restroom, café…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = if (query.isNotEmpty()) ({
                IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear search") }
            }) else null,
            singleLine = true, shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                focusedBorderColor = Blue, unfocusedBorderColor = Color(0xFFDCE3EE)
            )
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(PlaceCategory.entries) { c ->
                val selected = c == category
                FilterChip(
                    selected = selected,
                    onClick = { category = c },
                    label = { Text(c.label) },
                    leadingIcon = { Icon(c.icon, null, Modifier.size(18.dp), tint = if (selected) Color.White else c.color) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = c.color, selectedLabelColor = Color.White
                    )
                )
            }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null -> Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error!!, color = Danger, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { retry++ }) { Text("Retry") }
            }
            results.isEmpty() -> Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Search, null, tint = Muted, modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(8.dp))
                Text(if (q.isEmpty()) "Nothing in this category yet" else "No places match “$q”",
                    color = Ink, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Text("Try “restroom”, “exit” or a gate number", color = Muted, textAlign = TextAlign.Center)
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (q.isEmpty() && category == PlaceCategory.All) {
                    if (TripStore.saved.isNotEmpty()) {
                        item { SectionHeader("Saved") }
                        items(TripStore.saved, key = { "saved:" + destKey(it) }) { d ->
                            PlaceRow(d) { keyboard?.hide(); TripStore.addRecent(context, d); onPick(d) }
                        }
                    }
                    if (TripStore.recent.isNotEmpty()) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { SectionHeader("Recent") }
                                TextButton(onClick = { TripStore.clearRecent(context) }) { Text("Clear") }
                            }
                        }
                        items(TripStore.recent, key = { "recent:" + destKey(it) }) { d ->
                            PlaceRow(d) { keyboard?.hide(); TripStore.addRecent(context, d); onPick(d) }
                        }
                    }
                    if (TripStore.saved.isNotEmpty() || TripStore.recent.isNotEmpty()) item { SectionHeader("All places") }
                }
                items(results, key = { "${it.kind}:${it.id}" }) { d ->
                    PlaceRow(d) { keyboard?.hide(); TripStore.addRecent(context, d); onPick(d) }
                }
            }
        }
    }
}

@Composable
private fun PlaceRow(d: ServerDestination, onClick: () -> Unit) {
    val color = placeColor(d.type)
    Row(
        Modifier.fillMaxWidth().shadow(1.dp, RoundedCornerShape(16.dp))
            .background(Color.White, RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).background(color.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(placeIcon(d.type), null, tint = color)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(d.name, fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${placeTypeLabel(d.type)} · ${d.floorName}", color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (d.name.contains("accessible", ignoreCase = true))
            Icon(Icons.Default.Accessible, "Wheelchair accessible", tint = Blue, modifier = Modifier.padding(end = 4.dp))
        Icon(Icons.Default.ChevronRight, null, tint = Muted)
    }
}

@Composable
private fun QuickPlaces(onQuick: (PlaceCategory) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            PlaceCategory.Restrooms to "Restroom",
            PlaceCategory.Elevators to "Elevator",
            PlaceCategory.Exits to "Exit"
        ).forEach { (c, label) ->
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color.White)
                    .clickable { onQuick(c) }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.size(36.dp).background(c.color.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(c.icon, null, tint = c.color, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(label, color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SettingSwitch(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Blue)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Muted, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
// ───────────── Home: live "walking corridor" ─────────────

private data class CorridorPin(
    val beacon: RegisteredBeacon,
    val distance: Double?,   // estimated metres; null = not heard right now
    val trend: Int,          // -1 getting closer, 0 steady, 1 moving away
    val left: Boolean        // side of the road (fixed per beacon so pins don't jump)
)

// Rough RSSI -> metres (log-distance model, n = 2.5). txAt1m = calibrated RSSI at 1 m from the DB.
private fun corridorMetres(filteredRssi: Double, txAt1m: Int): Double {
    val tx = if (txAt1m in -100..-30) txAt1m else -59
    return Math.pow(10.0, (tx - filteredRssi) / 25.0).coerceIn(0.2, 50.0)
}

private fun corridorDistanceText(d: Double): String = if (UnitPrefs.feet) {
    val ft = d * FT_PER_M
    if (ft < 3.0) "< 3 ft" else String.format(java.util.Locale.US, "%.0f ft", ft)
} else when {
    d < 1.0 -> "< 1 m"
    d < 10.0 -> String.format(java.util.Locale.US, "%.1f m", d)
    else -> String.format(java.util.Locale.US, "%.0f m", d)
}

@Composable
private fun HomeScreen(onCategory: (PlaceType) -> Unit, onSearch: () -> Unit, onNavigate: (String) -> Unit,
                       onSignOut: () -> Unit, onLiveSignals: () -> Unit, onBeacon: (RegisteredBeacon) -> Unit,
                       onProfile: () -> Unit, onQuick: (PlaceCategory) -> Unit = {},
                       onGate: (ServerDestination) -> Unit = {}, onPlace: (ServerDestination) -> Unit = {}) {
    var beacons by remember { mutableStateOf(AppCache.peekBeacons() ?: emptyList()) }
    var loading by remember { mutableStateOf(AppCache.peekBeacons() == null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        if (beacons.isEmpty()) loading = true
        loadError = null
        try { beacons = AppCache.beacons(force = reload > 0) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { if (beacons.isEmpty()) loadError = "Can't reach the server. Check Wi-Fi and that the backend is running." }
        finally { loading = false }
    }
    var mapGraph by remember { mutableStateOf(AppCache.peekGraph()) }
    var mapPlaces by remember { mutableStateOf(AppCache.peekPlaces() ?: emptyList()) }
    LaunchedEffect(Unit) {
        AppCache.prefetch()   // Search and navigation then open instantly
        mapGraph = AppCache.peekGraph() ?: mapGraph
        mapPlaces = AppCache.peekPlaces() ?: mapPlaces
    }

    val context = LocalContext.current
    val tracker = remember(context) { MotionTracker(context) }
    val homeFloor = beacons.firstOrNull()?.floorId
    val mapHeading = remember(homeFloor) { homeFloor?.let { MapHeading.heading(context, it) } }
    val mapMirrored = remember(homeFloor) { homeFloor?.let { MapHeading.mirrored(context, it) } ?: false }
    DisposableEffect(tracker) { tracker.start(); onDispose { tracker.stop() } }
    val controller = remember(context, beacons) { ForegroundBeaconScanner(context, beacons) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (controller.hasPermissions()) controller.start() else controller.permissionDenied()
    }
    fun startScan() {
        val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
        val locationOn = if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled
        else lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)
        if (!locationOn) {
            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        if (controller.hasPermissions()) controller.start() else permissionLauncher.launch(controller.neededPermissions())
    }
    LaunchedEffect(controller, loading) {
        if (!loading && beacons.isNotEmpty() && controller.hasPermissions()) controller.start()
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(controller, owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) { controller.stop(); tracker.stop() }
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tracker.start()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && !controller.scanning &&
                beacons.isNotEmpty() && controller.hasPermissions()) controller.start()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); controller.stop() }
    }

    val haptics = LocalHapticFeedback.current
    val smoothed = remember(controller) { mutableMapOf<Long, Double>() }
    val history = remember(controller) { mutableMapOf<Long, ArrayDeque<Double>>() }
    var pins by remember(controller) { mutableStateOf<List<CorridorPin>>(emptyList()) }
    var arrivedId by remember(controller) { mutableStateOf<Long?>(null) }
    var selectedId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(controller) {
        val ordered = beacons.sortedBy { it.id }
        while (true) {
            controller.checkWhileScanning()
            val now = android.os.SystemClock.elapsedRealtime()
            val fresh = if (controller.scanning)
                controller.snapshot().filterValues { isLiveReadingFresh(now, it.seenAt) } else emptyMap()
            pins = ordered.mapIndexed { index, b ->
                val reading = fresh[LiveBeaconIdentity(b.uuid.lowercase(java.util.Locale.ROOT), b.major, b.minor)]
                if (reading == null) {
                    smoothed.remove(b.id); history.remove(b.id)
                    CorridorPin(b, null, 0, index % 2 == 0)
                } else {
                    val raw = corridorMetres(reading.filtered, b.txPower)
                    val d = smoothed[b.id]?.let { it * 0.6 + raw * 0.4 } ?: raw
                    smoothed[b.id] = d
                    val h = history.getOrPut(b.id) { ArrayDeque() }
                    h.addLast(d); if (h.size > 6) h.removeFirst()   // ~3 s of history
                    val change = d - h.first()
                    val trend = when { h.size < 4 -> 0; change < -0.4 -> -1; change > 0.4 -> 1; else -> 0 }
                    CorridorPin(b, d, trend, index % 2 == 0)
                }
            }
            val nearest = pins.filter { it.distance != null }.minByOrNull { it.distance!! }
            val closeNow = nearest?.takeIf { it.distance!! < 1.0 }?.beacon?.id
            arrivedId = when {
                closeNow != null -> {
                    if (closeNow != arrivedId) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    closeNow
                }
                nearest == null || nearest.distance!! > 1.6 -> null
                else -> arrivedId.takeIf { it == nearest.beacon.id }
            }
            delay(500)
        }
    }

    val heard = pins.filter { it.distance != null }
    val nearest = heard.minByOrNull { it.distance!! }
    val silent = pins.filter { it.distance == null }

    // ── road view: the main corridor (map +x) is the road; you are the arrow ──
    val homePos = if (heard.size >= 2) estimatePosition(heard.map { it.beacon to it.distance!! }) else null
    val headingNow = if (tracker.lowAccuracy) null else tracker.heading
    val corridorRel: Double? = if (headingNow != null && mapHeading != null) relDeg(headingNow, mapHeading) else null
    val reversed = corridorRel != null && kotlin.math.abs(corridorRel) > 90.0
    // No map direction yet → the road points where you faced when you opened Home (tap the road to re-centre)
    var roadRef by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(tracker.heading != null) { if (roadRef == null) roadRef = tracker.heading }
    val roadArrow: Float? = corridorRel?.let { (if (reversed) relDeg(headingNow!!, normDeg(mapHeading!! + 180.0)) else it).toFloat() }
        ?: tracker.heading?.let { hd -> roadRef?.let { relDeg(hd, it).toFloat() } }
    val roadAll = if (!NavPrefs.roadBeacons) emptyList() else heard.mapIndexed { i, p ->
        val color = if (p.beacon.id == nearest?.beacon?.id) Blue else Green
        if (homePos != null) {
            var along = p.beacon.x - homePos.first
            var lat = p.beacon.y - homePos.second
            if (mapMirrored) lat = -lat
            if (reversed) { along = -along; lat = -lat }
            RoadSideItem(p.beacon.id, p.beacon.label, "${p.beacon.minor}", along, if (lat >= 0) -1 else 1, color)
        } else RoadSideItem(p.beacon.id, p.beacon.label, "${p.beacon.minor}", p.distance!!, if (i % 2 == 0) -1 else 1, color)
    }
    val roadAhead = roadAll.filter { it.s >= -0.4 }.map { it.copy(s = it.s.coerceAtLeast(1.6)) }
    val roadBehind = roadAll.filter { it.s < -0.4 }
    val nearestWhere: String? = nearest?.let { n ->
        val d = n.distance
        if (d != null && homePos != null && headingNow != null && mapHeading != null) {
            val r = relDeg(mapToBearing(n.beacon.x - homePos.first, n.beacon.y - homePos.second, mapHeading, mapMirrored), headingNow)
            val word = when {
                kotlin.math.abs(r) < 30.0 -> "straight ahead"
                kotlin.math.abs(r) > 150.0 -> "behind you"
                r > 0 -> "on your right"
                else -> "on your left"
            }
            "${corridorDistanceText(d)} · $word"
        } else null
    }

    // Presenter mode: share what Home shows
    LaunchedEffect(pins) {
        if (!LiveRelay.enabled) return@LaunchedEffect
        val raw = controller.snapshot().let { snap -> beacons.associate { b -> b.id to snap[liveIdentity(b)]?.raw } }
            .filterValues { it != null }.mapValues { it.value!! }
        LiveRelay.publish(JSONObject().put("screen", "home").putOrNull("floor_id", homeFloor)
            .put("beacons", liveBeaconsJson(beacons, heard.associate { it.beacon.id to it.distance!! }, raw, controller.telemetrySnapshot()))
            .putOrNull("position", homePos?.let { JSONObject().put("x", it.first).put("y", it.second) })
            .putOrNull("heading", tracker.heading).put("low_accuracy", tracker.lowAccuracy)
            .putOrNull("map_heading", mapHeading).put("mirrored", mapMirrored)
            .put("walking", tracker.walking).put("steps", tracker.steps)
            .putOrNull("nearest", nearest?.let { n -> JSONObject().put("label", n.beacon.label).putOrNull("d", n.distance).putOrNull("where", nearestWhere) })
            .put("road", roadJson(roadArrow, null, 0, roadAhead, nearest?.beacon?.id))
            .put("behind", org.json.JSONArray(roadBehind.map { it.label }))
            .put("nav", JSONObject.NULL))
    }

    Column(Modifier.fillMaxSize().background(Color(0xFFF6F8FC)).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Hello 👋", color = Muted, fontSize = 14.sp)
                Text("Your walk", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            }
            ScanStatusChip(controller.scanning, heard.size)
        }
        Spacer(Modifier.height(12.dp))

        Row(
            Modifier.fillMaxWidth().height(50.dp).shadow(1.dp, RoundedCornerShape(14.dp))
                .background(Color.White, RoundedCornerShape(14.dp)).clickable(onClick = onSearch)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, null, tint = Muted)
            Spacer(Modifier.width(10.dp))
            Text("Where do you want to go?", color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(12.dp))
        TripBanner(onGate)
        QuickPlaces(onQuick)
        Spacer(Modifier.height(12.dp))
        NearestCard(
            nearest = nearest,
            arrived = nearest != null && nearest.beacon.id == arrivedId,
            scanning = controller.scanning,
            error = controller.error,
            onStart = { startScan() },
            onOpen = { nearest?.let { onBeacon(it.beacon) } },
            where = nearestWhere
        )
        Spacer(Modifier.height(12.dp))

        Box(Modifier.fillMaxWidth().height(440.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFFF4F7FB))) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                loadError != null -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(loadError!!, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { reload++ }) { Text("Retry") }
                }
                beacons.isEmpty() -> Text("No beacons registered for this location yet.", color = Muted,
                    textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                else -> {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { roadRef = tracker.heading } }) {
                                RoadView(arrowDeg = roadArrow, turnAt = null, turnDir = 0, items = roadAhead,
                                    walking = tracker.walking, accent = Blue)
                            }
                            MarkerToggle(Modifier.align(Alignment.TopEnd).padding(10.dp))
                        }
                        Text(
                            when {
                                roadBehind.isNotEmpty() -> "Behind you: " + roadBehind.joinToString { it.label }
                                homePos == null && heard.isNotEmpty() -> "Walk near 2 beacons to see which side they're on"
                                tracker.heading == null -> "This phone has no compass, so the arrow can't turn"
                                tracker.lowAccuracy -> "Compass needs calibrating: wave the phone in a figure 8"
                                mapHeading == null -> "The arrow turns with your compass · tap the road to point it ahead"
                                else -> "The road is the main corridor · the arrow is you"
                            },
                            color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2,
                            modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                    if (controller.scanning && heard.isEmpty()) Text(
                        "Walk around: nearby beacons will appear around you",
                        color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.TopCenter).padding(16.dp)
                            .background(Color.White.copy(alpha = .92f), RoundedCornerShape(10.dp)).padding(8.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        NearbyList(pins, arrivedId, onBeacon)
        Text(
            if (controller.scanning && silent.isNotEmpty()) "Out of range: " + silent.joinToString { it.beacon.label } else " ",
            color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = 10.dp)
        )
    }
}

@Composable
private fun ScanStatusChip(scanning: Boolean, count: Int) {
    val color = if (scanning) Green else Muted
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = .12f)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(if (scanning) "Live · $count" else "Off", color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun NearestCard(nearest: CorridorPin?, arrived: Boolean, scanning: Boolean, error: String?,
                        onStart: () -> Unit, onOpen: () -> Unit, where: String? = null) {
    val needsStart = !scanning || error != null
    val bg by animateColorAsState(when { needsStart -> Ink; arrived -> Green; else -> Blue }, label = "nearestBg")
    val d = nearest?.distance
    val (title, subtitle) = when {
        error != null -> "Scanner is off" to error
        !scanning -> "Tap to find where you are" to "Uses the Bluetooth beacons around you"
        nearest == null || d == null -> "Looking for beacons…" to "Walk around a little"
        arrived -> "You're at ${nearest.beacon.label}" to "Right next to you"
        else -> "Near ${nearest.beacon.label}" to (where ?: ("About ${corridorDistanceText(d)} away" +
                when (nearest.trend) { -1 -> " · getting closer"; 1 -> " · moving away"; else -> "" }))
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(bg)
            .clickable { if (needsStart) onStart() else if (nearest != null) onOpen() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).background(Color.White.copy(alpha = .18f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(when { needsStart -> Icons.Default.Bluetooth; arrived -> Icons.Default.CheckCircle; else -> Icons.Default.NearMe },
                null, tint = Color.White)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Color.White.copy(alpha = .85f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!needsStart && nearest != null) Icon(Icons.Default.ChevronRight, null, tint = Color.White)
    }
}

@Composable
private fun CorridorView(pins: List<CorridorPin>, arrivedId: Long?, selectedId: Long?,
                         onSelect: (Long) -> Unit, onOpen: (RegisteredBeacon) -> Unit) {
    val maxMetres = 15.0
    val transition = rememberInfiniteTransition(label = "corridor")
    val pulse by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "pulse")
    val flow by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "flow")
    val tickPaint = remember { android.graphics.Paint().apply { isAntiAlias = true; color = 0xFF9AA8BF.toInt(); textAlign = android.graphics.Paint.Align.RIGHT } }
    val youPaint = remember { android.graphics.Paint().apply { isAntiAlias = true; color = 0xFF071027.toInt(); textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true } }
    val nearestId = pins.filter { it.distance != null }.minByOrNull { it.distance!! }?.beacon?.id

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val roadHalf = 34.dp
        val dotSize = 30.dp
        val heightPx = constraints.maxHeight.toFloat()
        val topPx = with(density) { 40.dp.toPx() }
        val userPx = heightPx - with(density) { 64.dp.toPx() }
        // sqrt scale: gives more room to the near beacons, which matter most
        fun yFor(d: Double): Float =
            userPx - (userPx - topPx) * kotlin.math.sqrt(d.coerceIn(0.0, maxMetres) / maxMetres).toFloat()

        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val half = roadHalf.toPx()
            // road surface + edges
            drawRect(Color(0xFFEFF3FA), Offset(cx - half, 0f), androidx.compose.ui.geometry.Size(half * 2, size.height))
            drawLine(Color(0xFFB8C4D8), Offset(cx - half, 0f), Offset(cx - half, size.height), 4.dp.toPx())
            drawLine(Color(0xFFB8C4D8), Offset(cx + half, 0f), Offset(cx + half, size.height), 4.dp.toPx())
            // flowing centre dashes
            val dash = 16.dp.toPx(); val period = dash + 14.dp.toPx()
            var y = size.height + period - flow * period
            while (y > -period) {
                drawLine(Color(0xFFC9D3E3), Offset(cx, y), Offset(cx, y - dash), 3.dp.toPx(), cap = StrokeCap.Round)
                y -= period
            }
            // distance markers
            tickPaint.textSize = 10.sp.toPx(); youPaint.textSize = 12.sp.toPx()
            listOf(1, 3, 5, 10, 15).forEach { m ->
                val ty = yFor(m.toDouble())
                drawLine(Color(0xFFD5DDEA), Offset(cx - half, ty), Offset(cx + half, ty), 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                drawContext.canvas.nativeCanvas.drawText("$m m", cx + half - 4.dp.toPx(), ty - 4.dp.toPx(), tickPaint)
            }
            // you (pulsing)
            drawCircle(Blue.copy(alpha = 0.28f * (1f - pulse)), 14.dp.toPx() + 28.dp.toPx() * pulse, Offset(cx, userPx))
            drawCircle(Color.White, 13.dp.toPx(), Offset(cx, userPx))
            drawCircle(Blue, 9.dp.toPx(), Offset(cx, userPx))
            drawContext.canvas.nativeCanvas.drawText("You", cx, userPx + 32.dp.toPx(), youPaint)
        }

        // place pins, pushing them apart if two on the same side are too close
        val minGapPx = with(density) { 60.dp.toPx() }
        val targetY = HashMap<Long, Float>()
        for (side in listOf(true, false)) {
            var last = Float.MAX_VALUE
            pins.filter { it.left == side && it.distance != null }.sortedBy { it.distance }.forEach { p ->
                var py = yFor(p.distance!!)
                if (py > last - minGapPx) py = last - minGapPx
                py = py.coerceAtLeast(topPx)
                targetY[p.beacon.id] = py
                last = py
            }
        }
        val sideWidth = maxWidth / 2 - roadHalf + dotSize / 2 - 6.dp
        pins.filter { it.distance != null }.forEach { p ->
            key(p.beacon.id) {
                val animY by animateFloatAsState(targetY.getValue(p.beacon.id),
                    spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow), label = "pinY")
                val x = if (p.left) 6.dp else maxWidth / 2 + roadHalf - dotSize / 2
                BeaconPin(
                    p, nearest = p.beacon.id == nearestId, arrived = p.beacon.id == arrivedId,
                    selected = p.beacon.id == selectedId,
                    modifier = Modifier.width(sideWidth).offset(x = x, y = with(density) { animY.toDp() } - 26.dp),
                    onClick = { onSelect(p.beacon.id) }, onOpen = { onOpen(p.beacon) }
                )
            }
        }
    }
}

@Composable
private fun BeaconPin(p: CorridorPin, nearest: Boolean, arrived: Boolean, selected: Boolean, modifier: Modifier,
                      onClick: () -> Unit, onOpen: () -> Unit) {
    val d = p.distance ?: return
    val strength = when { d < 2.0 -> Green; d < 6.0 -> Color(0xFFF5A524); else -> Color(0xFFE5484D) }
    val dotColor by animateColorAsState(when { arrived -> Green; nearest -> Blue; else -> Color(0xFF8C99B0) }, label = "dot")
    val trend = when (p.trend) { -1 -> " · closer"; 1 -> " · farther"; else -> "" }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (p.left) {
            PinCard(p, d, strength, trend, nearest, selected, Modifier.weight(1f), onClick, onOpen)
            Spacer(Modifier.width(6.dp))
            PinDot(p.beacon.minor, dotColor, nearest)
        } else {
            PinDot(p.beacon.minor, dotColor, nearest)
            Spacer(Modifier.width(6.dp))
            PinCard(p, d, strength, trend, nearest, selected, Modifier.weight(1f), onClick, onOpen)
        }
    }
}

@Composable
private fun PinDot(minor: Int, color: Color, nearest: Boolean) {
    Box(
        Modifier.size(30.dp).shadow(if (nearest) 6.dp else 2.dp, CircleShape).background(color, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text("$minor", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun PinCard(p: CorridorPin, d: Double, strength: Color, trend: String, nearest: Boolean, selected: Boolean,
                    modifier: Modifier, onClick: () -> Unit, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.shadow(if (nearest) 4.dp else 1.dp, shape)
            .background(if (selected) LightBlue else Color.White, shape)
            .border(1.dp, if (nearest) Blue else Color(0xFFE3E8F0), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalAlignment = if (p.left) Alignment.End else Alignment.Start
    ) {
        Text(p.beacon.label, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(strength, CircleShape))
            Spacer(Modifier.width(5.dp))
            Text(corridorDistanceText(d) + trend, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Text("Open details ›", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp).clickable(onClick = onOpen))
    }
}
@Composable
private fun RegisteredHomeMap(onBeacon: (RegisteredBeacon) -> Unit) {
    var beacons by remember { mutableStateOf<List<RegisteredBeacon>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    var floor by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(retry) {
        loading = true; error = null
        try {
            beacons = requestRegisteredBeacons()
            if (beacons.none { it.floorId == floor }) floor = beacons.firstOrNull()?.floorId
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { beacons = emptyList(); error = "Could not load your registered ESP32s." }
        finally { loading = false }
    }
    if (loading) CircularProgressIndicator()
    error?.let {
        Text(it, color = MaterialTheme.colorScheme.error)
        OutlinedButton(onClick = { retry++ }) { Text("Reload devices") }
    }
    if (!loading && error == null) {
        if (beacons.isEmpty()) Text("No active ESP32s registered for this location.", color = Muted)
        else {
            val floors = beacons.map { it.floorId }.distinct()
            if (floors.size > 1) AdminChoice("Floor", floor?.toString(), floors.map { it.toString() to "Floor ID $it" }, true) { floor = it.toLong() }
            UserLiveBeaconMap(beacons.filter { it.floorId == floor }, emptySet(), null, null, onBeacon)
            Text("${beacons.size} registered devices. Tap a marker or use search to open live readings.", color = Muted, fontSize = 12.sp)
            Text("Marker positions come from MySQL. Measure and update these coordinates before using them as real floor positions.", color = Muted, fontSize = 12.sp)
        }
    }
}
@Composable private fun CategoryButton(type: PlaceType, click: () -> Unit) {
    Column(Modifier.width(66.dp).clickable(onClick = click), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).background(type.color.copy(alpha = .1f), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) { Icon(type.icon, null, tint = type.color, modifier = Modifier.size(28.dp)) }
        Text(type.label, color = Ink, fontSize = 10.sp, lineHeight = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 5.dp))
    }
}

@Composable
private fun AirportMap(modifier: Modifier, onNavigate: (String) -> Unit) {
    Box(modifier.fillMaxWidth().background(Color(0xFFEAF1FA))) {
        Canvas(Modifier.fillMaxSize()) {
            repeat(7) { i -> drawRect(if (i % 2 == 0) Color(0xFFD8E4F1) else Color(0xFFF3F7FB), Offset(i * size.width / 7, (i % 3) * size.height / 8), androidx.compose.ui.geometry.Size(size.width / 9, size.height * .65f)) }
            repeat(6) { i -> drawLine(Color.White, Offset(0f, i * size.height / 6), Offset(size.width, (i + 1) * size.height / 7), 4f) }
        }
        MapLabel(Icons.Default.Flight, "Gate A1", Modifier.align(Alignment.TopStart).padding(42.dp)) { onNavigate("Gate A1") }
        MapLabel(Icons.Default.Flight, "Gate A3", Modifier.align(Alignment.TopEnd).padding(40.dp)) { onNavigate("Gate A3") }
        MapLabel(Icons.Default.Restaurant, "Restaurant", Modifier.align(Alignment.BottomCenter).padding(28.dp)) { onNavigate("Restaurant") }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = RoundedCornerShape(12.dp), shadowElevation = 4.dp) { Text("Demo airport map", Modifier.padding(12.dp), fontWeight = FontWeight.Bold) }
            Box(Modifier.padding(top = 7.dp).size(58.dp).background(Blue.copy(alpha = .2f), CircleShape), contentAlignment = Alignment.Center) { Box(Modifier.size(28.dp).background(Blue, CircleShape)) }
        }
        FloatingActionButton({ onNavigate("Gate C7") }, Modifier.align(Alignment.BottomEnd).padding(20.dp), containerColor = Color.White, contentColor = Blue) { Icon(Icons.Default.Navigation, "Navigate") }
    }
}
@Composable private fun MapLabel(icon: ImageVector, text: String, modifier: Modifier, click: () -> Unit) {
    Column(modifier.clickable(onClick = click), horizontalAlignment = Alignment.CenterHorizontally) { Icon(icon, null, tint = Muted); Text(text, color = Muted, fontSize = 12.sp) }
}
@Composable
private fun MainBottomBar(selected: Int = 0, onHome: () -> Unit = {}, onSearch: () -> Unit = {},
                          onLive: () -> Unit = {}, onProfile: () -> Unit = {}) {
    val items: List<Triple<ImageVector, String, () -> Unit>> = listOf(
        Triple(Icons.Default.Home, "Home", onHome),
        Triple(Icons.Default.Search, "Search", onSearch),
        Triple(Icons.Default.Flight, "My trip", onLive),
        Triple(Icons.Outlined.Person, "Profile", onProfile)
    )
    NavigationBar(containerColor = Color.White) {
        items.forEachIndexed { i, (icon, label, action) ->
            NavigationBarItem(
                selected = i == selected,
                onClick = action,
                icon = { Icon(icon, label) },
                label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(selectedIconColor = Blue, selectedTextColor = Blue, indicatorColor = LightBlue)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProfileScreen(onBack: () -> Unit, onSignOut: () -> Unit) {
    val email = BackendSession.email.orEmpty()
    val context = LocalContext.current
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmForget by remember { mutableStateOf(false) }
    val divider = Color(0xFFE5EAF2)
    Scaffold(
        containerColor = Color(0xFFF3F7FF),
        topBar = {
            TopAppBar(title = { Text("Profile & settings", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.Default.ArrowBack, "Back") } })
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Account
            Row(
                Modifier.fillMaxWidth().shadow(2.dp, RoundedCornerShape(18.dp)).background(Color.White, RoundedCornerShape(18.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(56.dp).background(LightBlue, CircleShape), contentAlignment = Alignment.Center) {
                    Text(email.firstOrNull()?.uppercaseChar()?.toString() ?: "?", color = Blue, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(email, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Passenger", color = Muted, fontSize = 13.sp)
                }
            }

            // Navigation
            SectionHeader("Navigation")
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 2.dp) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    SettingSwitch(Icons.Default.Accessible, "Step-free routes",
                        "Avoid stairs and escalators; use elevators and ramps", AccessibilityPrefs.stepFree) {
                        AccessibilityPrefs.update(context, stepFree = it)
                    }
                    HorizontalDivider(color = divider)
                    SettingSwitch(Icons.Default.Vibration, "Vibrate at turns",
                        "A short buzz before each turn and on arrival", AccessibilityPrefs.vibrate) {
                        AccessibilityPrefs.update(context, vibrate = it)
                    }
                    HorizontalDivider(color = divider)
                    SettingSwitch(Icons.Default.RecordVoiceOver, "Read directions aloud",
                        if (UnitPrefs.feet) "Spoken instructions such as “Turn left in 15 feet”" else "Spoken instructions such as “Turn left in 5 metres”",
                        AccessibilityPrefs.speak) {
                        AccessibilityPrefs.update(context, speak = it)
                    }
                    HorizontalDivider(color = divider)
                    SettingSwitch(Icons.Default.LightMode, "Keep screen on while navigating",
                        "The screen won't turn off during directions", NavPrefs.keepScreenOn) {
                        NavPrefs.update(context, keepScreenOn = it)
                    }
                    HorizontalDivider(color = divider)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DirectionsWalk, null, tint = Blue)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Walking speed", color = Ink, fontWeight = FontWeight.Medium)
                                Text("Used for the time estimates", color = Muted, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Relaxed" to 0.9, "Normal" to 1.2, "Fast" to 1.5).forEach { (label, speed) ->
                                FilterChip(selected = kotlin.math.abs(NavPrefs.walkSpeed - speed) < 0.01,
                                    onClick = { NavPrefs.update(context, walkSpeed = speed) }, label = { Text(label) })
                            }
                        }
                    }
                }
            }
            VoiceTestButton()

            // Display
            SectionHeader("Display")
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 2.dp) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    SettingSwitch(Icons.Default.Straighten, "Use feet",
                        if (UnitPrefs.feet) "Distances in feet" else "Distances in metres", UnitPrefs.feet) {
                        UnitPrefs.update(context, it)
                    }
                    HorizontalDivider(color = divider)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Navigation, null, tint = Blue)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Your position on the road", color = Ink, fontWeight = FontWeight.Medium)
                                Text("The arrow turns with your compass", color = Muted, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("both" to "Dot + arrow", "arrow" to "Arrow", "dot" to "Blue dot").forEach { (key, label) ->
                                FilterChip(selected = NavPrefs.marker == key, onClick = { NavPrefs.setMarker(context, key) }, label = { Text(label) })
                            }
                        }
                    }
                    HorizontalDivider(color = divider)
                    SettingSwitch(Icons.Default.Bluetooth, "Show beacons along the road",
                        "Beacons appear on the left and right as you walk", NavPrefs.roadBeacons) {
                        NavPrefs.update(context, roadBeacons = it)
                    }
                }
            }

            // Data & privacy
            SectionHeader("Data & privacy")
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 2.dp) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    SettingAction(Icons.Default.Explore, "Reset compass direction", "Set it again from the navigation screen") {
                        MapHeading.clearAll(context); notice = "Compass direction reset."
                    }
                    HorizontalDivider(color = divider)
                    SettingAction(Icons.Default.History, "Clear recent places", "${TripStore.recent.size} saved") {
                        TripStore.clearRecent(context); notice = "Recent places cleared."
                    }
                    HorizontalDivider(color = divider)
                    SettingAction(Icons.Outlined.Lock, "Forget saved password", "Used by “Remember me”") { confirmForget = true }
                }
            }
            notice?.let { Text(it, color = Green, fontSize = 13.sp) }

            // Motion sensors on this phone
            SectionHeader("Motion sensors")
            val sensorTracker = remember(context) { MotionTracker(context) }
            DisposableEffect(sensorTracker) { sensorTracker.start(); onDispose { sensorTracker.stop() } }
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 2.dp) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Everything your phone has is used together.", color = Muted, fontSize = 12.sp)
                    sensorTracker.sensors.forEach { (name, ok) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Cancel, null,
                                tint = if (ok) Green else Color(0xFFB8C2D3), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(name, color = if (ok) Ink else Muted, fontSize = 14.sp)
                        }
                    }
                    HorizontalDivider(color = divider)
                    Text("Direction: ${sensorTracker.headingSource}" +
                            (sensorTracker.heading?.let { " · now ${it.toInt()}°" } ?: ""), color = Ink, fontSize = 13.sp)
                    Text("Steps: ${sensorTracker.stepSource} · ${sensorTracker.steps} counted here" +
                            (if (sensorTracker.walking) " · walking" else ""), color = Ink, fontSize = 13.sp)
                    sensorTracker.altitudeChange?.let {
                        Text("Height change: ${"%.1f".format(it)} m", color = Ink, fontSize = 13.sp)
                    }
                }
            }

            // Live demo
            SectionHeader("Live demo")
            PresenterModeCard()

            // About
            SectionHeader("About")
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 2.dp) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    ProfileRow(Icons.Outlined.Storage, "Server", BACKEND_URL)
                    HorizontalDivider(color = divider)
                    ProfileRow(Icons.Outlined.Info, "Version", "1.0 demo")
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE5484D))
            ) { Text("Sign out", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text("Forget saved password?") },
            text = { Text("You'll need to type your password next time you sign in.") },
            confirmButton = { Button(onClick = { SavedLogin.clear(context); confirmForget = false; notice = "Saved password removed." }) { Text("Forget") } },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingAction(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Blue)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Muted, fontSize = 12.sp)
        }
        Icon(Icons.Default.ChevronRight, null, tint = Muted)
    }
}
@Composable
private fun ProfileRow(icon: ImageVector, label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Blue)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = Muted, fontSize = 12.sp)
            Text(value, color = Ink)
        }
    }
}
private data class ServerDestination(
    val id: Long,
    val name: String,
    val type: String,
    val floorId: Long,
    val floorName: String,
    val navigationNodeId: Long,
    val kind: String = "facility"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlacesScreen(category: PlaceType?, onBack: () -> Unit, onBeacon: (RegisteredBeacon) -> Unit,
                         query: String, onQueryChange: (String) -> Unit, onPlace: (ServerDestination) -> Unit) {
    var beacons by remember { mutableStateOf<List<RegisteredBeacon>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(retry) {
        loading = true; error = null; beacons = emptyList()
        try { beacons = requestRegisteredBeacons() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Could not load registered ESP32s. Check the backend connection." }
        finally { loading = false }
    }
    val matches = beacons.filter { beaconMatchesSearch(it, query) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Find an ESP32", fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.Default.ArrowBack, "Back") } })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(18.dp)) {
            OutlinedTextField(query, onQueryChange, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search Beacon 4 or a device name") },
                leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(15.dp))
            Spacer(Modifier.height(12.dp))
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { retry++ }) { Text("Retry") }
            }
            if (!loading && error == null && matches.isEmpty()) Text("No registered ESP32 matches this search.")
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(matches, key = { "beacon:${it.id}" }) { beacon ->
                    Surface(modifier = Modifier.fillMaxWidth().clickable { keyboard?.hide(); onBeacon(beacon) },
                        shape = RoundedCornerShape(16.dp), shadowElevation = 3.dp) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Memory, null, tint = Blue)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Beacon ${beacon.minor}", fontWeight = FontWeight.Bold)
                                Text(beacon.label, color = Muted)
                                Text("Open map and live signal", color = Muted, fontSize = 12.sp)
                            }
                            Icon(Icons.Default.ChevronRight, null)
                        }
                    }
                }
            }
        }
    }
}
// Demo airport location ID from the database. Later, use the selected building/location.
private const val DEMO_LOCATION_ID = 1

private suspend fun requestDestinations(query: String): List<ServerDestination> = withContext(Dispatchers.IO) {
    val encodedQuery = URLEncoder.encode(query, "UTF-8")
    val connection = URL("$BACKEND_URL/destinations?location_id=$DEMO_LOCATION_ID&q=$encodedQuery")
        .openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "GET"
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/json")
        if (connection.responseCode != 200) throw IOException("Destination request failed")
        val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val json = JSONObject(body)
        check(json.getInt("location_id") == DEMO_LOCATION_ID)
        val array = json.getJSONArray("destinations")
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            ServerDestination(
                id = item.getLong("id"), name = item.getString("name"),
                type = item.getString("type"), floorId = item.getLong("floor_id"),
                floorName = item.getString("floor_name"), navigationNodeId = item.getLong("navigation_node_id"),
                kind = item.optString("kind", "facility")
            )
        }
    } finally {
        connection.disconnect()
    }
}


@Composable
private fun NavigationScreen(destination: String, onBack: () -> Unit, onEnd: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.White).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Default.ArrowBack, "Back") }
            Text("Navigation to $destination", Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            IconButton({}) { Icon(Icons.Default.MoreVert, "More") }
        }
        DetailedRouteMap(destination)
        Spacer(Modifier.height(12.dp))
        Surface(Modifier.fillMaxWidth().height(112.dp), RoundedCornerShape(18.dp), shadowElevation = 5.dp) {
            Row(Modifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Metric(Icons.Outlined.Schedule, "8", "minutes", LightBlue, Blue, Modifier.weight(1f))
                VerticalDivider(Modifier.height(55.dp), color = Color(0xFFE5EAF2))
                Metric(Icons.Default.DirectionsWalk, "450", "meters", Color(0xFFDDF8ED), Green, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(12.dp))
        Surface(Modifier.fillMaxWidth().height(82.dp), RoundedCornerShape(16.dp), shadowElevation = 3.dp) {
            Row(Modifier.padding(horizontal = 17.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.TurnRight, null, tint = Blue, modifier = Modifier.size(38.dp)); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Text("Turn right onto Aviation Blvd", fontWeight = FontWeight.SemiBold); Text("in 150 meters", color = Muted) }; IconButton({}) { Icon(Icons.Default.VolumeUp, "Audio", tint = Blue) } }
        }
        Spacer(Modifier.weight(1f))
        Button(onEnd, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF1735))) { Icon(Icons.Default.StopCircle, null); Spacer(Modifier.width(9.dp)); Text("End Navigation") }
    }
}

@Composable
private fun DetailedRouteMap(destination: String) {
    Box(Modifier.fillMaxWidth().height(385.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFFEAF1F9))) {
        Canvas(Modifier.fillMaxSize()) {
            repeat(8) { i -> drawRect(if (i % 2 == 0) Color(0xFFD8E4F0) else Color(0xFFF3F7FB), Offset(i * size.width / 8, (i % 4) * 36f), androidx.compose.ui.geometry.Size(size.width / 10, size.height * .72f)) }
            val p = Path().apply { moveTo(size.width*.25f,size.height*.82f); cubicTo(size.width*.37f,size.height*.7f,size.width*.42f,size.height*.6f,size.width*.47f,size.height*.5f); cubicTo(size.width*.5f,size.height*.38f,size.width*.7f,size.height*.39f,size.width*.72f,size.height*.28f); cubicTo(size.width*.74f,size.height*.2f,size.width*.82f,size.height*.21f,size.width*.82f,size.height*.15f) }
            drawPath(p, Color.White, style = Stroke(14f)); drawPath(p, Blue, style = Stroke(7f))
        }
        MapLabel(Icons.Default.Security, "Security Check", Modifier.align(Alignment.TopStart).offset(42.dp, 118.dp)) {}
        MapLabel(Icons.Outlined.ShoppingBag, "Shops", Modifier.align(Alignment.CenterEnd).padding(62.dp)) {}
        MapLabel(Icons.Default.Wc, "Restrooms", Modifier.align(Alignment.BottomEnd).padding(64.dp)) {}
        Column(Modifier.align(Alignment.BottomStart).offset(70.dp, (-35).dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(36.dp).background(Blue, CircleShape), contentAlignment = Alignment.Center) { Box(Modifier.size(14.dp).background(Color.White, CircleShape)) }; Surface(shape = RoundedCornerShape(9.dp), shadowElevation = 3.dp) { Text("Your location", Modifier.padding(8.dp), fontSize = 11.sp) } }
        Column(Modifier.align(Alignment.TopEnd).padding(top = 34.dp, end = 47.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Default.LocationOn, null, tint = Color(0xFFED1936), modifier = Modifier.size(50.dp)); Surface(shape = RoundedCornerShape(12.dp), shadowElevation = 3.dp) { Row(Modifier.padding(9.dp)) { Icon(Icons.Default.Flight, null, tint = Blue); Text(destination, fontWeight = FontWeight.Bold) } } }
        Surface(Modifier.align(Alignment.CenterEnd).padding(10.dp), RoundedCornerShape(14.dp), shadowElevation = 4.dp) { Column { listOf("2F", "1F", "GF").forEach { floor -> Text(floor, color = if (floor == "1F") Color.White else Muted, modifier = Modifier.background(if (floor == "1F") Blue else Color.White).padding(horizontal = 15.dp, vertical = 10.dp)) } } }
        FloatingActionButton({}, Modifier.align(Alignment.BottomEnd).padding(16.dp), containerColor = Color.White, contentColor = Blue) { Icon(Icons.Default.Navigation, "Recenter") }
    }
}
@Composable private fun Metric(icon: ImageVector, value: String, unit: String, bg: Color, tint: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(43.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint) }; Text(value, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold); Text(unit, color = Muted, fontSize = 12.sp) }
}

// Backend address: saved on the phone, changeable from the login screen or the technician Account tab.
private object ServerConfig {
    private const val PREFS = "airnav_settings"
    private const val KEY = "backend_url"
    const val DEFAULT = "http://192.168.10.116:8080"
    var url by mutableStateOf(DEFAULT)
        private set
    fun load(context: android.content.Context) {
        url = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString(KEY, DEFAULT) ?: DEFAULT
    }
    fun save(context: android.content.Context, newUrl: String) {
        url = newUrl
        AppCache.clear()
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putString(KEY, newUrl).apply()
    }
}
private val BACKEND_URL: String get() = ServerConfig.url
// Accessibility preferences, saved on the phone. Used by navigation.
private object AccessibilityPrefs {
    private const val PREFS = "airnav_accessibility"
    var stepFree by mutableStateOf(false)
        private set
    var vibrate by mutableStateOf(true)
        private set
    var speak by mutableStateOf(false)
        private set
    private fun prefs(c: android.content.Context) =
        c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    fun load(c: android.content.Context) {
        val p = prefs(c)
        stepFree = p.getBoolean("step_free", false)
        vibrate = p.getBoolean("vibrate", true)
        speak = p.getBoolean("speak", false)
    }
    fun update(c: android.content.Context, stepFree: Boolean = this.stepFree,
               vibrate: Boolean = this.vibrate, speak: Boolean = this.speak) {
        this.stepFree = stepFree; this.vibrate = vibrate; this.speak = speak
        prefs(c).edit().putBoolean("step_free", stepFree).putBoolean("vibrate", vibrate)
            .putBoolean("speak", speak).apply()
    }
}

// Accepts "192.168.1.20", "192.168.1.20:8080" or "http://192.168.1.20:8080" and returns a clean base URL.
private fun normalizeServerUrl(input: String): String? {
    var s = input.trim().trimEnd('/')
    if (s.isEmpty()) return null
    if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
    val u = runCatching { URL(s) }.getOrNull() ?: return null
    if (u.host.isNullOrBlank() || u.host.contains(' ') || (u.path.isNotEmpty() && u.path != "/")) return null
    val port = if (u.port == -1 && u.protocol == "http") 8080 else u.port
    return if (port == -1) "${u.protocol}://${u.host}" else "${u.protocol}://${u.host}:$port"
}

private suspend fun testServer(url: String): Boolean = withContext(Dispatchers.IO) {
    val c = URL("$url/health").openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 4_000; c.readTimeout = 4_000; c.instanceFollowRedirects = false
        c.responseCode == 200
    } catch (_: IOException) { false } finally { c.disconnect() }
}

@Composable
private fun ServerSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(ServerConfig.url.removePrefix("http://")) }
    var testing by remember { mutableStateOf(false) }
    var ok by remember { mutableStateOf<Boolean?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val normalized = normalizeServerUrl(text)

    AlertDialog(
        onDismissRequest = { if (!testing) onDismiss() },
        icon = { Icon(Icons.Outlined.Storage, null) },
        title = { Text("Server address") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("The laptop running the backend, on the same Wi-Fi. On the laptop, run ipconfig and use the IPv4 Address.",
                    color = Muted, fontSize = 13.sp)
                OutlinedTextField(
                    text, { text = it; ok = null; message = null }, Modifier.fillMaxWidth(),
                    singleLine = true, shape = RoundedCornerShape(12.dp),
                    label = { Text("IP address") }, placeholder = { Text("192.168.1.20") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    isError = text.isNotBlank() && normalized == null
                )
                Text(normalized?.let { "Will use: $it" } ?: "Enter an address like 192.168.1.20", color = Muted, fontSize = 12.sp)
                OutlinedButton(
                    onClick = {
                        val target = normalized ?: return@OutlinedButton
                        testing = true; message = null
                        scope.launch {
                            val reachable = testServer(target)
                            testing = false; ok = reachable
                            message = if (reachable) "✓ Connected" else "✗ Can't reach it. Same Wi-Fi? Backend running? Windows Firewall?"
                        }
                    },
                    enabled = normalized != null && !testing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (testing) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
                    Text(if (testing) "Testing…" else "Test connection")
                }
                message?.let { Text(it, color = if (ok == true) Green else Color(0xFFE5484D), fontSize = 13.sp) }
            }
        },
        confirmButton = {
            Button(onClick = { normalized?.let { ServerConfig.save(context, it) }; onDismiss() },
                enabled = normalized != null && !testing) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !testing) { Text("Cancel") } }
    )
}


// Session token: kept in memory and in the app's private storage, so the user stays signed in.
private object BackendSession {
    private const val PREFS = "airnav_session"
    var token: String? = null
    var email: String? = null
    var technician: Boolean = false
    private fun prefs(c: android.content.Context) =
        c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    fun load(c: android.content.Context) {
        val p = prefs(c)
        token = p.getString("token", null)
        email = p.getString("email", null)
        technician = p.getBoolean("technician", false)
    }
    fun save(c: android.content.Context) {
        prefs(c).edit().putString("token", token).putString("email", email).putBoolean("technician", technician).apply()
    }
    fun clear(c: android.content.Context) {
        token = null; email = null; technician = false
        prefs(c).edit().clear().apply()
    }
}

private class LoginRejected(message: String) : Exception(message)

private suspend fun requestLogin(email: String, password: String): String =
    withContext(Dispatchers.IO) {
        val connection = URL("$BACKEND_URL/auth/login").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.setRequestProperty("Accept", "application/json")
            val body = JSONObject().put("email", email).put("password", password)
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status == 401) throw LoginRejected("Invalid email or password.")
            if (status !in 200..299) {
                throw LoginRejected("The server could not sign you in (HTTP $status). Try again.")
            }
            val token = JSONObject(text).optString("access_token")
            if (token.isBlank()) throw LoginRejected("The server returned no session token.")
            token
        } finally {
            connection.disconnect()
        }
    }
private val TechAccent = Color(0xFFE07A1F)

@Composable
private fun SectionHeader(text: String) {
    Text(text.uppercase(), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
}

@Composable
private fun RegistrationScreen(technician: Boolean, onBack: () -> Unit, onCreated: (String) -> Unit) {
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var employeeId by remember { mutableStateOf("") }
    var company by remember { mutableStateOf("") }
    var accessCode by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val accent = if (technician) TechAccent else Blue

    fun submit() {
        if (loading) return
        val cleanEmail = email.trim()
        val first = firstName.trim()
        val last = lastName.trim()
        error = when {
            technician && (first.isEmpty() || last.isEmpty()) -> "Enter your first and last name."
            first.length > 100 || last.length > 100 -> "Names must be at most 100 characters."
            cleanEmail.length > 150 || !android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches() -> "Enter a valid email address."
            technician && !Regex("^\\+?[0-9 ]{7,20}$").matches(phone.trim()) -> "Enter a valid phone number."
            technician && (employeeId.isBlank() || employeeId.trim().length > 50) -> "Enter your employee ID."
            technician && company.trim().length > 100 -> "Company must be at most 100 characters."
            password.codePointCount(0, password.length) < 15 || password.toByteArray(Charsets.UTF_8).size > 72 ->
                "Use at least 15 characters for your password."
            password != confirmation -> "Passwords do not match."
            technician && accessCode.isBlank() -> "Enter the technician access code."
            else -> null
        }
        if (error != null) return

        val body = JSONObject().put("first_name", first).put("last_name", last)
            .put("email", cleanEmail).put("password", password)
        if (technician) body.put("phone", phone.trim()).put("employee_id", employeeId.trim())
            .put("company", company.trim()).put("access_code", accessCode.trim())

        loading = true
        scope.launch {
            try {
                requestRegistration(body, technician)
                password = ""; confirmation = ""; accessCode = ""
                onCreated(cleanEmail)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LoginRejected) {
                error = e.message
            } catch (e: IOException) {
                error = "Cannot reach the server. Check Wi-Fi and that Go is running."
            } catch (e: Exception) {
                error = "Registration failed. Please try again."
            } finally {
                loading = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) submit() else error = "Allow local network access to reach the backend."
    }

    val eye: @Composable () -> Unit = {
        IconButton({ visible = !visible }) {
            Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Show password")
        }
    }
    val pwTransform = if (visible) VisualTransformation.None else PasswordVisualTransformation()

    Box(
        Modifier.fillMaxSize().background(Color(0xFFF3F7FF)).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            Modifier.fillMaxWidth().shadow(10.dp, RoundedCornerShape(26.dp))
                .background(Color.White, RoundedCornerShape(26.dp)).padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(64.dp).background(accent.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (technician) Icons.Outlined.Build else Icons.Outlined.PersonAdd, null, tint = accent, modifier = Modifier.size(32.dp))
            }
            Text(if (technician) "Technician registration" else "Create your account",
                color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, textAlign = TextAlign.Center)
            Text(if (technician) "Set up a staff account to install and manage beacons."
            else "Find gates, shops and services around the airport.",
                color = Muted, textAlign = TextAlign.Center)

            if (technician) {
                Row(Modifier.fillMaxWidth().background(accent.copy(alpha = .10f), RoundedCornerShape(12.dp)).padding(12.dp)) {
                    Icon(Icons.Outlined.Info, null, tint = accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("You need an access code from your administrator.", color = Ink, fontSize = 13.sp)
                }
            }

            SectionHeader("Personal details")
            AirportField(firstName, { firstName = it }, if (technician) "First name" else "First name (optional)", Icons.Outlined.Person, KeyboardType.Text)
            AirportField(lastName, { lastName = it }, if (technician) "Last name" else "Last name (optional)", Icons.Outlined.Person, KeyboardType.Text)

            if (technician) {
                SectionHeader("Work details")
                AirportField(phone, { phone = it }, "Phone number", Icons.Outlined.Phone, KeyboardType.Phone)
                AirportField(employeeId, { employeeId = it }, "Employee ID", Icons.Outlined.Badge, KeyboardType.Text)
                AirportField(company, { company = it }, "Company (optional)", Icons.Outlined.Business, KeyboardType.Text)
            }

            SectionHeader("Account")
            AirportField(email, { email = it }, "Email address", Icons.Outlined.Email, KeyboardType.Email)
            AirportField(password, { password = it }, "Password (15+ characters)", Icons.Outlined.Lock, KeyboardType.Password, eye, pwTransform)
            AirportField(confirmation, { confirmation = it }, "Repeat password", Icons.Outlined.Lock, KeyboardType.Password, eye, pwTransform)

            if (technician) {
                AirportField(accessCode, { accessCode = it }, "Technician access code", Icons.Outlined.Key, KeyboardType.Password,
                    transform = PasswordVisualTransformation())
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth()) }

            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 37 &&
                        context.checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") != PackageManager.PERMISSION_GRANTED) {
                        permissionLauncher.launch("android.permission.ACCESS_LOCAL_NETWORK")
                    } else submit()
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent)
            ) {
                if (loading) { CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)) }
                Text(when {
                    loading -> "Creating account..."
                    technician -> "Register as technician"
                    else -> "Create account"
                }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Text("Already have an account?", color = Muted)
            TextButton(onClick = onBack, enabled = !loading) { Text("Sign in", fontWeight = FontWeight.SemiBold, color = accent) }
        }
    }
}

private suspend fun requestRegistration(body: JSONObject, technician: Boolean) =
    withContext(Dispatchers.IO) {
        val path = if (technician) "/auth/register-technician" else "/auth/register"
        val connection = URL("$BACKEND_URL$path").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val serverMessage = runCatching { JSONObject(response).optString("error") }.getOrNull()?.takeIf { it.isNotBlank() }
            when (status) {
                201 -> Unit
                409 -> throw LoginRejected(serverMessage ?: "An account with this email already exists. Sign in instead.")
                400, 403 -> throw LoginRejected(serverMessage ?: "Check your details.")
                404 -> throw LoginRejected("Technician registration is not available on this server yet.")
                else -> throw LoginRejected("Could not create account (HTTP $status). Try again.")
            }
            if (JSONObject(response).optLong("user_id", 0) <= 0)
                throw LoginRejected("Unexpected server response. Try signing in to check your account.")
            Unit
        } finally {
            connection.disconnect()
        }
    }





data class RoutingNode(val id: Long, val code: String, val floorId: Long, val x: Double, val y: Double)
data class RoutingEdge(val from: Long, val to: Long, val meters: Double, val accessible: Boolean)
data class RoutingGraph(val nodes: List<RoutingNode>, val edges: List<RoutingEdge>)
data class RouteResult(val nodeIds: List<Long>, val meters: Double)

// Directed edges: reverse travel requires a separate edge from the server.
fun shortestRoute(graph: RoutingGraph, start: Long, target: Long, accessibleOnly: Boolean): RouteResult? {
    require(graph.nodes.all { it.x.isFinite() && it.y.isFinite() }) { "Invalid coordinates" }
    val ids = graph.nodes.map { it.id }.toSet()
    require(ids.size == graph.nodes.size) { "Duplicate graph node IDs" }
    require(start in ids && target in ids) { "Unknown start or destination" }
    graph.edges.forEach {
        require(it.from in ids && it.to in ids) { "Edge references an unknown node" }
        require(it.meters.isFinite() && it.meters >= 0) { "Invalid edge distance" }
    }
    if (start == target) return RouteResult(listOf(start), 0.0)
    val adjacency = graph.edges.filter { !accessibleOnly || it.accessible }.groupBy { it.from }
    data class Entry(val node: Long, val distance: Double)
    val queue = java.util.PriorityQueue<Entry>(compareBy<Entry> { it.distance }.thenBy { it.node })
    val distance = mutableMapOf(start to 0.0)
    val previous = mutableMapOf<Long, Long>()
    queue.add(Entry(start, 0.0))
    while (queue.isNotEmpty()) {
        val current = queue.remove()
        if (current.distance != distance[current.node]) continue
        if (current.node == target) {
            val route = mutableListOf(target)
            var node = target
            while (node != start) {
                node = previous.getValue(node)
                route.add(node)
            }
            return RouteResult(route.reversed(), current.distance)
        }
        for (edge in adjacency[current.node].orEmpty()) {
            val candidate = current.distance + edge.meters
            require(candidate.isFinite()) { "Route distance overflow" }
            if (candidate < (distance[edge.to] ?: Double.POSITIVE_INFINITY)) {
                distance[edge.to] = candidate
                previous[edge.to] = current.node
                queue.add(Entry(edge.to, candidate))
            }
        }
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutingTestScreen(destinationId: Long?, onBack: () -> Unit) {
    var graph by remember { mutableStateOf<RoutingGraph?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    var start by remember { mutableStateOf<Long?>(null) }
    var target by remember { mutableStateOf<Long?>(destinationId) }
    var accessibleOnly by remember { mutableStateOf(false) }
    var route by remember { mutableStateOf<RouteResult?>(null) }
    var calculated by remember { mutableStateOf(false) }
    var calculating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(retry) {
        loading = true
        error = null
        graph = null
        route = null
        calculated = false
        try {
            val loaded = requestRoutingGraph()
            graph = loaded
            start = loaded.nodes.firstOrNull()?.id
            target = loaded.nodes.firstOrNull { it.id == destinationId }?.id
                ?: loaded.nodes.lastOrNull()?.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Could not load the navigation graph. Check the backend and retry."
        } finally {
            loading = false
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Route test") }, navigationIcon = {
            IconButton(onBack) { Icon(Icons.Default.ArrowBack, "Back") }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Dijkstra uses the paths and distances stored in your database.", color = Muted)
            Text("Manual starting point for testing. Live BLE positioning is not connected yet.", color = Muted)
            if (loading) CircularProgressIndicator()
            if (error != null) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                Button({ retry++ }, enabled = !calculating) { Text("Reload graph") }
            }
            val currentGraph = graph
            if (currentGraph != null) {
                if (currentGraph.nodes.isEmpty()) {
                    Text("No active navigation nodes found.")
                } else {
                    RoutingNodePicker("Starting point", currentGraph.nodes, start, !calculating) {
                        start = it; calculated = false; route = null
                    }
                    RoutingNodePicker("Destination", currentGraph.nodes, target, !calculating) {
                        target = it; calculated = false; route = null
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = accessibleOnly, enabled = !calculating, onCheckedChange = {
                            accessibleOnly = it; calculated = false; route = null
                        })
                        Text("Use only paths marked accessible")
                    }
                    Button(
                        enabled = !calculating && start != null && target != null,
                        onClick = {
                            val from = start!!
                            val to = target!!
                            val accessible = accessibleOnly
                            calculating = true
                            calculated = false
                            error = null
                            scope.launch {
                                try {
                                    route = withContext(Dispatchers.Default) {
                                        shortestRoute(currentGraph, from, to, accessible)
                                    }
                                    calculated = true
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error = "Cannot calculate this route. Check the graph data."
                                } finally {
                                    calculating = false
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth()
                    ) { Text(if (calculating) "Calculating..." else "Calculate route") }
                    if (calculated) {
                        val result = route
                        if (result == null) {
                            Text("No available route between these points.")
                        } else {
                            Text(String.format(java.util.Locale.US, "Distance: %.1f meters", result.meters),
                                fontWeight = FontWeight.Bold, fontSize = 23.sp)
                            if (result.nodeIds.size == 1) Text("Already at the selected destination.")
                            val byId = currentGraph.nodes.associateBy { it.id }
                            Text(result.nodeIds.joinToString(" → ") { routingNodeLabel(byId.getValue(it)) })
                            Text("Node IDs: " + result.nodeIds.joinToString(" → "), color = Muted)
                            Text("Distance follows the stored edges. Demo values are not measured building distances.", color = Muted)
                            RouteMapWithSimulation(currentGraph, result, accessibleOnly)
                            ThreeBeaconTrilaterationDemo(currentGraph, result.nodeIds.last(), accessibleOnly)
                        }
                    }
                }
            }
        }
    }
}

private fun routingNodeLabel(node: RoutingNode): String =
    node.code.removePrefix("DEMO_").replace('_', ' ')

@Composable
private fun RoutingNodePicker(
    label: String,
    nodes: List<RoutingNode>,
    selected: Long?,
    enabled: Boolean,
    onSelect: (Long) -> Unit
) {
    AdminChoice(
        title = label,
        selected = selected?.toString(),
        choices = nodes.map { it.id.toString() to routingNodeLabel(it) },
        enabled = enabled
    ) { id -> onSelect(id.toLong()) }
}
private suspend fun requestRoutingGraph(): RoutingGraph = withContext(Dispatchers.IO) {
    val connection = URL("$BACKEND_URL/navigation/graph?location_id=$DEMO_LOCATION_ID")
        .openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "GET"
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = false
        if (connection.responseCode != 200) throw IOException("Graph request failed")
        val json = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        check(json.getInt("location_id") == DEMO_LOCATION_ID)
        check(json.getBoolean("directed"))
        val nodeArray = json.getJSONArray("nodes")
        val edgeArray = json.getJSONArray("edges")
        RoutingGraph(
            List(nodeArray.length()) { i ->
                val n = nodeArray.getJSONObject(i)
                RoutingNode(n.getLong("id"), n.getString("code"), n.getLong("floor_id"), n.getDouble("x"), n.getDouble("y"))
            },
            List(edgeArray.length()) { i ->
                val e = edgeArray.getJSONObject(i)
                RoutingEdge(e.getLong("from_node_id"), e.getLong("to_node_id"),
                    e.getDouble("distance_meters"), e.getBoolean("is_accessible"))
            }
        )
    } finally {
        connection.disconnect()
    }
}

@Composable
private fun CalculatedRouteMap(graph: RoutingGraph, route: RouteResult) {
    var beacons by remember { mutableStateOf<List<RegisteredBeacon>>(emptyList()) }
    var beaconLoading by remember { mutableStateOf(true) }
    var beaconError by remember { mutableStateOf(false) }
    var beaconRetry by remember { mutableStateOf(0) }
    LaunchedEffect(beaconRetry) {
        beaconLoading = true
        beaconError = false
        beacons = emptyList()
        try {
            beacons = requestRegisteredBeacons()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            beaconError = true
        } finally {
            beaconLoading = false
        }
    }
    Text("Registered beacon positions", fontWeight = FontWeight.Bold)
    if (beaconLoading) Text("Loading registered beacons...")
    if (beaconError) {
        Text("Could not load beacon configuration. Check the backend connection.", color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { beaconRetry++ }) { Text("Retry beacons") }
    }
    if (!beaconLoading && !beaconError && beacons.isEmpty()) Text("No registered active beacons returned.")
    val floors = graph.nodes.filter { it.id in route.nodeIds }.map { it.floorId }.distinct()
    var floor by remember(floors) { mutableStateOf(floors.first()) }
    Text("Calculated route map", fontWeight = FontWeight.Bold, fontSize = 20.sp)
    if (floors.size > 1) {
        Text("Select a floor to view its part of the route.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            floors.forEach { id ->
                FilterChip(selected = floor == id, onClick = { floor = id }, label = { Text("Floor ID $id") })
            }
        }
    }
    val visibleNodes = graph.nodes.filter { it.floorId == floor }
    val visibleBeacons = beacons.filter { it.floorId == floor }
    if (!beaconLoading && !beaconError && beacons.isNotEmpty()) {
        Text("${visibleBeacons.size} registered beacon(s) on this floor. Orange ring: stored beacon position.")
        visibleBeacons.forEach { beacon ->
            Text("${beacon.label} beacon: (${beacon.x}, ${beacon.y}) • Major ${beacon.major} / Minor ${beacon.minor}", color = Muted)
        }
    }
    val byId = graph.nodes.associateBy { it.id }
    val segments = route.nodeIds.zipWithNext()
    val startId = route.nodeIds.first()
    val endId = route.nodeIds.last()
    val labelPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(7, 16, 39)
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        }
    }
    Canvas(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFFEAF1F9))) {
        if (visibleNodes.isEmpty()) return@Canvas
        val margin = 55.dp.toPx()
        val minX = (visibleNodes.map { it.x } + visibleBeacons.map { it.x }).minOrNull()!!
        val maxX = (visibleNodes.map { it.x } + visibleBeacons.map { it.x }).maxOrNull()!!
        val minY = (visibleNodes.map { it.y } + visibleBeacons.map { it.y }).minOrNull()!!
        val maxY = (visibleNodes.map { it.y } + visibleBeacons.map { it.y }).maxOrNull()!!
        val spanX = (maxX - minX).coerceAtLeast(1.0)
        val spanY = (maxY - minY).coerceAtLeast(1.0)
        val scale = minOf((size.width - 2 * margin).coerceAtLeast(1f) / spanX,
            (size.height - 2 * margin).coerceAtLeast(1f) / spanY)
        fun point(node: RoutingNode): Offset = Offset(
            (size.width / 2 + (node.x - (minX + maxX) / 2) * scale).toFloat(),
            (size.height / 2 - (node.y - (minY + maxY) / 2) * scale).toFloat()
        )
        val visibleIds = visibleNodes.map { it.id }.toSet()
        graph.edges.filter { it.from in visibleIds && it.to in visibleIds }.forEach { edge ->
            drawLine(Color(0xFFBCC9DA), point(byId.getValue(edge.from)), point(byId.getValue(edge.to)), 3.dp.toPx())
        }
        segments.forEach { (from, to) ->
            val a = byId.getValue(from)
            val b = byId.getValue(to)
            if (a.floorId == floor && b.floorId == floor) {
                val p = point(a)
                val q = point(b)
                drawLine(Blue, p, q, 6.dp.toPx())
                val dx = q.x - p.x
                val dy = q.y - p.y
                val length = kotlin.math.sqrt(dx * dx + dy * dy)
                if (length > 1f) {
                    val ux = dx / length
                    val uy = dy / length
                    val tip = Offset(p.x + dx * .62f, p.y + dy * .62f)
                    val arrow = 10.dp.toPx()
                    drawLine(Blue, tip, Offset(tip.x - ux * arrow - uy * arrow * .6f,
                        tip.y - uy * arrow + ux * arrow * .6f), 3.dp.toPx())
                    drawLine(Blue, tip, Offset(tip.x - ux * arrow + uy * arrow * .6f,
                        tip.y - uy * arrow - ux * arrow * .6f), 3.dp.toPx())
                }
            }
        }
        labelPaint.textSize = 12.sp.toPx()
        visibleNodes.forEach { node ->
            val p = point(node)
            val color = when (node.id) {
                startId -> Green
                endId -> Color(0xFFEA2446)
                else -> if (node.id in route.nodeIds) Blue else Color(0xFF8591AF)
            }
            drawCircle(Color.White, 12.dp.toPx(), p)
            drawCircle(color, 8.dp.toPx(), p)
            drawContext.canvas.nativeCanvas.drawText(routingNodeLabel(node), p.x, p.y - 19.dp.toPx(), labelPaint)
        }
        visibleBeacons.forEach { beacon ->
            val p = Offset(
                (size.width / 2 + (beacon.x - (minX + maxX) / 2) * scale).toFloat(),
                (size.height / 2 - (beacon.y - (minY + maxY) / 2) * scale).toFloat()
            )
            drawCircle(Color(0xFFB85B00), 16.dp.toPx(), p,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()))
            val caption = "${beacon.label} beacon"
            labelPaint.textSize = 11.sp.toPx()
            val halfWidth = labelPaint.measureText(caption) / 2
            val labelX = if (halfWidth * 2 < size.width - 8.dp.toPx())
                p.x.coerceIn(halfWidth + 4.dp.toPx(), size.width - halfWidth - 4.dp.toPx())
            else size.width / 2
            drawContext.canvas.nativeCanvas.drawText(caption, labelX, p.y + 32.dp.toPx(), labelPaint)
        }
    }
    Text(if (startId == endId) "Green: start and destination" else "Green: start • Red: destination • Blue: calculated route", color = Muted)
    Text("Demo schematic: stored coordinates, not measured placement. Beacon markers do not confirm BLE reception. The start is manually selected.", color = Muted)
    if (floors.size > 1) Text("Floor changes: " + segments.filter {
        byId.getValue(it.first).floorId != byId.getValue(it.second).floorId
    }.joinToString { "${routingNodeLabel(byId.getValue(it.first))} → ${routingNodeLabel(byId.getValue(it.second))}" })
}

private data class RegisteredBeacon(
    val id: Long, val uuid: String, val major: Int, val minor: Int,
    val floorId: Long, val label: String, val x: Double, val y: Double, val txPower: Int
)

private suspend fun requestRegisteredBeacons(): List<RegisteredBeacon> = withContext(Dispatchers.IO) {
    val connection = URL("$BACKEND_URL/beacons?location_id=$DEMO_LOCATION_ID")
        .openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = false
        if (connection.responseCode != 200) throw IOException("Beacon request failed")
        val json = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        require(json.getInt("location_id") == DEMO_LOCATION_ID)
        val array = json.getJSONArray("beacons")
        val result = List(array.length()) { index ->
            val b = array.getJSONObject(index)
            RegisteredBeacon(b.getLong("id"), b.getString("uuid"), b.getInt("major"),
                b.getInt("minor"), b.getLong("floor_id"), b.optString("label", "Beacon"),
                b.getDouble("x"), b.getDouble("y"), b.getInt("tx_power_calibration")).also {
                require(it.id > 0 && it.floorId > 0 && it.x.isFinite() && it.y.isFinite())
                require(it.major in 0..65535 && it.minor in 0..65535)
                require(java.util.UUID.fromString(it.uuid).toString().equals(it.uuid, ignoreCase = true))
            }
        }
        require(result.map { it.id }.distinct().size == result.size)
        result
    } finally {
        connection.disconnect()
    }
}

@Composable
private fun RouteMapWithSimulation(graph: RoutingGraph, original: RouteResult, accessibleOnly: Boolean) {
    var simulation by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    val a = graph.nodes.firstOrNull { it.code == "DEMO_GATE_A1" }
    val b = graph.nodes.firstOrNull { it.code == "DEMO_GATE_A3" }
    val forward = graph.edges.filter {
        it.from == a?.id && it.to == b?.id && (!accessibleOnly || it.accessible)
    }.minByOrNull { it.meters }
    val reverse = graph.edges.filter {
        it.from == b?.id && it.to == a?.id && (!accessibleOnly || it.accessible)
    }.minByOrNull { it.meters }
    val available = a != null && b != null && a.floorId == b.floorId &&
            forward != null && reverse != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = simulation, onCheckedChange = { simulation = it }, enabled = available)
        Spacer(Modifier.width(8.dp))
        Text("Simulate movement (no Bluetooth)", fontWeight = FontWeight.Bold)
    }
    if (!available) Text("Simulation needs A1 and A3 on the same floor with paths in both directions.")
    if (!simulation || !available) {
        CalculatedRouteMap(graph, original)
        return
    }
    val from = a!!
    val to = b!!
    val fraction = progress.toDouble()
    val x = from.x + (to.x - from.x) * fraction
    val y = from.y + (to.y - from.y) * fraction
    Text("SIMULATION • Drag the slider to move the green position dot.", color = Color(0xFFB85B00), fontWeight = FontWeight.Bold)
    Text("This follows a straight demo corridor. It does not read ESP32 signals or use Kalman filtering or trilateration.", color = Muted)
    Text("Gate A1 → Gate A3: ${(progress * 100).toInt()}%")
    Slider(value = progress, onValueChange = { progress = it }, valueRange = 0f..1f)
    Text(String.format(java.util.Locale.US, "Simulated coordinates: (%.1f, %.1f)", x, y))
    val destination = original.nodeIds.last()
    val simulatedGraph: RoutingGraph
    val simulatedStart: Long
    if (progress <= 0f) {
        simulatedGraph = graph
        simulatedStart = from.id
    } else if (progress >= 1f) {
        simulatedGraph = graph
        simulatedStart = to.id
    } else {
        // Temporary start on the A1-A3 edge; never written to the database.
        var virtualId = -1L
        val ids = graph.nodes.map { it.id }.toSet()
        while (virtualId in ids) virtualId--
        simulatedStart = virtualId
        simulatedGraph = RoutingGraph(
            graph.nodes + RoutingNode(virtualId, "SIMULATED POSITION", from.floorId, x, y),
            graph.edges + listOf(
                RoutingEdge(virtualId, to.id, forward!!.meters * (1.0 - fraction), forward.accessible),
                RoutingEdge(virtualId, from.id, reverse!!.meters * fraction, reverse.accessible)
            )
        )
    }
    val simulatedRoute = remember(simulatedGraph, simulatedStart, destination, accessibleOnly) {
        shortestRoute(simulatedGraph, simulatedStart, destination, accessibleOnly)
    }
    Text("Simulation destination: ${routingNodeLabel(graph.nodes.first { it.id == destination })}")
    if (simulatedRoute == null) {
        Text("No route from this simulated position.")
    } else {
        Text(String.format(java.util.Locale.US, "Simulated remaining distance: %.1f meters", simulatedRoute.meters), fontWeight = FontWeight.Bold)
        CalculatedRouteMap(simulatedGraph, simulatedRoute)
    }
}
private suspend fun technicianRequest(path: String, token: String, body: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
    val connection = URL("$BACKEND_URL$path").openConnection() as HttpURLConnection
    try {
        connection.requestMethod = if (body == null) "GET" else "POST"
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (status == 404 && text.isBlank() || status == 404 && text.startsWith("404 page not found"))
            throw LoginRejected("This feature isn't installed on the backend yet. Update and restart the backend.")
        val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
        if (status !in 200..299) throw LoginRejected(json.optString("error", "Request failed (HTTP $status)."))
        json
    } finally { connection.disconnect() }
}
// ───────────── Technician: a beacon can mark a place (shop, restaurant, gate, restroom…) ─────────────
private val BEACON_PLACE_TYPES = listOf(
    "SHOP" to "🛍️ Shop", "FOOD" to "☕ Restaurant / café", "GATE" to "✈️ Gate", "WC" to "🚻 Restroom",
    "ELEVATOR" to "🛗 Elevator", "ESCALATOR" to "↗️ Escalator", "STAIRS" to "🪜 Stairs", "EXIT" to "🚪 Exit",
    "ENTRANCE" to "🚪 Entrance", "INFORMATION" to "ℹ️ Information", "CHECK_IN" to "🧳 Check-in",
    "BAGGAGE_CLAIM" to "🧳 Baggage claim", "ATM" to "🏧 ATM", "SECURITY" to "🛡️ Security", "OTHER" to "📍 Other"
)
private fun beaconPlaceLabel(type: String) = BEACON_PLACE_TYPES.firstOrNull { it.first == type }?.second ?: type

private suspend fun beaconPlaceRequest(body: JSONObject?, beaconId: Long? = null): JSONObject {
    val token = BackendSession.token ?: throw LoginRejected("Your session ended. Sign in again.")
    val r = technicianRequest(if (body == null) "/technician/beacons/place?beacon_id=$beaconId" else "/technician/beacons/place", token, body)
    if (body != null) AppCache.clear()           // Search must see the new place at once
    return r
}

// After a beacon is moved, move the place it marks too (no-op if it marks no place)
private suspend fun followBeaconPlace(beaconId: Long): String? {
    if (beaconId <= 0) return null
    val cur = beaconPlaceRequest(null, beaconId)
    if (!cur.optBoolean("linked")) return null
    beaconPlaceRequest(JSONObject().put("beacon_id", beaconId).put("type", cur.optString("type")).put("name", cur.optString("name")))
    return "✓ ${cur.optString("name")} moved with the beacon"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BeaconPlacePicker(type: String, onType: (String) -> Unit, name: String, onName: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BEACON_PLACE_TYPES.forEach { (k, l) -> FilterChip(selected = type == k, onClick = { onType(k) }, label = { Text(l) }) }
    }
    TechField("Place name (what passengers search)", name, { if (it.length <= 150) onName(it) }, "e.g. Pull&Bear")
}

// On the beacon's page: shows the place it marks, and lets the technician create, change or remove it
@Composable
private fun BeaconPlaceCard(d: TechBeacon) {
    val scope = rememberCoroutineScope()
    var loaded by remember(d.id) { mutableStateOf(false) }
    var linked by remember(d.id) { mutableStateOf<JSONObject?>(null) }
    var editing by remember(d.id) { mutableStateOf(false) }
    var type by remember(d.id) { mutableStateOf("SHOP") }
    var name by remember(d.id) { mutableStateOf(d.label) }
    var busy by remember(d.id) { mutableStateOf(false) }
    var message by remember(d.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(d.id) {
        try {
            val r = beaconPlaceRequest(null, d.id)
            linked = r.takeIf { it.optBoolean("linked") }
            linked?.let { type = it.optString("type", "SHOP"); name = it.optString("name", d.label) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = e.message }
        loaded = true
    }
    fun send(body: JSONObject) {
        busy = true; message = null
        scope.launch {
            try {
                val r = beaconPlaceRequest(body)
                linked = r.takeIf { it.optBoolean("linked") }
                editing = false
                message = if (linked != null) "✓ Passengers can now search \"${r.optString("name")}\"" else "✓ Place removed"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = e.message ?: "Couldn't save the place." }
            busy = false
        }
    }
    SectionHeader("Place")
    Column(
        Modifier.fillMaxWidth().shadow(1.dp, RoundedCornerShape(16.dp)).background(Color.White, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val l = linked
        when {
            !loaded -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = TechAccent); Spacer(Modifier.width(8.dp))
                Text("Checking…", color = Muted)
            }
            editing -> {
                Text("Passengers will find this place in Search, and navigation will take them to this beacon.", color = Muted, fontSize = 13.sp)
                BeaconPlacePicker(type, { type = it }, name, { name = it })
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { send(JSONObject().put("beacon_id", d.id).put("type", type).put("name", name.trim())) },
                        enabled = !busy && name.isNotBlank(), shape = RoundedCornerShape(12.dp)) {
                        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White) else Text("Save place")
                    }
                    TextButton(onClick = { editing = false }) { Text("Cancel") }
                }
            }
            l != null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.optString("name"), fontWeight = FontWeight.SemiBold, color = Ink)
                        Text("${beaconPlaceLabel(l.optString("type"))} · searchable", color = Muted, fontSize = 13.sp)
                    }
                    TextButton(onClick = { editing = true }) { Text("Change") }
                }
                TextButton(onClick = { send(JSONObject().put("beacon_id", d.id).put("remove", true)) }, enabled = !busy) {
                    Text("Remove place (keep the beacon)", color = Danger)
                }
            }
            else -> {
                Text("This beacon doesn't mark a place yet, so passengers can't search for it.", color = Muted, fontSize = 13.sp)
                OutlinedButton(onClick = { editing = true }, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.AddLocationAlt, null); Spacer(Modifier.width(8.dp)); Text("Make this beacon a place")
                }
            }
        }
        message?.let { Text(it, color = if (it.startsWith("✓")) Green else Danger, fontSize = 13.sp) }
    }
}

// ───────────── Technician: set up an ESP32 beacon over Bluetooth ─────────────
// Talks to the firmware's provisioning service (ble_provisioning.cpp). The beacon is in
// setup mode when it has no saved config, or when BOOT is pressed within 3 s of power-on.

private object ProvisioningUuids {
    private fun u(n: Int) = java.util.UUID.fromString("6e40000$n-b5a3-f393-e0a9-e50e24dcca9e")
    val SERVICE = u(1)
    val MALL = u(2)       // location UUID, text
    val FLOOR = u(3)      // major, 2 bytes big-endian
    val MINOR = u(4)      // minor, 2 bytes big-endian
    val LABEL = u(5)      // name, text
    val TX = u(6)         // signal at 1 m, 1 signed byte
    val COMMAND = u(7)    // "SAVE_REBOOT" / "FACTORY_RESET"
    val STATUS = u(8)     // "FW:x BATT:nn%", "OK:SAVED", "ERR:..." (read + notify)
    val SERIAL = u(9)     // device serial, text
    val CCCD: java.util.UUID = java.util.UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}

private fun setupPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31) arrayOf(
    android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT,
    android.Manifest.permission.ACCESS_FINE_LOCATION
) else arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)

private data class SetupDevice(val address: String, val name: String, val rssi: Int, val seenAt: Long)

private data class BeaconCurrentConfig(
    val serial: String, val uuid: String, val floorMajor: Int, val minor: Int,
    val label: String, val txPower: Int, val status: String
)

// Finds ESP32s that are in setup mode ("NavBeacon-Setup")
@android.annotation.SuppressLint("MissingPermission")
private class SetupScanner(context: android.content.Context) {
    private val ctx = context.applicationContext
    var devices by mutableStateOf<List<SetupDevice>>(emptyList())
        private set
    var scanning by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private val found = linkedMapOf<String, SetupDevice>()
    private var scanner: android.bluetooth.le.BluetoothLeScanner? = null

    private val callback = object : android.bluetooth.le.ScanCallback() {
        override fun onScanResult(callbackType: Int, result: android.bluetooth.le.ScanResult) {
            val record = result.scanRecord
            val isSetup = record?.serviceUuids?.any { it.uuid == ProvisioningUuids.SERVICE } == true ||
                    record?.deviceName == "NavBeacon-Setup"
            if (!isSetup) return
            val now = android.os.SystemClock.elapsedRealtime()
            found[result.device.address] = SetupDevice(result.device.address,
                record?.deviceName ?: "NavBeacon-Setup", result.rssi, now)
            devices = found.values.filter { now - it.seenAt < 10_000 }.sortedByDescending { it.rssi }
        }
        override fun onScanFailed(errorCode: Int) {
            error = "Bluetooth scan failed (code $errorCode). Turn Bluetooth off and on, then retry."
            scanning = false
        }
    }

    fun start() {
        if (scanning) return
        val manager = ctx.getSystemService(android.content.Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null || !adapter.isEnabled) { error = "Turn on Bluetooth."; return }
        val s = adapter.bluetoothLeScanner ?: run { error = "Bluetooth LE is not available."; return }
        error = null; found.clear(); devices = emptyList()
        val settings = android.bluetooth.le.ScanSettings.Builder()
            .setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try { s.startScan(null, settings, callback); scanner = s; scanning = true }
        catch (_: SecurityException) { error = "Allow Nearby devices and Location for this app." }
    }

    fun stop() {
        if (!scanning) return
        try { scanner?.stopScan(callback) } catch (_: Exception) { }
        scanning = false
    }
}

// One Bluetooth connection to one beacon. GATT operations run strictly one at a time.
@android.annotation.SuppressLint("MissingPermission")
private class BeaconSetupClient(context: android.content.Context) {
    private val ctx = context.applicationContext
    private var gatt: android.bluetooth.BluetoothGatt? = null
    private var service: android.bluetooth.BluetoothGattService? = null
    private var connectStep: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    private var pending: kotlinx.coroutines.CompletableDeferred<Any?>? = null
    private var disconnected = kotlinx.coroutines.CompletableDeferred<Unit>()
    private val notifications = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.UNLIMITED)

    private fun finish(status: Int, value: Any?) {
        val p = pending ?: return
        if (status == android.bluetooth.BluetoothGatt.GATT_SUCCESS) p.complete(value)
        else p.completeExceptionally(IOException("Bluetooth operation failed (code $status)."))
    }

    private val callback = object : android.bluetooth.BluetoothGattCallback() {
        override fun onConnectionStateChange(g: android.bluetooth.BluetoothGatt, status: Int, newState: Int) {
            if (newState == android.bluetooth.BluetoothProfile.STATE_CONNECTED && status == android.bluetooth.BluetoothGatt.GATT_SUCCESS) {
                connectStep?.complete(Unit)
            } else if (newState == android.bluetooth.BluetoothProfile.STATE_DISCONNECTED) {
                connectStep?.completeExceptionally(IOException("Couldn't connect (code $status). Is it still in setup mode?"))
                pending?.completeExceptionally(IOException("The beacon disconnected."))
                disconnected.complete(Unit)
                g.close()
                if (gatt == g) { gatt = null; service = null }
            }
        }
        override fun onServicesDiscovered(g: android.bluetooth.BluetoothGatt, status: Int) = finish(status, Unit)
        override fun onMtuChanged(g: android.bluetooth.BluetoothGatt, mtu: Int, status: Int) = finish(status, mtu)
        @Deprecated("Android 12 and older")
        override fun onCharacteristicRead(g: android.bluetooth.BluetoothGatt, c: android.bluetooth.BluetoothGattCharacteristic, status: Int) {
            @Suppress("DEPRECATION") finish(status, c.value)
        }
        override fun onCharacteristicRead(g: android.bluetooth.BluetoothGatt, c: android.bluetooth.BluetoothGattCharacteristic, value: ByteArray, status: Int) =
            finish(status, value)
        override fun onCharacteristicWrite(g: android.bluetooth.BluetoothGatt, c: android.bluetooth.BluetoothGattCharacteristic, status: Int) =
            finish(status, Unit)
        override fun onDescriptorWrite(g: android.bluetooth.BluetoothGatt, d: android.bluetooth.BluetoothGattDescriptor, status: Int) =
            finish(status, Unit)
        @Deprecated("Android 12 and older")
        override fun onCharacteristicChanged(g: android.bluetooth.BluetoothGatt, c: android.bluetooth.BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION") notifications.trySend(String(c.value ?: ByteArray(0)))
        }
        override fun onCharacteristicChanged(g: android.bluetooth.BluetoothGatt, c: android.bluetooth.BluetoothGattCharacteristic, value: ByteArray) {
            notifications.trySend(String(value))
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> op(timeoutMs: Long = 5_000, start: (android.bluetooth.BluetoothGatt) -> Boolean): T {
        val g = gatt ?: throw IOException("Not connected to the beacon.")
        val d = kotlinx.coroutines.CompletableDeferred<Any?>()
        pending = d
        try {
            if (!start(g)) throw IOException("Bluetooth is busy. Try again.")
            return kotlinx.coroutines.withTimeout(timeoutMs) { d.await() } as T
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            throw IOException("The beacon didn't answer in time.")
        } finally {
            pending = null
        }
    }

    suspend fun connect(address: String) {
        close()
        val manager = ctx.getSystemService(android.content.Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager
        val device = manager.adapter.getRemoteDevice(address)
        val step = kotlinx.coroutines.CompletableDeferred<Unit>()
        connectStep = step
        disconnected = kotlinx.coroutines.CompletableDeferred()
        gatt = device.connectGatt(ctx, false, callback, android.bluetooth.BluetoothDevice.TRANSPORT_LE)
        try {
            kotlinx.coroutines.withTimeout(12_000) { step.await() }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            close(); throw IOException("Couldn't connect. Is the beacon still in setup mode?")
        } finally { connectStep = null }
        runCatching { op<Int>(4_000) { it.requestMtu(185) } }          // lets the 36-character UUID go in one write
        op<Unit>(8_000) { it.discoverServices() }
        service = gatt?.getService(ProvisioningUuids.SERVICE)
            ?: run { close(); throw IOException("This device isn't a NavBeacon in setup mode.") }
    }

    private fun ch(uuid: java.util.UUID) = service?.getCharacteristic(uuid)
        ?: throw IOException("The beacon is missing a setting. Update its firmware.")

    private suspend fun read(uuid: java.util.UUID): ByteArray {
        val c = ch(uuid)
        return op<ByteArray?>(5_000) { it.readCharacteristic(c) } ?: ByteArray(0)
    }

    private suspend fun write(uuid: java.util.UUID, value: ByteArray) {
        val c = ch(uuid)
        op<Unit>(5_000) { g ->
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, value, android.bluetooth.BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                        android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                c.writeType = android.bluetooth.BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION") c.value = value
                @Suppress("DEPRECATION") g.writeCharacteristic(c)
            }
        }
    }

    private suspend fun enableStatusNotifications() {
        val c = ch(ProvisioningUuids.STATUS)
        val g = gatt ?: return
        g.setCharacteristicNotification(c, true)
        val d = c.getDescriptor(ProvisioningUuids.CCCD) ?: return
        val on = android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        op<Unit>(5_000) { gg ->
            if (Build.VERSION.SDK_INT >= 33) gg.writeDescriptor(d, on) == android.bluetooth.BluetoothStatusCodes.SUCCESS
            else { @Suppress("DEPRECATION") d.value = on; @Suppress("DEPRECATION") gg.writeDescriptor(d) }
        }
    }

    private fun text(b: ByteArray) = String(b, Charsets.UTF_8).trim('\u0000', ' ', '\n', '\r')
    private fun u16(b: ByteArray) = if (b.size >= 2) ((b[0].toInt() and 255) shl 8) or (b[1].toInt() and 255) else 0

    // The serial should be 12 hex characters (the chip's MAC). Older firmware sends raw bytes instead:
    // turn those into hex so every board still gets a clean, unique serial.
    private fun serialText(b: ByteArray): String {
        val t = text(b)
        return if (t.matches(Regex("[0-9A-Fa-f]{6,32}"))) t.uppercase()
        else b.filter { it.toInt() != 0 }.joinToString("") { "%02X".format(it.toInt() and 255) }
    }

    suspend fun readConfig(): BeaconCurrentConfig = BeaconCurrentConfig(
        serial = serialText(read(ProvisioningUuids.SERIAL)),
        uuid = text(read(ProvisioningUuids.MALL)),
        floorMajor = u16(read(ProvisioningUuids.FLOOR)),
        minor = u16(read(ProvisioningUuids.MINOR)),
        label = text(read(ProvisioningUuids.LABEL)),
        txPower = read(ProvisioningUuids.TX).let { if (it.isNotEmpty()) it[0].toInt() else -59 },
        status = text(read(ProvisioningUuids.STATUS))
    )

    // Sends all settings, then SAVE_REBOOT. Returns the beacon's answer ("OK:SAVED", "ERR:...").
    suspend fun install(uuid: String, major: Int, minor: Int, label: String, txPower: Int): String {
        runCatching { enableStatusNotifications() }
        write(ProvisioningUuids.MALL, uuid.lowercase(java.util.Locale.ROOT).toByteArray(Charsets.UTF_8))
        write(ProvisioningUuids.FLOOR, byteArrayOf((major shr 8).toByte(), major.toByte()))
        write(ProvisioningUuids.MINOR, byteArrayOf((minor shr 8).toByte(), minor.toByte()))
        write(ProvisioningUuids.LABEL, label.take(32).toByteArray(Charsets.UTF_8))
        write(ProvisioningUuids.TX, byteArrayOf(txPower.toByte()))
        while (notifications.tryReceive().isSuccess) { }   // forget older messages
        write(ProvisioningUuids.COMMAND, "SAVE_REBOOT".toByteArray(Charsets.UTF_8))
        val reply = kotlinx.coroutines.withTimeoutOrNull(4_000) {
            var msg = ""
            while (!msg.startsWith("OK") && !msg.startsWith("ERR")) msg = notifications.receive()
            msg
        }
        return reply ?: if (disconnected.isCompleted) "OK:REBOOTED" else "OK:SENT"
    }

    suspend fun factoryReset() {
        write(ProvisioningUuids.COMMAND, "FACTORY_RESET".toByteArray(Charsets.UTF_8))
    }

    fun close() {
        val g = gatt ?: return
        gatt = null; service = null
        try { g.disconnect() } catch (_: Exception) { }
        try { g.close() } catch (_: Exception) { }
    }
}

private enum class SetupStep { Find, Connecting, Configure, Installing, Verify, Failed }

private fun signalWord(rssi: Int) = when {
    rssi > -55 -> "Very close"
    rssi > -70 -> "Close"
    else -> "Far"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BluetoothSetupWizard(
    locationUuid: String?, floors: List<JSONObject>, devices: List<TechBeacon>, preset: TechBeacon?,
    onSaveDb: (TechBeacon, (Boolean) -> Unit) -> Unit, onManual: () -> Unit, onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scanner = remember { SetupScanner(context) }
    val client = remember { BeaconSetupClient(context) }
    var step by remember { mutableStateOf(SetupStep.Find) }
    var message by remember { mutableStateOf<String?>(null) }
    var current by remember { mutableStateOf<BeaconCurrentConfig?>(null) }
    var existing by remember { mutableStateOf<TechBeacon?>(null) }
    var label by remember { mutableStateOf("") }
    var floorId by remember { mutableStateOf<Long?>(null) }
    var minor by remember { mutableStateOf("") }
    var x by remember { mutableStateOf("") }
    var y by remember { mutableStateOf("") }
    var txPower by remember { mutableStateOf("-59") }
    var status by remember { mutableStateOf("ACTIVE") }
    var markPlace by remember { mutableStateOf(false) }
    var placeType by remember { mutableStateOf("SHOP") }
    var placeName by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(listOf<String>()) }
    var installed by remember { mutableStateOf<TechBeacon?>(null) }
    var installedMajor by remember { mutableStateOf(0) }
    var confirmReset by remember { mutableStateOf(false) }

    val permissions = remember { setupPermissions() }
    fun hasPerms() = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasPerms()) scanner.start() else message = "Allow Nearby devices and Location to find beacons."
    }
    LaunchedEffect(step) {
        if (step == SetupStep.Find) {
            message = null
            if (hasPerms()) scanner.start() else permLauncher.launch(permissions)
        } else scanner.stop()
    }
    DisposableEffect(Unit) { onDispose { scanner.stop(); client.close() } }

    fun nextFree(f: Long?): Int = (devices.filter { it.floorId == f }.maxOfOrNull { it.minor } ?: 0) + 1

    fun connect(dev: SetupDevice) {
        step = SetupStep.Connecting; message = null
        scope.launch {
            try {
                client.connect(dev.address)
                val cfg = client.readConfig()
                current = cfg
                val match = devices.firstOrNull { it.serial.equals(cfg.serial, ignoreCase = true) } ?: preset
                existing = match
                label = match?.label ?: cfg.label
                val f = match?.floorId
                    ?: floors.firstOrNull { it.getInt("major") == cfg.floorMajor }?.getLong("id")
                    ?: floors.firstOrNull()?.getLong("id")
                floorId = f
                minor = (match?.minor ?: nextFree(f)).toString()
                x = match?.x?.let { lengthField(it) } ?: ""
                y = match?.y?.let { lengthField(it) } ?: ""
                txPower = (match?.txPower ?: cfg.txPower.takeIf { it in -100..-20 } ?: -59).toString()
                status = match?.status ?: "ACTIVE"
                step = SetupStep.Configure
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                client.close()
                message = e.message ?: "Couldn't read the beacon."
                step = SetupStep.Failed
            }
        }
    }

    fun install() {
        val cfg = current
        val f = floorId
        val m = minor.toIntOrNull()
        val xx = x.trim().toDoubleOrNull()?.let { fromDisplayLength(it) }
        val yy = y.trim().toDoubleOrNull()?.let { fromDisplayLength(it) }
        val p = txPower.trim().toIntOrNull()
        val major = floors.firstOrNull { it.getLong("id") == f }?.getInt("major")
        message = when {
            locationUuid == null -> "No location loaded. Go to Beacons and refresh."
            cfg == null -> "Not connected to a beacon."
            label.trim().isEmpty() -> "Give the beacon a name."
            f == null || major == null -> "Choose a floor."
            m == null || m !in 0..65535 -> "Beacon number must be between 0 and 65535."
            devices.any { it.floorId == f && it.minor == m && it.id != existing?.id } -> "Beacon number $m is already used on this floor."
            xx == null || !xx.isFinite() || yy == null || !yy.isFinite() -> "Enter the X and Y position in ${if (UnitPrefs.feet) "feet" else "metres"}."
            p == null || p !in -100..-20 -> "Signal at 1 m must be between -100 and -20 dBm."
            else -> null
        }
        if (message != null) return
        val beacon = TechBeacon(existing?.id ?: 0, cfg!!.serial, label.trim(), f!!, existing?.nodeId, m!!, xx!!, yy!!, p!!, status)
        val uuid = locationUuid!!
        val maj = major!!
        step = SetupStep.Installing
        progress = listOf("Saving to the database…")
        scope.launch {
            try {
                val saved = kotlinx.coroutines.CompletableDeferred<Boolean>()
                onSaveDb(beacon) { ok -> saved.complete(ok) }
                if (!saved.await()) throw IOException("The database didn't accept it (see the message at the bottom).")
                var placeLine: String? = null
                if (markPlace) {
                    progress = listOf("✓ Saved to the database", "Creating the place…")
                    placeLine = try {
                        val pn = placeName.trim().ifBlank { beacon.label }
                        beaconPlaceRequest(JSONObject().put("floor_id", beacon.floorId).put("minor", beacon.minor)
                            .put("type", placeType).put("name", pn))
                        "✓ \"$pn\" is now searchable"
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { "⚠ Place not created: ${e.message} (add it later from the beacon's page)" }
                } else {
                    placeLine = try { followBeaconPlace(beacon.id) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                }
                progress = listOfNotNull("✓ Saved to the database", placeLine, "Sending the settings to the beacon…")
                val reply = client.install(uuid, maj, beacon.minor, beacon.label, beacon.txPower)
                if (reply.startsWith("ERR")) throw IOException("The beacon rejected the settings ($reply).")
                progress = listOfNotNull("✓ Saved to the database", placeLine, "✓ Settings sent", "The beacon is restarting…")
                client.close()
                installed = beacon
                installedMajor = maj
                step = SetupStep.Verify
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                client.close()
                message = e.message ?: "Setup failed."
                step = SetupStep.Failed
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Set up a beacon", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text("Over Bluetooth: no laptop or cable needed.", color = Muted)

        // Step indicator
        val stepIndex = when (step) {
            SetupStep.Find, SetupStep.Connecting, SetupStep.Failed -> 0
            SetupStep.Configure -> 1
            SetupStep.Installing -> 2
            SetupStep.Verify -> 3
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Find", "Settings", "Install", "Check").forEachIndexed { i, s ->
                val on = i <= stepIndex
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                        .background(if (on) TechAccent else Color(0xFFE3E8F0)))
                    Text(s, fontSize = 11.sp, color = if (on) TechAccent else Muted, maxLines = 1)
                }
            }
        }

        when (step) {
            SetupStep.Find -> {
                if (preset != null) InfoChip("Reconfiguring ${preset.label}", TechAccent)
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(TechAccent.copy(alpha = .10f)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("1. Power on the ESP32.", color = Ink)
                    Text("2. A new board starts in setup mode by itself. A board that's already configured: press BOOT within 3 seconds after power-on (the LED flickers fast).", color = Ink)
                    Text("3. Pick it below. The closest one is at the top.", color = Ink)
                }
                scanner.error?.let { err ->
                    Text(err, color = Danger)
                    OutlinedButton(onClick = { scanner.stop(); scanner.start() }) { Text("Retry") }
                }
                message?.let { Text(it, color = Danger) }
                if (scanner.devices.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = TechAccent)
                        Spacer(Modifier.width(12.dp))
                        Text("Looking for beacons in setup mode…", color = Muted)
                    }
                } else {
                    scanner.devices.forEachIndexed { i, dev ->
                        Row(
                            Modifier.fillMaxWidth().shadow(1.dp, RoundedCornerShape(16.dp))
                                .background(Color.White, RoundedCornerShape(16.dp)).clickable { connect(dev) }.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(42.dp).background(TechAccent.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Bluetooth, null, tint = TechAccent)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(dev.name, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${signalWord(dev.rssi)} · ${dev.rssi} dBm · ${dev.address}", color = Muted, fontSize = 12.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (i == 0) InfoChip("Closest", Green)
                        }
                    }
                }
                TextButton(onClick = onManual) { Text("Enter the details manually instead") }
            }

            SetupStep.Connecting -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 24.dp)) {
                CircularProgressIndicator(Modifier.size(28.dp), color = TechAccent)
                Spacer(Modifier.width(14.dp))
                Text("Connecting and reading its settings…", color = Ink)
            }

            SetupStep.Configure -> {
                val cfg = current
                if (cfg != null) {
                    val fw = Regex("FW:([^ ]+)").find(cfg.status)?.groupValues?.get(1)
                    val batt = Regex("BATT:(\\d+)%").find(cfg.status)?.groupValues?.get(1)
                    Column(
                        Modifier.fillMaxWidth().shadow(1.dp, RoundedCornerShape(16.dp))
                            .background(Color.White, RoundedCornerShape(16.dp)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Board ${cfg.serial}", fontWeight = FontWeight.Bold, color = Ink)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            fw?.let { InfoChip("Firmware $it", Ink) }
                            batt?.let { InfoChip("🔋 $it%", if ((it.toIntOrNull() ?: 100) < 20) Danger else Ink) }
                        }
                        val onBoard = when {
                            cfg.uuid.isBlank() -> "Not configured yet"
                            !cfg.uuid.equals(locationUuid, ignoreCase = true) -> "Configured for another building"
                            else -> "Currently: floor ${cfg.floorMajor} · beacon ${cfg.minor}" + if (cfg.label.isNotBlank()) " · ${cfg.label}" else ""
                        }
                        Text(onBoard, color = Muted, fontSize = 13.sp)
                    }
                    val ex = existing
                    when {
                        ex == null -> InfoChip("New beacon: it will be added to the database", Blue)
                        !ex.serial.equals(cfg.serial, ignoreCase = true) ->
                            InfoChip("Replaces the board of ${ex.label} (${ex.serial} → ${cfg.serial})", Color(0xFFB36528))
                        else -> InfoChip("Registered as ${ex.label}: saving updates it", Green)
                    }
                }

                SectionHeader("Identity")
                TechField("Name", label, { if (it.length <= 32) label = it }, "e.g. Gate C7")
                SectionHeader("Placement")
                AdminChoice("Floor", floorId?.toString(), floors.map { it.getLong("id").toString() to it.optString("name") }, true) {
                    floorId = it.toLong()
                    if (existing == null) minor = nextFree(floorId).toString()
                }
                TechField("Beacon number (Minor)", minor, { minor = it.filter(Char::isDigit).take(5) }, "", KeyboardType.Number)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TechField("X (${lengthUnit()})", x, { x = it }, "0.0", KeyboardType.Decimal, Modifier.weight(1f))
                    TechField("Y (${lengthUnit()})", y, { y = it }, "0.0", KeyboardType.Decimal, Modifier.weight(1f))
                }
                SectionHeader("Calibration")
                TechField("Signal at 1 m (dBm)", txPower, { txPower = it }, "-59")
                Text("You can measure this precisely in the last step.", color = Muted, fontSize = 12.sp)
                SectionHeader("Status")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    techStatuses.forEach { s -> FilterChip(selected = status == s, onClick = { status = s }, label = { Text(statusLabel(s)) }) }
                }
                SectionHeader("Place")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("This beacon marks a place", color = Ink, fontWeight = FontWeight.Medium)
                        Text("A shop, restaurant, gate, restroom… that passengers can search and navigate to", color = Muted, fontSize = 12.sp)
                    }
                    Switch(checked = markPlace, onCheckedChange = { markPlace = it; if (it && placeName.isBlank()) placeName = label.trim() })
                }
                if (markPlace) BeaconPlacePicker(placeType, { placeType = it }, placeName, { placeName = it })
                message?.let { Text(it, color = Danger) }
                Button(onClick = { install() }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.Bluetooth, null); Spacer(Modifier.width(8.dp))
                    Text("Install on beacon", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                Row {
                    TextButton(onClick = { client.close(); step = SetupStep.Find }) { Text("Cancel") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { confirmReset = true }) { Text("Factory reset", color = Danger) }
                }
            }

            SetupStep.Installing -> {
                progress.forEach { Text(it, color = Ink, fontSize = 16.sp) }
                CircularProgressIndicator(Modifier.size(28.dp), color = TechAccent)
                Text("Keep the phone near the beacon.", color = Muted)
            }

            SetupStep.Verify -> {
                val b = installed
                val uuid = locationUuid
                if (b != null && uuid != null) {
                    SetupVerify(
                        beacon = b,
                        identity = RegisteredBeacon(b.id, uuid, installedMajor, b.minor, b.floorId, b.label, b.x, b.y, b.txPower),
                        devices = devices,
                        onSaveDb = onSaveDb,
                        onAnother = { installed = null; existing = null; current = null; step = SetupStep.Find },
                        onFinish = onClose
                    )
                }
            }

            SetupStep.Failed -> {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Danger.copy(alpha = .10f)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Something went wrong", fontWeight = FontWeight.Bold, color = Danger)
                    Text(message ?: "Unknown error.", color = Ink)
                    Text("Tip: power the ESP32 off and on, press BOOT within 3 seconds, and keep the phone close.", color = Muted, fontSize = 13.sp)
                }
                Button(onClick = { step = SetupStep.Find }, modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)) { Text("Try again") }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Factory reset this beacon?") },
            text = { Text("It forgets its settings and restarts in setup mode. The database entry is kept.") },
            confirmButton = {
                Button(onClick = {
                    confirmReset = false
                    scope.launch {
                        try { client.factoryReset(); message = "Beacon reset. It restarts in setup mode." }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { message = "Reset sent. The beacon is restarting." }
                        client.close()
                        step = SetupStep.Find
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Danger)) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
        )
    }
}

// Last step: wait for the beacon to come back in normal mode, then optionally measure its 1 m signal.
@Composable
private fun SetupVerify(
    beacon: TechBeacon, identity: RegisteredBeacon, devices: List<TechBeacon>,
    onSaveDb: (TechBeacon, (Boolean) -> Unit) -> Unit, onAnother: () -> Unit, onFinish: () -> Unit
) {
    val context = LocalContext.current
    val controller = remember { ForegroundBeaconScanner(context, listOf(identity)) }
    var reading by remember { mutableStateOf<LiveSignalReading?>(null) }
    var tele by remember { mutableStateOf<BeaconTelemetry?>(null) }
    var waited by remember { mutableStateOf(0) }     // half-seconds without hearing it
    var everHeard by remember { mutableStateOf(false) }
    var calibrating by remember { mutableStateOf(false) }
    var calibration by remember { mutableStateOf<Int?>(null) }
    var calMessage by remember { mutableStateOf<String?>(null) }
    var calSaved by remember { mutableStateOf(false) }

    DisposableEffect(controller) {
        if (controller.hasPermissions()) controller.start()
        onDispose { controller.stop() }
    }
    LaunchedEffect(controller) {
        while (true) {
            controller.checkWhileScanning()
            val now = android.os.SystemClock.elapsedRealtime()
            val r = controller.snapshot()[liveIdentity(identity)]?.takeIf { isLiveReadingFresh(now, it.seenAt) }
            reading = r
            tele = controller.telemetrySnapshot()[liveIdentity(identity)]
            if (r != null) everHeard = true else if (!everHeard) waited++
            delay(500)
        }
    }
    LaunchedEffect(calibrating) {
        if (!calibrating) return@LaunchedEffect
        calMessage = null
        val samples = mutableListOf<Double>()
        repeat(20) { reading?.let { samples += it.filtered }; delay(500) }
        calibrating = false
        if (samples.size >= 8) calibration = kotlin.math.round(samples.average()).toInt().coerceIn(-100, -20)
        else calMessage = "Too few readings. Stay 1 m away with nothing in between, and try again."
    }

    val r = reading
    when {
        r != null -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Green).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("✅ ${beacon.label} is online", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            val extra = buildList {
                add("${r.filtered.toInt()} dBm")
                tele?.let { t ->
                    add("🔋 ${t.batteryPct}%")
                    t.tempC?.let { add(String.format(java.util.Locale.US, "🌡 %.1f°C", it)) }
                }
            }
            Text(extra.joinToString(" · "), color = Color.White)
        }
        waited < 40 -> Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink).padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 3.dp)
            Spacer(Modifier.width(14.dp))
            Text("Waiting for ${beacon.label} to restart…", color = Color.White)
        }
        else -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Danger.copy(alpha = .10f)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(if (everHeard) "Signal lost" else "Not heard yet", fontWeight = FontWeight.Bold, color = Danger)
            Text("It may still be restarting, or Bluetooth / Location is off on this phone. It's saved, so you can also check it later in the Beacons tab.",
                color = Ink, fontSize = 13.sp)
            OutlinedButton(onClick = { waited = 0 }) { Text("Keep waiting") }
        }
    }

    if (r != null || calibration != null) {
        Column(
            Modifier.fillMaxWidth().shadow(1.dp, RoundedCornerShape(16.dp))
                .background(Color.White, RoundedCornerShape(16.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Calibrate distance (optional)", fontWeight = FontWeight.Bold, color = Ink)
            Text("Stand exactly 1 m from the beacon, hold the phone still at chest height, then tap Measure. It takes 10 seconds.",
                color = Muted, fontSize = 13.sp)
            val cal = calibration
            when {
                calibrating -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = TechAccent)
                    Spacer(Modifier.width(10.dp)); Text("Measuring… hold still", color = Ink)
                }
                cal != null -> {
                    Text("Measured: $cal dBm at 1 m (was ${beacon.txPower} dBm)", color = Ink, fontWeight = FontWeight.SemiBold)
                    if (calSaved) Text("✓ Saved. Distances for this beacon are now more accurate.", color = Green)
                    else Button(onClick = {
                        val id = devices.firstOrNull { it.serial.equals(beacon.serial, ignoreCase = true) }?.id ?: beacon.id
                        onSaveDb(beacon.copy(id = id, txPower = cal)) { ok -> calSaved = ok }
                    }) { Text("Save calibration") }
                }
            }
            calMessage?.let { Text(it, color = Danger, fontSize = 13.sp) }
            if (!calibrating && r != null) OutlinedButton(onClick = { calSaved = false; calibration = null; calibrating = true }) {
                Text(if (calibration == null) "Measure" else "Measure again")
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onAnother, modifier = Modifier.weight(1f).height(50.dp)) { Text("Set up another") }
        Button(onClick = onFinish, modifier = Modifier.weight(1f).height(50.dp)) { Text("Done") }
    }
}

// ───────────── Technician app ─────────────

// Status data from the beacon's scan response (manufacturer ID 0xFFFF):
// [battery %][charging][temp x10, big-endian int16][fan]
private data class BeaconTelemetry(val batteryPct: Int, val charging: Boolean, val tempC: Double?, val fanOn: Boolean)

private fun parseBeaconTelemetry(d: ByteArray): BeaconTelemetry? {
    if (d.size < 5) return null
    val pct = d[0].toInt() and 255
    if (pct > 100) return null
    val raw = ((d[2].toInt() and 255) shl 8) or (d[3].toInt() and 255)
    val temp = if (raw == 0x7FFF) null else raw.toShort() / 10.0
    return BeaconTelemetry(pct, d[1].toInt() != 0, temp, d[4].toInt() != 0)
}

private data class TechBeacon(
    val id: Long, val serial: String, val label: String, val floorId: Long, val nodeId: Long?,
    val minor: Int, val x: Double, val y: Double, val txPower: Int, val status: String
)

private fun JSONObject.toTechBeacon() = TechBeacon(
    getLong("id"), getString("device_serial"), optString("label"), getLong("floor_id"),
    if (isNull("navigation_node_id")) null else getLong("navigation_node_id"),
    getInt("minor"), getDouble("x"), getDouble("y"), getInt("tx_power_calibration"), getString("status")
)

private fun TechBeacon.toSaveBody(locationId: Long): JSONObject = JSONObject()
    .put("id", if (id > 0) id else JSONObject.NULL).put("location_id", locationId).put("floor_id", floorId)
    .put("navigation_node_id", nodeId ?: JSONObject.NULL).put("device_serial", serial).put("minor", minor)
    .put("label", label).put("x", x).put("y", y).put("tx_power_calibration", txPower).put("status", status)

private val techStatuses = listOf("ACTIVE", "MAINTENANCE", "INACTIVE", "REPLACED")
private val Danger = Color(0xFFE5484D)
private fun statusColor(s: String) = when (s) {
    "ACTIVE" -> Green; "MAINTENANCE" -> Color(0xFFF5A524); "INACTIVE" -> Muted; else -> Danger
}
private fun statusLabel(s: String) = s.lowercase().replaceFirstChar { it.uppercase() }

private fun needsAttention(d: TechBeacon, live: Map<Long, LiveSignalReading>, t: BeaconTelemetry?, scanning: Boolean): Boolean =
    d.status == "MAINTENANCE" ||
            (scanning && d.status == "ACTIVE" && d.id !in live) ||
            (t != null && (t.batteryPct < 20 || (t.tempC ?: 0.0) >= 45.0))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TechnicianScreen(onSignOut: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    var config by remember { mutableStateOf<JSONObject?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var detailsId by remember { mutableStateOf<Long?>(null) }
    var formBeacon by remember { mutableStateOf<TechBeacon?>(null) }
    var formKey by remember { mutableStateOf(0) }
    var manualForm by remember { mutableStateOf(false) }
    var wizardPreset by remember { mutableStateOf<TechBeacon?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(reload) {
        loading = true; error = null
        try {
            val token = BackendSession.token ?: throw LoginRejected("Your session ended. Sign in again.")
            val array = technicianRequest("/technician/locations", token).getJSONArray("locations")
            if (array.length() == 0) throw LoginRejected("No active location in the database.")
            val all = List(array.length()) { array.getJSONObject(it) }
            val chosen = all.firstOrNull { it.getLong("id") == DEMO_LOCATION_ID.toLong() } ?: all.first()
            config = technicianRequest("/technician/config?location_id=${chosen.getLong("id")}", token)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val msg = e.message ?: "Could not load beacons. Check the connection."
            if (config == null) error = msg else snackbar.showSnackbar(msg)
        } finally { loading = false }
    }

    val cfg = config
    val locationObj = cfg?.optJSONObject("location")
    val locationId = locationObj?.getLong("id")
    val locationUuid = locationObj?.getString("uuid")
    val locationName = locationObj?.optString("name").orEmpty()
    val floors = remember(cfg) { cfg?.optJSONArray("floors")?.let { a -> List(a.length()) { a.getJSONObject(it) } }.orEmpty() }
    val nodes = remember(cfg) { cfg?.optJSONArray("nodes")?.let { a -> List(a.length()) { a.getJSONObject(it) } }.orEmpty() }
    val devices = remember(cfg) {
        cfg?.optJSONArray("beacons")?.let { a -> List(a.length()) { a.getJSONObject(it).toTechBeacon() } }.orEmpty().sortedBy { it.minor }
    }
    fun floorName(id: Long) = floors.firstOrNull { it.getLong("id") == id }?.optString("name")?.ifBlank { null } ?: "Floor $id"

    // Live check: scan for the registered beacons to see which are broadcasting
    val registered = remember(devices, floors, locationUuid) {
        if (locationUuid == null) emptyList() else devices.mapNotNull { d ->
            val major = floors.firstOrNull { it.getLong("id") == d.floorId }?.getInt("major") ?: return@mapNotNull null
            RegisteredBeacon(d.id, locationUuid, major, d.minor, d.floorId, d.label, d.x, d.y, d.txPower)
        }
    }
    val controller = remember(context, registered) { ForegroundBeaconScanner(context, registered) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (controller.hasPermissions()) controller.start() else controller.permissionDenied()
    }
    fun startScan() {
        if (controller.hasPermissions()) controller.start() else permissionLauncher.launch(controller.neededPermissions())
    }
    LaunchedEffect(controller) { if (registered.isNotEmpty() && controller.hasPermissions()) controller.start() }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(controller, owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) controller.stop()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && !controller.scanning &&
                registered.isNotEmpty() && controller.hasPermissions()) controller.start()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); controller.stop() }
    }
    var live by remember(controller) { mutableStateOf<Map<Long, LiveSignalReading>>(emptyMap()) }
    var telemetry by remember(controller) { mutableStateOf<Map<Long, BeaconTelemetry>>(emptyMap()) }
    LaunchedEffect(controller) {
        while (true) {
            controller.checkWhileScanning()
            val now = android.os.SystemClock.elapsedRealtime()
            val readings = controller.snapshot()
            val tele = controller.telemetrySnapshot()
            live = if (!controller.scanning) emptyMap() else registered.mapNotNull { b ->
                readings[liveIdentity(b)]?.takeIf { isLiveReadingFresh(now, it.seenAt) }?.let { b.id to it }
            }.toMap()
            telemetry = registered.mapNotNull { b -> tele[liveIdentity(b)]?.let { b.id to it } }.toMap()
            delay(1000)
        }
    }

    fun save(updated: TechBeacon, message: String, after: (Boolean) -> Unit = {}) {
        val loc = locationId ?: return
        scope.launch {
            var ok = false
            try {
                val token = BackendSession.token ?: throw LoginRejected("Your session ended. Sign in again.")
                val response = technicianRequest("/technician/beacons", token, updated.toSaveBody(loc))
                if (!response.optBoolean("saved", false)) throw LoginRejected("The server did not confirm the save.")
                config = technicianRequest("/technician/config?location_id=$loc", token)
                AppCache.clear()
                ok = true
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { snackbar.showSnackbar(e.message ?: "Save failed. Check the connection.") }
            after(ok)
            if (ok) snackbar.showSnackbar(message)
        }
    }

    fun delete(b: TechBeacon) {
        val loc = locationId ?: return
        scope.launch {
            try {
                val token = BackendSession.token ?: throw LoginRejected("Your session ended. Sign in again.")
                val response = technicianRequest("/technician/beacons/delete", token,
                    JSONObject().put("id", b.id).put("location_id", loc))
                if (!response.optBoolean("deleted", false)) throw LoginRejected("The server did not confirm the delete.")
                detailsId = null
                config = technicianRequest("/technician/config?location_id=$loc", token)
                AppCache.clear()
                snackbar.showSnackbar("${b.label.ifBlank { "Beacon ${b.minor}" }} deleted")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { snackbar.showSnackbar(e.message ?: "Delete failed. Check the connection.") }
        }
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = TechAccent, secondary = TechAccent)) {
        Scaffold(
            containerColor = Color(0xFFF7F8FB),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    listOf(
                        Icons.Outlined.Sensors to "Beacons",
                        Icons.Outlined.AddCircle to "Add beacon",
                        Icons.Outlined.Person to "Account"
                    ).forEachIndexed { i, (icon, label) ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = {
                                if (i == 1 && tab != 1) { formBeacon = null; manualForm = false; wizardPreset = null; formKey++ }
                                tab = i
                            },
                            icon = { Icon(icon, label) },
                            label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = TechAccent,
                                selectedTextColor = TechAccent, indicatorColor = TechAccent.copy(alpha = .14f))
                        )
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when {
                    cfg == null && loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = TechAccent)
                    cfg == null -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error ?: "Could not load beacons.", color = Danger, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { reload++ }) { Text("Retry") }
                        TextButton(onClick = onSignOut) { Text("Sign out") }
                    }
                    tab == 0 -> TechBeaconsTab(
                        locationName, devices, live, telemetry, controller.scanning, controller.error, loading,
                        ::floorName, onStartScan = { startScan() }, onRefresh = { reload++ },
                        onOpen = { detailsId = it.id }
                    )
                    tab == 1 -> key(formKey) {
                        if (formBeacon == null && !manualForm) {
                            BluetoothSetupWizard(
                                locationUuid, floors, devices, wizardPreset,
                                onSaveDb = { beacon, done ->
                                    save(beacon, if (beacon.id > 0) "Saved ${beacon.label}" else "${beacon.label} added", done)
                                },
                                onManual = { manualForm = true },
                                onClose = { wizardPreset = null; formKey++; tab = 0 }
                            )
                        } else {
                            TechBeaconForm(formBeacon, devices, floors, nodes, locationUuid) { beacon, done ->
                                save(beacon, if (beacon.id > 0) "Saved ${beacon.label}" else "${beacon.label} added", done)
                            }
                        }
                    }
                    else -> TechAccountTab(locationName, error == null, onSignOut)
                }
            }
        }

        val details = devices.firstOrNull { it.id == detailsId }
        if (details != null) {
            ModalBottomSheet(
                onDismissRequest = { detailsId = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = Color.White
            ) {
                TechBeaconDetails(
                    details, live[details.id], telemetry[details.id], controller.scanning, floorName(details.floorId),
                    onRename = { name -> save(details.copy(label = name), "Renamed to $name") },
                    onStatus = { s -> save(details.copy(status = s), "${details.label}: ${statusLabel(s)}") },
                    onEditPlacement = { formBeacon = details; formKey++; detailsId = null; tab = 1 },
                    onBluetooth = { wizardPreset = details; formBeacon = null; manualForm = false; formKey++; detailsId = null; tab = 1 },
                    onDelete = { delete(details) }
                )
            }
        }
    }
}

@Composable
private fun TechBeaconsTab(
    locationName: String, devices: List<TechBeacon>, live: Map<Long, LiveSignalReading>,
    telemetry: Map<Long, BeaconTelemetry>, scanning: Boolean, scanError: String?, refreshing: Boolean,
    floorName: (Long) -> String, onStartScan: () -> Unit, onRefresh: () -> Unit, onOpen: (TechBeacon) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val online = devices.count { it.id in live }
    val attention = devices.count { needsAttention(it, live, telemetry[it.id], scanning) }
    var nearestFirst by remember { mutableStateOf(true) }
    fun metres(b: TechBeacon): Double? = live[b.id]?.let { corridorMetres(it.filtered, b.txPower) }
    val shown = devices.filter {
        q.isEmpty() || it.label.contains(q, true) || it.serial.contains(q, true) || it.minor.toString() == q
    }.let { list ->
        if (nearestFirst && scanning) list.sortedWith(compareBy<TechBeacon> { metres(it) ?: Double.MAX_VALUE }.thenBy { it.minor })
        else list.sortedBy { it.minor }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Beacons", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                    if (locationName.isNotBlank()) Text(locationName, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (refreshing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = TechAccent)
                else IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Refresh", tint = TechAccent) }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Total", devices.size.toString(), Ink, Modifier.weight(1f))
                StatTile("Online", if (scanning) online.toString() else "–", Green, Modifier.weight(1f))
                StatTile("Attention", attention.toString(), if (attention > 0) Danger else Muted, Modifier.weight(1f))
            }
        }
        if (!scanning || scanError != null) item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(TechAccent.copy(alpha = .10f))
                    .clickable(onClick = onStartScan).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Bluetooth, null, tint = TechAccent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Live check is off", fontWeight = FontWeight.SemiBold, color = Ink)
                    Text(scanError ?: "Tap to see which beacons are broadcasting right now", color = Muted, fontSize = 13.sp)
                }
            }
        }
        item {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(),
                placeholder = { Text("Search name, number or serial", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp)
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = nearestFirst, onClick = { nearestFirst = true }, label = { Text("Nearest first") },
                    enabled = scanning)
                FilterChip(selected = !nearestFirst || !scanning, onClick = { nearestFirst = false }, label = { Text("By number") })
            }
        }
        if (devices.isEmpty()) item { Text("No beacons yet. Use “Add beacon” to register the first one.", color = Muted) }
        else if (shown.isEmpty()) item { Text("No beacon matches “$q”.", color = Muted) }
        items(shown, key = { it.id }) { d ->
            TechBeaconCard(d, live[d.id], telemetry[d.id], scanning, floorName(d.floorId)) { onOpen(d) }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, color: Color, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = color, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text(label, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveChips(reading: LiveSignalReading?, t: BeaconTelemetry?, scanning: Boolean, txPower: Int? = null) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            !scanning -> InfoChip("Live check off", Muted)
            reading != null -> InfoChip("● Online · ${reading.filtered.toInt()} dBm" +
                    (txPower?.let { " · ≈ ${corridorDistanceText(corridorMetres(reading.filtered, it))}" } ?: ""), Green)
            else -> InfoChip("○ Not heard", Danger)
        }
        if (t != null) {
            InfoChip("🔋 ${t.batteryPct}%" + if (t.charging) " ⚡" else "", if (t.batteryPct < 20) Danger else Ink)
            t.tempC?.let { InfoChip(String.format(java.util.Locale.US, "🌡 %.1f°C", it), if (it >= 45.0) Danger else Ink) }
            InfoChip(if (t.fanOn) "🌀 Fan on" else "Fan off", Muted)
        }
    }
}

@Composable
private fun TechBeaconCard(d: TechBeacon, reading: LiveSignalReading?, t: BeaconTelemetry?, scanning: Boolean,
                           floor: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().shadow(1.dp, RoundedCornerShape(18.dp)).background(Color.White, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).background(TechAccent.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
                Text("${d.minor}", color = TechAccent, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.label.ifBlank { "Unnamed beacon" }, fontWeight = FontWeight.Bold, color = Ink, fontSize = 17.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$floor · ${d.serial}", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            StatusPill(d.status)
        }
        LiveChips(reading, t, scanning, d.txPower)
    }
}

@Composable
private fun StatusPill(status: String) {
    val c = statusColor(status)
    Text(statusLabel(status), color = c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = .12f)).padding(horizontal = 10.dp, vertical = 4.dp))
}

@Composable
private fun InfoChip(text: String, color: Color) {
    Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = .10f)).padding(horizontal = 10.dp, vertical = 5.dp))
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun TechBeaconDetails(
    d: TechBeacon, reading: LiveSignalReading?, t: BeaconTelemetry?, scanning: Boolean, floor: String,
    onRename: (String) -> Unit, onStatus: (String) -> Unit, onEditPlacement: () -> Unit,
    onBluetooth: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    var name by remember(d.id, d.label) { mutableStateOf(d.label) }
    var confirmDelete by remember(d.id) { mutableStateOf(false) }
    var deleting by remember(d.id) { mutableStateOf(false) }
    LaunchedEffect(deleting) { if (deleting) { delay(8000); deleting = false } }   // re-enable if the delete failed
    val clean = name.trim()
    val nameOk = clean.isNotEmpty() && clean.length <= 32 && clean != d.label
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
            .padding(horizontal = 22.dp).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(50.dp).background(TechAccent.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
                Text("${d.minor}", color = TechAccent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(d.label.ifBlank { "Unnamed beacon" }, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Beacon ${d.minor} · $floor", color = Muted)
            }
            StatusPill(d.status)
        }
        LiveChips(reading, t, scanning)

        SectionHeader("Name")
        OutlinedTextField(
            name, { if (it.length <= 32 && !it.contains('\n')) name = it }, Modifier.fillMaxWidth(),
            singleLine = true, shape = RoundedCornerShape(14.dp),
            supportingText = { Text("${clean.length}/32 · this is what passengers see") }
        )
        Button(onClick = { onRename(clean) }, enabled = nameOk, modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp)) { Text("Save name") }

        SectionHeader("Status")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            techStatuses.forEach { s ->
                FilterChip(
                    selected = d.status == s,
                    onClick = { if (d.status != s) onStatus(s) },
                    label = { Text(statusLabel(s)) },
                    leadingIcon = if (d.status == s) ({ Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }) else null
                )
            }
        }
        Text("Only Active beacons are used by the passenger app.", color = Muted, fontSize = 12.sp)

        SectionHeader("Device")
        DetailLine("Serial", d.serial)
        DetailLine("Beacon number (Minor)", d.minor.toString())
        DetailLine("Position", "x ${lengthField(d.x)} ${lengthUnit()} · y ${lengthField(d.y)} ${lengthUnit()}")
        DetailLine("Signal at 1 m", "${d.txPower} dBm")
        OutlinedButton(onClick = onEditPlacement, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Outlined.Edit, null); Spacer(Modifier.width(8.dp)); Text("Edit placement & calibration")
        }
        OutlinedButton(onClick = onBluetooth, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Default.Bluetooth, null); Spacer(Modifier.width(8.dp)); Text("Reconfigure over Bluetooth")
        }

        BeaconPlaceCard(d)

        SectionHeader("Danger zone")
        OutlinedButton(
            onClick = { confirmDelete = true }, enabled = !deleting,
            modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Danger),
            border = androidx.compose.foundation.BorderStroke(1.dp, Danger.copy(alpha = .6f))
        ) {
            if (deleting) CircularProgressIndicator(Modifier.size(18.dp), color = Danger, strokeWidth = 2.dp)
            else { Icon(Icons.Default.Delete, null); Spacer(Modifier.width(8.dp)); Text("Delete beacon") }
        }
        Text("Tip: to take a beacon out of use for a while, set its status to Inactive instead.", color = Muted, fontSize = 12.sp)
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            icon = { Icon(Icons.Default.Delete, null, tint = Danger) },
            title = { Text("Delete this beacon?") },
            text = {
                Text("${d.label.ifBlank { "Unnamed beacon" }} (beacon ${d.minor}, serial ${d.serial}) will be removed from the " +
                        "database. Passengers will stop using it for navigation. This can't be undone.")
            },
            confirmButton = {
                Button(onClick = { confirmDelete = false; deleting = true; onDelete() },
                    colors = ButtonDefaults.buttonColors(containerColor = Danger)) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, modifier = Modifier.weight(1f))
        Text(value, color = Ink, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
    }
}

@Composable
private fun TechField(label: String, value: String, onChange: (String) -> Unit, hint: String = "",
                      keyboard: KeyboardType = KeyboardType.Text, modifier: Modifier = Modifier.fillMaxWidth(),
                      enabled: Boolean = true) {
    OutlinedTextField(
        value, onChange, modifier, enabled = enabled,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = { Text(hint, maxLines = 1) },
        singleLine = true, shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard)
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun TechBeaconForm(
    start: TechBeacon?, devices: List<TechBeacon>, floors: List<JSONObject>, nodes: List<JSONObject>,
    locationUuid: String?, onSave: (TechBeacon, (Boolean) -> Unit) -> Unit
) {
    val editing = start != null
    var label by remember { mutableStateOf(start?.label ?: "") }
    var serial by remember { mutableStateOf(start?.serial ?: "") }
    var floorId by remember { mutableStateOf(start?.floorId ?: floors.firstOrNull()?.getLong("id")) }
    var nodeId by remember { mutableStateOf(start?.nodeId) }
    var minor by remember { mutableStateOf(start?.minor?.toString() ?: "") }
    var x by remember { mutableStateOf(start?.x?.let { lengthField(it) } ?: "") }
    var y by remember { mutableStateOf(start?.y?.let { lengthField(it) } ?: "") }
    var txPower by remember { mutableStateOf(start?.txPower?.toString() ?: "-59") }
    var status by remember { mutableStateOf(start?.status ?: "ACTIVE") }
    var formError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var commands by remember { mutableStateOf<String?>(null) }
    var markPlace by remember { mutableStateOf(false) }
    var placeType by remember { mutableStateOf("SHOP") }
    var placeName by remember { mutableStateOf("") }
    var placeNote by remember { mutableStateOf<String?>(null) }
    val formScope = rememberCoroutineScope()

    // Suggest the next free beacon number on the chosen floor
    LaunchedEffect(floorId) {
        val f = floorId
        if (!editing && f != null) minor = ((devices.filter { it.floorId == f }.maxOfOrNull { it.minor } ?: 0) + 1).toString()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(if (editing) "Edit ${start!!.label}" else "Add a beacon", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text(if (editing) "Change its placement, number or calibration." else "Register a new ESP32, then send it the settings.", color = Muted)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TechAccent.copy(alpha = .10f)).padding(12.dp)
        ) {
            Icon(Icons.Outlined.Info, null, tint = TechAccent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text("Manual mode: read the serial with STATUS in the serial monitor. The Bluetooth setup does this for you.",
                color = Ink, fontSize = 13.sp)
        }

        SectionHeader("Identity")
        TechField("Name", label, { if (it.length <= 32) label = it }, "e.g. Gate C7")
        TechField("Device serial", serial, { serial = it.trim().uppercase() }, "e.g. 0855CA4185C8", enabled = !editing && !saving)

        SectionHeader("Placement")
        AdminChoice("Floor", floorId?.toString(), floors.map { it.getLong("id").toString() to it.optString("name") }, !saving) {
            floorId = it.toLong(); nodeId = null
        }
        TechField("Beacon number (Minor)", minor, { minor = it.filter(Char::isDigit).take(5) }, "", KeyboardType.Number)
        AdminChoice(
            "Nearest path point", nodeId?.toString() ?: "none",
            listOf("none" to "None") + nodes.filter { it.getLong("floor_id") == floorId }.map { it.getLong("id").toString() to it.getString("code") },
            !saving
        ) { nodeId = it.toLongOrNull() }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TechField("X (${lengthUnit()})", x, { x = it }, "0.0", KeyboardType.Decimal, Modifier.weight(1f))
            TechField("Y (${lengthUnit()})", y, { y = it }, "0.0", KeyboardType.Decimal, Modifier.weight(1f))
        }

        SectionHeader("Calibration")
        TechField("Signal at 1 m (dBm)", txPower, { txPower = it }, "-59")

        SectionHeader("Status")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            techStatuses.forEach { s ->
                FilterChip(selected = status == s, onClick = { status = s }, label = { Text(statusLabel(s)) })
            }
        }

        if (editing) {
            BeaconPlaceCard(start!!)
        } else {
            SectionHeader("Place")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("This beacon marks a place", color = Ink, fontWeight = FontWeight.Medium)
                    Text("A shop, restaurant, gate, restroom… that passengers can search and navigate to", color = Muted, fontSize = 12.sp)
                }
                Switch(checked = markPlace, onCheckedChange = { markPlace = it; if (it && placeName.isBlank()) placeName = label.trim() })
            }
            if (markPlace) BeaconPlacePicker(placeType, { placeType = it }, placeName, { placeName = it })
        }

        formError?.let { Text(it, color = Danger) }
        placeNote?.let { Text(it, color = if (it.startsWith("✓")) Green else Danger, fontSize = 13.sp) }

        Button(
            onClick = {
                val f = floorId; val m = minor.toIntOrNull(); val xx = x.trim().toDoubleOrNull()?.let { fromDisplayLength(it) }
                val yy = y.trim().toDoubleOrNull()?.let { fromDisplayLength(it) }; val p = txPower.trim().toIntOrNull()
                formError = when {
                    label.trim().isEmpty() -> "Give the beacon a name."
                    serial.isEmpty() || serial.length > 32 -> "Enter the device serial (shown by STATUS in the serial monitor)."
                    f == null -> "Choose a floor."
                    m == null || m !in 0..65535 -> "Beacon number must be between 0 and 65535."
                    devices.any { it.floorId == f && it.minor == m && it.id != start?.id } -> "Beacon number $m is already used on this floor."
                    xx == null || !xx.isFinite() || yy == null || !yy.isFinite() -> "Enter the X and Y position in ${if (UnitPrefs.feet) "feet" else "metres"}."
                    p == null || p !in -100..-20 -> "Signal at 1 m must be between -100 and -20 dBm."
                    else -> null
                }
                if (formError != null) return@Button
                val beacon = TechBeacon(start?.id ?: 0, serial, label.trim(), f!!, nodeId, m!!, xx!!, yy!!, p!!, status)
                val major = floors.firstOrNull { it.getLong("id") == f }?.getInt("major")
                saving = true; commands = null; placeNote = null
                onSave(beacon) { ok ->
                    saving = false
                    if (ok) formScope.launch {
                        placeNote = try {
                            if (!editing && markPlace) {
                                val pn = placeName.trim().ifBlank { beacon.label }
                                beaconPlaceRequest(JSONObject().put("floor_id", beacon.floorId).put("minor", beacon.minor)
                                    .put("type", placeType).put("name", pn))
                                "✓ \"$pn\" is now searchable"
                            } else if (editing) followBeaconPlace(beacon.id) else null
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { "⚠ Place not saved: ${e.message}" }
                    }
                    if (ok && major != null && locationUuid != null) commands =
                        "SET_UUID $locationUuid\nSET_FLOOR $major\nSET_MINOR $m\nSET_LABEL ${beacon.label}\nSET_TXPOWER $p\nSAVE"
                }
            },
            enabled = !saving,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (saving) { CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)) }
            Text(if (editing) "Save changes" else "Add beacon", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }

        commands?.let { text ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
                    .border(1.dp, Color(0xFFE3E8F0), RoundedCornerShape(16.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("✅ Saved. Now send this to the ESP32", fontWeight = FontWeight.Bold, color = Ink)
                Text("Open the serial monitor and type these one line at a time:", color = Muted, fontSize = 13.sp)
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(text, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 13.sp, color = Ink)
                }
            }
        }
    }
}

@Composable
private fun TechAccountTab(locationName: String, connected: Boolean, onSignOut: () -> Unit) {
    val email = BackendSession.email.orEmpty()
    var showServer by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(Modifier.size(88.dp).background(TechAccent.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Build, null, tint = TechAccent, modifier = Modifier.size(40.dp))
        }
        Text(email, color = Ink, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        StatusPill("TECHNICIAN")
        Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 2.dp) {
            Column(Modifier.padding(vertical = 4.dp)) {
                ProfileRow(Icons.Outlined.Email, "Email", email)
                HorizontalDivider(color = Color(0xFFE5EAF2))
                ProfileRow(Icons.Outlined.LocationOn, "Location", locationName.ifBlank { "—" })
                HorizontalDivider(color = Color(0xFFE5EAF2))
                ProfileRow(Icons.Outlined.Storage, "Server", if (connected) "Connected · $BACKEND_URL" else "Offline")
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { showServer = true }, modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Outlined.Storage, null); Spacer(Modifier.width(8.dp)); Text("Change server address")
        }
        if (showServer) ServerSettingsDialog { showServer = false }
        val unitsContext = LocalContext.current
        Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 2.dp) {
            SettingSwitch(Icons.Default.Straighten, "Use feet",
                if (UnitPrefs.feet) "Positions and distances in feet" else "Positions and distances in metres", UnitPrefs.feet) {
                UnitPrefs.update(unitsContext, it)
            }
        }
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onSignOut, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Danger)
        ) { Text("Sign out", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
    }
}
@Composable
private fun AdminTextField(title: String, value: String, change: (String) -> Unit, enabled: Boolean,
                           readOnly: Boolean = false, hint: String = "") {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = Muted, fontSize = 13.sp)
        OutlinedTextField(value = value, onValueChange = change,
            modifier = Modifier.fillMaxWidth().focusRequester(requester), enabled = enabled || readOnly,
            readOnly = readOnly, singleLine = true, shape = RoundedCornerShape(9.dp),
            placeholder = { Text(hint) },
            trailingIcon = if (readOnly) null else ({
                IconButton(onClick = { requester.requestFocus(); keyboard?.show() }, enabled = enabled) {
                    Icon(Icons.Outlined.Edit, "Focus $title")
                }
            }))
    }
}

@Composable
private fun AdminChoice(title: String, selected: String?, choices: List<Pair<String, String>>, enabled: Boolean,
                        change: (String) -> Unit) {
    var showChoices by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = Muted, fontSize = 13.sp)
        OutlinedButton(onClick = { showChoices = true }, enabled = enabled,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(9.dp)) {
            Text(choices.firstOrNull { it.first == selected }?.second ?: "Select $title", modifier = Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null)
        }
    }
    if (showChoices) {
        AlertDialog(
            onDismissRequest = { showChoices = false },
            title = { Text("Select $title") },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 350.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (choices.isEmpty()) Text("No options returned by the backend for $title.")
                    choices.forEach { (id, name) ->
                        OutlinedButton(onClick = {
                            showChoices = false
                            change(id)
                        }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                            Text(name, modifier = Modifier.weight(1f))
                            if (id == selected) Icon(Icons.Default.Check, "Selected")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showChoices = false }) { Text("Close") } }
        )
    }
}
// Calibrations belong to this receiver and test environment, not to every phone.
private data class LiveRangeCalibration(val atOneMetre: Double, val exponent: Double)
private fun liveIdentity(b: RegisteredBeacon) = LiveBeaconIdentity(b.uuid.lowercase(java.util.Locale.ROOT), b.major, b.minor)
private fun calibrationKey(id: LiveBeaconIdentity) = "${id.uuid}:${id.major}:${id.minor}"
private fun sampleMedian(values: List<Double>): Double {
    require(values.isNotEmpty() && values.all { it.isFinite() })
    val ordered = values.sorted()
    return if (ordered.size % 2 == 1) ordered[ordered.size / 2]
    else (ordered[ordered.size / 2 - 1] + ordered[ordered.size / 2]) / 2.0
}
private fun fitLiveCalibration(one: Double, two: Double): LiveRangeCalibration {
    require(one.isFinite() && two.isFinite() && one in -127.0..-1.0 && two in -127.0..-1.0)
    val exponent = (one - two) / (10.0 * kotlin.math.log10(2.0))
    // This is a practical acceptance gate for this test, not a universal propagation bound.
    require(exponent in 0.5..6.0) {
        val reason = when {
            two >= one -> "The 2 m signal was as strong as, or stronger than, the 1 m signal."
            exponent < 0.5 -> "The signal decreased too little for this test's distance model."
            else -> "The signal decreased too much for this test's distance model."
        }
        String.format(java.util.Locale.US,
            "Not saved: 1 m = %.1f dBm; 2 m = %.1f dBm; decrease = %.1f dB; fitted exponent = %.2f (test accepts 0.5–6). %s Repeat with the same phone height/orientation and an unobstructed path. No distance model was forced onto these readings.",
            one, two, one - two, exponent, reason)
    }
    return LiveRangeCalibration(one, exponent)
}
private fun liveRangeMetres(rssi: Double, cal: LiveRangeCalibration): Double {
    require(rssi.isFinite() && rssi in -127.0..-1.0 && cal.atOneMetre.isFinite() &&
            cal.atOneMetre in -127.0..-1.0 && cal.exponent.isFinite() && cal.exponent in 0.5..6.0)
    val distance = Math.pow(10.0, (cal.atOneMetre - rssi) / (10.0 * cal.exponent))
    require(distance.isFinite() && distance > 0.0)
    return distance
}

// Refine squared-equation trilateration by minimizing actual range residuals.
// Never project/clamp the answer into the triangle; that would conceal error.
private fun solveLivePosition(anchors: List<RangeAnchor>): TrilateratedPosition {
    val initial = trilaterate2D(anchors) // validates data and non-collinear placement
    fun cost(x: Double, y: Double) = anchors.sumOf {
        val e = kotlin.math.hypot(x - it.x, y - it.y) - it.distance; e * e
    }
    var x = initial.x; var y = initial.y
    val cx = anchors.map { it.x }.average(); val cy = anchors.map { it.y }.average()
    if (cost(cx, cy) < cost(x, y)) { x = cx; y = cy }
    var damping = 0.01
    repeat(60) {
        var aa = damping; var ab = 0.0; var bb = damping; var ga = 0.0; var gb = 0.0
        anchors.forEach { a ->
            val d = kotlin.math.hypot(x - a.x, y - a.y).coerceAtLeast(1e-6)
            val ux = (x - a.x) / d; val uy = (y - a.y) / d
            val e = d - a.distance
            aa += ux * ux; ab += ux * uy; bb += uy * uy; ga += ux * e; gb += uy * e
        }
        val determinant = aa * bb - ab * ab
        if (determinant <= 0.0 || !determinant.isFinite()) return@repeat
        val dx = (bb * ga - ab * gb) / determinant
        val dy = (aa * gb - ab * ga) / determinant
        val nx = x - dx; val ny = y - dy
        if (nx.isFinite() && ny.isFinite() && cost(nx, ny) < cost(x, y)) {
            x = nx; y = ny; damping = (damping / 2.0).coerceAtLeast(1e-8)
        } else damping = (damping * 4.0).coerceAtMost(1e10)
    }
    return TrilateratedPosition(x, y, kotlin.math.sqrt(cost(x, y) / anchors.size))
}

private data class CalibrationPoint(val metres: Double, val medianRssi: Double, val spreadDb: Double, val samples: Int)
private data class CheckedCalibration(val model: LiveRangeCalibration, val fitDb: Double, val checkErrorMetres: Double)
private val calibrationSteps = listOf(1.0, 2.0, 3.0, 1.5)

// Practical screening rules for this small-room experiment, not accuracy guarantees.
// The 1.5 m observation is withheld from the fit and tests its distance prediction.
private fun fitCheckedCalibration(points: List<CalibrationPoint>): CheckedCalibration {
    require(points.size == 4 && points.map { it.metres }.toSet() == calibrationSteps.toSet()) { "Record all four distances first." }
    require(points.all { it.samples >= 20 && it.medianRssi.isFinite() && it.medianRssi in -127.0..-1.0 &&
            it.spreadDb.isFinite() && it.spreadDb >= 0.0 }) { "Each distance needs at least 20 valid samples." }
    val training = points.filter { it.metres != 1.5 }.sortedBy { it.metres }
    val decrease = training.first().medianRssi - training.last().medianRssi
    require(decrease >= 6.0) {
        String.format(java.util.Locale.US, "Not saved: the 1-to-3 m signal decrease is only %.1f dB. This test needs at least 6 dB of separation to avoid the unstable distance conversion seen earlier. This is an experimental quality rule, not a universal radio limit.", decrease)
    }
    require(training.maxOf { it.spreadDb } * 2.0 <= decrease) {
        "Not saved: signal variation is too large compared with the change over distance. The model is not well supported by these readings."
    }
    val xs = training.map { kotlin.math.log10(it.metres) }; val ys = training.map { it.medianRssi }
    val mx = xs.average(); val my = ys.average()
    val slope = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / xs.sumOf { (it - mx) * (it - mx) }
    val model = LiveRangeCalibration(my - slope * mx, -slope / 10.0)
    require(model.atOneMetre in -127.0..-1.0 && model.exponent in 0.5..6.0) { "Not saved: no supported decreasing distance model could be fitted." }
    val fit = kotlin.math.sqrt(xs.indices.sumOf {
        val error = ys[it] - (model.atOneMetre - 10.0 * model.exponent * xs[it]); error * error
    } / training.size)
    require(fit <= 3.0) { String.format(java.util.Locale.US, "Not saved: the training readings disagree with the model (%.1f dB RMS; test limit 3 dB).", fit) }
    val check = points.first { it.metres == 1.5 }
    val predicted = liveRangeMetres(check.medianRssi, model)
    val error = kotlin.math.abs(predicted - 1.5)
    require(error <= 0.5) { String.format(java.util.Locale.US,
        "Not saved: the independent 1.5 m check was predicted as %.2f m (error %.2f m; test limit 0.50 m). More measurements did not make this model reliable at the check point.", predicted, error) }
    require(check.spreadDb <= 3.0) { "Not saved: the independent check varied too much (robust spread above 3 dB)." }
    return CheckedCalibration(model, fit, error)
}

private data class RangeCapture(val identity: LiveBeaconIdentity, val metres: Double)

private fun positionTrialSummary(errors: List<Double>, passed: Int, unavailable: Int): String {
    require(errors.all { it.isFinite() && it >= 0.0 } && passed in 0..errors.size && unavailable >= 0)
    if (errors.isEmpty()) return "No position could be calculated. $unavailable checks had no new estimate. Check the live range details; this test cannot measure an error without a calculated position."
    return String.format(java.util.Locale.US,
        "Midpoint error across ALL calculated estimates, including rejected ones: median %.2f m; worst %.2f m. %d of %d estimates passed the position quality checks. %d checks had no new estimate. %sThese results describe this test only.",
        sampleMedian(errors), errors.maxOrNull()!!, passed, errors.size, unavailable,
        if (errors.size < 10) "Too few estimates for a useful assessment. " else "")
}

@Composable
private fun MeasuredLivePositionPanel(all: List<RegisteredBeacon>, fresh: Map<LiveBeaconIdentity, LiveSignalReading>,
                                      scanning: Boolean, target: RegisteredBeacon?, now: Long, onSelect: (RegisteredBeacon) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("measured-ranging-v1", android.content.Context.MODE_PRIVATE) }
    val anchors = all.filter { it.floorId == 1L && it.minor in 1..3 }.sortedBy { it.minor }
    // Only the triangle explicitly measured by the user is eligible for this test.
    fun separation(a: Int, b: Int): Double {
        val p = anchors.first { it.minor == a }; val q = anchors.first { it.minor == b }
        return kotlin.math.hypot(p.x - q.x, p.y - q.y)
    }
    val placementOK = anchors.size == 3 && anchors.map { it.minor }.toSet() == setOf(1, 2, 3) &&
            anchors.map { it.uuid to it.major }.distinct().size == 1 &&
            kotlin.math.abs(separation(1, 3) - 2.51) < 0.03 &&
            kotlin.math.abs(separation(2, 3) - 2.65) < 0.03 && kotlin.math.abs(separation(1, 2) - 2.83) < 0.03
    if (!placementOK) {
        Text("Position test needs the measured A1/A3/C7 triangle on floor 1. Reload saved beacons after updating MySQL.", color = MaterialTheme.colorScheme.error)
        return
    }
    val anchorKey = anchors.map { listOf(it.uuid, it.major, it.minor, it.x, it.y) }
    var revision by remember { mutableIntStateOf(0) }
    val calibrations = remember(anchorKey, revision) {
        anchors.mapNotNull { b ->
            val id = liveIdentity(b); val key = calibrationKey(id)
            val a = prefs.getFloat("$key:A", Float.NaN).toDouble()
            val n = prefs.getFloat("$key:n", Float.NaN).toDouble()
            if (prefs.getInt("$key:version", 0) == 2 && a.isFinite() && a in -127.0..-1.0 && n.isFinite() && n in 0.5..6.0)
                id to LiveRangeCalibration(a, n) else null
        }.toMap()
    }
    var showCalibration by remember { mutableStateOf(false) }
    var calibrationMinor by remember { mutableStateOf("3") }
    val recordings = remember(anchorKey) {
        mutableStateMapOf<LiveBeaconIdentity, List<CalibrationPoint>>().apply {
            anchors.forEach { b ->
                val id = liveIdentity(b)
                val loaded = runCatching {
                    val array = org.json.JSONArray(prefs.getString("${calibrationKey(id)}:points2", "[]"))
                    (0 until array.length()).map { i ->
                        val p = array.getJSONObject(i)
                        CalibrationPoint(p.getDouble("distance"), p.getDouble("rssi"), p.getDouble("spread"), p.getInt("samples"))
                    }.filter { it.metres in calibrationSteps && it.medianRssi.isFinite() && it.spreadDb.isFinite() && it.samples >= 20 }
                        .distinctBy { it.metres }
                }.getOrDefault(emptyList())
                put(id, loaded)
            }
        }
    }
    var capture by remember(anchorKey) { mutableStateOf<RangeCapture?>(null) }
    var progress by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val latestFresh by rememberUpdatedState(fresh)
    val latestScanning by rememberUpdatedState(scanning)
    LaunchedEffect(capture) {
        val task = capture ?: return@LaunchedEffect
        val started = android.os.SystemClock.elapsedRealtime()
        val samples = mutableListOf<Double>(); var lastSeen = -1L
        while (android.os.SystemClock.elapsedRealtime() - started < 30_000L) {
            if (!latestScanning) { message = "Recording cancelled: start scanning and try again."; capture = null; return@LaunchedEffect }
            val r = latestFresh[task.identity]
            if (r != null && r.seenAt >= started && r.seenAt > lastSeen) {
                samples += r.raw.toDouble(); lastSeen = r.seenAt
            }
            progress = "${((android.os.SystemClock.elapsedRealtime() - started) / 1000).coerceAtMost(30)} / 30 s · ${samples.size} samples"
            delay(250)
        }
        if (samples.size < 20) message = "Minor ${task.identity.minor}: only ${samples.size} fresh samples; at least 20 are needed. Keep the app open, check Bluetooth and retry."
        else {
            val median = sampleMedian(samples)
            val spread = 1.4826 * sampleMedian(samples.map { kotlin.math.abs(it - median) })
            val point = CalibrationPoint(task.metres, median, spread, samples.size)
            val points = recordings[task.identity].orEmpty().filter { it.metres != task.metres } + point
            recordings[task.identity] = points
            val array = org.json.JSONArray()
            points.forEach { p -> array.put(JSONObject().put("distance", p.metres).put("rssi", p.medianRssi)
                .put("spread", p.spreadDb).put("samples", p.samples)) }
            val key = calibrationKey(task.identity)
            prefs.edit().putString("$key:points2", array.toString()).apply()
            message = String.format(java.util.Locale.US, "Minor %d: %.1f m recorded, %.1f dBm median, %.1f dB robust spread, %d samples. %d/4 recordings complete.",
                task.identity.minor, task.metres, median, spread, samples.size, points.size)
            if (points.size == 4) {
                try {
                    val checked = fitCheckedCalibration(points); val cal = checked.model
                    prefs.edit().putFloat("$key:A", cal.atOneMetre.toFloat()).putFloat("$key:n", cal.exponent.toFloat())
                        .putInt("$key:version", 2).putFloat("$key:checkError", checked.checkErrorMetres.toFloat()).apply()
                    revision++
                    message = String.format(java.util.Locale.US, "Minor %d: model saved after independent check. At 1.5 m, range error was %.2f m; training fit %.1f dB RMS. This does not establish position accuracy. Test C7 first before recording A1/A3.",
                        task.identity.minor, checked.checkErrorMetres, checked.fitDb)
                } catch (e: IllegalArgumentException) {
                    // A replacement attempt that fails must not keep an old model active.
                    prefs.edit().remove("$key:version").apply(); revision++
                    message = "Minor ${task.identity.minor}: ${e.message ?: "Model not supported."} Stop here and send this message before repeating all beacons."
                }
            }
        }
        capture = null
    }
    val usable = anchors.mapNotNull { b ->
        val r = fresh[liveIdentity(b)]; val cal = calibrations[liveIdentity(b)]
        if (scanning && capture == null && r != null && r.samples >= 5 && now - r.seenAt in 0L..2500L && cal != null)
            RangeAnchor(b.x, b.y, liveRangeMetres(r.filtered, cal)) else null
    }
    val times = anchors.mapNotNull { fresh[liveIdentity(it)]?.seenAt }
    val synchronized = times.size == 3 && times.maxOrNull()!! - times.minOrNull()!! <= 1500L
    val solution = if (usable.size == 3 && synchronized) runCatching { solveLivePosition(usable) }.getOrNull() else null
    val span = maxOf(separation(1, 2), separation(1, 3), separation(2, 3))
    // Suppress nonsensical far-away results rather than pinning them onto a beacon.
    val position = solution?.takeIf { it.residualMeters <= 0.75 &&
            it.x in (anchors.minOf { b -> b.x } - span)..(anchors.maxOf { b -> b.x } + span) &&
            it.y in (anchors.minOf { b -> b.y } - span)..(anchors.maxOf { b -> b.y } + span) }
    val c7 = anchors.first { it.minor == 3 }; val a1 = anchors.first { it.minor == 1 }
    val truthX = (c7.x + a1.x) / 2.0; val truthY = (c7.y + a1.y) / 2.0
    var showTruth by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var checkStatus by remember { mutableStateOf("") }
    val latestPosition by rememberUpdatedState(position)
    val latestSolution by rememberUpdatedState(solution)
    val latestTimes by rememberUpdatedState(times)
    LaunchedEffect(checking) {
        if (!checking) return@LaunchedEffect
        val errors = mutableListOf<Double>(); val started = android.os.SystemClock.elapsedRealtime()
        var previousTimes = emptyList<Long>()
        var passed = 0; var unavailable = 0
        while (android.os.SystemClock.elapsedRealtime() - started < 15_000L) {
            if (!latestScanning) { checkStatus = "Test cancelled: scanning stopped."; checking = false; return@LaunchedEffect }
            // Measure raw candidates too: using only accepted positions would hide failures.
            val p = latestSolution; val stamps = latestTimes
            if (p != null && stamps != previousTimes) {
                errors += kotlin.math.hypot(p.x - truthX, p.y - truthY); previousTimes = stamps.toList()
                if (latestPosition != null) passed++
            } else unavailable++
            checkStatus = "Testing · ${errors.size} calculated / $passed passed quality checks · keep the phone at the marked midpoint"
            delay(500)
        }
        checkStatus = positionTrialSummary(errors, passed, unavailable)
        checking = false
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Live position test · A1 / A3 / C7", fontWeight = FontWeight.Bold)
            Text("Measured triangle only. Beacon 4's unmeasured placement is excluded.", color = Muted, fontSize = 12.sp)
            MeasuredPositionMap(anchors, fresh.keys, target?.id, position,
                if (showTruth) truthX to truthY else null, onSelect)
            Text("Blue dot = estimated phone · green = live beacon · orange ring = destination · purple cross = test midpoint", fontSize = 12.sp, color = Muted)
            when {
                capture != null -> Text("Recording calibration; position is paused.", color = Muted)
                calibrations.size < 3 -> Text("Checked calibration needed (${calibrations.size}/3). Old two-point models are retained in storage but are no longer used. Start with C7 only.")
                !scanning -> Text("Start scanning to calculate your position.")
                usable.size < 3 || !synchronized -> Text("Waiting for three fresh, synchronized signals. No position shown.")
                position == null -> {
                    Text(when {
                        solution == null -> "No numerical position could be calculated from these ranges."
                        solution.residualMeters > 0.75 -> String.format(java.util.Locale.US,
                            "Position hidden: range-fit mismatch %.2f m exceeds the 0.75 m quality limit.", solution.residualMeters)
                        else -> "Position hidden: the calculated point is too far outside this measured test area."
                    }, color = MaterialTheme.colorScheme.error)
                    Text("You can still run the midpoint accuracy test below. It records rejected estimates without treating them as a usable position.", fontSize = 13.sp)
                }
                else -> {
                    Text(String.format(java.util.Locale.US, "Estimated phone: X %.2f m · Y %.2f m", position.x, position.y), fontWeight = FontWeight.Bold, color = Blue)
                    Text(String.format(java.util.Locale.US, "Range-fit mismatch: %.2f m. This is not a position-accuracy measurement.", position.residualMeters), fontSize = 12.sp, color = Muted)
                    val destination = anchors.firstOrNull { it.id == target?.id }
                    if (destination != null) Text(String.format(java.util.Locale.US, "Estimated straight-line distance to %s: %.2f m", destination.label,
                        kotlin.math.hypot(position.x - destination.x, position.y - destination.y)), fontWeight = FontWeight.Bold)
                }
            }
            if (solution != null && position == null) Text(String.format(java.util.Locale.US,
                "Rejected calculation (diagnostic only): X %.2f m · Y %.2f m · range mismatch %.2f m",
                solution.x, solution.y, solution.residualMeters), color = Muted, fontSize = 12.sp)
            Text("Live range details", fontWeight = FontWeight.Bold)
            anchors.forEach { b ->
                val r = fresh[liveIdentity(b)]; val cal = calibrations[liveIdentity(b)]
                val detail = when {
                    r == null -> "no fresh signal"
                    cal == null -> "calibration needed"
                    else -> String.format(java.util.Locale.US, "RSSI %.1f dBm → %.2f m estimate · age %.1f s",
                        r.filtered, liveRangeMetres(r.filtered, cal), (now - r.seenAt).coerceAtLeast(0) / 1000.0)
                }
                Text("${b.label}: $detail", fontSize = 12.sp, color = Muted)
            }
            TextButton(onClick = { showTruth = !showTruth }, enabled = !checking) { Text(if (showTruth) "Hide midpoint test" else "Check positioning accuracy") }
            if (showTruth) {
                Text("Stand halfway between C7 and A1: 1.255 m from each beacon on their connecting line. Keep the phone at beacon height. The purple cross marks that known point.", fontSize = 13.sp)
                Text("This diagnostic test includes rejected calculations. It does not enable unreliable positions for navigation.", fontSize = 12.sp, color = Muted)
                Button(onClick = { checking = true }, enabled = scanning && calibrations.size == 3 && !checking && capture == null,
                    modifier = Modifier.fillMaxWidth()) { Text(if (checking) "Testing for 15 seconds…" else "Measure error here · 15 seconds") }
                if (checkStatus.isNotBlank()) Text(checkStatus, fontSize = 13.sp)
            }
            if (target?.minor !in 1..3) Text("Tap C7 (3), A1 (1), or A3 (2) to choose a measured destination.", color = Blue)
            Text("This tests positioning. A straight line is not a verified walking route. Dijkstra walking guidance is not enabled here.", fontSize = 12.sp, color = Muted)
            TextButton(onClick = { showCalibration = !showCalibration }) { Text(if (showCalibration) "Hide calibration" else "Calibrate signals") }
            if (showCalibration) {
                Text("Start with C7 only. Record at 1 m, 2 m and 3 m along the same unobstructed line from the fixed beacon. Then record a separate check at 1.5 m. Keep the same phone grip, height and orientation you will use for testing; do not switch from lying flat to holding upright. Each recording takes 30 s. Keep the app open.", fontSize = 13.sp)
                Text("The 1.5 m recording is not used to fit the model. Saving requires its estimated range to be within 0.50 m, sufficient change across 1–3 m and stable readings. These experimental checks do not guarantee accurate navigation.", fontSize = 12.sp, color = Muted)
                AdminChoice("Beacon to calibrate", calibrationMinor, anchors.map { it.minor.toString() to it.label }, capture == null && !checking) { calibrationMinor = it }
                val chosen = anchors.first { it.minor.toString() == calibrationMinor }; val chosenID = liveIdentity(chosen)
                anchors.forEach { b ->
                    val id = liveIdentity(b); val cal = calibrations[id]; val points = recordings[id].orEmpty()
                    Text(if (cal != null) String.format(java.util.Locale.US, "%s: CHECKED · reference %.1f dBm · exponent %.2f", b.label, cal.atOneMetre, cal.exponent)
                    else "${b.label}: ${points.size}/4 recordings · model not checked", fontSize = 12.sp)
                }
                if (capture == null) {
                    val points = recordings[chosenID].orEmpty()
                    val next = calibrationSteps.firstOrNull { d -> points.none { it.metres == d } }
                    points.sortedBy { calibrationSteps.indexOf(it.metres) }.forEach { p ->
                        Text(String.format(java.util.Locale.US, "%.1f m: %.1f dBm · spread %.1f dB · %d samples", p.metres, p.medianRssi, p.spreadDb, p.samples), fontSize = 12.sp)
                    }
                    if (next == null) Text("All four recordings are stored. You can replace a single recording below without discarding the others. Keep the beacon, environment and phone orientation unchanged. If the setup changed, restart the complete series.", fontSize = 12.sp, color = Muted)
                    calibrationSteps.forEach { d ->
                        OutlinedButton(onClick = { message = ""; capture = RangeCapture(chosenID, d) },
                            enabled = scanning && !checking && chosenID in fresh && (next == d || next == null),
                            modifier = Modifier.fillMaxWidth()) {
                            Text(when {
                                d == 1.5 && next == null -> "Repeat independent check at 1.5 m · 30 s"
                                d == 1.5 -> "Independent check at 1.5 m · 30 s"
                                next == null -> "Re-record at ${d.toInt()} m · 30 seconds"
                                else -> "Record at ${d.toInt()} m · 30 seconds"
                            })
                        }
                    }
                    TextButton(onClick = {
                        prefs.edit().remove("${calibrationKey(chosenID)}:points2").remove("${calibrationKey(chosenID)}:version").apply()
                        recordings[chosenID] = emptyList(); revision++; message = "Record a new complete series for Minor ${chosen.minor}."
                    }, enabled = !checking && points.isNotEmpty()) { Text("Restart measurements for this beacon") }
                } else {
                    Text("Recording Minor ${capture!!.identity.minor} at ${capture!!.metres} m · $progress")
                    TextButton(onClick = { capture = null; message = "Recording cancelled." }) { Text("Cancel recording") }
                }
                if (message.isNotBlank()) Text(message, fontSize = 13.sp,
                    color = if (message.contains("Not saved") || message.contains("only ")) MaterialTheme.colorScheme.error else Ink)
            }
        }
    }
}

@Composable
private fun MeasuredPositionMap(beacons: List<RegisteredBeacon>, fresh: Set<LiveBeaconIdentity>, destination: Long?,
                                position: TrilateratedPosition?, truth: Pair<Double, Double>?, onSelect: (RegisteredBeacon) -> Unit) {
    var canvasSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val margin = with(density) { 44.dp.toPx() }
    // Include a valid estimate in the bounds, without changing its coordinates.
    val xs = beacons.map { it.x } + listOfNotNull(position?.x, truth?.first)
    val ys = beacons.map { it.y } + listOfNotNull(position?.y, truth?.second)
    val lowX = xs.minOrNull() ?: 0.0; val highX = xs.maxOrNull() ?: 1.0
    val lowY = ys.minOrNull() ?: 0.0; val highY = ys.maxOrNull() ?: 1.0
    fun point(x: Double, y: Double): Offset {
        val scale = minOf((canvasSize.width - 2 * margin).coerceAtLeast(1f) / (highX - lowX).coerceAtLeast(1.0),
            (canvasSize.height - 2 * margin).coerceAtLeast(1f) / (highY - lowY).coerceAtLeast(1.0))
        return Offset((canvasSize.width / 2f + (x - (lowX + highX) / 2) * scale).toFloat(),
            (canvasSize.height / 2f - (y - (lowY + highY) / 2) * scale).toFloat())
    }
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER } }
    Canvas(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(16.dp)).background(LightBlue)
        .onSizeChanged { canvasSize = it }
        .pointerInput(beacons, canvasSize, lowX, highX, lowY, highY) {
            detectTapGestures { tap ->
                val b = beacons.minByOrNull { val p = point(it.x, it.y); kotlin.math.hypot((p.x - tap.x).toDouble(), (p.y - tap.y).toDouble()) }
                if (b != null) { val p = point(b.x, b.y)
                    if ((p - tap).getDistance() < with(density) { 30.dp.toPx() }) onSelect(b)
                }
            }
        }) {
        truth?.let { val p = point(it.first, it.second); val r = 9.dp.toPx()
            drawLine(Color(0xFF8B35B5), p - Offset(r, r), p + Offset(r, r), 3.dp.toPx())
            drawLine(Color(0xFF8B35B5), p + Offset(-r, r), p + Offset(r, -r), 3.dp.toPx())
        }
        beacons.forEach { b ->
            val p = point(b.x, b.y)
            drawCircle(if (liveIdentity(b) in fresh) Green else Muted, 15.dp.toPx(), p)
            if (b.id == destination) drawCircle(Color(0xFFC96A00), 21.dp.toPx(), p, style = Stroke(3.dp.toPx()))
            paint.textSize = 13.sp.toPx(); paint.color = android.graphics.Color.WHITE
            drawContext.canvas.nativeCanvas.drawText(b.minor.toString(), p.x, p.y + 4.dp.toPx(), paint)
            paint.color = android.graphics.Color.rgb(7, 16, 39)
            val label = when (b.minor) { 1 -> "A1"; 2 -> "A3"; else -> "C7" }
            drawContext.canvas.nativeCanvas.drawText(label, p.x, p.y - 28.dp.toPx(), paint)
        }
        position?.let { val p = point(it.x, it.y)
            drawCircle(Color.White, 11.dp.toPx(), p); drawCircle(Blue, 8.dp.toPx(), p)
            paint.textSize = 12.sp.toPx(); paint.color = android.graphics.Color.rgb(18, 100, 245)
            drawContext.canvas.nativeCanvas.drawText("You (estimate)", p.x.coerceIn(50.dp.toPx(), size.width - 50.dp.toPx()), p.y + 24.dp.toPx(), paint)
        }
    }
}

private data class RangeAnchor(val x: Double, val y: Double, val distance: Double)
private data class TrilateratedPosition(val x: Double, val y: Double, val residualMeters: Double)

// Linear least squares of squared range equations, relative to the first anchor.
// Inputs use meters in one floor's shared coordinate system.
private fun trilaterate2D(anchors: List<RangeAnchor>): TrilateratedPosition {
    require(anchors.size >= 3) { "At least three beacon ranges are required." }
    require(anchors.all { it.x.isFinite() && it.y.isFinite() && it.distance.isFinite() && it.distance >= 0 }) {
        "Beacon coordinates and ranges must be finite; ranges cannot be negative."
    }
    val origin = anchors.first()
    var aa = 0.0; var ab = 0.0; var bb = 0.0; var ac = 0.0; var bc = 0.0
    for (anchor in anchors.drop(1)) {
        val dx = anchor.x - origin.x
        val dy = anchor.y - origin.y
        val a = 2.0 * dx
        val b = 2.0 * dy
        val c = origin.distance * origin.distance - anchor.distance * anchor.distance + dx * dx + dy * dy
        aa += a * a; ab += a * b; bb += b * b; ac += a * c; bc += b * c
    }
    val determinant = aa * bb - ab * ab
    val trace = aa + bb
    require(determinant.isFinite() && trace.isFinite() && trace > 0 && determinant > 1e-10 * trace * trace) {
        "Beacon placement is collinear or too close to collinear. Arrange the beacons in a triangle."
    }
    val x = origin.x + (ac * bb - bc * ab) / determinant
    val y = origin.y + (bc * aa - ac * ab) / determinant
    require(x.isFinite() && y.isFinite()) { "Could not calculate a finite position." }
    val residual = kotlin.math.sqrt(anchors.sumOf {
        val error = kotlin.math.hypot(x - it.x, y - it.y) - it.distance
        error * error
    } / anchors.size)
    require(residual.isFinite()) { "Invalid range residual." }
    return TrilateratedPosition(x, y, residual)
}

private class TrilaterationRssiFilter {
    private var value: Double? = null
    private var variance = 16.0
    fun update(reading: Double): Double {
        require(reading.isFinite())
        val old = value
        if (old == null) { value = reading; return reading }
        val predicted = variance + 0.5
        val gain = predicted / (predicted + 16.0)
        val next = old + gain * (reading - old)
        variance = (1.0 - gain) * predicted
        value = next
        return next
    }
}
private data class TrilaterationReading(val beacon: RegisteredBeacon, val rawDistance: Double, val distance: Double)

@Composable
private fun ThreeBeaconTrilaterationDemo(graph: RoutingGraph, destination: Long, accessibleOnly: Boolean) {
    var allBeacons by remember { mutableStateOf<List<RegisteredBeacon>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    var noisy by remember { mutableStateOf(false) }
    var horizontal by remember { mutableStateOf(0.35f) }
    var vertical by remember { mutableStateOf(0.25f) }
    var running by remember { mutableStateOf(true) }
    var reset by remember { mutableStateOf(0) }
    var readings by remember { mutableStateOf<List<TrilaterationReading>>(emptyList()) }
    var estimate by remember { mutableStateOf<TrilateratedPosition?>(null) }
    var solveError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(retry) {
        loading = true; loadError = null; allBeacons = emptyList()
        try { allBeacons = requestRegisteredBeacons() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { loadError = "Could not load the three beacons. Check /beacons and the server address." }
        finally { loading = false }
    }
    Text("Three-beacon trilateration • SIMULATION", fontWeight = FontWeight.Bold, fontSize = 20.sp)
    Text("Sliders generate a virtual position. Ranges are then solved independently to estimate it. This does not receive phone Bluetooth readings.", color = Muted)
    if (loading) { CircularProgressIndicator(); return }
    if (loadError != null) {
        Text(loadError!!, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { retry++ }) { Text("Reload trilateration beacons") }
        return
    }
    // Keep all ranging anchors on one floor and in one advertised UUID/Major group.
    val anchors = allBeacons.groupBy { Triple(it.floorId, it.uuid.lowercase(), it.major) }
        .values.firstOrNull { it.size >= 3 }?.sortedBy { it.minor }?.take(3).orEmpty()
    if (anchors.size < 3) { Text("Register at least three active beacons on the same floor with the same UUID and Major."); return }
    if (anchors.map { it.minor }.distinct().size != anchors.size) { Text("Beacon Minor values must be unique."); return }
    val minX = anchors.minOf { it.x }; val maxX = anchors.maxOf { it.x }
    val minY = anchors.minOf { it.y }; val maxY = anchors.maxOf { it.y }
    val trueX = minX + (maxX - minX) * horizontal
    val trueY = minY + (maxY - minY) * vertical
    val latestX by rememberUpdatedState(trueX)
    val latestY by rememberUpdatedState(trueY)
    val filters = remember(anchors, noisy, reset) { anchors.associate { it.id to TrilaterationRssiFilter() } }
    val random = remember(anchors, noisy, reset) { kotlin.random.Random(83) }
    LaunchedEffect(anchors, noisy, reset, running) {
        if (!running) return@LaunchedEffect
        while (true) {
            try {
                readings = anchors.map { beacon ->
                    val exact = kotlin.math.hypot(latestX - beacon.x, latestY - beacon.y)
                    if (!noisy) TrilaterationReading(beacon, exact, exact)
                    else {
                        // Synthetic n=2 path loss model; near-field distances clamp at 0.25 m.
                        val expectedRssi = beacon.txPower - 20.0 * kotlin.math.log10(exact.coerceAtLeast(0.25))
                        val rawRssi = expectedRssi + (random.nextDouble() * 2.0 - 1.0) * kotlin.math.sqrt(48.0)
                        val filtered = filters.getValue(beacon.id).update(rawRssi)
                        val rawRange = Math.pow(10.0, (beacon.txPower - rawRssi) / 20.0)
                        val filteredRange = Math.pow(10.0, (beacon.txPower - filtered) / 20.0)
                        TrilaterationReading(beacon, rawRange, filteredRange)
                    }
                }
                estimate = trilaterate2D(readings.map { RangeAnchor(it.beacon.x, it.beacon.y, it.distance) })
                solveError = null
            } catch (e: IllegalArgumentException) { estimate = null; solveError = e.message }
            delay(500)
        }
    }
    anchors.forEach { Text("${it.label}: (${it.x}, ${it.y}) • Minor ${it.minor}", color = Muted) }
    Text("Virtual phone X")
    Slider(horizontal, { horizontal = it }, enabled = running)
    Text("Virtual phone Y")
    Slider(vertical, { vertical = it }, enabled = running)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(noisy, { noisy = it }, enabled = running)
        Spacer(Modifier.width(8.dp)); Text("Add RSSI noise + Kalman filtering")
    }
    Row {
        TextButton(onClick = { running = !running }) { Text(if (running) "Pause" else "Resume") }
        TextButton(onClick = { reset++; running = true }) { Text("Reset filters") }
    }
    Text(String.format(java.util.Locale.US, "Virtual position: (%.2f, %.2f) m", trueX, trueY))
    readings.forEach { r ->
        Text(String.format(java.util.Locale.US, "%s range: raw %.2f m • used %.2f m", r.beacon.label, r.rawDistance, r.distance))
    }
    solveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val position = estimate
    if (position != null) {
        Text(String.format(java.util.Locale.US, "Estimated position: (%.2f, %.2f) m", position.x, position.y), fontWeight = FontWeight.Bold)
        Text(String.format(java.util.Locale.US, "Simulation position error: %.2f m • range residual: %.2f m",
            kotlin.math.hypot(position.x - trueX, position.y - trueY), position.residualMeters), color = Muted)
    }
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(7, 16, 39); textAlign = android.graphics.Paint.Align.CENTER
    } }
    Canvas(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFEAF1F9))) {
        val margin = 40.dp.toPx()
        val scale = minOf((size.width - 2 * margin).coerceAtLeast(1f) / (maxX - minX).coerceAtLeast(1.0),
            (size.height - 2 * margin).coerceAtLeast(1f) / (maxY - minY).coerceAtLeast(1.0))
        fun point(x: Double, y: Double) = Offset((size.width / 2 + (x - (minX + maxX) / 2) * scale).toFloat(),
            (size.height / 2 - (y - (minY + maxY) / 2) * scale).toFloat())
        paint.textSize = 11.sp.toPx()
        anchors.forEach { beacon ->
            val p = point(beacon.x, beacon.y)
            drawCircle(Color(0xFFB85B00), 8.dp.toPx(), p)
            drawContext.canvas.nativeCanvas.drawText(beacon.label, p.x, p.y - 13.dp.toPx(), paint)
        }
        drawCircle(Color(0xFF697386), 12.dp.toPx(), point(trueX, trueY), style = Stroke(2.dp.toPx()))
        position?.let {
            val p = point(it.x, it.y)
            if (p.x in 0f..size.width && p.y in 0f..size.height) drawCircle(Blue, 7.dp.toPx(), p)
        }
    }
    Text("Orange: beacons • Grey ring: virtual phone • Blue: trilateration estimate. A noisy estimate may fall outside the view.", color = Muted)
    if (position != null) {
        val nearest = graph.nodes.filter { it.floorId == anchors.first().floorId }.minByOrNull {
            kotlin.math.hypot(it.x - position.x, it.y - position.y)
        }
        if (nearest != null) {
            val outcome = remember(graph, nearest.id, destination, accessibleOnly) {
                runCatching { shortestRoute(graph, nearest.id, destination, accessibleOnly) }
            }
            Text("Demo map matching: nearest node ${routingNodeLabel(nearest)}")
            val path = outcome.getOrNull()
            if (outcome.isFailure) Text("Invalid graph for routing.")
            else if (path == null) Text("No route to the selected destination.")
            else {
                Text(String.format(java.util.Locale.US, "Dijkstra distance from snapped node: %.1f m", path.meters))
                Text(path.nodeIds.joinToString(" → ") { id -> routingNodeLabel(graph.nodes.first { it.id == id }) })
            }
        }
    }
    Text("Coordinates and calibration are demo values. Noisy mode assumes n=2 and example Kalman settings. Nearest-node routing does not include distance from the estimate to that node.", color = Muted)
}
private data class LiveBeaconIdentity(val uuid: String, val major: Int, val minor: Int)
private data class LiveBeaconFrame(val identity: LiveBeaconIdentity, val advertisedCalibration: Int)

// Android manufacturer-specific data excludes the little-endian company ID.
private fun parseLiveIBeacon(data: ByteArray): LiveBeaconFrame? {
    if (data.size < 23 || (data[0].toInt() and 255) != 2 || (data[1].toInt() and 255) != 21) return null
    var high = 0L; var low = 0L
    for (i in 2..9) high = (high shl 8) or (data[i].toLong() and 255)
    for (i in 10..17) low = (low shl 8) or (data[i].toLong() and 255)
    fun unsigned16(index: Int) = ((data[index].toInt() and 255) shl 8) or (data[index + 1].toInt() and 255)
    return LiveBeaconFrame(LiveBeaconIdentity(java.util.UUID(high, low).toString(), unsigned16(18), unsigned16(20)), data[22].toInt())
}

private class LiveRssiKalman {
    private var estimate: Double? = null
    private var variance = 16.0
    fun update(rssi: Int): Double {
        require(rssi in -127..-1)
        val prior = estimate
        if (prior == null) { estimate = rssi.toDouble(); return rssi.toDouble() }
        val predicted = variance + 0.5
        val gain = predicted / (predicted + 16.0)
        val next = prior + gain * (rssi - prior)
        variance = (1.0 - gain) * predicted
        estimate = next
        return next
    }
}

private const val LIVE_BEACON_TIMEOUT_MS = 8_000L
private fun isLiveReadingFresh(now: Long, seen: Long): Boolean = seen <= now && now - seen <= LIVE_BEACON_TIMEOUT_MS
private data class LiveSignalReading(
    val identity: LiveBeaconIdentity, val raw: Int, val filtered: Double,
    val seenAt: Long, val samples: Int, val advertisedCalibration: Int
)
private class ForegroundBeaconScanner(context: android.content.Context, beacons: List<RegisteredBeacon>) {
    private val context = context.applicationContext
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val registered = beacons.map { LiveBeaconIdentity(it.uuid.lowercase(java.util.Locale.ROOT), it.major, it.minor) }.toSet()
    private val readings = mutableMapOf<LiveBeaconIdentity, LiveSignalReading>()
    private val filters = mutableMapOf<LiveBeaconIdentity, LiveRssiKalman>()
    private val telemetry = mutableMapOf<LiveBeaconIdentity, BeaconTelemetry>()
    fun telemetrySnapshot(): Map<LiveBeaconIdentity, BeaconTelemetry> = telemetry.toMap()
    private var scanner: android.bluetooth.le.BluetoothLeScanner? = null
    private var callback: android.bluetooth.le.ScanCallback? = null
    private var generation = 0
    var scanning by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun neededPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31) arrayOf(
        android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT,
        android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION
    ) else arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
    fun hasPermissions(): Boolean = neededPermissions().filter { it != android.Manifest.permission.ACCESS_COARSE_LOCATION }
        .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    fun snapshot(): Map<LiveBeaconIdentity, LiveSignalReading> = readings.toMap()
    fun permissionDenied() { error = "Allow precise Location and, on Android 12+, Nearby devices. If blocked, enable them in the phone's app settings." }
    fun stop() {
        generation++
        scanning = false
        val oldScanner = scanner; val oldCallback = callback
        scanner = null; callback = null
        if (oldCallback != null) try { oldScanner?.stopScan(oldCallback) } catch (_: Exception) { }
    }
    private fun settingsProblem(): String? {
        if (!hasPermissions()) return "Location/Nearby devices permission is missing."
        val manager = context.getSystemService(android.content.Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
            ?: return "Bluetooth is not supported on this device."
        if (manager.adapter?.isEnabled != true) return "Turn on Bluetooth in the phone settings."
        val locations = context.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
        val locationOn = if (Build.VERSION.SDK_INT >= 28) locations.isLocationEnabled else
            locations.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) || locations.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)
        if (!locationOn) return "Turn on the phone's Location setting for this positioning test."
        return null
    }
    fun checkWhileScanning() {
        if (!scanning) return
        try { settingsProblem()?.let { stop(); error = it } }
        catch (_: SecurityException) { stop(); error = "Permissions changed. Grant access and start scanning again." }
    }
    fun start() {
        if (scanning) return
        error = null
        try {
            settingsProblem()?.let { error = it; return }
            val manager = context.getSystemService(android.content.Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager
            val nextScanner = manager.adapter.bluetoothLeScanner ?: run { error = "Bluetooth scanner unavailable. Check Bluetooth is on."; return }
            readings.clear(); filters.clear(); telemetry.clear()
            val currentGeneration = ++generation
            val nextCallback = object : android.bluetooth.le.ScanCallback() {
                private fun consume(result: android.bluetooth.le.ScanResult) {
                    val payload = result.scanRecord?.getManufacturerSpecificData(0x004C) ?: return
                    val frame = parseLiveIBeacon(payload) ?: return
                    if (frame.identity !in registered || result.rssi !in -127..-1) return
                    val seen = result.timestampNanos / 1_000_000L
                    val status = result.scanRecord?.getManufacturerSpecificData(0xFFFF)?.let { parseBeaconTelemetry(it) }
                    handler.post {
                        if (!scanning || generation != currentGeneration) return@post
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (!isLiveReadingFresh(now, seen)) return@post
                        val previous = readings[frame.identity]
                        if (previous != null && seen <= previous.seenAt) return@post
                        if (previous == null || !isLiveReadingFresh(seen, previous.seenAt)) filters[frame.identity] = LiveRssiKalman()
                        val filtered = filters.getValue(frame.identity).update(result.rssi)
                        readings[frame.identity] = LiveSignalReading(frame.identity, result.rssi, filtered, seen,
                            if (previous == null || !isLiveReadingFresh(seen, previous.seenAt)) 1 else previous.samples + 1,
                            frame.advertisedCalibration)
                        if (status != null) telemetry[frame.identity] = status
                    }
                }
                override fun onScanResult(callbackType: Int, result: android.bluetooth.le.ScanResult) { consume(result) }
                override fun onBatchScanResults(results: MutableList<android.bluetooth.le.ScanResult>) { results.forEach { consume(it) } }
                override fun onScanFailed(errorCode: Int) { handler.post {
                    if (generation == currentGeneration) { stop(); error = "BLE scan failed (code $errorCode). Stop other scanner apps, wait 30 seconds, then retry." }
                } }
            }
            scanner = nextScanner; callback = nextCallback; scanning = true
            val filter = android.bluetooth.le.ScanFilter.Builder().setManufacturerData(0x004C, byteArrayOf(0x02, 0x15)).build()
            val settings = android.bluetooth.le.ScanSettings.Builder().setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setReportDelay(0).build()
            nextScanner.startScan(listOf(filter), settings, nextCallback)
        } catch (_: SecurityException) { stop(); error = "Bluetooth/Location permission is missing. Grant it in app settings." }
        catch (_: Exception) { stop(); error = "Could not start Bluetooth scan. Check permissions and Bluetooth, then retry." }
    }
}

@Composable
private fun LiveBeaconScreen(onBack: () -> Unit) {
    var beacons by remember { mutableStateOf<List<RegisteredBeacon>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        loading = true; loadError = null; beacons = emptyList()
        try {
            val loaded = requestRegisteredBeacons()
            require(loaded.map { LiveBeaconIdentity(it.uuid.lowercase(java.util.Locale.ROOT), it.major, it.minor) }.distinct().size == loaded.size)
            beacons = loaded
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { loadError = "Could not load beacon configuration. Check the phone can open $BACKEND_URL/beacons?location_id=$DEMO_LOCATION_ID" }
        finally { loading = false }
    }
    val context = LocalContext.current
    val controller = remember(context, beacons) { ForegroundBeaconScanner(context, beacons) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (controller.hasPermissions()) controller.start() else controller.permissionDenied()
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(controller, owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) controller.stop()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); controller.stop() }
    }
    var snapshot by remember(controller) { mutableStateOf<Map<LiveBeaconIdentity, LiveSignalReading>>(emptyMap()) }
    var now by remember(controller) { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(controller) {
        while (true) {
            controller.checkWhileScanning()
            now = android.os.SystemClock.elapsedRealtime()
            snapshot = controller.snapshot()
            delay(500)
        }
    }
    val fresh = if (controller.scanning) snapshot.filterValues { isLiveReadingFresh(now, it.seenAt) } else emptyMap()
    val strongest = fresh.values.filter { it.samples >= 3 }.maxByOrNull { it.filtered }?.identity
    fun identity(b: RegisteredBeacon) = LiveBeaconIdentity(b.uuid.lowercase(java.util.Locale.ROOT), b.major, b.minor)
    val strongestBeacon = beacons.firstOrNull { identity(it) == strongest }
    var floor by remember(beacons) { mutableStateOf(beacons.firstOrNull()?.floorId) }
    Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Live ESP32 signals", fontSize = 23.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onBack) { Text("Back") }
        }
        Text("Real Bluetooth readings • no simulation", color = Green, fontWeight = FontWeight.Bold)
        Text("Beacons are matched by UUID + Major + Minor to your database. Keep this screen open during the test.", color = Muted)
        if (loading) CircularProgressIndicator()
        loadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        controller.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (controller.hasPermissions()) controller.start() else permissionLauncher.launch(controller.neededPermissions())
            }, enabled = !loading && beacons.isNotEmpty() && !controller.scanning) { Text("Start scan") }
            OutlinedButton(onClick = { controller.stop() }, enabled = controller.scanning) { Text("Stop") }
        }
        TextButton(onClick = { controller.stop(); reload++ }, enabled = !loading) { Text("Reload database beacons") }
        Text(if (controller.scanning) "Scanning • ${fresh.size} recent registered signal(s)" else "Scan stopped")
        strongestBeacon?.let { Text("Strongest filtered signal: ${it.label} (Minor ${it.minor})", fontWeight = FontWeight.Bold, color = Blue) }
        if (controller.scanning && fresh.size < 3) Text("With ${fresh.size} recent signal(s), a unique 2D phone position cannot be calculated.", color = Muted)
        if (controller.scanning && fresh.size >= 3) Text("Three signals detected. Measure coordinates and calibrate before enabling a physical position estimate.", color = Muted)
        Text("The strongest signal indicates a beacon area, not a measured phone coordinate. Body orientation, walls and reflections affect RSSI.", color = Muted)
        if (!loading && beacons.isEmpty() && loadError == null) Text("No active beacons registered for this location.")
        beacons.forEach { b ->
            val reading = snapshot[identity(b)]
            val live = fresh[identity(b)]
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("${b.label} • Minor ${b.minor}", fontWeight = FontWeight.Bold)
                    Text("Major ${b.major} • Floor ID ${b.floorId}", color = Muted)
                    if (live != null) {
                        Text(String.format(java.util.Locale.US, "RSSI %d dBm • Kalman %.1f dBm", live.raw, live.filtered), color = Green)
                        Text("${live.samples} samples • last seen ${(now - live.seenAt) / 1000}s ago", color = Muted)
                        Text("Broadcast calibration ${live.advertisedCalibration} dBm • database ${b.txPower} dBm", color = Muted)
                    } else Text(if (reading == null) "Not seen during this scan" else "No current signal • last seen ${(now - reading.seenAt).coerceAtLeast(0) / 1000}s ago", color = Muted)
                    Text("Stored beacon coordinates: (${b.x}, ${b.y}) m", color = Muted)
                }
            }
        }
        val floors = beacons.map { it.floorId }.distinct()
        if (floors.isNotEmpty()) {
            AdminChoice("Map floor", floor?.toString(), floors.map { it.toString() to "Floor ID $it" }, true) { floor = it.toLong() }
            val visible = beacons.filter { it.floorId == floor }
            Text("Beacon placement — saved map coordinates", fontWeight = FontWeight.Bold)
            Text("Green: recent signal • grey: not currently heard • blue ring: strongest filtered signal. These dots mark ESP32s, not the phone. Your coordinates are still demo values.", color = Muted)
            LiveBeaconPlacementMap(visible, fresh.keys, strongest)
        }
        Text("Powered beacons can be Minors 1 and 4. Unpowered records remain visible but are excluded after 8 seconds without a fresh reading.", color = Muted)
    }
}

@Composable
private fun LiveBeaconPlacementMap(beacons: List<RegisteredBeacon>, fresh: Set<LiveBeaconIdentity>, strongest: LiveBeaconIdentity?) {
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(7,16,39); textAlign = android.graphics.Paint.Align.CENTER
    } }
    Canvas(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFEAF1F9))) {
        if (beacons.isEmpty()) return@Canvas
        val minX = beacons.minOf { it.x }; val maxX = beacons.maxOf { it.x }
        val minY = beacons.minOf { it.y }; val maxY = beacons.maxOf { it.y }
        val margin = 45.dp.toPx()
        val scale = minOf((size.width - margin*2).coerceAtLeast(1f)/(maxX-minX).coerceAtLeast(1.0),
            (size.height - margin*2).coerceAtLeast(1f)/(maxY-minY).coerceAtLeast(1.0))
        paint.textSize = 11.sp.toPx()
        beacons.forEach { b ->
            val id = LiveBeaconIdentity(b.uuid.lowercase(java.util.Locale.ROOT), b.major, b.minor)
            val p = Offset((size.width/2 + (b.x-(minX+maxX)/2)*scale).toFloat(),
                (size.height/2 - (b.y-(minY+maxY)/2)*scale).toFloat())
            drawCircle(if (id in fresh) Green else Color(0xFF8591AF), 9.dp.toPx(), p)
            if (id == strongest) drawCircle(Blue, 16.dp.toPx(), p, style = Stroke(3.dp.toPx()))
            val title = "${b.label} (${b.minor})"
            val halfWidth = paint.measureText(title)/2
            val labelX = if (halfWidth*2 < size.width-8.dp.toPx()) p.x.coerceIn(halfWidth+4.dp.toPx(),size.width-halfWidth-4.dp.toPx()) else size.width/2
            drawContext.canvas.nativeCanvas.drawText(title,labelX,p.y-21.dp.toPx(),paint)
        }
    }
}

private enum class BeaconMovementTrend { COLLECTING, STRONGER, WEAKER, STEADY }
private class BeaconTrendTracker {
    private data class History(val points: java.util.ArrayDeque<Pair<Long, Double>> = java.util.ArrayDeque(), var samples: Int = 0)
    private val histories = mutableMapOf<LiveBeaconIdentity, History>()
    fun clear() { histories.clear() }
    fun update(reading: LiveSignalReading): BeaconMovementTrend {
        var history = histories.getOrPut(reading.identity) { History() }
        val previous = history.points.peekLast()
        if (previous != null && (reading.seenAt - previous.first > LIVE_BEACON_TIMEOUT_MS || reading.samples < history.samples)) {
            history = History(); histories[reading.identity] = history
        }
        val last = history.points.peekLast()
        if (last == null || reading.seenAt > last.first) {
            history.points.addLast(reading.seenAt to reading.filtered)
            history.samples = reading.samples
        }
        while (history.points.size > 1 && reading.seenAt - history.points.peekFirst()!!.first > 6_000L) history.points.removeFirst()
        val baseline = history.points.peekFirst() ?: return BeaconMovementTrend.COLLECTING
        if (reading.seenAt - baseline.first < 3_000L) return BeaconMovementTrend.COLLECTING
        val difference = reading.filtered - baseline.second
        return when {
            difference >= 3.0 -> BeaconMovementTrend.STRONGER
            difference <= -3.0 -> BeaconMovementTrend.WEAKER
            else -> BeaconMovementTrend.STEADY
        }
    }
}
private fun movementTrendLabel(trend: BeaconMovementTrend?): String = when (trend) {
    BeaconMovementTrend.STRONGER -> "Signal strengthening — you may be getting closer"
    BeaconMovementTrend.WEAKER -> "Signal weakening — you may be moving farther away"
    BeaconMovementTrend.STEADY -> "Signal roughly steady"
    else -> "Hold or move slowly for a few seconds to compare"
}
private fun beaconMatchesSearch(beacon: RegisteredBeacon, query: String): Boolean {
    val q = query.lowercase(java.util.Locale.ROOT).trim().replace(Regex("\\s+"), " ")
    if (q.isEmpty()) return true
    val compact = q.replace(" ", "")
    val name = beacon.label.lowercase(java.util.Locale.ROOT)
    return name.contains(q) || name.replace(" ", "").contains(compact) ||
            compact == "beacon${beacon.minor}" || compact == "minor${beacon.minor}" || q == beacon.minor.toString()
}
@Composable
private fun UserBeaconHomeScreen(onSignOut: () -> Unit, onDestinations: () -> Unit, onRoutes: () -> Unit, onDiagnostics: () -> Unit,
                                 initialBeaconId: Long? = null, onBack: (() -> Unit)? = null) {
    var beacons by remember { mutableStateOf<List<RegisteredBeacon>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var selectedID by remember(initialBeaconId) { mutableStateOf(initialBeaconId) }
    var selectedFloor by remember { mutableStateOf<Long?>(null) }
    var details by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(reload) {
        loading = true; loadError = null; beacons = emptyList()
        try {
            val loaded = requestRegisteredBeacons()
            require(loaded.map { LiveBeaconIdentity(it.uuid.lowercase(java.util.Locale.ROOT), it.major, it.minor) }.distinct().size == loaded.size)
            beacons = loaded
            if (selectedID != null && loaded.none { it.id == selectedID }) selectedID = null
            if (loaded.none { it.floorId == selectedFloor }) selectedFloor = loaded.firstOrNull()?.floorId
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { loadError = "Could not load beacons. Check $BACKEND_URL and the phone's Wi-Fi connection." }
        finally { loading = false }
    }
    fun identity(b: RegisteredBeacon) = LiveBeaconIdentity(b.uuid.lowercase(java.util.Locale.ROOT), b.major, b.minor)
    val controller = remember(context, beacons) { ForegroundBeaconScanner(context, beacons) }
    val tracker = remember(controller) { BeaconTrendTracker() }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (controller.hasPermissions()) controller.start() else controller.permissionDenied()
    }
    LaunchedEffect(controller, loading) {
        if (!loading && beacons.isNotEmpty() && controller.hasPermissions()) controller.start()
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(controller, owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) controller.stop()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); controller.stop() }
    }
    var now by remember(controller) { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
    var signals by remember(controller) { mutableStateOf<Map<LiveBeaconIdentity, LiveSignalReading>>(emptyMap()) }
    var trends by remember(controller) { mutableStateOf<Map<LiveBeaconIdentity, BeaconMovementTrend>>(emptyMap()) }
    LaunchedEffect(controller) {
        while (true) {
            controller.checkWhileScanning()
            now = android.os.SystemClock.elapsedRealtime()
            signals = controller.snapshot()
            if (controller.scanning) {
                trends = signals.filterValues { isLiveReadingFresh(now, it.seenAt) }.mapValues { tracker.update(it.value) }
            } else { tracker.clear(); trends = emptyMap() }
            delay(500)
        }
    }
    val fresh = if (controller.scanning) signals.filterValues { isLiveReadingFresh(now, it.seenAt) } else emptyMap()
    val strongest = fresh.values.filter { it.samples >= 3 }.maxByOrNull { it.filtered }?.identity
    val target = beacons.firstOrNull { it.id == selectedID }
    LaunchedEffect(target?.floorId) { if (target != null) selectedFloor = target.floorId }
    val strongestBeacon = beacons.firstOrNull { identity(it) == strongest }
    fun select(b: RegisteredBeacon) {
        selectedID = b.id; selectedFloor = b.floorId; query = ""
        keyboard?.hide(); focus.clearFocus()
    }
    Column(Modifier.fillMaxSize().background(Color(0xFFF6F8FC)).safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back to search") }
            else Icon(Icons.Default.LocationOn, null, tint = Blue)
            Spacer(Modifier.width(8.dp)); Text(if (onBack != null) "Beacon test" else "Your airport map", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (onBack == null) TextButton(onClick = onSignOut) { Text("Sign out") }
        }
        if (onBack == null) OutlinedTextField(query, { query = it }, placeholder = { Text("Search beacons, e.g. Beacon 4") },
            leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        loadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        controller.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (query.isNotBlank()) {
            val matches = beacons.filter { beaconMatchesSearch(it, query) }
            if (!loading && matches.isEmpty()) Text("No matching registered beacon.")
            matches.take(20).forEach { b ->
                OutlinedButton(onClick = { select(b) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("${b.label} • Beacon ${b.minor}", fontWeight = FontWeight.Bold)
                        Text(if (identity(b) in fresh) "Live signal detected" else "Registered • no current signal", fontSize = 12.sp)
                    }
                    Icon(Icons.Default.ArrowForward, null)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (controller.scanning) "Live • ${fresh.size} beacon signal(s)" else "Live scan paused", color = if (controller.scanning) Green else Muted,
                modifier = Modifier.weight(1f))
            TextButton(onClick = {
                if (controller.scanning) controller.stop()
                else if (controller.hasPermissions()) controller.start()
                else permissionLauncher.launch(controller.neededPermissions())
            }, enabled = !loading && beacons.isNotEmpty()) { Text(if (controller.scanning) "Pause" else "Start scan") }
        }
        val floors = beacons.map { it.floorId }.distinct()
        if (floors.size > 1) AdminChoice("Map floor", selectedFloor?.toString(), floors.map { it.toString() to "Floor ID $it" }, true) { selectedFloor = it.toLong() }
        Text("${target?.label ?: "Select a beacon"}", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        MeasuredLivePositionPanel(beacons, fresh, controller.scanning, target, now) { select(it) }
        strongestBeacon?.let { b ->
            Surface(color = Color(0xFFE9F2FF), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Your signal area: ${b.label}", color = Blue, fontWeight = FontWeight.Bold)
                    Text("This beacon currently has the strongest filtered signal. It is an area hint, not a measured phone coordinate.", color = Muted, fontSize = 12.sp)
                }
            }
        }
        if (target != null) {
            val reading = fresh[identity(target)]
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Towards ${target.label}", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    if (reading == null) {
                        Text(if (controller.scanning) "No recent signal from this beacon. Keep it powered and stay within reception range." else "Start scanning to compare your movement.")
                    } else {
                        Text(movementTrendLabel(trends[identity(target)]), fontWeight = FontWeight.Bold, color = Blue)
                        LinearProgressIndicator(progress = { ((reading.filtered + 100.0) / 65.0).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        Text(String.format(java.util.Locale.US, "Signal strength: %.1f dBm • updated %d s ago", reading.filtered, (now-reading.seenAt)/1000), color = Muted)
                        Text("The trend compares the last few seconds. Walk slowly and keep the phone facing the same direction.", fontSize = 12.sp, color = Muted)
                    }
                    Text("Signal trend is a proximity hint. Use the calibrated position test above to measure actual positioning error.", color = Muted, fontSize = 12.sp)
                }
            }
        } else Text("Search Beacon 4 above or tap marker 4 on the map to track its signal trend.", color = Muted)
        if (onBack == null) Text("Beacons on this floor", fontWeight = FontWeight.Bold)
        if (onBack == null) beacons.filter { it.floorId == selectedFloor }.forEach { b ->
            OutlinedButton(onClick = { select(b) }, modifier = Modifier.fillMaxWidth()) {
                Text("${b.label} (${b.minor})", modifier = Modifier.weight(1f))
                Text(if (identity(b) in fresh) "Live" else "Not heard", color = if (identity(b) in fresh) Green else Muted)
            }
        }
        TextButton(onClick = { details = !details }) { Text(if (details) "Hide signal details" else "Show signal details") }
        if (details) {
            beacons.forEach { b ->
                val r = fresh[identity(b)]
                Text(if (r == null) "${b.label}: no current reading" else String.format(java.util.Locale.US,
                    "%s • raw %d / Kalman %.1f dBm • %d samples", b.label, r.raw, r.filtered, r.samples), color = Muted)
            }
        }
        if (onBack == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDestinations) { Text("Airport destinations") }
            OutlinedButton(onClick = onRoutes) { Text("Route tools") }
        }
        if (onBack == null) TextButton(onClick = onDiagnostics) { Text("Detailed BLE scanner") }
        TextButton(onClick = { controller.stop(); reload++ }, enabled = !loading) { Text("Reload saved beacons") }
    }
}

@Composable
private fun UserLiveBeaconMap(beacons: List<RegisteredBeacon>, fresh: Set<LiveBeaconIdentity>, strongest: LiveBeaconIdentity?,
                              selectedID: Long?, onSelect: (RegisteredBeacon) -> Unit) {
    // One uniform transform is shared by drawing and hit-testing.
    var canvasSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val margin = with(density) { 42.dp.toPx() }
    val minX = beacons.minOfOrNull { it.x } ?: 0.0; val maxX = beacons.maxOfOrNull { it.x } ?: 1.0
    val minY = beacons.minOfOrNull { it.y } ?: 0.0; val maxY = beacons.maxOfOrNull { it.y } ?: 1.0
    fun point(b: RegisteredBeacon): Offset {
        val scale = minOf((canvasSize.width-2*margin).coerceAtLeast(1f)/(maxX-minX).coerceAtLeast(1.0),
            (canvasSize.height-2*margin).coerceAtLeast(1f)/(maxY-minY).coerceAtLeast(1.0))
        return Offset((canvasSize.width/2f+(b.x-(minX+maxX)/2)*scale).toFloat(),
            (canvasSize.height/2f-(b.y-(minY+maxY)/2)*scale).toFloat())
    }
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = android.graphics.Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
    } }
    Canvas(Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFFEAF1F9))
        .onSizeChanged { canvasSize = it }
        .pointerInput(beacons, canvasSize, selectedID, fresh, strongest) {
            detectTapGestures { tap ->
                val nearest = beacons.minByOrNull { val p = point(it); kotlin.math.hypot((p.x-tap.x).toDouble(), (p.y-tap.y).toDouble()) }
                if (nearest != null) {
                    val p = point(nearest)
                    if (kotlin.math.hypot((p.x-tap.x).toDouble(), (p.y-tap.y).toDouble()) <= with(density) { 32.dp.toPx() }) onSelect(nearest)
                }
            }
        }) {
        val step = 28.dp.toPx()
        var gridX = 0f
        while (gridX < size.width) { drawLine(Color(0xFFDDE7F3), Offset(gridX,0f), Offset(gridX,size.height),1f); gridX += step }
        var gridY = 0f
        while (gridY < size.height) { drawLine(Color(0xFFDDE7F3), Offset(0f,gridY), Offset(size.width,gridY),1f); gridY += step }
        paint.textSize = 12.sp.toPx()
        beacons.forEach { b ->
            val p = point(b)
            val id = LiveBeaconIdentity(b.uuid.lowercase(java.util.Locale.ROOT),b.major,b.minor)
            if (id == strongest) drawCircle(Blue.copy(alpha=0.13f),25.dp.toPx(),p)
            drawCircle(if (id in fresh) Green else Color(0xFF8591AF),15.dp.toPx(),p)
            if (b.id == selectedID) drawCircle(Color(0xFFC96A00),21.dp.toPx(),p,style=Stroke(3.dp.toPx()))
            paint.color = android.graphics.Color.WHITE
            drawContext.canvas.nativeCanvas.drawText(b.minor.toString(),p.x,p.y+4.dp.toPx(),paint)
            paint.color = android.graphics.Color.rgb(7,16,39)
            val name = b.label.take(22)
            val half = paint.measureText(name)/2
            val labelX = if (half*2 < size.width-8.dp.toPx()) p.x.coerceIn(half+4.dp.toPx(),size.width-half-4.dp.toPx()) else size.width/2
            drawContext.canvas.nativeCanvas.drawText(name,labelX,p.y-28.dp.toPx(),paint)
        }
    }
}