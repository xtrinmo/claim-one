package com.claimone.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.core.view.WindowCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.lifecycleScope
import com.claimone.app.data.ACCOUNT_PROVIDERS
import com.claimone.app.data.PROVIDERS
import com.claimone.app.data.ProviderTemplate
import com.claimone.app.data.providerTemplate
import com.claimone.app.data.FreeDataStore
import com.claimone.app.data.Giveaway
import com.claimone.app.data.OFFICIAL_SECURITY_URLS
import com.claimone.app.data.claimUrl
import com.claimone.app.data.endDateMillis
import com.claimone.app.data.isExpired
import com.claimone.app.data.matchesPlatform
import com.claimone.app.auth.LoginMethod
import com.claimone.app.auth.OAuthManager
import com.claimone.app.auth.PlatformConfig
import com.claimone.app.auth.platformConfig
import kotlin.math.roundToInt
import com.claimone.app.data.worthValue
import com.claimone.app.data.currentPriceLabel
import com.claimone.app.data.currentPriceValue
import com.claimone.app.data.originalPriceLabel
import com.claimone.app.data.originalPriceValue
import com.claimone.app.data.effectiveDiscountPercent
import com.claimone.app.data.platformKey
import com.claimone.app.data.platformLabel
import com.claimone.app.data.matchesDiscountFilter
import com.claimone.app.notifications.SmartDropWorker
import com.claimone.app.security.AccountSecret
import com.claimone.app.security.AccountSummary
import com.claimone.app.security.BiometricVault
import com.claimone.app.security.DevicePairing
import com.claimone.app.security.NativeVault
import com.claimone.app.security.TotpCode
import com.claimone.app.security.VaultStatus
import com.google.zxing.integration.android.IntentIntegrator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID

private val Ink = Color(0xFFFFFFFF)
private val Muted = Color(0xFFB3B3B3)
private val SheetMuted = Color(0xFFA3A3A3)
private val Dim = Color(0xFF737373)
private val Canvas = Color(0xFF000000)
private val Blue = Color(0xFFFFFFFF)
private val Mint = Color(0xFFA3A3A3)
private val SurfaceWhite = Color(0xFF111111)
private val Panel = Color(0xFF0A0A0A)
private val Border = Color(0xFF262626)
private val ErrorText = Color(0xFFFCA5A5)
private val ClaimOneTypography = Typography(
    displayLarge = androidx.compose.ui.text.TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
    headlineLarge = androidx.compose.ui.text.TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
    titleLarge = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
    bodyLarge = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, lineHeight = 20.sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
    labelLarge = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
    bodySmall = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 15.sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
)

class MainActivity : FragmentActivity() {
    var resumeVersion by mutableIntStateOf(0)
        private set
    private var incomingUri by mutableStateOf<Uri?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.let { incomingUri = it }
    }

    override fun onResume() {
        super.onResume()
        resumeVersion++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        runCatching { NativeVault.initialize(this) }
        SmartDropWorker.schedule(this)
        incomingUri = intent?.data
        setContent { ClaimOneApp(incomingUri, resumeVersion) { incomingUri = null } }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (result != null && result.contents != null) {
            PairingScanRelay.onScanned?.invoke(result.contents)
            PairingScanRelay.onScanned = null
        }
        super.onActivityResult(requestCode, resultCode, data)
    }
}

private object PairingScanRelay { var onScanned: ((String) -> Unit)? = null }

private object AnimationPreferences {
    var master by androidx.compose.runtime.mutableStateOf(true)
    var springPress by androidx.compose.runtime.mutableStateOf(true)
    var sheetSpringSwipe by androidx.compose.runtime.mutableStateOf(true)
    var toastStyle by androidx.compose.runtime.mutableStateOf("dynamic")
    var pullElastic by androidx.compose.runtime.mutableStateOf(true)
    var shimmer by androidx.compose.runtime.mutableStateOf(true)
    var speed by androidx.compose.runtime.mutableStateOf("normal")
    fun enabled(flag: Boolean) = master && flag
    fun load(context: Context) {
        val p = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE)
        master = p.getBoolean("anim_master", true)
        springPress = p.getBoolean("anim_spring_press", true)
        sheetSpringSwipe = p.getBoolean("anim_sheet_spring_swipe", true)
        toastStyle = p.getString("anim_toast_style", "dynamic") ?: "dynamic"
        pullElastic = p.getBoolean("anim_pull_elastic", true)
        shimmer = p.getBoolean("anim_shimmer", true)
        speed = p.getString("anim_speed", "normal") ?: "normal"
    }
    fun save(context: Context, key: String, value: Any) {
        val e = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).edit()
        when (value) { is Boolean -> e.putBoolean(key, value); is String -> e.putString(key, value) }
        e.apply()
    }
}
private val animationSpeed: String get() = AnimationPreferences.speed

private fun reducedMotionEnabled(context: Context): Boolean {
    val scale = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrElse { 1f }
    return scale <= 0f
}

private fun animationDurationScale(): Float = when (animationSpeed) {
    "slow" -> 1.5f
    "fast" -> 0.5f
    else -> 1.0f
}

private fun animationStiffnessScale(): Float = when (animationSpeed) {
    "slow" -> 0.7f
    "fast" -> 1.5f
    else -> 1.0f
}

private fun <T> springSpec(stiffness: Float, dampingRatio: Float): androidx.compose.animation.core.SpringSpec<T> =
    spring(stiffness = stiffness * animationStiffnessScale(), dampingRatio = dampingRatio / animationDurationScale().coerceAtLeast(0.1f))

@Composable
private fun Modifier.springPress(enabled: Boolean = true, reducedMotion: Boolean = false, onTap: () -> Unit): Modifier {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    if (!enabled) return this
    return if (!AnimationPreferences.enabled(AnimationPreferences.springPress)) this.clickable(onClick = onTap) else if (reducedMotion) this.clickable(onClick = onTap)
    else this
        .pointerInput(onTap) {
            detectTapGestures(
                onPress = {
                    scope.launch { scale.animateTo(0.97f, spring(stiffness = 700f, dampingRatio = 0.72f)) }
                    val released = tryAwaitRelease()
                    scope.launch { scale.animateTo(1f, spring(stiffness = 420f, dampingRatio = 0.58f)) }
                    if (released) onTap()
                },
            )
        }
        .graphicsLayer(scaleX = scale.value, scaleY = scale.value)
}

@Composable
private fun Modifier.pressScaleVisual(interactionSource: MutableInteractionSource): Modifier {
    if (!AnimationPreferences.enabled(AnimationPreferences.springPress)) return this
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> scale.animateTo(0.97f, springSpec(700f, 0.72f))
                is PressInteraction.Release, is PressInteraction.Cancel -> scale.animateTo(1f, springSpec(420f, 0.58f))
            }
        }
    }
    return this.graphicsLayer(scaleX = scale.value, scaleY = scale.value)
}

@Composable
private fun iOSTopToast(text: String?, onDismiss: () -> Unit) {
    if (AnimationPreferences.toastStyle == "off") return
    if (!AnimationPreferences.master || AnimationPreferences.toastStyle == "simple") {
        if (text != null) Surface(color = Color(0xFF202020), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable(onClick = onDismiss)) { Text(text, color = Ink, modifier = Modifier.padding(14.dp), maxLines = 2) }
        return
    }
    AnimatedVisibility(
        visible = text != null,
        enter = fadeIn(tween(180)) + slideInVertically(animationSpec = springSpec(520f, 0.78f), initialOffsetY = { -it }),
        exit = fadeOut(tween(140)) + slideOutVertically(animationSpec = springSpec(620f, 0.82f), targetOffsetY = { -it }),
    ) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.TopCenter) {
            Surface(color = Color(0xFF202020), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3A3A3A)),
                modifier = Modifier.pointerInput(onDismiss) {
                    var offset = 0f
                    detectVerticalDragGestures(
                        onVerticalDrag = { _, delta -> offset += delta },
                        onDragEnd = { if (offset < -18f) onDismiss() },
                        onDragCancel = { offset = 0f },
                    )
                }.clickable(onClick = onDismiss).shadow(16.dp, RoundedCornerShape(18.dp), ambientColor = Color.Black, spotColor = Color.Black)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White))
                    Spacer(Modifier.width(9.dp))
                    Text(text.orEmpty(), color = Ink, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClaimOneApp(incomingUri: Uri?, resumeVersion: Int, onIncomingConsumed: () -> Unit = {}) {
    val context = LocalContext.current
    val activity = context as FragmentActivity
    val store = remember { FreeDataStore(context) }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(runCatching { NativeVault.status() }.getOrElse { VaultStatus(false, false) }) }
    var page by remember { mutableStateOf("Home") }
    var items by remember { mutableStateOf<List<Giveaway>>(emptyList()) }
    var claimed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var claimedLibrary by remember { mutableStateOf<List<Giveaway>>(emptyList()) }
    var saved by remember { mutableStateOf<Set<String>>(emptySet()) }
    var accounts by remember { mutableStateOf<List<AccountSummary>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("All") }
    var sort by remember { mutableStateOf("Ending soon") }
    var offline by remember { mutableStateOf(false) }
    var cacheUpdatedAt by remember { mutableStateOf<String?>(null) }
    var feedError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var initializing by remember { mutableStateOf(true) }
    var protectionEnabled by remember { mutableStateOf(false) }
    var showProtectionSheet by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var selectedClaim by remember { mutableStateOf<Giveaway?>(null) }
    var selectedDetail by remember { mutableStateOf<Giveaway?>(null) }
    var offerKind by remember { mutableStateOf("All") }
    var preferredClaimAccountId by remember { mutableStateOf<String?>(null) }
    var loginFlowAccount by remember { mutableStateOf<AccountSummary?>(null) }
    var claimAfterLogin by remember { mutableStateOf<Giveaway?>(null) }
    var pendingClaim by remember { mutableStateOf<Giveaway?>(null) }
    var claimStartedAtResume by remember { mutableIntStateOf(-1) }
    var confirmClaimOnReturn by remember { mutableStateOf(false) }
    var claimSuccess by remember { mutableStateOf<Giveaway?>(null) }
    var claimFailure by remember { mutableStateOf<String?>(null) }
    var retryClaim by remember { mutableStateOf<Giveaway?>(null) }
    var showUniversalSearch by remember { mutableStateOf(false) }
    var methodPickerPlatform by remember { mutableStateOf<String?>(null) }
    var manualLinkPlatform by remember { mutableStateOf<String?>(null) }
    var manualLinkMode by remember { mutableStateOf("manual") }
    var isBangla by remember { mutableStateOf(false) }
    var hapticsEnabled by remember { mutableStateOf(true) }
    var currentDeepLink by remember { mutableStateOf(incomingUri?.takeIf { it.host != "auth" }?.lastPathSegment) }
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val reduceMotion = remember(context) { reducedMotionEnabled(context) }
    // Re-evaluate end dates while the app stays open so ended offers disappear
    // on their own, not only after the next feed refresh.
    var liveClock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            liveClock = System.currentTimeMillis()
        }
    }
    val activeItems = remember(items, liveClock) {
        val live = items.filterNot { it.isExpired(liveClock) }
        // Keep the same list instance when nothing expired so downstream
        // filtering, sorting and card rows are not rebuilt every tick.
        if (live.size == items.size) items else live
    }

    suspend fun refresh() {
        busy = true
        val result = store.giveaways()
        items = result.first
        offline = result.second
        feedError = store.lastError
        claimed = store.claimed()
        claimedLibrary = store.claimedLibrary()
        saved = store.saved()
        cacheUpdatedAt = store.cachedAt()
        if (BuildConfig.DEBUG) android.util.Log.d("ClaimOneSources", "Feed source counts ${items.groupingBy { it.source }.eachCount()} · total ${items.size}")
        busy = false
        if (result.second && store.lastError != null) message = store.lastError
    }
    suspend fun refreshAccounts() {
        status = runCatching { NativeVault.status() }.getOrDefault(VaultStatus(false, false))
        accounts = if (status.unlocked) runCatching { NativeVault.accounts() }.getOrDefault(emptyList()) else emptyList()
    }

    LaunchedEffect(Unit) {
        val preferences = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE)
        protectionEnabled = preferences.getBoolean("vault_lock_enabled", false)
        val current = runCatching { NativeVault.status() }.getOrDefault(VaultStatus(false, false))
        val storedDeviceKey = preferences.getString("device_vault_key", null)
        if (!current.configured) {
            val generatedKey = UUID.randomUUID().toString() + UUID.randomUUID().toString()
            runCatching { withContext(Dispatchers.IO) { NativeVault.create(generatedKey) } }
                .onSuccess { status = it; preferences.edit().putString("device_vault_key", generatedKey).apply() }
                .onFailure { status = NativeVault.status(); message = it.message ?: "Could not initialize the local vault" }
        } else {
            status = current
            if (!protectionEnabled && storedDeviceKey != null && !current.unlocked) {
                runCatching { withContext(Dispatchers.IO) { NativeVault.unlock(storedDeviceKey) } }
                    .onSuccess { status = it }
                    .onFailure { message = it.message ?: "Could not unlock the local vault" }
            }
        }
        AnimationPreferences.load(context)
        isBangla = preferences.getString("language", "English") == "Bangla"
        hapticsEnabled = store.hapticsEnabled()
        refresh()
        refreshAccounts()
        initializing = false
    }
    LaunchedEffect(status.unlocked, protectionEnabled) {
        while (status.unlocked) {
            delay(1_000)
            if (NativeVault.autoLockExpired()) {
                status = NativeVault.status()
                accounts = emptyList()
                if (!protectionEnabled) {
                    val autoKey = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).getString("device_vault_key", null)
                    if (autoKey != null) runCatching { withContext(Dispatchers.IO) { NativeVault.unlock(autoKey) } }
                        .onSuccess { status = it; accounts = runCatching { NativeVault.accounts() }.getOrDefault(emptyList()) }
                }
            }
        }
    }
    var topToast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) {
        message?.let {
            topToast = it
            snackbar.showSnackbar(it)
        }
        message = null
    }
    LaunchedEffect(topToast) {
        topToast?.let { delay(2600); topToast = null }
    }
    LaunchedEffect(currentDeepLink, items) {
        val id = currentDeepLink?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (items.isEmpty()) return@LaunchedEffect
        items.firstOrNull { it.id == id }?.let { selectedClaim = it }
        currentDeepLink = null
    }
    LaunchedEffect(resumeVersion, pendingClaim) {
        if (pendingClaim != null && claimStartedAtResume >= 0 && resumeVersion > claimStartedAtResume) confirmClaimOnReturn = true
    }
    LaunchedEffect(incomingUri?.toString(), status.unlocked) {
        val uri = incomingUri
        if (uri == null || uri.scheme != "claimone" || uri.host != "auth") return@LaunchedEffect
        onIncomingConsumed()
        if (!status.unlocked) { message = "Unlock your vault, then start sign-in again."; return@LaunchedEffect }
        OAuthManager.handleCallback(context, uri).onSuccess { profile ->
            val existing = accounts.firstOrNull { it.account_type.equals(profile.platform, true) && it.username == profile.accountId }
            runCatching {
                NativeVault.saveAccount(AccountSecret(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    accountType = profile.platform,
                    accountName = profile.displayName.ifBlank { "${profile.platform} account" },
                    username = profile.accountId,
                    notes = "Official login · ${profile.platform}",
                    loggedIn = true,
                ))
            }.onSuccess {
                refreshAccounts(); page = "Accounts"
                message = if (existing != null) "${profile.platform} account already added · refreshed" else "${profile.platform} connected · ${profile.displayName}"
            }.onFailure { message = it.message ?: "Could not save ${profile.platform} account" }
        }.onFailure { message = it.message ?: "Sign-in failed" }
    }
    fun startOAuth(providerName: String) {
        val error = OAuthManager.begin(activity, providerName)
        if (error != null) message = error
        else message = "Complete sign-in on the official $providerName page"
    }
    fun launchProviderLogin(provider: ProviderTemplate) {
        if (OAuthManager.supports(provider.name)) { startOAuth(provider.name); return }
        message = "Official login not available for ${provider.name} yet"
    }

    fun confirmLogin(account: AccountSummary) {
        scope.launch {
            runCatching { NativeVault.saveAccount(AccountSecret(id = account.id, accountType = account.account_type, accountName = account.account_name, username = account.username, loggedIn = true)) }
                .onSuccess {
                    refreshAccounts()
                    loginFlowAccount = null
                    val queued = claimAfterLogin
                    claimAfterLogin = null
                    if (queued != null) { preferredClaimAccountId = account.id; selectedClaim = queued }
                    else message = "Login status confirmed by you"
                }
                .onFailure { message = it.message ?: "Could not save login status" }
        }
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Color.White, onPrimary = Color.Black, secondary = Muted, onSecondary = Color.Black,
        background = Canvas, onBackground = Color.White, surface = SurfaceWhite, onSurface = Color.White, surfaceVariant = Panel,
        onSurfaceVariant = Muted, outline = Border, error = ErrorText, onError = Color.Black), typography = ClaimOneTypography) {
        if (initializing) {
            Box(Modifier.fillMaxSize().background(Canvas), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("CLAIM ONE", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                    CircularProgressIndicator(color = Ink, trackColor = Border)
                }
            }
            return@MaterialTheme
        }
        if (!status.unlocked) {
            VaultGate(
                protected = protectionEnabled,
                onUnlock = {
                    BiometricVault.prompt(activity, { password ->
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { NativeVault.unlock(password) } }
                                .onSuccess { status = it; refreshAccounts(); message = "Vault unlocked" }
                                .onFailure { message = it.message ?: "Could not unlock vault" }
                        }
                    }, { message = it })
                },
                onRetryAutomatic = {
                    val deviceKey = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).getString("device_vault_key", null)
                    if (deviceKey == null) {
                        message = "No automatic device key found on this device. Restore a backup created on the original device."
                    } else scope.launch {
                        runCatching { withContext(Dispatchers.IO) { NativeVault.unlock(deviceKey) } }
                            .onSuccess { status = it; refreshAccounts(); message = "Vault unlocked" }
                            .onFailure { message = it.message ?: "Could not unlock vault" }
                    }
                },
                biometricAvailable = BiometricVault.isConfigured(context),
                message = message,
            )
            return@MaterialTheme
        }

        Scaffold(
            containerColor = Canvas,
            snackbarHost = {
                iOSTopToast(topToast) { topToast = null }
            },
            bottomBar = {
                FloatingPillNav(current = page, bangla = isBangla, onSelect = { page = it })
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
                TopHeader(page, offline, busy, isBangla, showLock = protectionEnabled, onRefresh = { scope.launch { refresh() } }, onSearch = { showUniversalSearch = true }, onMore = { page = "Profile" }, onLock = {
                    NativeVault.lock(); status = NativeVault.status(); accounts = emptyList()
                })
                Box(Modifier.fillMaxSize().pointerInput(page) {
                    var dragDelta = 0f
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, delta -> dragDelta += delta },
                        onDragEnd = {
                            val tabs = listOf("Free", "Accounts", "Auth", "Devices")
                            val index = tabs.indexOf(page)
                            val threshold = 80f
                            if (dragDelta < -threshold && index < tabs.lastIndex) page = tabs[index + 1]
                            else if (dragDelta > threshold && index > 0) page = tabs[index - 1]
                            dragDelta = 0f
                        },
                        onDragCancel = { dragDelta = 0f },
                    )
                }) {
                AnimatedContent(targetState = page, label = "tab",
                    transitionSpec = {
                        val tabs = listOf("Free", "Accounts", "Auth", "Devices")
                        val from = tabs.indexOf(initialState).coerceAtLeast(0)
                        val to = tabs.indexOf(targetState).coerceAtLeast(0)
                        if (!AnimationPreferences.master) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                        else if (to >= from) (slideInHorizontally(tween((280 * animationDurationScale()).toInt())) { it } + fadeIn(tween((220 * animationDurationScale()).toInt()))) togetherWith
                            (slideOutHorizontally(tween((220 * animationDurationScale()).toInt())) { -it / 3 } + fadeOut(tween((160 * animationDurationScale()).toInt())))
                        else (slideInHorizontally(tween((280 * animationDurationScale()).toInt())) { -it } + fadeIn(tween((220 * animationDurationScale()).toInt()))) togetherWith
                            (slideOutHorizontally(tween((220 * animationDurationScale()).toInt())) { it / 3 } + fadeOut(tween((160 * animationDurationScale()).toInt())))
                    }) { target ->
                    when (target) {
                        "Home" -> HomeScreen(items = activeItems, accounts = accounts, claimedCount = claimed.size, onNavigate = { page = it }, onOffer = { selectedDetail = it })
                        "Library" -> LibraryScreen(
                            claimedItems = claimedLibrary, savedItems = activeItems.filter { it.id in saved },
                            onOffer = { selectedDetail = it },
                        )
                        "Free" -> FreeScreen(
                            items = activeItems, claimed = claimed, saved = saved, bangla = isBangla, search = search,
                            selectedPlatform = platform, sort = sort, offerKind = offerKind, offline = offline, feedError = feedError, cacheUpdatedAt = cacheUpdatedAt, busy = busy,
                            onSearch = { search = it }, onPlatform = { platform = it }, onSort = { sort = it }, onOfferKind = { offerKind = it },
                            onDetail = { selectedDetail = it }, onCopyCode = { copyText(context, it); message = "Public coupon code copied" },
                            onClaim = { selectedClaim = it },
                            onRetry = { scope.launch { refresh() } },
                            onResetFilters = { search = ""; platform = "All"; offerKind = "All"; sort = "Ending soon" },
                            onToggleClaimed = { item ->
                                val before = claimed
                                val beforeLibrary = claimedLibrary
                                val next = if (item.id in claimed) claimed - item.id else claimed + item.id
                                claimed = next
                                claimedLibrary = if (item.id in beforeLibrary.map { it.id }) beforeLibrary.filter { it.id != item.id } else beforeLibrary + item
                                scope.launch {
                                    runCatching {
                                        if (item.id in before) store.unmarkClaimed(item.id) else store.markClaimed(item)
                                    }.onSuccess {
                                        claimed = store.claimed(); claimedLibrary = store.claimedLibrary()
                                    }.onFailure {
                                        claimed = before; claimedLibrary = beforeLibrary; topToast = "Could not update library"
                                    }
                                }
                            },
                            onToggleSaved = { item ->
                                val before = saved
                                val next = if (item.id in saved) saved - item.id else saved + item.id
                                saved = next
                                scope.launch {
                                    runCatching { store.toggleSaved(item.id) }
                                        .onSuccess { saved = store.saved() }
                                        .onFailure { saved = before; topToast = "Could not save offer" }
                                }
                            },
                            onBuzz = { if (hapticsEnabled) haptic(context) },
                            reduceMotion = reduceMotion,
                        )
                        "Accounts" -> AccountsScreen(
                            accounts = accounts,
                            onLoginAnywhere = { provider -> providerTemplate(provider)?.let(::launchProviderLogin) },
                            onMyCodes = { page = "Auth" },
                            onCreate = { account -> scope.launch {
                                val firstAccount = accounts.isEmpty()
                                runCatching { NativeVault.saveAccount(account) }.onSuccess {
                                    refreshAccounts()
                                    message = "${account.accountType} account saved in your encrypted vault"
                                    val preferences = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE)
                                    if (firstAccount && !preferences.getBoolean("protection_prompt_seen", false)) showProtectionSheet = true
                                }.onFailure { message = it.message ?: "Account could not be saved" }
                            } },
                            onDelete = { account -> scope.launch { runCatching { NativeVault.deleteAccount(account.id) }.onSuccess { refreshAccounts() }.onFailure { message = it.message } } },
                            onOpen = { openOfficial(context, it) },
                            onChooseProvider = { methodPickerPlatform = it },
                            onLogin = { loginFlowAccount = it },
                            onClaimFree = { account -> preferredClaimAccountId = account.id; page = "Free"; message = "Choose an offer to claim with ${account.account_type}" },
                            onCopyTotp = { account -> copyTotp(context, account, clipboard) { message = it } },
                            onScanTotp = { callback ->
                                PairingScanRelay.onScanned = callback
                                IntentIntegrator(activity).setPrompt("Scan the provider's authenticator setup QR")
                                    .setBeepEnabled(false).setOrientationLocked(false).initiateScan()
                            },
                        )
                        "Auth" -> AuthScreen(accounts, onCode = { account -> copyTotp(context, account, clipboard) { message = it } }, onOpen = { openOfficial(context, it) })
                        "Devices" -> DevicesScreen(
                            onScan = { callback ->
                                PairingScanRelay.onScanned = callback
                                IntentIntegrator(activity).setPrompt("Scan the pairing QR shown on the new device")
                                    .setBeepEnabled(false).setOrientationLocked(false).initiateScan()
                            },
                            onApprove = { raw -> runCatching { DevicePairing.approve(context, raw, "This device") }
                                .onSuccess { message = "${it.name} approved. Transfer only an encrypted backup." }
                                .onFailure { message = it.message ?: "Pairing request rejected" } },
                            onCreateQr = { DevicePairing.makeRequest(context, Build.MODEL ?: "Android device") },
                            devices = DevicePairing.devices(context),
                            onRevoke = { DevicePairing.revoke(context, it); message = "Device access revoked" },
                            onExport = { page = "Profile" },
                        )
                        "Profile" -> MoreScreen(store, claimedLibrary, hapticsEnabled, protectionEnabled, onHapticsChanged = { hapticsEnabled = it }, onBackupImported = {
                            protectionEnabled = false
                            scope.launch { refreshAccounts() }
                        }, onProtectionToggle = { enabled ->
                            if (enabled) showProtectionSheet = true
                            else BiometricVault.prompt(activity, { deviceKey ->
                                context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).edit().putString("device_vault_key", deviceKey)
                                    .putBoolean("vault_lock_enabled", false).apply()
                                BiometricVault.disable(context); protectionEnabled = false; message = "App lock turned off"
                            }, { message = it })
                        }, onLanguageChanged = { isBangla = it }, onMessage = { message = it }, onNavigate = { page = it }, onBackup = { page = "Profile" }, onDevices = { page = "Devices" }, onLock = {
                            NativeVault.lock(); status = NativeVault.status(); accounts = emptyList()
                        })
                        "Settings" -> SettingsScreen(store, hapticsEnabled, protectionEnabled, if (isBangla) "Bangla" else "English", onHapticsChanged = { hapticsEnabled = it }, onProtectionToggle = { enabled ->
                            if (enabled) showProtectionSheet = true
                            else BiometricVault.prompt(activity, { deviceKey ->
                                context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).edit().putString("device_vault_key", deviceKey)
                                    .putBoolean("vault_lock_enabled", false).apply()
                                BiometricVault.disable(context); protectionEnabled = false; message = "App lock turned off"
                            }, { message = it }) }, onLanguageChanged = { isBangla = it }, onMessage = { message = it }, onNavigate = { page = it }, onBackupImported = {
                                protectionEnabled = false
                                scope.launch { refreshAccounts() }
                            }, onLock = {
                                NativeVault.lock(); status = NativeVault.status(); accounts = emptyList()
                            })
                        else -> HomeScreen(items, accounts, claimed.size, onNavigate = { page = it }, onOffer = { selectedDetail = it })
                    }
                }
                }
            }
        }

    if (selectedClaim != null) {
        ClaimDialog(selectedClaim!!, accounts, preferredClaimAccountId, onDismiss = { selectedClaim = null; preferredClaimAccountId = null }, onOpen = { item, account ->
            if (account == null) {
                selectedClaim = null
                claimFailure = "Link a matching provider account before starting this claim."
            } else if (!account.logged_in) {
                selectedClaim = null
                claimAfterLogin = item
                loginFlowAccount = account
            } else {
            val url = item.claimUrl()
            if (url.isBlank()) {
                retryClaim = item
                claimFailure = "This offer does not have a claim URL. Open the provider's site and search for the offer manually."
            } else {
                account?.takeIf { it.has_totp }?.let { linked ->
                    runCatching { NativeVault.totp(linked.id) }.onSuccess { code ->
                        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        manager.setPrimaryClip(ClipData.newPlainText("Authentication code", code.code))
                        Handler(Looper.getMainLooper()).postDelayed({ if (manager.primaryClip?.getItemAt(0)?.text?.toString() == code.code) manager.setPrimaryClip(ClipData.newPlainText("", "")) }, 30_000)
                    }
                }
                pendingClaim = item
                retryClaim = item
                claimStartedAtResume = resumeVersion
                claimFailure = null
                runCatching {
                    CustomTabsIntent.Builder().setShowTitle(true)
                        .setInitialActivityHeightPx((activity.resources.displayMetrics.heightPixels * 0.82f).toInt(), CustomTabsIntent.ACTIVITY_HEIGHT_ADJUSTABLE)
                        .build().launchUrl(activity, Uri.parse(url))
                }.onFailure {
                    pendingClaim = null
                    claimFailure = "Could not open the official claim page: ${it.message ?: "browser unavailable"}"
                }
            }
            selectedClaim = null
            }
        })
    }
    if (pendingClaim != null && !confirmClaimOnReturn) {
        AlertDialog(onDismissRequest = { }, title = { Text("Claiming…") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Complete the offer in the official browser, then return to Claim One. No checkout action happens in the background.", color = Muted)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }, confirmButton = { TextButton(onClick = { }) { Text("Waiting for return") } })
    }
    if (confirmClaimOnReturn && pendingClaim != null) {
        VerifyClaimDialog(pendingClaim!!, onDismiss = { confirmClaimOnReturn = false }, onConfirm = {
            scope.launch {
                store.markClaimed(pendingClaim!!)
                claimed = store.claimed()
                claimedLibrary = store.claimedLibrary()
            }
            claimSuccess = pendingClaim
            retryClaim = null
            pendingClaim = null
            confirmClaimOnReturn = false
        }, onNotDone = { reason ->
            claimFailure = "Claim stopped: $reason. The offer remains unclaimed; use the manual link after resolving this on the provider's page."
            retryClaim = pendingClaim
            pendingClaim = null
            confirmClaimOnReturn = false
        })
    }
    claimFailure?.let { reason ->
        AlertDialog(onDismissRequest = { claimFailure = null }, title = { Text("Claim not completed") },
            text = { Text("$reason\n\nYour item was not marked claimed. You can try the official flow again or use the manual claim link.", color = Muted) },
            confirmButton = { TextButton(onClick = {
                val item = retryClaim
                claimFailure = null
                if (item != null && item.claimUrl().isNotBlank()) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.claimUrl()))) }
            }) { Text("Manual claim") } },
            dismissButton = { TextButton(onClick = { claimFailure = null }) { Text("Close") } })
    }
    claimSuccess?.let { item ->
        AlertDialog(onDismissRequest = { claimSuccess = null }, title = { Text("✓ Claimed") },
            text = { Text("${item.title} was added to your claimed library.", color = Ink) },
            confirmButton = { Button(onClick = { claimSuccess = null }) { Text("Done") } })
    }
    selectedDetail?.let { item ->
        OfferDetailDialog(item, onDismiss = { selectedDetail = null }, onClaim = { selectedDetail = null; selectedClaim = item },
            onSave = { scope.launch { store.toggleSaved(item.id); saved = store.saved() } },
            onShare = { shareOffer(context, item) }, onCopyCode = { copyText(context, item.code); message = "Public coupon code copied" })
    }
    loginFlowAccount?.let { account ->
        LoginFlowSheet(
            account = account,
            onDismiss = { loginFlowAccount = null; claimAfterLogin = null },
            onOpenProvider = { providerTemplate(account.account_type)?.let(::launchProviderLogin) ?: run { message = "No official sign-in page is configured for this account." } },
            onCopyEmail = { copyText(context, account.username); message = "Account ID copied" },
            onCopyCode = { copyTotp(context, account, clipboard) { message = it } },
            onConfirmLogin = { confirmLogin(account) },
        )
    }
    methodPickerPlatform?.let { platform ->
        MethodPickerSheet(
            platform = platform,
            onDismiss = { methodPickerPlatform = null },
            onOfficial = { methodPickerPlatform = null; startOAuth(platform) },
            onWeb = {
                methodPickerPlatform = null
                val error = OAuthManager.openOfficialWeb(activity, platform)
                if (error != null) message = error else {
                    manualLinkMode = "web"; manualLinkPlatform = platform
                    message = "Finish signing in on the official $platform page, then link your account here"
                }
            },
            onManual = { methodPickerPlatform = null; manualLinkMode = "manual"; manualLinkPlatform = platform },
        )
    }
    manualLinkPlatform?.let { platform ->
        val config = platformConfig(platform)
        if (config != null) ManualLinkSheet(
            config = config, mode = manualLinkMode,
            onDismiss = { manualLinkPlatform = null },
            onLink = { accountId, displayName ->
                val existing = accounts.firstOrNull { it.account_type.equals(platform, true) && it.username.equals(accountId, true) }
                if (existing != null) { message = "${config.name} account already added"; manualLinkPlatform = null }
                else scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) { NativeVault.saveAccount(AccountSecret(
                            id = UUID.randomUUID().toString(), accountType = config.name,
                            accountName = displayName.ifBlank { "${config.name} · $accountId" },
                            username = accountId,
                            notes = if (manualLinkMode == "web") "Web login handoff · session not stored" else "Manual link · public profile only",
                            loggedIn = true,
                        )) }
                    }.onSuccess {
                        refreshAccounts(); page = "Accounts"; manualLinkPlatform = null; message = "${config.name} account linked"
                    }.onFailure { message = it.message ?: "Could not link account" }
                }
            },
        )
    }
    if (showProtectionSheet) {
        ProtectionPromptSheet(
            onDismiss = {
                context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).edit()
                    .putBoolean("protection_prompt_seen", true).putBoolean("protection_skipped", true).apply()
                showProtectionSheet = false
            },
            onSkip = {
                context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).edit()
                    .putBoolean("protection_prompt_seen", true).putBoolean("protection_skipped", true).apply()
                showProtectionSheet = false
            },
            onEnable = {
                val preferences = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE)
                val deviceKey = preferences.getString("device_vault_key", null)
                if (deviceKey == null) {
                    message = "Protection could not be enabled. Keep the vault open and try again from Profile settings."
                    showProtectionSheet = false
                } else BiometricVault.enable(activity, deviceKey) { result ->
                    result.onSuccess {
                        preferences.edit().remove("device_vault_key").putBoolean("vault_lock_enabled", true)
                            .putBoolean("protection_prompt_seen", true).putBoolean("protection_skipped", false).apply()
                        protectionEnabled = true
                        showProtectionSheet = false
                        message = "Device authentication protection enabled"
                    }.onFailure { message = it.message ?: "Could not enable app protection" }
                }
            },
        )
    }
    if (showUniversalSearch) UniversalSearchDialog(activeItems, accounts, onDismiss = { showUniversalSearch = false },
        onGiveaway = { item -> showUniversalSearch = false; page = "Free"; selectedDetail = item },
        onAccount = { account -> showUniversalSearch = false; page = "Accounts"; openOfficial(context, account.account_type) })
    }
}

@Composable
private fun UniversalSearchDialog(giveaways: List<Giveaway>, accounts: List<AccountSummary>, onDismiss: () -> Unit,
                                  onGiveaway: (Giveaway) -> Unit, onAccount: (AccountSummary) -> Unit) {
    var query by remember { mutableStateOf("") }
    val matchingGiveaways = remember(query, giveaways) { giveaways.filter { query.isNotBlank() && (it.title.contains(query, true) || it.platforms.contains(query, true) || it.platformLabel().contains(query, true) || it.description.contains(query, true)) } }
    val matchingAccounts = remember(query, accounts) { accounts.filter { query.isNotBlank() && (it.account_type.contains(query, true) || it.username.contains(query, true)) } }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Search Claim One") }, text = {
        Column {
            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Games, platforms, accounts") })
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                if (matchingGiveaways.isNotEmpty()) item { Text("FREE & HIGH-DISCOUNT OFFERS · ${matchingGiveaways.size}", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
                items(matchingGiveaways, key = { "search-${it.id}" }) { item ->
                    Row(Modifier.fillMaxWidth().clickable { onGiveaway(item) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(platformIcon(item.platformKey()), null, tint = Blue); Column(Modifier.padding(start = 10.dp)) {
                            Text(item.title, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${item.platformLabel()} · -${item.effectiveDiscountPercent()}% · ${item.currentPriceLabel()}", color = Muted, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
                if (matchingAccounts.isNotEmpty()) item { Text("ACCOUNTS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
                items(matchingAccounts, key = { "account-${it.id}" }) { account ->
                    Row(Modifier.fillMaxWidth().clickable { onAccount(account) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.AccountCircle, null, tint = Blue); Column(Modifier.padding(start = 10.dp)) { Text(account.account_type, color = Ink, fontWeight = FontWeight.SemiBold); Text(account.username, color = Muted, fontSize = 11.sp) }
                    }
                }
                if (query.isNotBlank() && matchingGiveaways.isEmpty() && matchingAccounts.isEmpty()) item { Text("No matches", color = Muted, modifier = Modifier.padding(12.dp)) }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

@Composable
private fun OnboardingScreen(onContinue: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = Panel) {
        Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                Spacer(Modifier.height(30.dp))
                androidx.compose.foundation.Image(painterResource(R.drawable.ic_claimone_splash), "Claim One logo", modifier = Modifier.size(116.dp))
                Spacer(Modifier.height(28.dp))
                Text("Every free treasure.\nOne claim.", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, lineHeight = 38.sp)
                Spacer(Modifier.height(14.dp))
                Text("Find game drops, keep authenticator codes encrypted, and sign in only on official provider pages.", color = Muted, fontSize = 15.sp, lineHeight = 22.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FeatureLine("01", "Discover", "Free offers from trusted public listings")
                FeatureLine("02", "Protect", "Your vault stays encrypted on this device")
                FeatureLine("03", "Claim", "Continue only on official provider pages")
                Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(18.dp)) { Text("Get started") }
                Text("About 60 seconds to get set up · No account required", color = Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

@Composable private fun FeatureLine(number: String, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(number, color = Mint, fontWeight = FontWeight.Bold)
        Column { Text(title, color = Color.White, fontWeight = FontWeight.SemiBold); Text(subtitle, color = Muted, fontSize = 12.sp) }
    }
}

@Composable
private fun VaultGate(protected: Boolean, onUnlock: () -> Unit, onRetryAutomatic: () -> Unit, biometricAvailable: Boolean, message: String?) {
    LaunchedEffect(protected, biometricAvailable) {
        if (protected && biometricAvailable) onUnlock()
    }
    Surface(Modifier.fillMaxSize(), color = Canvas) {
        Column(Modifier.fillMaxSize().padding(26.dp), verticalArrangement = Arrangement.Center) {
            Text(if (protected) "Unlock Claim One" else "Opening your vault", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.height(8.dp))
            Text(if (protected) "Use this device's PIN or biometric. Claim One never asks for a separate master password."
                else "Your vault uses this device's automatic key. No password is needed.", color = Muted)
            if (message != null) Text(message, color = ErrorText, modifier = Modifier.padding(top = 12.dp))
            Spacer(Modifier.height(22.dp))
            if (protected) {
                Button(onClick = onUnlock, enabled = biometricAvailable, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Filled.Fingerprint, null); Spacer(Modifier.width(8.dp)); Text("Unlock with device credential", maxLines = 1, softWrap = false)
                }
                if (!biometricAvailable) Text("App lock is enabled, but the device credential key is unavailable. Restore a backup on the original device if this persists.",
                    color = Muted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 10.dp))
            } else {
                Button(onClick = onRetryAutomatic, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("Retry automatic unlock", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun TopHeader(page: String, offline: Boolean, busy: Boolean, bangla: Boolean, showLock: Boolean, onRefresh: () -> Unit, onSearch: () -> Unit, onMore: () -> Unit, onLock: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Canvas).padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("CLAIM ONE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 2.sp, maxLines = 1, softWrap = false)
            Text(
                if (bangla) mapOf("Home" to "হোম", "Library" to "লাইব্রেরি", "Free" to "ফ্রি", "Accounts" to "অ্যাকাউন্ট", "Auth" to "অথেন্টিকেটর", "Devices" to "ডিভাইস", "Profile" to "প্রোফাইল")[page] ?: page else page,
                color = Ink, style = MaterialTheme.typography.displayLarge, maxLines = 1, softWrap = false,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            if (offline) AssistChip(onClick = {}, label = { Text("Offline", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Filled.CloudOff, null) })
            if (page == "Free") IconButton(onClick = onRefresh, enabled = !busy, modifier = Modifier.size(44.dp)) { Icon(Icons.Filled.Refresh, "Refresh drops", tint = Blue) }
            IconButton(onClick = onSearch, modifier = Modifier.size(44.dp)) { Icon(Icons.Filled.Search, "Search Claim One", tint = Blue) }
            IconButton(onClick = onMore, modifier = Modifier.size(44.dp)) { Icon(Icons.Filled.Person, "Open profile", tint = Muted) }
            if (showLock) IconButton(onClick = onLock, modifier = Modifier.size(44.dp)) { Icon(Icons.Filled.Lock, "Lock vault", tint = Muted) }
        }
    }
}

@Composable
private fun FloatingPillNav(current: String, bangla: Boolean, onSelect: (String) -> Unit) {
    val tabs = listOf("Free" to Icons.Filled.CardGiftcard, "Accounts" to Icons.Filled.AccountCircle, "Auth" to Icons.Filled.VpnKey, "Devices" to Icons.Filled.Devices)
    val labels = if (bangla) mapOf("Free" to "ফ্রি", "Accounts" to "অ্যাকাউন্ট", "Auth" to "অথ", "Devices" to "ডিভাইস") else emptyMap()
    Box(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        Surface(Modifier.fillMaxSize(), color = SurfaceWhite, shape = RoundedCornerShape(36.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
            Row(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEach { (name, icon) ->
                    val selected = current == name
                    val label = labels[name] ?: name
                    val selectedScale by animateFloatAsState(
                        targetValue = if (selected) 1f else 0.92f,
                        animationSpec = if (AnimationPreferences.master) springSpec(520f, 0.72f) else androidx.compose.animation.core.snap(),
                        label = "nav-selected-scale-$name",
                    )
                    Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 2.dp)
                        .clip(RoundedCornerShape(28.dp)).background(if (selected) Color.White else Color.Transparent)
                        .graphicsLayer(scaleX = selectedScale, scaleY = selectedScale)
                        .clickable { onSelect(name) }, contentAlignment = Alignment.Center) {
                        if (selected) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center) {
                                Icon(icon, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(label, color = Color.Black, fontSize = if (name == "Accounts") 10.5.sp else 11.sp, lineHeight = 14.sp,
                                    fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        } else Icon(icon, contentDescription = name, tint = Muted, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(
    items: List<Giveaway>, accounts: List<AccountSummary>, claimedCount: Int,
    onNavigate: (String) -> Unit, onOffer: (Giveaway) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Surface(color = Panel, shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("PLAY MORE. MISS NOTHING.", color = SheetMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 2.sp, maxLines = 1, softWrap = false)
                    Text("Your gaming hub", color = Ink, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
                    Text("Free games, your accounts, and your library — together in one place.", color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeStatCard(items.size, "live offers", Modifier.weight(1f)) { onNavigate("Free") }
                HomeStatCard(claimedCount, "claimed items", Modifier.weight(1f)) { onNavigate("Library") }
                HomeStatCard(accounts.size, "accounts linked", Modifier.weight(1f)) { onNavigate("Accounts") }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Free now", color = Ink, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { onNavigate("Free") }) { Text("See all", color = Muted) }
            }
        }
        if (items.isEmpty()) item { EmptyCard("Offers are loading", "Your home feed will fill with current free games and deals.") }
        items(items.take(5), key = { "home-${it.id}" }) { item ->
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border),
                modifier = Modifier.fillMaxWidth().clickable { onOffer(item) }) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverImage(item, Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(item.title, color = Ink, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(item.platforms.ifBlank { item.source }, color = Muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, softWrap = false)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = Muted)
                }
            }
        }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Row(Modifier.fillMaxWidth().clickable { onNavigate("Accounts") }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Security, null, tint = Ink)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Account safety", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("Keep logins and authenticator codes together.", color = Muted, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = Muted)
                }
            }
        }
    }
}

@Composable
private fun HomeStatCard(value: Int, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(modifier.springPress(onTap = onClick), color = SurfaceWhite, shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AnimatedNumber(value, fontSize = 22.sp, lineHeight = 26.sp)
            Text(label, color = Muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun LibraryScreen(claimedItems: List<Giveaway>, savedItems: List<Giveaway>, onOffer: (Giveaway) -> Unit) {
    var section by remember { mutableStateOf("Owned") }
    var query by remember { mutableStateOf("") }
    val source = if (section == "Owned") claimedItems else savedItems
    val visible = source.filter { query.isBlank() || it.title.contains(query, true) || it.platforms.contains(query, true) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Your games", color = Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
            Text("Claimed and saved offers in one place.", color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Owned", "Saved").forEach { label -> FilterChip(selected = section == label, onClick = { section = label }, label = { Text(label) }) }
            }
            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search library") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(16.dp))
        }
        if (visible.isEmpty()) item { EmptyCard(if (section == "Owned") "Your library is ready" else "Nothing saved yet", if (section == "Owned") "Offers you manually confirm as claimed will appear here." else "Save a game or deal from Free to keep it close.") }
        items(visible, key = { "library-${section}-${it.id}" }) { item ->
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border),
                modifier = Modifier.fillMaxWidth().clickable { onOffer(item) }) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverImage(item, Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(item.title, color = Ink, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text("${item.platforms.ifBlank { item.source }} · ${item.worth}", color = Muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, softWrap = false)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = Muted)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FreeScreen(
    items: List<Giveaway>, claimed: Set<String>, saved: Set<String>, bangla: Boolean, search: String, selectedPlatform: String,
    sort: String, offerKind: String, offline: Boolean, feedError: String?, cacheUpdatedAt: String?, busy: Boolean,
    onSearch: (String) -> Unit, onPlatform: (String) -> Unit, onSort: (String) -> Unit, onOfferKind: (String) -> Unit,
    onDetail: (Giveaway) -> Unit, onCopyCode: (String) -> Unit, onRetry: () -> Unit, onResetFilters: () -> Unit,
    onClaim: (Giveaway) -> Unit, onToggleClaimed: (Giveaway) -> Unit, onToggleSaved: (Giveaway) -> Unit, onBuzz: () -> Unit,
    reduceMotion: Boolean,
) {
    var sortMenu by remember { mutableStateOf(false) }
    val discountFilters = listOf("All", "Free", "90%+", "75%+")
    val sortOptions = listOf("Ending soon", "Biggest discount", "Newest", "Price low to high")
    val isDefaultBrowse = search.isBlank() && selectedPlatform == "All" && offerKind == "All" && sort == "Ending soon"
    val filtered = remember(items, search, selectedPlatform, sort, offerKind) {
        val matching = items.filter { item ->
            item.matchesPlatform(selectedPlatform) &&
                item.matchesDiscountFilter(offerKind) &&
                (search.isBlank() || item.title.contains(search, true) || item.platformLabel().contains(search, true) ||
                    item.platforms.contains(search, true) || item.description.contains(search, true) ||
                    item.source.contains(search, true) || item.offer_kind.contains(search, true) ||
                    item.genres.contains(search, true) || item.developer.contains(search, true))
        }
        when (sort) {
            "Biggest discount" -> matching.sortedWith(
                compareByDescending<Giveaway> { it.effectiveDiscountPercent() }
                    .thenByDescending { it.originalPriceValue() ?: 0.0 }
                    .thenBy { it.expiryEpochMillis() ?: Long.MAX_VALUE }
                    .thenBy { it.title.lowercase() }
            )
            "Newest" -> matching.sortedWith(compareByDescending<Giveaway> { it.published_date }
                .thenByDescending { it.effectiveDiscountPercent() }
                .thenBy { it.title.lowercase() })
            "Price low to high" -> matching.sortedWith(compareBy<Giveaway> { it.currentPriceValue() }
                .thenByDescending { it.effectiveDiscountPercent() }.thenBy { it.title.lowercase() })
            else -> matching.sortedWith(compareBy<Giveaway> { it.expiryEpochMillis() ?: Long.MAX_VALUE }
                .thenByDescending { it.effectiveDiscountPercent() }
                .thenByDescending { it.originalPriceValue() ?: 0.0 }
                .thenBy { it.title.lowercase() })
        }
    }
    var visibleCount by remember(search, selectedPlatform, sort, offerKind, items) { mutableIntStateOf(30) }
    val shown = remember(filtered, visibleCount) { filtered.take(visibleCount) }
    PullToRefreshBox(isRefreshing = busy, onRefresh = { if (AnimationPreferences.enabled(AnimationPreferences.pullElastic)) onRetry() }, modifier = Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = Panel, border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("FREE DROPS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.8.sp,
                            modifier = Modifier.weight(1f), maxLines = 1, softWrap = false)
                        Surface(color = SurfaceWhite, shape = RoundedCornerShape(50), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                            Row(Modifier.padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Icon(Icons.Filled.CardGiftcard, null, tint = Ink, modifier = Modifier.size(14.dp))
                                Text("${items.size} free & high-discount offers", color = Ink, fontSize = 10.sp, lineHeight = 14.sp,
                                    fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    Text(if (bangla) "ফ্রি ও বড় ছাড়ের সব অফার।" else "Free & high-discount offers", color = Ink,
                        fontSize = 25.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.45).sp,
                        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    OutlinedTextField(value = search, onValueChange = onSearch, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), singleLine = true,
                        placeholder = { Text(if (bangla) "ফ্রি ও ছাড়ের অফার খুঁজুন" else "Search free & high-discount offers", color = Muted) },
                        leadingIcon = { Icon(Icons.Filled.Search, null, tint = Muted) }, shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = SurfaceWhite, focusedContainerColor = SurfaceWhite,
                            unfocusedBorderColor = Border, focusedBorderColor = Color.White, unfocusedTextColor = Ink, focusedTextColor = Ink,
                            unfocusedPlaceholderColor = Muted, focusedPlaceholderColor = Muted, cursorColor = Ink))
                    if (cacheUpdatedAt != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(Icons.Filled.Schedule, null, tint = Muted, modifier = Modifier.size(13.dp))
                            Text("Feed updated ${cacheUpdatedLabel(cacheUpdatedAt)}", color = Muted, fontSize = 11.sp,
                                lineHeight = 15.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Browse", fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                    Text(when {
                        items.isEmpty() -> "No active free or high-discount offers"
                        filtered.size != items.size -> "${filtered.size} of ${items.size} offers match"
                        !isDefaultBrowse -> "Showing all ${items.size} offers"
                        else -> "Showing all free & high-discount offers"
                    }, color = Muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, softWrap = false)
                }
                Box {
                    TextButton(onClick = { sortMenu = true }, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.Sort, null); Spacer(Modifier.width(4.dp)); Text(sort, maxLines = 1, softWrap = false) }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        sortOptions.forEach { value ->
                            DropdownMenuItem(text = { Text(value) }, onClick = { onSort(value); sortMenu = false })
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                discountFilters.forEach { value -> FilterChip(selected = offerKind == value, onClick = { onOfferKind(value); onBuzz() }, label = { Text(value) }, shape = RoundedCornerShape(50)) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FreeDataStore.PLATFORM_FILTERS.forEach { value ->
                    PlatformFilterChip(value = value, selected = selectedPlatform == value, onClick = { onPlatform(value); onBuzz() })
                }
            }
            if (offline || feedError != null) {
                Surface(color = Panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border), modifier = Modifier.padding(top = 8.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CloudOff, null, tint = Muted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(feedError ?: "Offline · showing saved offers", color = Ink, fontSize = 12.sp, lineHeight = 16.sp)
                            Text("Saved cache: ${cacheUpdatedLabel(cacheUpdatedAt)} · ${items.size} offers kept", color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    }
                }
            }
        }
        if (busy && items.isEmpty()) items(4) { SkeletonCard() }
        else if (filtered.isEmpty()) item {
            val hasNoSource = offline || feedError != null || items.isEmpty()
            EmptyCard(
                if (offline || feedError != null) "No saved offers yet" else if (items.isEmpty()) "No active offers right now" else "No matching offers",
                if (offline || feedError != null) "Connect once to download the full free & high-discount feed. Saved offers stay available when offline."
                else if (items.isEmpty()) "Pull down or tap Retry to refresh the public feed."
                else "Try another platform or discount filter, or clear the active filters.",
                if (hasNoSource) onRetry else onResetFilters,
                if (hasNoSource) "Retry" else "Clear filters",
            )
        } else {
            items(shown, key = { it.id }) { offer ->
                GiveawayCard(offer, offer.id in claimed, offer.id in saved, reduceMotion, onOpen = { onDetail(offer) }, onClaim = { onClaim(offer); onBuzz() },
                    onSave = { onToggleSaved(offer) }, onClaimed = { onToggleClaimed(offer) }, onCopyCode = { onCopyCode(offer.code) })
            }
            if (shown.size < filtered.size) item(key = "load-more") {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Showing ${shown.size} of ${filtered.size} matching offers", color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
                    OutlinedButton(onClick = { visibleCount = (visibleCount + 30).coerceAtMost(filtered.size) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Load 30 more")
                    }
                }
            }
        }
    }
    }
}

@Composable private fun PlatformFilterChip(value: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(value) },
        leadingIcon = { Icon(platformIcon(value), null, modifier = Modifier.size(16.dp)) }, shape = RoundedCornerShape(50))
}

private fun platformIcon(value: String): ImageVector = when (value.trim().lowercase()) {
    "steam" -> Icons.Filled.SportsEsports
    "epic" -> Icons.Filled.Storefront
    "gog" -> Icons.Filled.ShoppingCart
    "xbox" -> Icons.Filled.SportsEsports
    "playstation" -> Icons.Filled.VideogameAsset
    else -> Icons.Filled.Public
}

@Composable private fun PlatformBadge(item: Giveaway) {
    val key = item.platformKey()
    Surface(color = Panel, shape = RoundedCornerShape(50), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(platformIcon(key), contentDescription = "${item.platformLabel()} platform", tint = Ink, modifier = Modifier.size(13.dp))
            Text(item.platformLabel(), color = Ink, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, softWrap = false)
        }
    }
}

@Composable private fun SkeletonCard() {
    val transition = rememberInfiniteTransition(label = "skeleton-shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (AnimationPreferences.enabled(AnimationPreferences.shimmer)) 1f else 0f,
        animationSpec = infiniteRepeatable(
            animation = androidx.compose.animation.core.tween((1400 * animationDurationScale()).toInt()),
            repeatMode = RepeatMode.Restart
        ),
        label = "skeleton-shimmer-value"
    )
    val shimmer = -300f + 1200f * progress
    Surface(shape = RoundedCornerShape(24.dp), color = SurfaceWhite, border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(
                Brush.linearGradient(
                    colors = listOf(Panel, Color(0xFF1A1A1A), Panel),
                    start = Offset(shimmer, 0f), end = Offset(shimmer + 300f, 0f)
                )
            ))
            Box(Modifier.fillMaxWidth(.68f).height(18.dp).clip(CircleShape).background(
                Brush.linearGradient(
                    colors = listOf(Border, Color(0xFF2A2A2A), Border),
                    start = Offset(shimmer, 0f), end = Offset(shimmer + 300f, 0f)
                )
            ))
            Box(Modifier.fillMaxWidth(.42f).height(14.dp).clip(CircleShape).background(
                Brush.linearGradient(
                    colors = listOf(Border, Color(0xFF2A2A2A), Border),
                    start = Offset(shimmer, 0f), end = Offset(shimmer + 300f, 0f)
                )
            ))
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(width = 88.dp, height = 30.dp).clip(CircleShape).background(
                    Brush.linearGradient(
                        colors = listOf(Panel, Color(0xFF1A1A1A), Panel),
                        start = Offset(shimmer, 0f), end = Offset(shimmer + 300f, 0f)
                    )
                ))
                Box(Modifier.size(width = 72.dp, height = 30.dp).clip(CircleShape).background(
                    Brush.linearGradient(
                        colors = listOf(Panel, Color(0xFF1A1A1A), Panel),
                        start = Offset(shimmer, 0f), end = Offset(shimmer + 300f, 0f)
                    )
                ))
            }
        }
    }
}

@Composable private fun GiveawayCard(
    item: Giveaway, claimed: Boolean, saved: Boolean, reduceMotion: Boolean = false, onOpen: () -> Unit, onClaim: () -> Unit,
    onSave: () -> Unit, onClaimed: () -> Unit, onCopyCode: () -> Unit,
) {
    Surface(modifier = Modifier.springPress(!reduceMotion, reduceMotion, onOpen), shape = RoundedCornerShape(24.dp), color = SurfaceWhite, border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            CoverImage(item, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(item.title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp,
                        letterSpacing = (-0.25).sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Spacer(Modifier.height(5.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlatformBadge(item)
                        OfferTag(item.displayType())
                        if (!item.source.equals(item.platformLabel(), true) && !item.source.equals(item.platforms, true)) OfferTag(item.source.ifBlank { "Public source" })
                        if (item.ratingBadge().isNotBlank()) OfferTag(item.ratingBadge())
                    }
                }
                val saveSource = remember { MutableInteractionSource() }
                IconButton(onClick = onSave, interactionSource = saveSource, modifier = Modifier.size(44.dp).pressScaleVisual(saveSource)) { Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, "Save offer", tint = if (saved) Color.White else Muted) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(color = Panel, shape = RoundedCornerShape(50), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                    Text("-${item.effectiveDiscountPercent()}%", color = Ink, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), maxLines = 1, softWrap = false)
                }
                val original = item.originalPriceLabel()
                if (original.isNotBlank() && original != item.currentPriceLabel()) {
                    Text(original, color = Muted, fontSize = 12.sp, lineHeight = 16.sp, textDecoration = TextDecoration.LineThrough,
                        maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.weight(1f))
                Text(item.currentPriceLabel(), color = Ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.height(8.dp))
            Text(item.description.ifBlank { "Public offer details are available on the store page." }, color = Muted, fontSize = 14.sp, lineHeight = 20.sp,
                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Filled.Timer, null, tint = Muted, modifier = Modifier.size(14.dp))
                Text(item.expiryLabel(), color = Muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, softWrap = false)
            }
            if (item.code.isNotBlank()) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.code, color = Ink, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 15.sp,
                        modifier = Modifier.weight(1f), maxLines = 1, softWrap = false)
                    val copySource = remember { MutableInteractionSource() }
                    OutlinedButton(onClick = onCopyCode, interactionSource = copySource, modifier = Modifier.height(48.dp).pressScaleVisual(copySource), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Filled.ContentCopy, null); Text("Copy code") }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (claimed) Text("ALREADY IN LIBRARY", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                else {
                    val claimedSource = remember { MutableInteractionSource() }
                    TextButton(onClick = onClaimed, interactionSource = claimedSource, modifier = Modifier.height(48.dp).pressScaleVisual(claimedSource)) { Text("Mark claimed", maxLines = 1, softWrap = false) }
                }
                Spacer(Modifier.weight(1f))
                val claimSource = remember { MutableInteractionSource() }
                Button(onClick = onClaim, interactionSource = claimSource, modifier = Modifier.height(48.dp).pressScaleVisual(claimSource), shape = RoundedCornerShape(16.dp)) {
                    Text(if (item.currentPriceValue() > 0.0) "Open deal" else "Claim", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable private fun OfferTag(text: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = Panel, shape = RoundedCornerShape(50), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Text(text, color = Muted, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable private fun CoverImage(item: Giveaway, modifier: Modifier = Modifier) {
    val source = item.image.takeIf { it.startsWith("https://", true) } ?: item.thumbnail.takeIf { it.startsWith("https://", true) }
    var retry by remember(source) { mutableIntStateOf(0) }
    val context = LocalContext.current
    val model = remember(source, retry) {
        ImageRequest.Builder(context).data(source)
            .memoryCacheKey("${source.orEmpty()}-$retry")
            // A retry bypasses the disk cache so a previously failed or stale
            // image is fetched again instead of being served from cache.
            .diskCacheKey(if (retry == 0) source else null)
            .crossfade(300).build()
    }
    val painter = rememberAsyncImagePainter(model = model)
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "cover-shimmer")
    val shimmer by transition.animateFloat(
        initialValue = 0f, targetValue = if (AnimationPreferences.enabled(AnimationPreferences.shimmer)) 1f else 0f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween((1100 * animationDurationScale()).toInt(), easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
        ), label = "cover-shimmer-offset",
    )
    LaunchedEffect(painter.state, source, retry) {
        if (painter.state is AsyncImagePainter.State.Error && BuildConfig.DEBUG) {
            android.util.Log.w("Claim OneImages", "Cover failed (${item.source}): ${item.id} ${source.orEmpty()}")
        }
    }
    Box(modifier.background(Panel), contentAlignment = Alignment.Center) {
        when {
            source != null && painter.state is AsyncImagePainter.State.Success -> androidx.compose.foundation.Image(
                painter, contentDescription = item.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            source != null && painter.state !is AsyncImagePainter.State.Error -> Box(
                Modifier.fillMaxSize().background(Brush.horizontalGradient(
                    colors = listOf(Color(0xFF111111), Color(0xFF202020), Color(0xFF111111)),
                    startX = -480f + 960f * shimmer, endX = -180f + 960f * shimmer,
                )),
            )
            else -> {
                Text(item.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?", color = Muted, fontSize = 30.sp,
                    fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center))
                if (source != null) IconButton(onClick = { retry++ }, modifier = Modifier.align(Alignment.TopEnd).size(44.dp)) {
                    Icon(Icons.Filled.Refresh, "Retry image", tint = Muted)
                }
            }
        }
    }
}

private fun Giveaway.displayType(): String = when {
    offer_kind.isNotBlank() -> offer_kind
    code.isNotBlank() || type.contains("coupon", true) -> "Coupon"
    type.contains("dlc", true) -> "DLC"
    type.contains("loot", true) -> "Loot"
    source.contains("FreeToGame", true) || type.contains("free to play", true) -> "Free to play"
    effectiveDiscountPercent() >= 75 && currentPriceValue() > 0.0 -> "Deal · ${effectiveDiscountPercent()}% off"
    else -> type.ifBlank { "Game" }
}

private fun Giveaway.expiryEpochMillis(): Long? = endDateMillis()

private fun Giveaway.ratingBadge(): String {
    val label = rating_label.trim()
    if (label.isBlank()) return ""
    val count = rating_count
    val formatted = java.text.NumberFormat.getIntegerInstance().format(count)
    return "★ $label" + if (count > 0) " · $formatted reviews" else ""
}

private fun cacheUpdatedLabel(raw: String?): String {
    if (raw.isNullOrBlank()) return "time unknown"
    val instant = runCatching { java.time.Instant.parse(raw) }.getOrNull() ?: return raw
    val minutes = ((System.currentTimeMillis() - instant.toEpochMilli()).coerceAtLeast(0)) / 60_000
    val ago = when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60} hr ago"
        else -> "${minutes / (24 * 60)} d ago"
    }
    val local = instant.atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("MMM d, HH:mm"))
    return "$local · $ago"
}

private fun Giveaway.expiryLabel(): String {
    val expiry = expiryEpochMillis()
    if (expiry == null) {
        return if (end_date.isBlank()) "Limited-time sale · end not published" else "No fixed end date published"
    }
    val remaining = expiry - System.currentTimeMillis()
    if (remaining <= 0) return "Expired"
    val absolute = java.time.Instant.ofEpochMilli(expiry).atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("MMM d, HH:mm"))
    val hours = remaining / 3_600_000
    val left = if (hours >= 24) "${hours / 24}d ${hours % 24}h left" else "${hours}h ${(remaining / 60_000) % 60}m left"
    return "Ends $absolute · $left"
}


@Composable private fun OfferDetailDialog(
    item: Giveaway, onDismiss: () -> Unit, onClaim: () -> Unit, onSave: () -> Unit, onShare: () -> Unit, onCopyCode: () -> Unit,
) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(item.title, fontWeight = FontWeight.SemiBold) }, text = {
        Column(Modifier.heightIn(max = 570.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CoverImage(item, Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(12.dp)))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PlatformBadge(item); OfferTag(item.displayType())
                if (!item.source.equals(item.platformLabel(), true) && !item.source.equals(item.platforms, true)) OfferTag(item.source.ifBlank { "Public source" })
                if (item.ratingBadge().isNotBlank()) OfferTag(item.ratingBadge())
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(color = Panel, shape = RoundedCornerShape(50), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                    Text("-${item.effectiveDiscountPercent()}%", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), maxLines = 1, softWrap = false)
                }
                val original = item.originalPriceLabel()
                if (original.isNotBlank() && original != item.currentPriceLabel()) {
                    Text(original, color = Muted, fontSize = 12.sp, textDecoration = TextDecoration.LineThrough, maxLines = 1, softWrap = false)
                }
                Text(item.currentPriceLabel(), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, softWrap = false)
            }
            Text(item.expiryLabel(), color = Muted, fontSize = 12.sp)
            val meta = listOf(item.genres.trim(), item.developer.trim()).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, color = Muted, fontSize = 12.sp)
            Text("Source: ${item.source.ifBlank { "Public source" }}", color = Muted, fontSize = 12.sp)
            Text(item.description.ifBlank { "No extra description was published for this offer." }, color = Color.White, fontSize = 15.sp, lineHeight = 22.sp)
            if (item.instructions.isNotBlank()) {
                Text("How to claim", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(item.instructions, color = Muted, fontSize = 15.sp, lineHeight = 22.sp)
            }
            if (item.code.isNotBlank()) {
                Text("Public coupon code", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.code, color = Color.White, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = onCopyCode, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.ContentCopy, null); Text("Copy") }
                }
                Text("Use at: ${item.platforms.ifBlank { item.source }}", color = Muted, fontSize = 12.sp)
            }
        }
    }, confirmButton = { Button(onClick = onClaim, modifier = Modifier.heightIn(min = 52.dp)) { Text(if (item.currentPriceValue() > 0.0) "Open deal" else "Claim") } }, dismissButton = {
        Row {
            TextButton(onClick = onSave, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.BookmarkBorder, null); Text("Save") }
            TextButton(onClick = onShare, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.Share, null); Text("Share") }
        }
    })
}

private fun copyText(context: Context, text: String) {
    if (text.isBlank()) return
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("Claim One", text))
}

private fun copySensitive(context: Context, text: String) {
    if (text.isBlank()) return
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("Claim One", text))
    Handler(Looper.getMainLooper()).postDelayed({
        if (manager.primaryClip?.getItemAt(0)?.text?.toString() == text) manager.setPrimaryClip(ClipData.newPlainText("", ""))
    }, 30_000)
}

private fun copyTotp(context: Context, account: AccountSummary, clipboard: androidx.compose.ui.platform.ClipboardManager, onMessage: (String) -> Unit) {
    runCatching { NativeVault.totp(account.id) }.onSuccess { code ->
        clipboard.setText(androidx.compose.ui.text.AnnotatedString(code.code))
        Handler(Looper.getMainLooper()).postDelayed({
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (manager.primaryClip?.getItemAt(0)?.text?.toString() == code.code) manager.setPrimaryClip(ClipData.newPlainText("", ""))
        }, 30_000)
        onMessage("Authenticator code copied; clipboard clears after 30 seconds")
    }.onFailure { onMessage(it.message ?: "No authenticator code available") }
}

private fun shareOffer(context: Context, item: Giveaway) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, item.title)
        .putExtra(Intent.EXTRA_TEXT, "${item.title}\n${item.description}\n${item.claimUrl()}")
    runCatching { context.startActivity(Intent.createChooser(send, "Share offer")) }
}

@Composable private fun EmptyCard(title: String, body: String, onRetry: (() -> Unit)? = null, retryLabel: String = "Retry") {
    val floatTransition = rememberInfiniteTransition(label = "empty-float")
    val float by floatTransition.animateFloat(
        initialValue = 0f,
        targetValue = if (AnimationPreferences.master) 6f else 0f,
        animationSpec = infiniteRepeatable(
            animation = androidx.compose.animation.core.tween((1600 * animationDurationScale()).toInt(), easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "empty-float-offset"
    )
    Surface(color = SurfaceWhite, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth(), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.SearchOff, null, tint = Muted,
                modifier = Modifier.size(28.dp).offset(y = float.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.5).sp)
            Text(body, color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
            if (onRetry != null) { Spacer(Modifier.height(8.dp)); OutlinedButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Icon(if (retryLabel == "Retry") Icons.Filled.Refresh else Icons.Filled.Clear, null); Text(retryLabel) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClaimDialog(item: Giveaway, accounts: List<AccountSummary>, preferredAccountId: String?, onDismiss: () -> Unit, onOpen: (Giveaway, AccountSummary?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val matching = accounts.filter { account -> item.platforms.contains(account.account_type, true) ||
        (item.platforms.contains("PC", true) && account.account_type in listOf("Steam", "Epic", "GOG", "Ubisoft", "EA", "Prime Gaming")) }
    var chosen by remember(item.id, preferredAccountId, matching) {
        mutableStateOf(matching.firstOrNull { it.id == preferredAccountId } ?: matching.firstOrNull())
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Ready to claim?") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val regular = item.originalPriceLabel()
            val paidLabel = if (regular.isNotBlank()) "${item.currentPriceLabel()} (regular $regular)" else item.currentPriceLabel()
            Text(item.title, fontWeight = FontWeight.SemiBold)
            if (item.currentPriceValue() > 0.0) {
                Text("Paid deal: $paidLabel. Claim One only opens the official store page; you review the price and complete any purchase there yourself.", color = Ink, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Text("Choose the linked account first. Claim One opens the official provider page; it never submits credentials or handles CAPTCHA.", color = Muted, fontSize = 13.sp)
            if (matching.isNotEmpty()) {
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(value = chosen?.let { "${it.account_type} · ${maskUsername(it.username)}" } ?: "Choose linked account", onValueChange = {}, readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        matching.forEach { account -> DropdownMenuItem(text = { Text("${account.account_type} · ${maskUsername(account.username)}") }, onClick = { chosen = account; expanded = false }) }
                    }
                }
                Text(if (chosen?.logged_in == true) "Login status was confirmed by you." else "You'll sign in on the official page before returning here to confirm the claim.", color = Muted, fontSize = 12.sp)
                if (chosen?.has_totp == true) Text("Your authenticator code will be copied and cleared after 30 seconds.", color = Muted, fontSize = 12.sp)
            } else Text("No matching linked account yet. Add the provider account before claiming.", color = Muted, fontSize = 13.sp)
            Surface(color = Panel, shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Text("At checkout, continue only if the total is ${'$'}0.00 / FREE. Stop if any amount is shown. CAPTCHA or expired session? Complete sign-in manually on the provider page.",
                    color = Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
            }
            Text("You confirm the result after returning. No claim is automated.", color = Muted, fontSize = 11.sp)
        } }, confirmButton = {
            Button(onClick = { onOpen(item, chosen) }, enabled = chosen != null) { Text(if (chosen?.logged_in == true) "Claim · official page" else "Login first") }
        }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun VerifyClaimDialog(item: Giveaway, onDismiss: () -> Unit, onConfirm: () -> Unit, onNotDone: (String) -> Unit) {
    var freeVerified by remember(item.id) { mutableStateOf(false) }
    var issue by remember(item.id) { mutableStateOf("Checkout not completed") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Claiming…") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${item.title} opened in the official browser. Confirm only after the provider reports success.", color = Ink)
            Text("If checkout showed anything other than ${'$'}0.00 / FREE, do not confirm. CAPTCHA or session expiry must be handled on the provider page.", color = Muted, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = freeVerified, onCheckedChange = { freeVerified = it })
                Text("I saw a ${'$'}0.00 / FREE total and completed the claim", color = Ink, fontSize = 12.sp)
            }
            Text("If stopped, choose a reason:", color = Muted, fontSize = 11.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Price wasn't zero", "CAPTCHA", "Session expired", "Offer unavailable", "Checkout not completed").forEach { reason ->
                    FilterChip(selected = issue == reason, onClick = { issue = reason; if (reason != "Checkout not completed") freeVerified = false }, label = { Text(reason, fontSize = 10.sp) })
                }
            }
        }
    }, confirmButton = { Button(onClick = onConfirm, enabled = freeVerified && issue == "Checkout not completed") { Text("✓ Claimed") } },
        dismissButton = { TextButton(onClick = { onNotDone(issue) }) { Text("Stop / manual claim") } })
}

@Composable
private fun VaultHealthCard(accounts: List<AccountSummary>) {
    val count = accounts.size.coerceAtLeast(1)
    val authenticatorCoverage = accounts.count { it.has_totp }.toFloat() / count
    val recoveryCoverage = accounts.count { it.backup_code_count > 0 }.toFloat() / count
    val passkeyCoverage = accounts.count { it.passkey_enabled }.toFloat() / count
    val score = if (accounts.isEmpty()) 25 else (25 + authenticatorCoverage * 35 + recoveryCoverage * 30 + passkeyCoverage * 10).toInt()
    Surface(color = Panel, shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).clip(CircleShape).background(SurfaceWhite), contentAlignment = Alignment.Center) { Text("$score/100", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, softWrap = false) }
            Column(Modifier.weight(1f).padding(start = 13.dp)) {
                Text("Vault health", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp)
                Text(if (accounts.isEmpty()) "Add accounts, authenticator keys, and recovery codes to improve coverage." else "${accounts.count { it.has_totp }} with TOTP · ${accounts.count { it.backup_code_count > 0 }} with recovery codes", color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
            }
            Icon(Icons.Filled.Shield, null, tint = Blue)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProtectionPromptSheet(onDismiss: () -> Unit, onSkip: () -> Unit, onEnable: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberGatedSheetState(), containerColor = Panel, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 0.dp, dragHandle = { SheetDragHandle() }) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Protect your accounts?", color = Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
            Text(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "Optional: require your device PIN or strong biometrics to open the encrypted vault."
                else "Optional: require strong biometrics to open the encrypted vault.", color = SheetMuted, fontSize = 14.sp, lineHeight = 20.sp)
            Button(onClick = onEnable, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(18.dp)) {
                Icon(Icons.Filled.Fingerprint, null); Spacer(Modifier.width(8.dp)); Text("Enable device lock")
            }
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Skip for now", color = Muted) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoginFlowSheet(
    account: AccountSummary, onDismiss: () -> Unit, onOpenProvider: () -> Unit,
    onCopyEmail: () -> Unit, onCopyCode: () -> Unit, onConfirmLogin: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberGatedSheetState(), containerColor = Panel, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 0.dp, dragHandle = { SheetDragHandle() }) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Login to ${account.account_type}", color = Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp,
                maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text("You will sign in on the official ${account.account_type} website. CLAIM ONE never sees your password.",
                color = SheetMuted, fontSize = 14.sp, lineHeight = 20.sp)
            Button(onClick = onOpenProvider, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(18.dp)) {
                Icon(Icons.Filled.OpenInBrowser, null); Spacer(Modifier.width(8.dp)); Text("Open official sign-in", maxLines = 1, softWrap = false)
            }
            CredentialAction(1, "Copy account ID or username", onCopyEmail)
            CredentialAction(2, "Copy authenticator code", onCopyCode, enabled = account.has_totp)
            Text("Paste each item yourself. Never share a code with anyone. CAPTCHA and any sign-in prompts stay with the provider.", color = SheetMuted, fontSize = 12.sp, lineHeight = 18.sp)
            Button(onClick = onConfirmLogin, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(18.dp)) {
                Text("I signed in · confirm status", maxLines = 1, softWrap = false)
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Not now", color = Muted) }
        }
    }
}

@Composable
private fun CredentialAction(step: Int, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Surface(color = SurfaceWhite, shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = enabled, onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF1F1F1F)), contentAlignment = Alignment.Center) {
                Text(step.toString(), color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Text(label, color = if (enabled) Ink else Dim, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f).padding(start = 12.dp),
                maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Icon(Icons.Filled.ContentCopy, null, tint = if (enabled) Muted else Dim)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MethodPickerSheet(platform: String, onDismiss: () -> Unit, onOfficial: () -> Unit, onWeb: () -> Unit, onManual: () -> Unit) {
    val config = platformConfig(platform) ?: return
    val recommended = config.recommendedMethod()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberGatedSheetState(), containerColor = Panel,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), tonalElevation = 0.dp, dragHandle = { SheetDragHandle() }) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sign in to ${config.name}", color = Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
            Text("Choose a login method", color = SheetMuted, fontSize = 14.sp, lineHeight = 20.sp)
            LoginMethod.values().forEach { method ->
                val reason = config.unavailableReason(method)
                MethodCard(
                    method = method, unavailableReason = reason, recommended = recommended == method,
                    onClick = when (method) {
                        LoginMethod.OFFICIAL -> onOfficial
                        LoginMethod.WEB -> onWeb
                        LoginMethod.MANUAL -> onManual
                        LoginMethod.QR -> ({})
                    },
                )
            }
            Text("You will sign in on the official ${config.name} website. CLAIM ONE never sees your password.", color = SheetMuted, fontSize = 12.sp, lineHeight = 18.sp)
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Cancel", color = Muted) }
        }
    }
}

@Composable
private fun MethodCard(method: LoginMethod, unavailableReason: String?, recommended: Boolean, onClick: () -> Unit) {
    val enabled = unavailableReason == null
    val icon = when (method) {
        LoginMethod.OFFICIAL -> Icons.Filled.VerifiedUser
        LoginMethod.WEB -> Icons.Filled.OpenInBrowser
        LoginMethod.MANUAL -> Icons.Filled.Edit
        LoginMethod.QR -> Icons.Filled.QrCode2
    }
    val clickModifier = if (enabled) Modifier.springPress(onTap = onClick) else Modifier
    Surface(
        color = if (enabled) SurfaceWhite else Panel,
        shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Border),
        modifier = Modifier.fillMaxWidth().then(clickModifier),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(Panel), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (enabled) Ink else Dim, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(method.title, color = if (enabled) Ink else Dim, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                    if (recommended && enabled) {
                        Surface(color = Panel, shape = RoundedCornerShape(50), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                            Text("Recommended", color = Blue, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
                        }
                    }
                }
                Text(unavailableReason ?: method.subtitle, color = Muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 2)
            }
            if (enabled) Icon(Icons.Filled.ChevronRight, null, tint = Muted) else Icon(Icons.Filled.Lock, null, tint = Dim, modifier = Modifier.size(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualLinkSheet(config: PlatformConfig, mode: String, onDismiss: () -> Unit, onLink: (String, String) -> Unit) {
    val isWeb = mode == "web"
    var accountId by remember(config.name, mode) { mutableStateOf("") }
    var displayName by remember(config.name, mode) { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberGatedSheetState(), containerColor = Panel,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), tonalElevation = 0.dp, dragHandle = { SheetDragHandle() }) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (isWeb) "Confirm web login · ${config.name}" else "Manual link · ${config.name}", color = Ink, fontSize = 24.sp, lineHeight = 30.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
            Text(if (isWeb) "Sign in on the official ${config.name} page in your browser, then return and link the account. No session or token is stored from Web Login."
                else "Link a public profile without a session or token. No password is asked for or stored.", color = SheetMuted, fontSize = 14.sp, lineHeight = 20.sp)
            OutlinedTextField(value = accountId, onValueChange = { accountId = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text(config.manualIdLabel) }, singleLine = true, shape = RoundedCornerShape(16.dp))
            OutlinedTextField(value = displayName, onValueChange = { displayName = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Display name (optional)") }, singleLine = true, shape = RoundedCornerShape(16.dp))
            Text("You will sign in on the official ${config.name} website. CLAIM ONE never sees your password.", color = SheetMuted, fontSize = 12.sp, lineHeight = 18.sp)
            Button(onClick = { onLink(accountId.trim(), displayName.trim()) }, enabled = accountId.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(18.dp)) {
                Text(if (isWeb) "Link account" else "Save manual link", maxLines = 1, softWrap = false)
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Cancel", color = Muted) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountsScreen(
    accounts: List<AccountSummary>, onLoginAnywhere: (String) -> Unit, onMyCodes: () -> Unit,
    onCreate: (AccountSecret) -> Unit, onDelete: (AccountSummary) -> Unit,
    onOpen: (String) -> Unit, onChooseProvider: (String) -> Unit, onLogin: (AccountSummary) -> Unit, onClaimFree: (AccountSummary) -> Unit,
    onCopyTotp: (AccountSummary) -> Unit, onScanTotp: ((String) -> Unit) -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }
    var showLoginAnywhere by remember { mutableStateOf(false) }
    var providerSearch by remember { mutableStateOf("") }
    var editAccount by remember { mutableStateOf<AccountSummary?>(null) }
    var editorProvider by remember { mutableStateOf<ProviderTemplate?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(Modifier.fillMaxWidth(), color = Panel, shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("ACCOUNT VAULT", color = Muted, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp)
                            Text("${accounts.size} ${if (accounts.size == 1) "account linked" else "accounts linked"}", color = Ink, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Surface(color = SurfaceWhite, shape = CircleShape, border = androidx.compose.foundation.BorderStroke(1.dp, Border), modifier = Modifier.size(44.dp)) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Shield, null, tint = Ink, modifier = Modifier.size(20.dp)) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { providerSearch = ""; showAdd = true }, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp)) {
                            Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add account", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(onClick = { showLoginAnywhere = true }, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp)) {
                            Icon(Icons.Filled.QrCode2, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Login Anywhere", maxLines = 1, softWrap = false, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        if (accounts.isNotEmpty()) item { Text("Your accounts", color = Ink, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold) }
        if (accounts.isEmpty()) item { EmptyCard("No accounts yet", "Add a provider account to keep your login and authenticator together.") }
        items(accounts, key = { it.id }) { account ->
            AccountCard(account, onLogin = { onLogin(account) }, onClaim = { onClaimFree(account) },
                onCopyTotp = { onCopyTotp(account) }, onEdit = { editAccount = account; editorProvider = providerTemplate(account.account_type) },
                onDelete = { onDelete(account) })
        }
    }
    if (showLoginAnywhere) LoginAnywhereSheet(
        onDismiss = { showLoginAnywhere = false },
        onOpenProvider = { providerName -> onLoginAnywhere(providerName) },
        onMyCodes = { showLoginAnywhere = false; onMyCodes() },
    )
    if (showAdd) {
        val filteredProviders = ACCOUNT_PROVIDERS.filter { it.name.contains(providerSearch, true) }
        ModalBottomSheet(
            sheetState = rememberGatedSheetState(),
            onDismissRequest = { showAdd = false }, containerColor = Panel,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), tonalElevation = 0.dp,
            dragHandle = { SheetDragHandle() },
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Add account", color = Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
                Text("You will sign in on the official platform website. CLAIM ONE never sees your password.", color = SheetMuted, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 2)
                OutlinedTextField(
                    value = providerSearch, onValueChange = { providerSearch = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Search platforms", fontSize = 15.sp, color = SheetMuted) }, leadingIcon = { Icon(Icons.Filled.Search, null, tint = SheetMuted) },
                    shape = RoundedCornerShape(16.dp), colors = TextFieldDefaults.colors(focusedContainerColor = SurfaceWhite, unfocusedContainerColor = SurfaceWhite,
                        disabledContainerColor = SurfaceWhite, focusedIndicatorColor = Border, unfocusedIndicatorColor = Border, focusedTextColor = Ink, unfocusedTextColor = Ink),
                )
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filteredProviders, key = { it.name }) { provider ->
                        ProviderTile(provider, Modifier.fillMaxWidth().springPress(onTap = {
                            showAdd = false
                            onChooseProvider(provider.name)
                        }))
                    }
                }
                TextButton(onClick = { showAdd = false }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(24.dp)) {
                    Text("Cancel", color = Muted, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
    editorProvider?.let { provider ->
        AccountEditor(provider, editAccount, onDismiss = { editorProvider = null; editAccount = null }, onScanTotp = onScanTotp, onSave = {
            onCreate(it); editorProvider = null; editAccount = null
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoginAnywhereSheet(onDismiss: () -> Unit, onOpenProvider: (String) -> Unit, onMyCodes: () -> Unit) {
    var selectedProvider by remember { mutableStateOf(ACCOUNT_PROVIDERS.firstOrNull()?.name ?: "Steam") }
    var providerMenu by remember { mutableStateOf(false) }
    var deviceCode by remember { mutableStateOf("") }
    val provider = providerTemplate(selectedProvider)
    val loginUrl = provider?.loginUrl.orEmpty()
    val qrBitmap = remember(loginUrl) {
        if (loginUrl.isBlank()) null else runCatching {
            val matrix = com.google.zxing.MultiFormatWriter().encode(loginUrl, com.google.zxing.BarcodeFormat.QR_CODE, 480, 480)
            android.graphics.Bitmap.createBitmap(480, 480, android.graphics.Bitmap.Config.ARGB_8888).also { bitmap ->
                for (x in 0 until 480) for (y in 0 until 480) bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }.getOrNull()
    }
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberGatedSheetState(), containerColor = Panel, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 0.dp, dragHandle = { SheetDragHandle() }) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Login Anywhere", color = Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)
            Text("Choose a provider. The QR opens only its official sign-in page on another device; complete sign-in there.", color = SheetMuted, fontSize = 14.sp, lineHeight = 20.sp)
            ExposedDropdownMenuBox(expanded = providerMenu, onExpandedChange = { providerMenu = it }) {
                OutlinedTextField(value = selectedProvider, onValueChange = {}, readOnly = true, label = { Text("Provider") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(providerMenu) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                ExposedDropdownMenu(expanded = providerMenu, onDismissRequest = { providerMenu = false }) {
                    ACCOUNT_PROVIDERS.filter { it.loginUrl.isNotBlank() }.forEach { option ->
                        DropdownMenuItem(text = { Text(option.name) }, onClick = { selectedProvider = option.name; providerMenu = false; deviceCode = "" })
                    }
                }
            }
            if (qrBitmap != null) {
                Surface(color = Color.White, shape = RoundedCornerShape(20.dp), modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    androidx.compose.foundation.Image(qrBitmap.asImageBitmap(), contentDescription = "Official ${provider?.name} sign-in link QR",
                        modifier = Modifier.size(208.dp).padding(10.dp))
                }
                Text("This QR contains a public sign-in URL only—no account, session, password, or login token.", color = SheetMuted, fontSize = 12.sp, lineHeight = 18.sp)
            } else Text("No official sign-in URL is configured for this provider.", color = Muted, fontSize = 13.sp)
            OutlinedButton(onClick = { onOpenProvider(selectedProvider) }, enabled = loginUrl.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Filled.OpenInBrowser, null); Spacer(Modifier.width(8.dp)); Text("Open official sign-in")
            }
            OutlinedTextField(value = deviceCode, onValueChange = { deviceCode = it.take(100) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Provider device code (optional)") }, placeholder = { Text("Enter a code shown by the provider") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters), shape = RoundedCornerShape(16.dp))
            OutlinedButton(onClick = { copySensitive(context, deviceCode.trim()); deviceCode = "" }, enabled = deviceCode.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Filled.ContentCopy, null); Spacer(Modifier.width(8.dp)); Text("Copy code for provider page")
            }
            Text("The code stays on this screen until copied or dismissed. Paste it yourself on the provider's official page; Claim One does not validate or redeem device codes.", color = SheetMuted, fontSize = 12.sp, lineHeight = 18.sp)
            TextButton(onClick = onMyCodes, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Filled.VpnKey, null); Spacer(Modifier.width(8.dp)); Text("My Codes")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberGatedSheetState(): SheetState = rememberModalBottomSheetState(
    skipPartiallyExpanded = false,
    confirmValueChange = { value ->
        value != SheetValue.Hidden || AnimationPreferences.enabled(AnimationPreferences.sheetSpringSwipe)
    },
)

@Composable
private fun SheetDragHandle() {
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Color(0xFF5C5C5C)))
    }
}

@Composable private fun ProviderTile(provider: ProviderTemplate, modifier: Modifier = Modifier) {
    val subtitle = when (provider.name) {
        "Steam" -> "Use Steam app authenticator."
        "Custom" -> "Add a trusted provider account."
        "Prime Gaming" -> "Sign in with your Amazon account."
        else -> "Use your official ${provider.name} account."
    }
    Surface(modifier.height(72.dp), color = SurfaceWhite, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF1F1F1F)), contentAlignment = Alignment.Center) {
                Text(provider.mark, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, softWrap = false)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(provider.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp,
                    letterSpacing = (-0.25).sp, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(subtitle, color = SheetMuted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ChevronRight, "Choose ${provider.name}", tint = Muted)
        }
    }
}

@Composable private fun AccountCard(
    account: AccountSummary, onLogin: () -> Unit, onClaim: () -> Unit, onCopyTotp: () -> Unit,
    onEdit: () -> Unit, onDelete: () -> Unit,
) {
    var code by remember(account.id) { mutableStateOf<TotpCode?>(null) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(account.id, account.has_totp) {
        if (account.has_totp) while (true) { code = runCatching { NativeVault.totp(account.id) }.getOrNull(); delay(1000) }
    }
    Surface(color = SurfaceWhite, shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Panel), contentAlignment = Alignment.Center) {
                    Text(providerTemplate(account.account_type)?.mark ?: account.account_type.take(1), color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(account.account_name.ifBlank { account.account_type }, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp,
                        letterSpacing = (-0.25).sp, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("${account.account_type} · ${maskUsername(account.username)}", color = Muted, fontSize = 13.sp, lineHeight = 18.sp,
                        maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(if (account.logged_in) "Logged in · confirmed by you" else "Login not confirmed", color = SheetMuted, fontSize = 12.sp, lineHeight = 16.sp)
                }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(44.dp)) { Icon(Icons.Filled.MoreVert, "Account options", tint = Muted) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Edit account") }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; onEdit() })
                        DropdownMenuItem(text = { Text("Delete account") }, leadingIcon = { Icon(Icons.Filled.DeleteOutline, null) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            if (account.has_totp) {
                Surface(color = Panel, shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("AUTHENTICATION CODE", color = Muted, fontSize = 9.sp, lineHeight = 12.sp, letterSpacing = 1.2.sp,
                                maxLines = 1, softWrap = false)
                            Text(code?.code?.chunked(3)?.joinToString(" ") ?: "··· ···", color = Ink,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 29.sp, lineHeight = 35.sp,
                                maxLines = 1, softWrap = false)
                        }
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(progress = { ((code?.seconds_left ?: 0L).toFloat() / account.totp_period.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxSize(), color = Ink, trackColor = Border, strokeWidth = 3.dp)
                            Text(code?.let { "${it.seconds_left}s" } ?: "—", color = Muted, fontSize = 10.sp, maxLines = 1)
                        }
                        val copySource = remember { MutableInteractionSource() }
                        IconButton(onClick = onCopyTotp, interactionSource = copySource, modifier = Modifier.size(44.dp).pressScaleVisual(copySource)) {
                            Icon(Icons.Filled.ContentCopy, "Copy code", tint = Ink)
                        }
                    }
                }
            } else Surface(color = Panel, shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (account.account_type == "Steam") Icons.Filled.SportsEsports else Icons.Filled.KeyOff, null, tint = Muted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (account.account_type == "Steam") "Use Steam Guard in the Steam app." else "No authenticator key saved.", color = Muted,
                        fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val loginSource = remember { MutableInteractionSource() }
                val claimSource = remember { MutableInteractionSource() }
                Button(onClick = onLogin, interactionSource = loginSource, modifier = Modifier.weight(1f).heightIn(min = 48.dp).pressScaleVisual(loginSource), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Filled.Login, null); Spacer(Modifier.width(6.dp)); Text("Login", maxLines = 1, softWrap = false)
                }
                OutlinedButton(onClick = onClaim, interactionSource = claimSource, modifier = Modifier.weight(1f).heightIn(min = 48.dp).pressScaleVisual(claimSource), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Filled.CardGiftcard, null); Spacer(Modifier.width(6.dp)); Text("Claim free", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private fun maskUsername(value: String): String {
    val emailAt = value.indexOf('@')
    if (emailAt > 0) {
        val local = value.substring(0, emailAt)
        val visible = local.take(1)
        return "$visible${"•".repeat((local.length - 1).coerceIn(3, 8))}${value.substring(emailAt)}"
    }
    if (value.length < 3) return "••••"
    return value.take(1) + "•".repeat((value.length - 1).coerceAtMost(8))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountEditor(
    provider: ProviderTemplate, existing: AccountSummary?, onDismiss: () -> Unit,
    onScanTotp: ((String) -> Unit) -> Unit, onSave: (AccountSecret) -> Unit,
) {
    var accountName by remember(existing?.id, provider.name) { mutableStateOf(existing?.account_name.orEmpty()) }
    var nameEdited by remember(existing?.id, provider.name) { mutableStateOf(existing != null) }
    var totp by remember(existing?.id, provider.name) { mutableStateOf("") }
    var totpError by remember(existing?.id, provider.name) { mutableStateOf(false) }
    var advanced by remember(existing?.id, provider.name) { mutableStateOf(false) }
    var algorithm by remember(existing?.id, provider.name) { mutableStateOf(existing?.totp_algorithm ?: "SHA1") }
    var digits by remember(existing?.id, provider.name) { mutableStateOf((existing?.totp_digits ?: 6).toString()) }
    var period by remember(existing?.id, provider.name) { mutableStateOf((existing?.totp_period ?: 30L).toString()) }
    var algorithmMenu by remember { mutableStateOf(false) }
    val supportsAuthenticator = provider.name != "Steam"
    val suggestedName = existing?.account_name?.takeIf { it.isNotBlank() } ?: provider.name
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberGatedSheetState(), containerColor = Panel, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 0.dp, dragHandle = { SheetDragHandle() }) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (existing == null) "Add ${provider.name}" else "Edit account", color = Ink, fontSize = 24.sp, lineHeight = 30.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text("Update the saved account label or authenticator setup. CLAIM ONE never asks for or stores your provider password.", color = SheetMuted, fontSize = 14.sp, lineHeight = 20.sp)
            OutlinedTextField(value = if (nameEdited) accountName else suggestedName, onValueChange = { accountName = it; nameEdited = true },
                modifier = Modifier.fillMaxWidth(), label = { Text("Account name") }, singleLine = true, shape = RoundedCornerShape(16.dp))
            if (supportsAuthenticator) {
                Text("Authenticator", color = Ink, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { onScanTotp { scanned -> totp = scanned; totpError = !isValidTotpInput(scanned) } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Filled.QrCodeScanner, null); Spacer(Modifier.width(8.dp)); Text("Scan QR code", maxLines = 1, softWrap = false)
                }
                OutlinedTextField(value = totp, onValueChange = { totp = it; totpError = it.isNotBlank() && !isValidTotpInput(it) },
                    modifier = Modifier.fillMaxWidth(), label = { Text(if (existing?.has_totp == true) "Paste setup key (blank keeps current)" else "Paste setup key") },
                    singleLine = true, isError = totpError, shape = RoundedCornerShape(16.dp))
                if (totpError) Text("Check the setup key and try again.", color = ErrorText, fontSize = 13.sp, lineHeight = 18.sp)
                TextButton(onClick = { advanced = !advanced }, modifier = Modifier.heightIn(min = 40.dp)) {
                    Text(if (advanced) "Advanced settings −" else "Advanced settings +", color = Muted)
                }
                if (advanced) {
                    ExposedDropdownMenuBox(expanded = algorithmMenu, onExpandedChange = { algorithmMenu = it }) {
                        OutlinedTextField(value = algorithm, onValueChange = {}, readOnly = true, label = { Text("Algorithm") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(algorithmMenu) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                        ExposedDropdownMenu(expanded = algorithmMenu, onDismissRequest = { algorithmMenu = false }) {
                            listOf("SHA1", "SHA256", "SHA512").forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { algorithm = option; algorithmMenu = false }) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(digits, { digits = it.filter(Char::isDigit) }, modifier = Modifier.weight(1f), label = { Text("Digits") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        OutlinedTextField(period, { period = it.filter(Char::isDigit) }, modifier = Modifier.weight(1f), label = { Text("Period (sec)") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                }
            } else {
                Text("Steam Guard codes stay in the Steam app.", color = SheetMuted, fontSize = 14.sp, lineHeight = 20.sp)
            }
            Button(onClick = {
                val validKey = totp.isBlank() || isValidTotpInput(totp)
                totpError = !validKey
                val parsedDigits = digits.toIntOrNull() ?: 6
                val parsedPeriod = period.toLongOrNull() ?: 30L
                if (!validKey || parsedDigits !in listOf(6, 8) || parsedPeriod !in 15L..120L) return@Button
                onSave(AccountSecret(
                    id = existing?.id ?: UUID.randomUUID().toString(), accountType = provider.name,
                    accountName = (if (nameEdited) accountName else suggestedName).ifBlank { provider.name },
                    username = existing?.username?.ifBlank { provider.name.lowercase() } ?: provider.name.lowercase(),
                    password = "", totpInput = if (supportsAuthenticator) totp else "", totpAlgorithm = algorithm,
                    totpDigits = parsedDigits, totpPeriod = parsedPeriod, notes = existing?.notes.orEmpty(),
                    loggedIn = existing?.logged_in ?: false,
                ))
            }, enabled = !totpError, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(18.dp)) {
                Text(if (existing == null) "Save account" else "Save changes")
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Cancel", color = Muted) }
        }
    }
}

private fun isValidTotpInput(raw: String): Boolean {
    val candidate = if (raw.trim().startsWith("otpauth://", ignoreCase = true)) {
        runCatching { Uri.parse(raw.trim()).getQueryParameter("secret") }.getOrNull().orEmpty()
    } else raw
    val normalized = candidate.filterNot { it.isWhitespace() || it == '-' || it == '=' }.uppercase()
    return normalized.length >= 16 && normalized.all { it in 'A'..'Z' || it in '2'..'7' }
}


@Composable
private fun AuthScreen(accounts: List<AccountSummary>, onCode: (AccountSummary) -> Unit, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(Modifier.fillMaxWidth(), color = Panel, shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("AUTHENTICATOR", color = Muted, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.8.sp)
                    Text("Your codes", color = Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp)
                    Text("Generated locally. Copied codes clear after 30 seconds.", color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
        val totpAccounts = accounts.filter { it.has_totp }
        if (totpAccounts.isEmpty()) item { EmptyCard("No authenticator keys", "Add a TOTP setup key to a supported account. Steam Guard stays external.") }
        items(totpAccounts, key = { it.id }) { account ->
            var code by remember(account.id) { mutableStateOf<TotpCode?>(null) }
            LaunchedEffect(account.id) { while (true) { code = runCatching { NativeVault.totp(account.id) }.getOrNull(); delay(1000) } }
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(Panel), contentAlignment = Alignment.Center) {
                            Text(providerTemplate(account.account_type)?.mark ?: account.account_type.take(1), color = Ink, fontWeight = FontWeight.SemiBold)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(account.account_name.ifBlank { account.account_type }, color = Ink, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(account.account_type, color = Muted, fontSize = 12.sp, lineHeight = 16.sp,
                                maxLines = 1, softWrap = false)
                        }
                        IconButton(onClick = { onOpen(account.account_type) }, modifier = Modifier.size(44.dp)) { Icon(Icons.Filled.OpenInNew, null, tint = Muted) }
                    }
                    Surface(color = Panel, shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                        Column(Modifier.fillMaxWidth().padding(start = 14.dp, top = 12.dp, end = 8.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(code?.code?.chunked(3)?.joinToString(" ") ?: "··· ···", fontSize = 31.sp, lineHeight = 37.sp,
                                    fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f),
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, maxLines = 1, softWrap = false)
                                val copySource = remember { MutableInteractionSource() }
                                IconButton(onClick = { onCode(account) }, interactionSource = copySource, modifier = Modifier.size(44.dp).pressScaleVisual(copySource)) { Icon(Icons.Filled.ContentCopy, "Copy code", tint = Ink) }
                            }
                            LinearProgressIndicator(progress = { (((code?.seconds_left ?: 0L).toFloat()) / account.totp_period.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(), color = Ink, trackColor = Border)
                        }
                    }
                }
            }
        }
        item { Text("Google & Meta setup", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        item { SetupGuideCard("Google 2-Step Verification", "Open Google's official security settings, choose 2-Step Verification, then add an authenticator app. Add the setup key here only after Google displays it.", onClick = { onOpen("Google") }) }
        item { SetupGuideCard("Meta Accounts Center", "Open Accounts Center → Password and security → Two-factor authentication. Complete setup on Facebook or Instagram's official page.", onClick = { onOpen("Facebook") }) }
    }
}

@Composable private fun SetupGuideCard(title: String, body: String, onClick: () -> Unit) {
    Surface(color = SurfaceWhite, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(title, color = Ink, fontWeight = FontWeight.Bold); Spacer(Modifier.height(4.dp)); Text(body, color = Muted, fontSize = 12.sp, lineHeight = 18.sp) }; Icon(Icons.Filled.OpenInNew, null, tint = Blue) }
    }
}

@Composable
private fun DevicesScreen(onScan: ((String) -> Unit) -> Unit, onApprove: (String) -> Unit,
                          onCreateQr: () -> DevicePairing.Request, devices: List<DevicePairing.Device>, onRevoke: (String) -> Unit, onExport: () -> Unit) {
    var request by remember { mutableStateOf<DevicePairing.Request?>(null) }
    var scanned by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(Modifier.fillMaxWidth(), color = Panel, shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("CONNECTED DEVICES", color = Muted, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.8.sp)
                    Text("Secure transfer", color = Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp)
                    Text("Approve a device, then transfer only an encrypted vault backup.", color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Column(Modifier.padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Device pairing", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp)
                            Text("Requests expire after five minutes", color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                        Surface(color = SurfaceWhite, shape = CircleShape, border = androidx.compose.foundation.BorderStroke(1.dp, Border), modifier = Modifier.size(44.dp)) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Security, null, tint = Ink, modifier = Modifier.size(20.dp)) }
                        }
                    }
                    Text("The QR does not contain account secrets.", color = SheetMuted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onScan { scanned = it } }, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Filled.QrCodeScanner, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Scan", maxLines = 1, softWrap = false) }
                        OutlinedButton(onClick = { request = onCreateQr() }, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Filled.QrCode2, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Pair device", maxLines = 1, softWrap = false, fontSize = 12.sp) }
                    }
                }
            }
        }
        if (request != null) item { PairingQrCard(request!!, onDismiss = { request = null }) }
        if (scanned != null) item {
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Pairing request scanned", color = Ink, fontWeight = FontWeight.Bold)
                    Text("Approve only if you initiated this on the other device. You'll still need to share an encrypted backup file.", color = Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { scanned = null }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) { Text("Reject", maxLines = 1, softWrap = false) }
                        Button(onClick = { onApprove(scanned!!); scanned = null }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) { Text("Approve", maxLines = 1, softWrap = false) }
                    }
                }
            }
        }
        item { Text("Paired devices", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        if (devices.isEmpty()) item { EmptyCard("No paired devices", "Your approved devices will be listed here.") }
        items(devices, key = { it.id }) { device ->
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(18.dp)) {
                Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PhoneAndroid, null, tint = Blue)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(device.name, color = Ink, fontWeight = FontWeight.SemiBold); Text("Paired ${java.text.DateFormat.getDateInstance().format(java.util.Date(device.pairedAt))}", color = Muted, fontSize = 11.sp) }
                    TextButton(onClick = { onRevoke(device.id) }) { Text("Revoke", color = Muted) }
                }
            }
        }
        item {
            SetupGuideCard("Passkeys for Google & Meta", "Passkeys are managed by each provider and this device's OS. Claim One never creates or stores provider passkey credentials.", onClick = {})
        }
        item { Text("Pairing is a local approval record in this release. Encrypted export/import is the transfer channel; optional encrypted relay sync is a future design.", color = Muted, fontSize = 11.sp) }
    }
}

@Composable private fun PairingQrCard(request: DevicePairing.Request, onDismiss: () -> Unit) {
    val bitmap = remember(request.code) {
        runCatching {
            val matrix = com.google.zxing.MultiFormatWriter().encode(request.qrText(), com.google.zxing.BarcodeFormat.QR_CODE, 640, 640)
            val bitmap = android.graphics.Bitmap.createBitmap(640, 640, android.graphics.Bitmap.Config.ARGB_8888)
            for (x in 0 until 640) for (y in 0 until 640) bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            bitmap
        }.getOrNull()
    }
    Surface(color = SurfaceWhite, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Scan within five minutes", color = Ink, fontWeight = FontWeight.Bold)
            bitmap?.let { image -> androidx.compose.foundation.Image(image.asImageBitmap(), null, modifier = Modifier.size(220.dp).padding(10.dp)) }
            Text("${((request.expiresAt - System.currentTimeMillis()).coerceAtLeast(0) / 60_000)} min remaining", color = Muted, fontSize = 12.sp)
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    }
}

@Composable
private fun MoreScreen(store: FreeDataStore, claimedItems: List<Giveaway>, hapticsEnabled: Boolean, protectionEnabled: Boolean, onHapticsChanged: (Boolean) -> Unit, onBackupImported: () -> Unit, onProtectionToggle: (Boolean) -> Unit, onLanguageChanged: (Boolean) -> Unit, onMessage: (String) -> Unit, onNavigate: (String) -> Unit, onBackup: () -> Unit, onDevices: () -> Unit, onLock: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabledTypes by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var notificationPlatforms by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var wishlist by remember { mutableStateOf<Set<String>>(emptySet()) }
    var newKeyword by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("English") }
    var backupText by remember { mutableStateOf<String?>(null) }
    var requestExportPassword by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<String?>(null) }
    var recoveryCode by remember { mutableStateOf<String?>(null) }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && backupText != null) runCatching { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(backupText!!) } }
            .onSuccess { scope.launch { store.setLastBackup(Instant.now().toString()) }; onMessage("Encrypted backup exported") }
            .onFailure { onMessage("Backup export failed: ${it.message}") }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Could not read backup") }
                .onSuccess { raw -> pendingImport = raw }
                .onFailure { onMessage("Backup import failed: ${it.message}") }
        }
    }
    LaunchedEffect(Unit) {
        wishlist = store.wishlist()
        enabledTypes = FreeDataStore.NOTIFICATION_TYPES.associateWith { store.notificationTypeEnabled(it) }
        notificationPlatforms = FreeDataStore.ALERT_PLATFORMS.associateWith { store.notificationPlatformEnabled(it) }
        language = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).getString("language", "English") ?: "English"
    }
    val totalValue = claimedItems.sumOf { it.worthValue() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 3.dp, 18.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionIntro("Profile", "Your gamer hub settings, connected devices, and account protection.") }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("GAMER CARD", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 2.sp); Text("${claimedItems.size} claimed · ${'$'}${"%.2f".format(totalValue)} saved", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1, softWrap = false) }
                    Icon(Icons.Filled.EmojiEvents, null, tint = Mint, modifier = Modifier.size(28.dp))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onNavigate("Home") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) { Text("Home", maxLines = 1, softWrap = false) }
                OutlinedButton(onClick = { onNavigate("Library") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) { Text("Library", maxLines = 1, softWrap = false) }
                OutlinedButton(onClick = onDevices, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) { Text("Devices", maxLines = 1, softWrap = false) }
            }
        }
        item {
            Button(onClick = { onNavigate("Settings") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Filled.Settings, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Settings", maxLines = 1, softWrap = false)
            }
        }
        if (protectionEnabled) item { OutlinedButton(onClick = onLock, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Icon(Icons.Filled.Lock, null); Text("Lock vault now") } }
        item { Text("Quiet hours: 00:00–08:00 local time. Ending-soon alerts under 6 hours can break through.", color = Muted, fontSize = 11.sp) }
    }
    if (requestExportPassword) {
        PasswordDialog("Set export password", "Choose at least 12 characters. You will need this password to import the backup; it is not saved in the app.",
            fieldLabel = "Export password", minLength = 12,
            onDismiss = { requestExportPassword = false }, onConfirm = { password ->
                requestExportPassword = false
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { NativeVault.exportEncryptedBackup(password) } }
                        .onSuccess { backupText = it; createBackup.launch("claimone-backup.json") }
                        .onFailure { onMessage(it.message ?: "Could not export encrypted backup") }
                }
            })
    }
    if (pendingImport != null) {
        PasswordDialog("Unlock backup", "Enter the export or recovery password used when this encrypted backup was created.",
            onDismiss = { pendingImport = null }, onConfirm = { password ->
                val backup = pendingImport
                if (backup != null) {
                    pendingImport = null
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { NativeVault.importEncryptedBackup(backup, password) } }
                            .onSuccess {
                                val deviceKey = UUID.randomUUID().toString() + UUID.randomUUID().toString()
                                runCatching { withContext(Dispatchers.IO) { NativeVault.setUnlockPassword(deviceKey) } }
                                    .onSuccess {
                                        context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).edit()
                                            .putString("device_vault_key", deviceKey).putBoolean("vault_lock_enabled", false)
                                            .putBoolean("protection_prompt_seen", true).apply()
                                        if (protectionEnabled) BiometricVault.disable(context)
                                        onBackupImported()
                                        store.setLastBackup(Instant.now().toString())
                                        onMessage("Backup imported. App lock is off for the restored vault; you can enable it again in Profile.")
                                    }
                                    .onFailure {
                                        onBackupImported()
                                        onMessage("Backup imported, but app unlock could not be reset. Keep this session open and use the backup password if asked to unlock.")
                                    }
                            }
                            .onFailure { onMessage(it.message ?: "Backup password is incorrect") }
                    }
                }
            })
    }
    recoveryCode?.let { code ->
        AlertDialog(onDismissRequest = { recoveryCode = null }, title = { Text("Save your recovery code") },
            text = { Column { Text("This code unlocks the separate recovery export. Save it offline; Claim One cannot recover it.", color = Muted, fontSize = 13.sp); Spacer(Modifier.height(12.dp)); Text(code.chunked(4).joinToString(" "), color = Blue, fontWeight = FontWeight.Bold, fontSize = 20.sp) } },
            confirmButton = { Button(onClick = { recoveryCode = null }) { Text("I saved it") } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(store: FreeDataStore, hapticsEnabled: Boolean, protectionEnabled: Boolean, language: String,
                           onHapticsChanged: (Boolean) -> Unit, onProtectionToggle: (Boolean) -> Unit,
                           onLanguageChanged: (Boolean) -> Unit, onMessage: (String) -> Unit, onNavigate: (String) -> Unit,
                           onBackupImported: () -> Unit, onLock: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabledTypes by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var notificationPlatforms by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var wishlist by remember { mutableStateOf<Set<String>>(emptySet()) }
    var newKeyword by remember { mutableStateOf("") }
    var currentLanguage by remember { mutableStateOf(language) }
    var backupText by remember { mutableStateOf<String?>(null) }
    var requestExportPassword by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<String?>(null) }
    var recoveryCode by remember { mutableStateOf<String?>(null) }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && backupText != null) runCatching { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(backupText!!) } }
            .onSuccess { scope.launch { store.setLastBackup(Instant.now().toString()) }; onMessage("Encrypted backup exported") }
            .onFailure { onMessage("Backup export failed: ${it.message}") }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Could not read backup") }
                .onSuccess { raw -> pendingImport = raw }
                .onFailure { onMessage("Backup import failed: ${it.message}") }
        }
    }
    LaunchedEffect(Unit) {
        wishlist = store.wishlist()
        enabledTypes = FreeDataStore.NOTIFICATION_TYPES.associateWith { store.notificationTypeEnabled(it) }
        notificationPlatforms = FreeDataStore.ALERT_PLATFORMS.associateWith { store.notificationPlatformEnabled(it) }
        currentLanguage = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).getString("language", "English") ?: "English"
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { SectionIntro("Settings", "Manage your vault, notifications, and app preferences.") }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(Panel), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Settings, null, tint = Ink, modifier = Modifier.size(22.dp))
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("App lock", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp)
                            Text(if (protectionEnabled) "System credential / biometric required" else "Optional · currently off", color = Muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        Switch(checked = protectionEnabled, onCheckedChange = onProtectionToggle)
                    }
                    if (!protectionEnabled && context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).getBoolean("protection_skipped", false)) {
                        Text("PROTECTION OFF", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(start = 56.dp))
                    }
                }
            }
        }
        item { Text("Smart notifications", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp)) }
        item { Text("Every 3 hours · pulse when a high-value drop appears.", color = Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(bottom = 8.dp)) }
        items(FreeDataStore.NOTIFICATION_TYPES) { type ->
            PreferenceSwitch(title = notificationLabel(type), subtitle = notificationDescription(type), checked = enabledTypes[type] ?: true) { enabled ->
                enabledTypes = enabledTypes + (type to enabled); scope.launch { store.setNotificationType(type, enabled) }
            }
        }
        item { Text("Platform alert filters", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp)) }
        items(notificationPlatforms.toList()) { (name, isEnabled) ->
            PreferenceSwitch(name.replaceFirstChar { it.uppercase() }, "Get alerts for $name drops", isEnabled) { enabled ->
                notificationPlatforms = notificationPlatforms + (name to enabled); scope.launch { store.setNotificationPlatform(name, enabled) }
            }
        }
        item { Text("Wishlist", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp)) }
        item { Text("Get notified when your saved keywords match a free drop.", color = Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(bottom = 8.dp)) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(newKeyword, { newKeyword = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("Game or keyword") })
                IconButton(onClick = { val word = newKeyword.trim(); if (word.isNotEmpty()) { scope.launch { store.addWishlist(word); wishlist = store.wishlist() }; newKeyword = "" } }) { Icon(Icons.Filled.Add, "Add wishlist keyword", tint = Blue) }
            }
        }
        items(wishlist.toList()) { word -> AssistChip(onClick = { scope.launch { store.removeWishlist(word); wishlist = store.wishlist() } }, label = { Text("$word  ×") }) }
        item { Text("Backup & recovery", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp)) }
        item { Text("Encrypted vault backups stay on your device. No plaintext cloud sync.", color = Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(bottom = 8.dp)) }
        item {
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Encrypted backup", color = Ink, fontWeight = FontWeight.Bold)
                    Text("Each export uses a separate password you choose. It is not stored by Claim One; keep it separately.", color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { requestExportPassword = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) { Text("Export", maxLines = 1, softWrap = false) }
                        OutlinedButton(onClick = { openBackup.launch(arrayOf("application/json", "text/*")) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) { Text("Import file", maxLines = 1, softWrap = false) }
                    }
                    TextButton(onClick = {
                        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
                        val random = java.security.SecureRandom()
                        val code = (1..24).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { NativeVault.createRecoveryBackup(code) } }
                                .onSuccess { backupText = it; recoveryCode = code; createBackup.launch("claimone-recovery-backup.json") }
                                .onFailure { onMessage(it.message ?: "Unlock the vault before creating a recovery export") }
                        }
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Create encrypted recovery export") }
                }
            }
        }
        item { Text("Animation", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp)) }
        item { PreferenceSwitch("Micro-animations", "Master switch for animated interface effects", AnimationPreferences.master) { v -> AnimationPreferences.master = v; AnimationPreferences.save(context, "anim_master", v) } }
        item { PreferenceSwitch("Spring press effect", "Soft scale response when pressing cards", AnimationPreferences.springPress) { v -> AnimationPreferences.springPress = v; AnimationPreferences.save(context, "anim_spring_press", v) } }
        item { PreferenceSwitch("Sheet spring + swipe to dismiss", "Allow sheet drag gestures and spring-style motion", AnimationPreferences.sheetSpringSwipe) { v -> AnimationPreferences.sheetSpringSwipe = v; AnimationPreferences.save(context, "anim_sheet_spring_swipe", v) } }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Top toast style", color = Ink, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("dynamic" to "Dynamic Island", "simple" to "Simple", "off" to "Off").forEach { (value, label) ->
                        FilterChip(selected = AnimationPreferences.toastStyle == value, onClick = { AnimationPreferences.toastStyle = value; AnimationPreferences.save(context, "anim_toast_style", value) }, label = { Text(label) })
                    }
                }
            }
        }
        item { PreferenceSwitch("Pull-to-refresh elastic", "Enable the native pull-to-refresh interaction", AnimationPreferences.pullElastic) { v -> AnimationPreferences.pullElastic = v; AnimationPreferences.save(context, "anim_pull_elastic", v) } }
        item { PreferenceSwitch("Skeleton shimmer", "Animate loading placeholders and image shimmer", AnimationPreferences.shimmer) { v -> AnimationPreferences.shimmer = v; AnimationPreferences.save(context, "anim_shimmer", v) } }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Animation speed", color = Ink, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("slow" to "Slow", "normal" to "Normal", "fast" to "Fast").forEach { (value, label) ->
                        FilterChip(selected = AnimationPreferences.speed == value, onClick = { AnimationPreferences.speed = value; AnimationPreferences.save(context, "anim_speed", value) }, label = { Text(label) })
                    }
                }
            }
        }
        item { Text("App", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp)) }
        item {
            PreferenceSwitch("Bangla interface", "Switch app language between English and Bangla", currentLanguage == "Bangla") { enabled ->
                currentLanguage = if (enabled) "Bangla" else "English"
                onLanguageChanged(enabled)
                context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).edit().putString("language", currentLanguage).apply()
                onMessage(if (enabled) "বাংলা ভাষা চালু হয়েছে" else "English is enabled")
            }
        }
        item { PreferenceSwitch("Haptic feedback", "Gentle feedback on key actions", hapticsEnabled) { enabled ->
            onHapticsChanged(enabled); scope.launch { store.setHapticsEnabled(enabled) }
        } }
        item { Text("Add the Claim One widget from your Android launcher's widget picker to see cached drops.", color = Muted, fontSize = 11.sp) }
        item {
            Button(onClick = onLock, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Filled.Lock, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Lock vault now", maxLines = 1, softWrap = false)
            }
        }
    }
    if (requestExportPassword) {
        PasswordDialog("Set export password", "Choose at least 12 characters. You will need this password to import the backup; it is not saved in the app.",
            fieldLabel = "Export password", minLength = 12,
            onDismiss = { requestExportPassword = false }, onConfirm = { password ->
                requestExportPassword = false
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { NativeVault.exportEncryptedBackup(password) } }
                        .onSuccess { backupText = it; createBackup.launch("claimone-backup.json") }
                        .onFailure { onMessage(it.message ?: "Could not export encrypted backup") }
                }
            })
    }
    if (pendingImport != null) {
        PasswordDialog("Unlock backup", "Enter the export or recovery password used when this encrypted backup was created.",
            fieldLabel = "Backup password", minLength = 1,
            onDismiss = { pendingImport = null }, onConfirm = { password ->
                val backup = pendingImport
                if (backup != null) {
                    pendingImport = null
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { NativeVault.importEncryptedBackup(backup, password) } }
                            .onSuccess {
                                val deviceKey = UUID.randomUUID().toString() + UUID.randomUUID().toString()
                                runCatching { withContext(Dispatchers.IO) { NativeVault.setUnlockPassword(deviceKey) } }
                                    .onSuccess {
                                        context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).edit()
                                            .putString("device_vault_key", deviceKey).putBoolean("vault_lock_enabled", false)
                                            .putBoolean("protection_prompt_seen", true).apply()
                                        if (protectionEnabled) BiometricVault.disable(context)
                                        onBackupImported()
                                        store.setLastBackup(Instant.now().toString())
                                        onMessage("Backup imported. App lock is off for the restored vault; you can enable it again in Settings.")
                                    }
                                    .onFailure {
                                        onBackupImported()
                                        onMessage("Backup imported, but app unlock could not be reset. Keep this session open and use the backup password if asked to unlock.")
                                    }
                            }
                            .onFailure { onMessage(it.message ?: "Backup password is incorrect") }
                    }
                }
            })
    }
    recoveryCode?.let { code ->
        AlertDialog(onDismissRequest = { recoveryCode = null }, title = { Text("Save your recovery code") },
            text = { Column { Text("This code unlocks the separate recovery export. Save it offline; Claim One cannot recover it.", color = Muted, fontSize = 13.sp); Spacer(Modifier.height(12.dp)); Text(code.chunked(4).joinToString(" "), color = Blue, fontWeight = FontWeight.Bold, fontSize = 20.sp) } },
            confirmButton = { Button(onClick = { recoveryCode = null }) { Text("I saved it") } })
    }
}

@Composable private fun PreferenceSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val bounce = remember { Animatable(1f) }
    var firstToggleRun by remember { mutableStateOf(true) }
    LaunchedEffect(checked) {
        if (firstToggleRun) { firstToggleRun = false; return@LaunchedEffect }
        if (AnimationPreferences.master) {
            bounce.animateTo(1.08f, springSpec(700f, 0.6f))
            bounce.animateTo(1f, springSpec(420f, 0.58f))
        }
    }
    Surface(color = SurfaceWhite, shape = RoundedCornerShape(17.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp); Text(subtitle, color = Muted, fontSize = 11.sp) }
            Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.graphicsLayer(scaleX = bounce.value, scaleY = bounce.value))
        }
    }
}

@Composable private fun SectionIntro(title: String, subtitle: String) {
    Column(Modifier.padding(bottom = 4.dp)) { Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 22.sp); Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 18.sp) }
}

@Composable
private fun AnimatedNumber(value: Int, color: Color = Ink, fontSize: TextUnit = 16.sp, lineHeight: TextUnit = 22.sp) {
    val animatedValue by animateFloatAsState(
        targetValue = value.toFloat(),
        animationSpec = if (AnimationPreferences.master) springSpec(300f, 0.9f) else snap(),
        label = "animated-number-$value"
    )
    Text("${animatedValue.roundToInt()}", color = color, fontSize = fontSize, lineHeight = lineHeight,
        fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp)
}

@Composable
private fun PasswordDialog(title: String, body: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit,
                           fieldLabel: String = "Password", minLength: Int = 1) {
    var password by remember(title) { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column { Text(body, color = Muted, fontSize = 13.sp); Spacer(Modifier.height(12.dp)); OutlinedTextField(password, { password = it }, label = { Text(fieldLabel) },
            singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)) }
    }, confirmButton = { Button(onClick = { onConfirm(password) }, enabled = password.length >= minLength) { Text("Continue") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

private fun notificationLabel(key: String) = when (key) {
    "new_big_free" -> "New big free"
    "ending_soon" -> "Ending soon · unclaimed"
    "wishlist_free" -> "Wishlist free"
    "weekly_digest" -> "Weekly digest"
    else -> "Backup reminder"
}
private fun notificationDescription(key: String) = when (key) {
    "new_big_free" -> "High-value new game and loot drops"
    "ending_soon" -> "Unclaimed offers close to expiry"
    "wishlist_free" -> "Your saved game keywords match a free drop"
    "weekly_digest" -> "A weekly summary of active offers"
    else -> "Reminder to create an encrypted backup"
}

private fun openOfficial(context: Context, type: String) {
    val url = providerTemplate(type)?.accountUrl ?: OFFICIAL_SECURITY_URLS[type] ?: return
    runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(url)) }
        .onFailure { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
}

@Suppress("DEPRECATION")
private fun haptic(context: Context) {
    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
    if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE)) else vibrator.vibrate(12)
}
