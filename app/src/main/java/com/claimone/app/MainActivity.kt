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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.core.view.WindowCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.lifecycleScope
import com.claimone.app.data.PROVIDERS
import com.claimone.app.data.ProviderTemplate
import com.claimone.app.data.providerTemplate
import com.claimone.app.data.FreeDataStore
import com.claimone.app.data.Giveaway
import com.claimone.app.data.OFFICIAL_SECURITY_URLS
import com.claimone.app.data.claimUrl
import com.claimone.app.data.matchesPlatform
import com.claimone.app.data.worthValue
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
private val Muted = Color(0xFFA3A3A3)
private val Dim = Color(0xFF737373)
private val Canvas = Color(0xFF000000)
private val Blue = Color(0xFFFFFFFF)
private val Mint = Color(0xFFA3A3A3)
private val SurfaceWhite = Color(0xFF111111)
private val Panel = Color(0xFF0A0A0A)
private val Border = Color(0xFF262626)
private val ErrorText = Color(0xFFFCA5A5)
private val ClaimOneTypography = Typography(
    displayLarge = androidx.compose.ui.text.TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
    headlineLarge = androidx.compose.ui.text.TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
    titleLarge = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
    bodyLarge = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, lineHeight = 22.sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
    labelLarge = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
    bodySmall = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 15.sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
)

class MainActivity : FragmentActivity() {
    var resumeVersion by mutableIntStateOf(0)
        private set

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
        setContent { ClaimOneApp(intent?.data, resumeVersion) }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClaimOneApp(incomingUri: Uri?, resumeVersion: Int) {
    val context = LocalContext.current
    val activity = context as FragmentActivity
    val store = remember { FreeDataStore(context) }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(runCatching { NativeVault.status() }.getOrElse { VaultStatus(false, false) }) }
    var page by remember { mutableStateOf("Free") }
    var items by remember { mutableStateOf<List<Giveaway>>(emptyList()) }
    var claimed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var claimedLibrary by remember { mutableStateOf<List<Giveaway>>(emptyList()) }
    var saved by remember { mutableStateOf<Set<String>>(emptySet()) }
    var accounts by remember { mutableStateOf<List<AccountSummary>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("All") }
    var sort by remember { mutableStateOf("Featured") }
    var offline by remember { mutableStateOf(false) }
    var cacheUpdatedAt by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var selectedClaim by remember { mutableStateOf<Giveaway?>(null) }
    var selectedDetail by remember { mutableStateOf<Giveaway?>(null) }
    var offerKind by remember { mutableStateOf("All") }
    var preferredClaimAccountId by remember { mutableStateOf<String?>(null) }
    var pendingProviderLogin by remember { mutableStateOf<String?>(null) }
    var providerLoginStartedAt by remember { mutableIntStateOf(-1) }
    var providerReturned by remember { mutableStateOf<String?>(null) }
    var pendingClaim by remember { mutableStateOf<Giveaway?>(null) }
    var claimStartedAtResume by remember { mutableIntStateOf(-1) }
    var confirmClaimOnReturn by remember { mutableStateOf(false) }
    var claimSuccess by remember { mutableStateOf<Giveaway?>(null) }
    var claimFailure by remember { mutableStateOf<String?>(null) }
    var retryClaim by remember { mutableStateOf<Giveaway?>(null) }
    var showUniversalSearch by remember { mutableStateOf(false) }
    var onboardingDone by remember { mutableStateOf(false) }
    var firstLaunch by remember { mutableStateOf(false) }
    var isBangla by remember { mutableStateOf(false) }
    var hapticsEnabled by remember { mutableStateOf(true) }
    var currentDeepLink by remember { mutableStateOf(incomingUri?.lastPathSegment) }
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current

    suspend fun refresh() {
        busy = true
        val result = store.giveaways()
        items = result.first
        offline = result.second
        claimed = store.claimed()
        claimedLibrary = store.claimedLibrary()
        saved = store.saved()
        cacheUpdatedAt = store.cachedAt()
        if (BuildConfig.DEBUG) android.util.Log.d("ClaimOneSources", "Feed source counts ${items.groupingBy { it.source }.eachCount()} · total ${items.size}")
        busy = false
        if (result.first.isEmpty() && result.second) message = "Offer fetch failed and no valid cached offers are available. Tap Refresh to retry."
    }
    suspend fun refreshAccounts() {
        status = runCatching { NativeVault.status() }.getOrDefault(VaultStatus(false, false))
        accounts = if (status.unlocked) runCatching { NativeVault.accounts() }.getOrDefault(emptyList()) else emptyList()
    }

    LaunchedEffect(Unit) {
        onboardingDone = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).getBoolean("onboarding_done", false)
        isBangla = context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).getString("language", "English") == "Bangla"
        hapticsEnabled = store.hapticsEnabled()
        firstLaunch = !onboardingDone
        refresh()
        refreshAccounts()
    }
    LaunchedEffect(status.unlocked) {
        while (status.unlocked) {
            delay(1_000)
            if (NativeVault.autoLockExpired()) { status = NativeVault.status(); accounts = emptyList() }
        }
    }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); message = null } }
    LaunchedEffect(currentDeepLink, items) {
        val id = currentDeepLink?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (items.isEmpty()) return@LaunchedEffect
        items.firstOrNull { it.id == id }?.let { selectedClaim = it }
        currentDeepLink = null
    }
    LaunchedEffect(resumeVersion, pendingClaim) {
        if (pendingClaim != null && claimStartedAtResume >= 0 && resumeVersion > claimStartedAtResume) confirmClaimOnReturn = true
    }
    LaunchedEffect(resumeVersion, pendingProviderLogin, providerLoginStartedAt) {
        val provider = pendingProviderLogin
        if (provider != null && providerLoginStartedAt >= 0 && resumeVersion > providerLoginStartedAt) {
            providerReturned = provider
            pendingProviderLogin = null
        }
    }

    fun launchProviderLogin(provider: ProviderTemplate) {
        pendingProviderLogin = provider.name
        providerLoginStartedAt = resumeVersion
        runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(activity, Uri.parse(provider.loginUrl)) }
            .onFailure { pendingProviderLogin = null; message = "Could not open ${provider.name} sign-in: ${it.message ?: "browser unavailable"}" }
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Color.White, onPrimary = Color.Black, secondary = Muted, onSecondary = Color.Black,
        background = Canvas, onBackground = Color.White, surface = SurfaceWhite, onSurface = Color.White, surfaceVariant = Panel,
        onSurfaceVariant = Muted, outline = Border, error = ErrorText, onError = Color.Black), typography = ClaimOneTypography) {
        if (firstLaunch) {
            OnboardingScreen(onContinue = {
                context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).edit().putBoolean("onboarding_done", true).apply()
                firstLaunch = false
            })
            return@MaterialTheme
        }
        if (!status.unlocked) {
            VaultGate(
                configured = status.configured,
                onUnlock = { password ->
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { NativeVault.unlock(password) } }
                            .onSuccess { status = it; refreshAccounts(); message = "Vault unlocked" }
                            .onFailure { message = it.message ?: "Could not unlock vault" }
                    }
                },
                onCreate = { password ->
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { NativeVault.create(password) } }
                            .onSuccess { status = it; refreshAccounts(); message = "Encrypted vault created" }
                            .onFailure { message = it.message ?: "Could not create vault" }
                    }
                },
                onBiometric = {
                    BiometricVault.prompt(activity, { password ->
                        scope.launch { runCatching { withContext(Dispatchers.IO) { NativeVault.unlock(password) } }.onSuccess { status = it; refreshAccounts() }.onFailure { message = it.message } }
                    }, { message = it })
                },
                biometricAvailable = BiometricVault.isConfigured(context),
                message = message,
            )
            return@MaterialTheme
        }

        Scaffold(
            containerColor = Canvas,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                FloatingPillNav(current = page, bangla = isBangla, onSelect = { page = it })
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
                TopHeader(page, offline, busy, isBangla, onRefresh = { scope.launch { refresh() } }, onSearch = { showUniversalSearch = true }, onMore = { page = "More" }, onLock = {
                    NativeVault.lock(); status = NativeVault.status(); accounts = emptyList()
                })
                AnimatedContent(targetState = page, label = "tab") { target ->
                    when (target) {
                        "Free" -> FreeScreen(
                            items = items, claimed = claimed, saved = saved, bangla = isBangla, search = search,
                            selectedPlatform = platform, sort = sort, offerKind = offerKind, offline = offline, cacheUpdatedAt = cacheUpdatedAt, busy = busy,
                            onSearch = { search = it }, onPlatform = { platform = it }, onSort = { sort = it }, onOfferKind = { offerKind = it },
                            onDetail = { selectedDetail = it }, onCopyCode = { copyText(context, it); message = "Public coupon code copied" },
                            onClaim = { selectedClaim = it },
                            onRetry = { scope.launch { refresh() } },
                            onToggleClaimed = { item -> scope.launch {
                                if (item.id in claimed) store.unmarkClaimed(item.id) else store.markClaimed(item)
                                claimed = store.claimed(); claimedLibrary = store.claimedLibrary()
                            } },
                            onToggleSaved = { item -> scope.launch { store.toggleSaved(item.id); saved = store.saved() } },
                            onBuzz = { if (hapticsEnabled) haptic(context) },
                        )
                        "Accounts" -> AccountsScreen(
                            accounts = accounts,
                            returnedProvider = providerReturned,
                            onProviderReturnedConsumed = { providerReturned = null },
                            onProviderLogin = ::launchProviderLogin,
                            onCreate = { account -> scope.launch {
                                runCatching { NativeVault.saveAccount(account) }.onSuccess { refreshAccounts(); message = "${account.accountType} account saved securely" }
                                    .onFailure { message = it.message ?: "Account could not be saved" }
                            } },
                            onDelete = { account -> scope.launch { runCatching { NativeVault.deleteAccount(account.id) }.onSuccess { refreshAccounts() }.onFailure { message = it.message } } },
                            onOpen = { openOfficial(context, it) },
                            onClaimFree = { account -> preferredClaimAccountId = account.id; page = "Free"; message = "Choose an offer to claim with ${account.account_type}" },
                            onCopyTotp = { account -> copyTotp(context, account, clipboard) { message = it } },
                            onScanTotp = { callback ->
                                PairingScanRelay.onScanned = callback
                                IntentIntegrator(activity).setPrompt("Scan the provider's authenticator setup QR")
                                    .setBeepEnabled(false).setOrientationLocked(false).initiateScan()
                            },
                            onEnableBiometric = { password -> BiometricVault.enable(activity, password) { result ->
                                result.onSuccess { message = "Biometric unlock enabled on this device" }.onFailure { message = it.message }
                            } },
                        )
                        "Auth" -> AuthScreen(accounts, onCode = { account ->
                            runCatching { NativeVault.totp(account.id) }.onSuccess { code ->
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(code.code))
                                message = "Authentication code copied"
                                Handler(Looper.getMainLooper()).postDelayed({
                                    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    if (manager.primaryClip?.getItemAt(0)?.text?.toString() == code.code) manager.setPrimaryClip(ClipData.newPlainText("", ""))
                                }, 30_000)
                            }.onFailure { message = it.message ?: "No authenticator code available" }
                        }, onOpen = { openOfficial(context, it) })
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
                            onExport = { page = "More" },
                        )
                        else -> MoreScreen(store, claimedLibrary, hapticsEnabled, onHapticsChanged = { hapticsEnabled = it }, onLanguageChanged = { isBangla = it }, onMessage = { message = it }, onBackup = { page = "More" }, onLock = {
                            NativeVault.lock(); status = NativeVault.status(); accounts = emptyList()
                        })
                    }
                }
            }
        }

    if (selectedClaim != null) {
        ClaimDialog(selectedClaim!!, accounts, preferredClaimAccountId, onDismiss = { selectedClaim = null; preferredClaimAccountId = null }, onOpen = { item, account ->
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
                    CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(activity, Uri.parse(url))
                }.onFailure {
                    pendingClaim = null
                    claimFailure = "Could not open the official claim page: ${it.message ?: "browser unavailable"}"
                }
            }
            selectedClaim = null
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
    if (showUniversalSearch) UniversalSearchDialog(items, accounts, onDismiss = { showUniversalSearch = false },
        onGiveaway = { item -> showUniversalSearch = false; page = "Free"; selectedDetail = item },
        onAccount = { account -> showUniversalSearch = false; page = "Accounts"; openOfficial(context, account.account_type) })
    }
}

@Composable
private fun UniversalSearchDialog(giveaways: List<Giveaway>, accounts: List<AccountSummary>, onDismiss: () -> Unit,
                                  onGiveaway: (Giveaway) -> Unit, onAccount: (AccountSummary) -> Unit) {
    var query by remember { mutableStateOf("") }
    val matchingGiveaways = remember(query, giveaways) { giveaways.filter { query.isNotBlank() && (it.title.contains(query, true) || it.platforms.contains(query, true) || it.description.contains(query, true)) }.take(12) }
    val matchingAccounts = remember(query, accounts) { accounts.filter { query.isNotBlank() && (it.account_type.contains(query, true) || it.username.contains(query, true)) }.take(8) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Search Claim One") }, text = {
        Column {
            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Games, platforms, accounts") })
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                if (matchingGiveaways.isNotEmpty()) item { Text("FREE DROPS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
                items(matchingGiveaways, key = { "search-${it.id}" }) { item ->
                    Row(Modifier.fillMaxWidth().clickable { onGiveaway(item) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CardGiftcard, null, tint = Blue); Column(Modifier.padding(start = 10.dp)) { Text(item.title, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1); Text(item.platforms, color = Muted, fontSize = 11.sp) }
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
private fun VaultGate(configured: Boolean, onUnlock: (String) -> Unit, onCreate: (String) -> Unit, onBiometric: () -> Unit, biometricAvailable: Boolean, message: String?) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    Surface(Modifier.fillMaxSize(), color = Canvas) {
        Column(Modifier.fillMaxSize().padding(26.dp), verticalArrangement = Arrangement.Center) {
            Text(if (configured) "Welcome back" else "Create your vault", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.height(8.dp))
            Text(if (configured) "Your account secrets are encrypted on this device." else "Choose a strong master password. Claim One cannot recover it.", color = Muted)
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(password, { password = it }, label = { Text("Master password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            if (!configured) {
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(confirm, { confirm = it }, label = { Text("Confirm password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            }
            if (message != null) Text(message, color = ErrorText, modifier = Modifier.padding(top = 12.dp))
            Spacer(Modifier.height(18.dp))
            Button(onClick = { if (!configured && password != confirm) return@Button else if (password.length >= 12 || configured) { if (configured) onUnlock(password) else onCreate(password) } }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
                Text(if (configured) "Unlock vault" else "Create encrypted vault")
            }
            if (biometricAvailable) TextButton(onClick = onBiometric, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Filled.Fingerprint, null); Spacer(Modifier.width(8.dp)); Text("Unlock with biometrics") }
            if (!configured && password.isNotEmpty() && password.length < 12) Text("Use at least 12 characters.", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun TopHeader(page: String, offline: Boolean, busy: Boolean, bangla: Boolean, onRefresh: () -> Unit, onSearch: () -> Unit, onMore: () -> Unit, onLock: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Canvas).padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("CLAIM ONE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            Text(if (bangla) mapOf("Free" to "ফ্রি", "Accounts" to "অ্যাকাউন্ট", "Auth" to "অথেন্টিকেটর", "Devices" to "ডিভাইস", "More" to "আরও")[page] ?: page else page, color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        if (offline) AssistChip(onClick = {}, label = { Text("Offline") }, leadingIcon = { Icon(Icons.Filled.CloudOff, null) })
        if (page == "Free") IconButton(onClick = onRefresh, enabled = !busy) { Icon(Icons.Filled.Refresh, "Refresh drops", tint = Blue) }
        IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, "Search Claim One", tint = Blue) }
        IconButton(onClick = onMore) { Icon(Icons.Filled.MoreHoriz, "More settings", tint = Muted) }
        IconButton(onClick = onLock) { Icon(Icons.Filled.Lock, "Lock vault", tint = Muted) }
    }
}

@Composable
private fun FloatingPillNav(current: String, bangla: Boolean, onSelect: (String) -> Unit) {
    val tabs = listOf("Free" to Icons.Filled.CardGiftcard, "Accounts" to Icons.Filled.AccountCircle, "Auth" to Icons.Filled.VpnKey, "Devices" to Icons.Filled.Devices)
    Box(Modifier.fillMaxWidth().background(Canvas).padding(horizontal = 22.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
        Surface(color = Panel, shape = RoundedCornerShape(28.dp)) {
            Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                tabs.forEach { (name, icon) ->
                    val selected = current == name
                    val width by animateFloatAsState(if (selected) 1.24f else 1f, label = "nav-pill")
                    Row(Modifier.weight(width).clip(CircleShape).background(if (selected) Color.White else Color.Transparent)
                        .clickable { onSelect(name) }.padding(horizontal = if (selected) 14.dp else 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Icon(icon, null, tint = if (selected) Color.Black else Muted, modifier = Modifier.size(19.dp))
                        if (selected) { Spacer(Modifier.width(7.dp)); Text(if (bangla) mapOf("Free" to "ফ্রি", "Accounts" to "অ্যাকাউন্ট", "Auth" to "অথ", "Devices" to "ডিভাইস")[name] ?: name else name, color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FreeScreen(
    items: List<Giveaway>, claimed: Set<String>, saved: Set<String>, bangla: Boolean, search: String, selectedPlatform: String,
    sort: String, offerKind: String, offline: Boolean, cacheUpdatedAt: String?, busy: Boolean,
    onSearch: (String) -> Unit, onPlatform: (String) -> Unit, onSort: (String) -> Unit, onOfferKind: (String) -> Unit,
    onDetail: (Giveaway) -> Unit, onCopyCode: (String) -> Unit, onRetry: () -> Unit,
    onClaim: (Giveaway) -> Unit, onToggleClaimed: (Giveaway) -> Unit, onToggleSaved: (Giveaway) -> Unit, onBuzz: () -> Unit,
) {
    var sortMenu by remember { mutableStateOf(false) }
    val kinds = listOf("All", "Ending soon", "Free games", "DLC", "Loot", "Coupons", "Deals", "Free to play")
    val filtered = remember(items, search, selectedPlatform, sort, claimed, offerKind) {
        val matching = items.filter { item -> item.matchesPlatform(selectedPlatform) &&
            (search.isBlank() || item.title.contains(search, true) || item.platforms.contains(search, true) || item.description.contains(search, true)) &&
            item.matchesKind(offerKind)
        }
        when (sort) {
            "Ending soon" -> matching.sortedBy { it.expiryEpochMillis() ?: Long.MAX_VALUE }
            "Value" -> matching.sortedByDescending { it.worthValue() }
            "Newest" -> matching.sortedByDescending { it.published_date }
            "Unclaimed" -> matching.filterNot { it.id in claimed }
            else -> matching
        }
    }
    PullToRefreshBox(isRefreshing = busy, onRefresh = onRetry, modifier = Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = Panel, border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Column(Modifier.padding(16.dp)) {
                    Text("CLAIM ONE  ·  ${items.size} OFFERS", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(if (bangla) "দারুণ সব অফার,\nএকদম ফ্রি।" else "Find your next\nfree favorite.", color = Color.White, fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(value = search, onValueChange = onSearch, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text(if (bangla) "ফ্রি অফার খুঁজুন" else "Search offers") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.Black, focusedContainerColor = Color.Black,
                            unfocusedBorderColor = Border, focusedBorderColor = Color.White, unfocusedTextColor = Color.White, focusedTextColor = Color.White,
                            unfocusedPlaceholderColor = Muted, focusedPlaceholderColor = Muted, cursorColor = Color.White))
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Browse", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
                Box {
                    TextButton(onClick = { sortMenu = true }) { Icon(Icons.Filled.Sort, null); Text(sort) }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        listOf("Featured", "Ending soon", "Value", "Newest", "Unclaimed").forEach { value ->
                            DropdownMenuItem(text = { Text(value) }, onClick = { onSort(value); sortMenu = false })
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                kinds.forEach { value -> FilterChip(selected = offerKind == value, onClick = { onOfferKind(value); onBuzz() }, label = { Text(value) }, shape = RoundedCornerShape(50)) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FreeDataStore.PLATFORM_FILTERS.forEach { value -> FilterChip(selected = selectedPlatform == value,
                    onClick = { onPlatform(value); onBuzz() }, label = { Text(value) }, shape = RoundedCornerShape(50)) }
            }
            if (offline) Text("Offline · last valid cache ${cacheUpdatedAt ?: "time unknown"}", color = Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 8.dp))
        }
        if (busy && items.isEmpty()) items(4) { SkeletonCard() }
        else if (filtered.isEmpty()) item {
            EmptyCard(if (offline) "No saved offers" else if (offerKind == "Coupons") "No public coupon codes right now" else "No matching offers",
                if (offline) "Connect once to download offers. The last valid cache is preserved." else "Try another platform or category. Pull down or tap refresh to check again.", onRetry)
        } else items(filtered, key = { it.id }) { offer ->
            GiveawayCard(offer, offer.id in claimed, offer.id in saved, onOpen = { onDetail(offer) }, onClaim = { onClaim(offer); onBuzz() },
                onSave = { onToggleSaved(offer) }, onClaimed = { onToggleClaimed(offer) }, onCopyCode = { onCopyCode(offer.code) })
        }
    }
    }
}

@Composable private fun SkeletonCard() {
    Surface(shape = RoundedCornerShape(18.dp), color = SurfaceWhite, border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.padding(16.dp)) {
            Box(Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF111111)))
            Spacer(Modifier.height(12.dp)); Box(Modifier.fillMaxWidth(.7f).height(18.dp).clip(CircleShape).background(Color(0xFF1A1A1A)))
            Spacer(Modifier.height(9.dp)); Box(Modifier.fillMaxWidth(.42f).height(14.dp).clip(CircleShape).background(Color(0xFF1A1A1A)))
        }
    }
}

@Composable private fun GiveawayCard(
    item: Giveaway, claimed: Boolean, saved: Boolean, onOpen: () -> Unit, onClaim: () -> Unit,
    onSave: () -> Unit, onClaimed: () -> Unit, onCopyCode: () -> Unit,
) {
    Surface(shape = RoundedCornerShape(18.dp), color = SurfaceWhite, border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(12.dp)) {
            CoverImage(item, Modifier.fillMaxWidth().height(184.dp).clip(RoundedCornerShape(12.dp)))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(item.title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp)
                    Text(item.platforms.ifBlank { "Platform not listed" }, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
                }
                IconButton(onClick = onSave) { Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, "Save offer", tint = if (saved) Color.White else Muted) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                OfferTag(item.displayType())
                OfferTag(item.source.ifBlank { "Public source" })
                Spacer(Modifier.weight(1f))
                Text(item.currentPriceLabel(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                item.previousPriceLabel().takeIf { it.isNotBlank() && item.currentPriceLabel() != "FREE" }?.let { Text("· was $it", color = Muted, fontSize = 12.sp) }
                if (item.currentPriceLabel() == "FREE" && item.worth.isNotBlank() && item.worth != "N/A" && item.worth != "Free") Text("· ${item.worth}", color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(item.description.ifBlank { "Public offer details are available on the store page." }, color = Muted, fontSize = 15.sp, lineHeight = 22.sp)
            Spacer(Modifier.height(8.dp))
            Text(item.expiryLabel(), color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
            if (item.code.isNotBlank()) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.code, color = Color.White, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = onCopyCode, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.ContentCopy, null); Text("Copy code") }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (claimed) Text("CLAIMED", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                else TextButton(onClick = onClaimed, modifier = Modifier.heightIn(min = 48.dp)) { Text("Mark claimed") }
                Spacer(Modifier.weight(1f))
                Button(onClick = onClaim, modifier = Modifier.heightIn(min = 52.dp), shape = RoundedCornerShape(12.dp)) { Text("Claim") }
            }
        }
    }
}

@Composable private fun OfferTag(text: String) {
    Surface(color = Panel, shape = RoundedCornerShape(50), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Text(text, color = Muted, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp), maxLines = 1)
    }
}

@Composable private fun CoverImage(item: Giveaway, modifier: Modifier = Modifier) {
    val source = item.image.takeIf { it.startsWith("https://", true) } ?: item.thumbnail.takeIf { it.startsWith("https://", true) }
    var retry by remember(source) { mutableIntStateOf(0) }
    val context = LocalContext.current
    val painter = rememberAsyncImagePainter(
        model = ImageRequest.Builder(context).data(source).memoryCacheKey("${source.orEmpty()}-$retry")
            .diskCacheKey(source).crossfade(true).build(),
    )
    LaunchedEffect(painter.state, source) {
        if (painter.state is AsyncImagePainter.State.Error && BuildConfig.DEBUG) {
            android.util.Log.w("Claim OneImages", "Cover failed (${item.source}): ${item.id} ${source.orEmpty()}")
        }
    }
    Box(modifier.background(Panel), contentAlignment = Alignment.Center) {
        if (source != null && painter.state is AsyncImagePainter.State.Success) {
            androidx.compose.foundation.Image(painter, contentDescription = item.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.title.split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifBlank { "FV" },
                    color = Muted, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Text(if (source == null) "Image unavailable" else "Loading cover", color = Dim, fontSize = 11.sp)
            }
            if (painter.state is AsyncImagePainter.State.Error) {
                IconButton(onClick = { retry++ }, modifier = Modifier.align(Alignment.TopEnd)) { Icon(Icons.Filled.Refresh, "Retry image", tint = Color.White) }
            }
        }
    }
}

private fun Giveaway.matchesKind(kind: String): Boolean = when (kind) {
    "Ending soon" -> expiryEpochMillis()?.let { it > System.currentTimeMillis() && it - System.currentTimeMillis() <= 48 * 60 * 60 * 1000L } ?: false
    "Free games" -> displayType() == "Game" && (deal_price.isBlank() || deal_price.replace("$", "").toDoubleOrNull() == 0.0)
    "DLC" -> type.contains("dlc", true)
    "Loot" -> type.contains("loot", true)
    "Coupons" -> type.contains("coupon", true) || code.isNotBlank()
    "Deals" -> discount_percent >= 90
    "Free to play" -> source.contains("FreeToGame", true) || type.contains("free to play", true)
    else -> true
}

private fun Giveaway.displayType(): String = when {
    code.isNotBlank() || type.contains("coupon", true) -> "Coupon"
    type.contains("dlc", true) -> "DLC"
    type.contains("loot", true) -> "Loot"
    source.contains("FreeToGame", true) || type.contains("free to play", true) -> "Free to play"
    discount_percent >= 90 && worthValue() > 0.0 -> "Deal · $discount_percent% off"
    else -> type.ifBlank { "Game" }
}

private fun Giveaway.currentPriceLabel(): String {
    val price = deal_price.trim()
    if (price.isBlank() || price.removePrefix("$").toDoubleOrNull() == 0.0) return "FREE"
    return price
}

private fun Giveaway.previousPriceLabel(): String = normal_price.ifBlank { worth.takeIf { it.isNotBlank() && it != "N/A" }.orEmpty() }

private fun Giveaway.expiryEpochMillis(): Long? {
    val value = end_date.trim()
    if (value.isBlank() || value.equals("N/A", true) || value.equals("never", true)) return null
    return runCatching { java.time.LocalDateTime.parse(value.replace(' ', 'T')).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        .recoverCatching { java.time.Instant.parse(value).toEpochMilli() }.getOrNull()
}

private fun Giveaway.expiryLabel(): String {
    val expiry = expiryEpochMillis() ?: return "No expiry published"
    val remaining = expiry - System.currentTimeMillis()
    if (remaining <= 0) return "Expired"
    val hours = remaining / 3_600_000
    return if (hours >= 24) "Ends in ${hours / 24}d ${hours % 24}h" else "Ends in ${hours}h ${(remaining / 60_000) % 60}m"
}


@Composable private fun OfferDetailDialog(
    item: Giveaway, onDismiss: () -> Unit, onClaim: () -> Unit, onSave: () -> Unit, onShare: () -> Unit, onCopyCode: () -> Unit,
) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(item.title, fontWeight = FontWeight.SemiBold) }, text = {
        Column(Modifier.heightIn(max = 570.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CoverImage(item, Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(12.dp)))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OfferTag(item.displayType()); OfferTag(item.platforms.ifBlank { "Platform not listed" }) }
            Text("${item.worth.takeIf { it.isNotBlank() && it != "N/A" } ?: "FREE"}  ·  FREE", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(item.expiryLabel(), color = Muted, fontSize = 12.sp)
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
    }, confirmButton = { Button(onClick = onClaim, modifier = Modifier.heightIn(min = 52.dp)) { Text("Claim") } }, dismissButton = {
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

@Composable private fun EmptyCard(title: String, body: String, onRetry: (() -> Unit)? = null) {
    Surface(color = SurfaceWhite, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.SearchOff, null, tint = Muted, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp)
            Text(body, color = Muted, fontSize = 15.sp, lineHeight = 22.sp)
            if (onRetry != null) { Spacer(Modifier.height(8.dp)); OutlinedButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.Refresh, null); Text("Retry") } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClaimDialog(item: Giveaway, accounts: List<AccountSummary>, preferredAccountId: String?, onDismiss: () -> Unit, onOpen: (Giveaway, AccountSummary?) -> Unit) {
    var chosen by remember(item.id, preferredAccountId) { mutableStateOf(accounts.firstOrNull { it.id == preferredAccountId }) }
    var expanded by remember { mutableStateOf(false) }
    val matching = accounts.filter { account -> item.platforms.contains(account.account_type, true) ||
        (item.platforms.contains("PC", true) && account.account_type in listOf("Steam", "Epic", "GOG", "Ubisoft", "EA")) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Ready to claim?") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(item.title, fontWeight = FontWeight.SemiBold)
            Text("Claim One will open the provider's page in your system browser. Sign in there if needed; the browser may keep your official session.", color = Muted, fontSize = 13.sp)
            if (matching.isNotEmpty()) {
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(value = chosen?.let { "${it.account_type} · ${it.username}" } ?: "Choose linked account", onValueChange = {}, readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        matching.forEach { account -> DropdownMenuItem(text = { Text("${account.account_type} · ${account.username}") }, onClick = { chosen = account; expanded = false }) }
                    }
                }
                Text("If an authenticator is configured, its code is copied and cleared after 30 seconds.", color = Muted, fontSize = 11.sp)
            } else Text("No matching linked account. You can still open the official claim page.", color = Muted, fontSize = 12.sp)
            Surface(color = Panel, shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Text("At checkout, continue only if the total is ${'$'}0.00 / FREE. Stop if any amount is shown. CAPTCHA or expired session? Complete sign-in manually in the official browser.",
                    color = Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
            }
            Text("Claim One cannot read or submit the checkout page. You confirm the result after returning.", color = Muted, fontSize = 11.sp)
        } }, confirmButton = { Button(onClick = { onOpen(item, chosen) }) { Text("Claim · open official page") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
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
    Surface(color = Panel, shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).clip(CircleShape).background(SurfaceWhite), contentAlignment = Alignment.Center) { Text("$score", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 19.sp) }
            Column(Modifier.weight(1f).padding(start = 13.dp)) {
                Text("Vault health", color = Ink, fontWeight = FontWeight.Bold)
                Text(if (accounts.isEmpty()) "Add accounts, authenticator keys, and recovery codes to improve coverage." else "${accounts.count { it.has_totp }} with TOTP · ${accounts.count { it.backup_code_count > 0 }} with recovery codes", color = Muted, fontSize = 11.sp)
            }
            Icon(Icons.Filled.Shield, null, tint = Blue)
        }
    }
}

@Composable
private fun AccountsScreen(
    accounts: List<AccountSummary>, returnedProvider: String?, onProviderReturnedConsumed: () -> Unit,
    onProviderLogin: (ProviderTemplate) -> Unit, onCreate: (AccountSecret) -> Unit, onDelete: (AccountSummary) -> Unit,
    onOpen: (String) -> Unit, onClaimFree: (AccountSummary) -> Unit, onCopyTotp: (AccountSummary) -> Unit,
    onScanTotp: ((String) -> Unit) -> Unit, onEnableBiometric: (String) -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }
    var showBiometric by remember { mutableStateOf(false) }
    var providerSearch by remember { mutableStateOf("") }
    var editAccount by remember { mutableStateOf<AccountSummary?>(null) }
    var editorProvider by remember { mutableStateOf<ProviderTemplate?>(null) }
    LaunchedEffect(returnedProvider) {
        returnedProvider?.let { providerTemplate(it)?.let { provider -> editorProvider = provider }; onProviderReturnedConsumed() }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { VaultHealthCard(accounts) }
        item {
            SectionIntro("Accounts", "Choose a provider. Sign in on its official page, then save the account label and status here.")
            Button(onClick = { providerSearch = ""; showAdd = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("Add account")
            }
            OutlinedButton(onClick = { showBiometric = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Filled.Fingerprint, null); Spacer(Modifier.width(8.dp)); Text("Enable biometric unlock")
            }
        }
        if (accounts.isEmpty()) item { EmptyCard("No accounts yet", "Your providers will appear here after you return from official sign-in and save an account label.") }
        items(accounts, key = { it.id }) { account ->
            AccountCard(account, onOpen = { onOpen(account.account_type) }, onClaim = { onClaimFree(account) },
                onCopyTotp = { onCopyTotp(account) }, onEdit = { editAccount = account; editorProvider = providerTemplate(account.account_type) },
                onDelete = { onDelete(account) })
        }
    }
    if (showAdd) {
        val filteredProviders = PROVIDERS.filter { it.name.contains(providerSearch, true) }
        AlertDialog(onDismissRequest = { showAdd = false }, title = { Text("Add an account") }, text = {
            Column {
                Text("Select a provider. Sign-in opens in a system Custom Tab; Claim One never receives the password.", color = Muted, fontSize = 15.sp, lineHeight = 22.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(providerSearch, { providerSearch = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Search providers") }, leadingIcon = { Icon(Icons.Filled.Search, null) })
                LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filteredProviders, key = { it.name }) { provider ->
                        ProviderTile(provider, Modifier.fillMaxWidth().clickable { showAdd = false; onProviderLogin(provider) })
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { showAdd = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } })
    }
    val provider = editorProvider
    if (provider != null) {
        AccountEditor(provider, editAccount, onDismiss = { editorProvider = null; editAccount = null }, onScanTotp = onScanTotp, onSave = {
            onCreate(it); editorProvider = null; editAccount = null
        })
    }
    if (showBiometric) PasswordDialog("Enable biometric unlock", "Enter your master password once to bind it to this device's biometric key.", onDismiss = { showBiometric = false }, onConfirm = { onEnableBiometric(it); showBiometric = false })
}

@Composable private fun ProviderTile(provider: ProviderTemplate, modifier: Modifier = Modifier) {
    Surface(modifier, color = SurfaceWhite, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(Panel), contentAlignment = Alignment.Center) {
                Text(provider.mark, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(provider.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp)
                Text(if (provider.supportsTotp) "Authenticator supported" else "Authenticator stays in provider app", color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Icon(Icons.Filled.OpenInNew, "Open official sign-in", tint = Muted)
        }
    }
}

@Composable private fun AccountCard(
    account: AccountSummary, onOpen: () -> Unit, onClaim: () -> Unit, onCopyTotp: () -> Unit,
    onEdit: () -> Unit, onDelete: () -> Unit,
) {
    var code by remember(account.id) { mutableStateOf<TotpCode?>(null) }
    LaunchedEffect(account.id, account.has_totp) {
        if (account.has_totp) while (true) { code = runCatching { NativeVault.totp(account.id) }.getOrNull(); delay(1000) }
    }
    Surface(color = SurfaceWhite, shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Panel), contentAlignment = Alignment.Center) {
                    Text(providerTemplate(account.account_type)?.mark ?: account.account_type.take(1), color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(account.account_type, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp)
                    Text(account.username, color = Muted, fontSize = 15.sp, lineHeight = 22.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (account.logged_in) Color.White else Dim))
                        Text(if (account.logged_in) "Logged in · confirmed by you" else "Not yet · confirmed by you", color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                }
            }
            if (account.notes.isNotBlank()) Text(account.notes, color = Muted, fontSize = 15.sp, lineHeight = 22.sp)
            if (account.has_totp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(code?.code?.chunked(3)?.joinToString(" ") ?: "··· ···", color = Color.White,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 26.sp, lineHeight = 32.sp)
                        Text("Code refreshes in ${code?.seconds_left ?: "—"}s", color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                    OutlinedButton(onClick = onCopyTotp, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.ContentCopy, null); Text("Copy") }
                }
            } else Text(if (account.account_type == "Steam") "Steam Guard codes stay in Steam." else "No authenticator key saved", color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.OpenInNew, null); Text("Open account") }
                TextButton(onClick = onClaim, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.CardGiftcard, null); Text("Claim free") }
                TextButton(onClick = onEdit, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.Edit, null); Text("Edit") }
                TextButton(onClick = onDelete, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.DeleteOutline, null); Text("Delete") }
            }
        }
    }
}

@Composable
private fun AccountEditor(
    provider: ProviderTemplate, existing: AccountSummary?, onDismiss: () -> Unit,
    onScanTotp: ((String) -> Unit) -> Unit, onSave: (AccountSecret) -> Unit,
) {
    var username by remember(existing?.id, provider.name) { mutableStateOf(existing?.username.orEmpty()) }
    var totp by remember(existing?.id, provider.name) { mutableStateOf("") }
    var backup by remember(existing?.id, provider.name) { mutableStateOf("") }
    var notes by remember(existing?.id, provider.name) { mutableStateOf(existing?.notes.orEmpty()) }
    var passkey by remember(existing?.id, provider.name) { mutableStateOf(existing?.passkey_enabled ?: false) }
    var loggedIn by remember(existing?.id, provider.name) { mutableStateOf(existing?.logged_in ?: false) }
    var clearTotp by remember { mutableStateOf(false) }
    var clearCodes by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (existing == null) "Save ${provider.name}" else "Edit ${provider.name}") }, text = {
        Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ProviderTile(provider)
            Text("Sign-in happened on the provider's official page. Choose the status you want to record; Claim One cannot verify the browser session.", color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = loggedIn, onClick = { loggedIn = true }, label = { Text("Logged in") })
                FilterChip(selected = !loggedIn, onClick = { loggedIn = false }, label = { Text("Not yet") })
            }
            OutlinedTextField(username, { username = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Account label (username/email)") }, singleLine = true)
            if (provider.supportsTotp) {
                OutlinedTextField(totp, { totp = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (existing?.has_totp == true) "New TOTP key/URI (blank keeps current)" else "TOTP key or otpauth:// URI") }, singleLine = true)
                TextButton(onClick = { onScanTotp { scanned -> totp = scanned } }, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Filled.QrCodeScanner, null); Text("Scan authenticator QR") }
                if (existing?.has_totp == true) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(clearTotp, { clearTotp = it }); Text("Remove saved authenticator key", color = Muted, fontSize = 12.sp)
                }
            } else Text("${provider.name} manages authenticator codes in its official app; Claim One does not store those codes.", color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
            OutlinedTextField(backup, { backup = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if ((existing?.backup_code_count ?: 0) > 0) "New recovery codes (blank keeps current)" else "Recovery codes (one per line)") }, minLines = 2)
            if ((existing?.backup_code_count ?: 0) > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(clearCodes, { clearCodes = it }); Text("Remove saved recovery codes", color = Muted, fontSize = 12.sp)
            }
            OutlinedTextField(notes, { notes = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Private notes") }, minLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Passkey enabled", Modifier.weight(1f), color = Color.White); Switch(passkey, { passkey = it }) }
        }
    }, confirmButton = {
        Button(onClick = { onSave(AccountSecret(id = existing?.id ?: UUID.randomUUID().toString(), accountType = provider.name,
            username = username.trim(), totpInput = totp, backupCodes = backup, passkeyEnabled = passkey, notes = notes,
            loggedIn = loggedIn, clearTotp = clearTotp, clearBackupCodes = clearCodes)) }, enabled = username.isNotBlank(), modifier = Modifier.heightIn(min = 52.dp)) { Text("Save account") }
    }, dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } })
}


@Composable
private fun AuthScreen(accounts: List<AccountSummary>, onCode: (AccountSummary) -> Unit, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 3.dp, 18.dp, 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionIntro("Authenticator", "Time-based codes are generated in the Rust core. Copy clears automatically after 30 seconds.") }
        val totpAccounts = accounts.filter { it.has_totp }
        if (totpAccounts.isEmpty()) item { EmptyCard("No authenticator keys", "Add a TOTP setup key to a supported account. Steam Guard stays external.") }
        items(totpAccounts, key = { it.id }) { account ->
            var code by remember(account.id) { mutableStateOf<TotpCode?>(null) }
            LaunchedEffect(account.id) { while (true) { code = runCatching { NativeVault.totp(account.id) }.getOrNull(); delay(1000) } }
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(account.account_type, color = Ink, fontWeight = FontWeight.Bold); Text(account.username, color = Muted, fontSize = 12.sp) }
                        IconButton(onClick = { onOpen(account.account_type) }) { Icon(Icons.Filled.OpenInNew, null, tint = Muted) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(code?.code?.chunked(3)?.joinToString(" ") ?: "··· ···", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Blue, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onCode(account) }) { Icon(Icons.Filled.ContentCopy, "Copy code", tint = Blue) }
                    }
                    LinearProgressIndicator(progress = { (code?.seconds_left ?: 0L) / 30f }, modifier = Modifier.fillMaxWidth(), color = Mint)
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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 3.dp, 18.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionIntro("Your devices", "Pair with a one-time QR, approve on an unlocked phone, then transfer only an encrypted vault backup.") }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Column(Modifier.padding(18.dp)) {
                    Text("Secure pairing", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Pairing requests expire after five minutes. The QR does not contain account secrets.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onScan { scanned = it } }, shape = RoundedCornerShape(14.dp)) { Icon(Icons.Filled.QrCodeScanner, null); Text("Scan request") }
                        OutlinedButton(onClick = { request = onCreateQr() }, shape = RoundedCornerShape(14.dp)) { Icon(Icons.Filled.QrCode2, null); Text("Pair this device") }
                    }
                }
            }
        }
        if (request != null) item { PairingQrCard(request!!, onDismiss = { request = null }) }
        if (scanned != null) item {
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Pairing request scanned", color = Ink, fontWeight = FontWeight.Bold)
                    Text("Approve only if you initiated this on the other device. You'll still need to share an encrypted backup file.", color = Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onApprove(scanned!!); scanned = null }) { Text("Approve") }
                        TextButton(onClick = { scanned = null }) { Text("Reject") }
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
private fun MoreScreen(store: FreeDataStore, claimedItems: List<Giveaway>, hapticsEnabled: Boolean, onHapticsChanged: (Boolean) -> Unit, onLanguageChanged: (Boolean) -> Unit, onMessage: (String) -> Unit, onBackup: () -> Unit, onLock: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabledTypes by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var notificationPlatforms by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var wishlist by remember { mutableStateOf<Set<String>>(emptySet()) }
    var newKeyword by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("English") }
    var backupText by remember { mutableStateOf<String?>(null) }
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
        item { SectionIntro("More", "Tune alerts, build your wishlist, protect backups, and change app preferences.") }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("CLAIMED LIBRARY", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp); Text("${claimedItems.size} claimed · ${'$'}${"%.2f".format(totalValue)} saved", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
                    Icon(Icons.Filled.EmojiEvents, null, tint = Mint, modifier = Modifier.size(28.dp))
                }
            }
        }
        items(claimedItems.take(12), key = { "claimed-${it.id}" }) { item ->
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(15.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = Mint)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) { Text(item.title, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1); Text("${item.platforms} · ${item.worth}", color = Muted, fontSize = 11.sp) }
                }
            }
        }
        item { Text("Smart notifications · every 3 hours", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        items(FreeDataStore.NOTIFICATION_TYPES) { type ->
            PreferenceSwitch(title = notificationLabel(type), subtitle = notificationDescription(type), checked = enabledTypes[type] ?: true) { enabled ->
                enabledTypes = enabledTypes + (type to enabled); scope.launch { store.setNotificationType(type, enabled) }
            }
        }
        item { Text("Notify me about these platforms", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp)) }
        items(notificationPlatforms.toList()) { (name, isEnabled) ->
            PreferenceSwitch(name.replaceFirstChar { it.uppercase() }, "Platform alert filter", isEnabled) { enabled ->
                notificationPlatforms = notificationPlatforms + (name to enabled); scope.launch { store.setNotificationPlatform(name, enabled) }
            }
        }
        item { Text("Wishlist", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp)) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(newKeyword, { newKeyword = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("Game or keyword") })
                IconButton(onClick = { val word = newKeyword.trim(); if (word.isNotEmpty()) { scope.launch { store.addWishlist(word); wishlist = store.wishlist() }; newKeyword = "" } }) { Icon(Icons.Filled.Add, "Add wishlist keyword", tint = Blue) }
            }
        }
        items(wishlist.toList()) { word -> AssistChip(onClick = { scope.launch { store.removeWishlist(word); wishlist = store.wishlist() } }, label = { Text("$word  ×") }) }
        item { Text("More free sources", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp)) }
        item {
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Cloud-prepared offers", color = Ink, fontWeight = FontWeight.Bold)
                    Text("GamerPower and Epic Games Store are normalized in GitHub Actions. Additional public HTTPS RSS feeds (Fab assets, Play Store free apps, free courses/software) are configured in data/public_sources.json and included in the public cache. No login or vault data is sent to CI.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
        }
        item { Text("Backup & recovery", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp)) }
        item {
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Encrypted backup", color = Ink, fontWeight = FontWeight.Bold)
                    Text("Export is encrypted with your vault password. Keep the password separately; Claim One has no plaintext cloud sync.", color = Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { runCatching { NativeVault.exportEncryptedBackup() }.onSuccess { backupText = it; createBackup.launch("claimone-backup.json") }.onFailure { onMessage(it.message ?: "Vault is locked") } }) { Text("Export") }
                        OutlinedButton(onClick = { openBackup.launch(arrayOf("application/json", "text/*")) }) { Text("Import file") }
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
                    }) { Text("Create encrypted recovery export") }
                }
            }
        }
        item { Text("App", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp)) }
        item {
            PreferenceSwitch("Bangla interface", "Switch app language between English and Bangla", language == "Bangla") { enabled ->
                language = if (enabled) "Bangla" else "English"
                onLanguageChanged(enabled)
                context.getSharedPreferences("claimone_app", Context.MODE_PRIVATE).edit().putString("language", language).apply()
                onMessage(if (enabled) "বাংলা ভাষা চালু হয়েছে" else "English is enabled")
            }
        }
        item { PreferenceSwitch("Haptic feedback", "Gentle feedback on key actions", hapticsEnabled) { enabled ->
            onHapticsChanged(enabled); scope.launch { store.setHapticsEnabled(enabled) }
        } }
        item { Text("Add the Claim One widget from your Android launcher's widget picker to see cached drops.", color = Muted, fontSize = 11.sp) }
        item { OutlinedButton(onClick = onLock, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Filled.Lock, null); Text("Lock vault now") } }
        item { Text("Quiet hours: 00:00–08:00 local time. Ending-soon alerts under 6 hours can break through.", color = Muted, fontSize = 11.sp) }
    }
    if (pendingImport != null) {
        PasswordDialog("Unlock backup", "Enter the master or recovery password used when this encrypted backup was created.",
            onDismiss = { pendingImport = null }, onConfirm = { password ->
                val backup = pendingImport
                if (backup != null) {
                    pendingImport = null
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { NativeVault.importEncryptedBackup(backup, password) } }
                            .onSuccess { store.setLastBackup(Instant.now().toString()); onMessage("Encrypted backup imported and vault unlocked") }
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
    Surface(color = SurfaceWhite, shape = RoundedCornerShape(17.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp); Text(subtitle, color = Muted, fontSize = 11.sp) }
            Switch(checked, onChange)
        }
    }
}

@Composable private fun SectionIntro(title: String, subtitle: String) {
    Column(Modifier.padding(bottom = 4.dp)) { Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 22.sp); Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 18.sp) }
}

@Composable
private fun PasswordDialog(title: String, body: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column { Text(body, color = Muted, fontSize = 13.sp); Spacer(Modifier.height(12.dp)); OutlinedTextField(password, { password = it }, label = { Text("Master password") }, visualTransformation = PasswordVisualTransformation()) }
    }, confirmButton = { Button(onClick = { onConfirm(password) }, enabled = password.isNotBlank()) { Text("Continue") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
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
