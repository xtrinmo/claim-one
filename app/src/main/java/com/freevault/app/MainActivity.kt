package com.freevault.app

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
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
import androidx.lifecycle.lifecycleScope
import com.freevault.app.data.ACCOUNT_TEMPLATES
import com.freevault.app.data.FreeDataStore
import com.freevault.app.data.Giveaway
import com.freevault.app.data.OFFICIAL_SECURITY_URLS
import com.freevault.app.data.claimUrl
import com.freevault.app.data.matchesPlatform
import com.freevault.app.data.worthValue
import com.freevault.app.notifications.SmartDropWorker
import com.freevault.app.security.AccountSecret
import com.freevault.app.security.AccountSummary
import com.freevault.app.security.BiometricVault
import com.freevault.app.security.DevicePairing
import com.freevault.app.security.NativeVault
import com.freevault.app.security.TotpCode
import com.freevault.app.security.VaultStatus
import com.google.zxing.integration.android.IntentIntegrator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID

private val Ink = Color(0xFF111827)
private val Muted = Color(0xFF788398)
private val Canvas = Color(0xFFF5F7FB)
private val Blue = Color(0xFF5C6CFF)
private val Mint = Color(0xFF27C99A)
private val SurfaceWhite = Color.White

class MainActivity : FragmentActivity() {
    var resumeVersion by mutableIntStateOf(0)
        private set

    override fun onResume() {
        super.onResume()
        resumeVersion++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { NativeVault.initialize(this) }
        SmartDropWorker.schedule(this)
        setContent { FreeVaultApp(intent?.data, resumeVersion) }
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
private fun FreeVaultApp(incomingUri: Uri?, resumeVersion: Int) {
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
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var selectedClaim by remember { mutableStateOf<Giveaway?>(null) }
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
        busy = false
        if (result.first.isEmpty() && result.second) message = "No connection yet. Cached offers will appear here."
    }
    suspend fun refreshAccounts() {
        status = runCatching { NativeVault.status() }.getOrDefault(VaultStatus(false, false))
        accounts = if (status.unlocked) runCatching { NativeVault.accounts() }.getOrDefault(emptyList()) else emptyList()
    }

    LaunchedEffect(Unit) {
        onboardingDone = context.getSharedPreferences("freevault_app", Context.MODE_PRIVATE).getBoolean("onboarding_done", false)
        isBangla = context.getSharedPreferences("freevault_app", Context.MODE_PRIVATE).getString("language", "English") == "Bangla"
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

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Blue, secondary = Mint, background = Canvas, surface = SurfaceWhite)) {
        if (firstLaunch) {
            OnboardingScreen(onContinue = {
                context.getSharedPreferences("freevault_app", Context.MODE_PRIVATE).edit().putBoolean("onboarding_done", true).apply()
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
                            selectedPlatform = platform, sort = sort, offline = offline, busy = busy,
                            onSearch = { search = it }, onPlatform = { platform = it }, onSort = { sort = it },
                            onClaim = { selectedClaim = it },
                            onToggleClaimed = { item -> scope.launch {
                                if (item.id in claimed) store.unmarkClaimed(item.id) else store.markClaimed(item)
                                claimed = store.claimed(); claimedLibrary = store.claimedLibrary()
                            } },
                            onToggleSaved = { item -> scope.launch { store.toggleSaved(item.id); saved = store.saved() } },
                            onBuzz = { if (hapticsEnabled) haptic(context) },
                        )
                        "Accounts" -> AccountsScreen(
                            accounts = accounts,
                            onCreate = { account -> scope.launch {
                                runCatching { NativeVault.saveAccount(account) }.onSuccess { refreshAccounts(); message = "${account.accountType} account saved securely" }
                                    .onFailure { message = it.message ?: "Account could not be saved" }
                            } },
                            onDelete = { account -> scope.launch { runCatching { NativeVault.deleteAccount(account.id) }.onSuccess { refreshAccounts() }.onFailure { message = it.message } } },
                            onOpen = { openOfficial(context, it) },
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
    }

    if (selectedClaim != null) {
        ClaimDialog(selectedClaim!!, accounts, onDismiss = { selectedClaim = null }, onOpen = { item, account ->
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
                Text("Complete the offer in the official browser, then return to FreeVault. No checkout action happens in the background.", color = Muted)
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
    if (showUniversalSearch) UniversalSearchDialog(items, accounts, onDismiss = { showUniversalSearch = false },
        onGiveaway = { item -> showUniversalSearch = false; page = "Free"; selectedClaim = item },
        onAccount = { account -> showUniversalSearch = false; page = "Accounts"; openOfficial(context, account.account_type) })
}

@Composable
private fun UniversalSearchDialog(giveaways: List<Giveaway>, accounts: List<AccountSummary>, onDismiss: () -> Unit,
                                  onGiveaway: (Giveaway) -> Unit, onAccount: (AccountSummary) -> Unit) {
    var query by remember { mutableStateOf("") }
    val matchingGiveaways = remember(query, giveaways) { giveaways.filter { query.isNotBlank() && (it.title.contains(query, true) || it.platforms.contains(query, true) || it.description.contains(query, true)) }.take(12) }
    val matchingAccounts = remember(query, accounts) { accounts.filter { query.isNotBlank() && (it.account_type.contains(query, true) || it.username.contains(query, true)) }.take(8) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Search FreeVault") }, text = {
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
    Surface(Modifier.fillMaxSize(), color = Ink) {
        Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                Spacer(Modifier.height(42.dp))
                Box(Modifier.size(62.dp).clip(RoundedCornerShape(20.dp)).background(Blue), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.CardGiftcard, null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(34.dp))
                Text("Free things.\nOne safe place.", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold, lineHeight = 43.sp)
                Spacer(Modifier.height(14.dp))
                Text("Find game drops, keep your authenticator codes encrypted, and never enter a provider password inside FreeVault.", color = Color(0xFFB7C0D1), fontSize = 16.sp, lineHeight = 24.sp)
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
            Text(if (configured) "Your account secrets are encrypted on this device." else "Choose a strong master password. FreeVault cannot recover it.", color = Muted)
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(password, { password = it }, label = { Text("Master password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            if (!configured) {
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(confirm, { confirm = it }, label = { Text("Confirm password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            }
            if (message != null) Text(message, color = Color(0xFFB54747), modifier = Modifier.padding(top = 12.dp))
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
            Text("FREEVAULT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            Text(if (bangla) mapOf("Free" to "ফ্রি", "Accounts" to "অ্যাকাউন্ট", "Auth" to "অথেন্টিকেটর", "Devices" to "ডিভাইস", "More" to "আরও")[page] ?: page else page, color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        if (offline) AssistChip(onClick = {}, label = { Text("Offline") }, leadingIcon = { Icon(Icons.Filled.CloudOff, null) })
        if (page == "Free") IconButton(onClick = onRefresh, enabled = !busy) { Icon(Icons.Filled.Refresh, "Refresh drops", tint = Blue) }
        IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, "Search FreeVault", tint = Blue) }
        IconButton(onClick = onMore) { Icon(Icons.Filled.MoreHoriz, "More settings", tint = Muted) }
        IconButton(onClick = onLock) { Icon(Icons.Filled.Lock, "Lock vault", tint = Muted) }
    }
}

@Composable
private fun FloatingPillNav(current: String, bangla: Boolean, onSelect: (String) -> Unit) {
    val tabs = listOf("Free" to Icons.Filled.CardGiftcard, "Accounts" to Icons.Filled.AccountCircle, "Auth" to Icons.Filled.VpnKey, "Devices" to Icons.Filled.Devices)
    Box(Modifier.fillMaxWidth().background(Canvas).padding(horizontal = 22.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
        Surface(color = Ink, shape = RoundedCornerShape(28.dp), shadowElevation = 12.dp) {
            Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                tabs.forEach { (name, icon) ->
                    val selected = current == name
                    val width by animateFloatAsState(if (selected) 1.24f else 1f, label = "nav-pill")
                    Row(Modifier.weight(width).clip(CircleShape).background(if (selected) Color.White else Color.Transparent)
                        .clickable { onSelect(name) }.padding(horizontal = if (selected) 14.dp else 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Icon(icon, null, tint = if (selected) Blue else Color(0xFFB8C0D0), modifier = Modifier.size(19.dp))
                        if (selected) { Spacer(Modifier.width(7.dp)); Text(if (bangla) mapOf("Free" to "ফ্রি", "Accounts" to "অ্যাকাউন্ট", "Auth" to "অথ", "Devices" to "ডিভাইস")[name] ?: name else name, color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FreeScreen(
    items: List<Giveaway>, claimed: Set<String>, saved: Set<String>, bangla: Boolean, search: String, selectedPlatform: String,
    sort: String, offline: Boolean, busy: Boolean, onSearch: (String) -> Unit, onPlatform: (String) -> Unit,
    onSort: (String) -> Unit, onClaim: (Giveaway) -> Unit, onToggleClaimed: (Giveaway) -> Unit,
    onToggleSaved: (Giveaway) -> Unit, onBuzz: () -> Unit,
) {
    var sortMenu by remember { mutableStateOf(false) }
    val filtered = remember(items, search, selectedPlatform, sort, claimed) {
        val list = items.filter { it.matchesPlatform(selectedPlatform) && (search.isBlank() || it.title.contains(search, true) || it.platforms.contains(search, true)) }
        when (sort) {
            "Ending soon" -> list.sortedBy { it.end_date }
            "Value" -> list.sortedByDescending { it.worthValue() }
            "Newest" -> list.sortedByDescending { it.published_date }
            "Unclaimed" -> list.filterNot { it.id in claimed }
            else -> list
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        item {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), color = Ink) {
                Column(Modifier.padding(22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (bangla) "ফ্রি ড্রপ" else "THE FREE DROP", color = Mint, fontSize = 10.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
                            Text(if (bangla) "দারুণ সব অফার,\nএকদম ফ্রি।" else "Good stuff,\nzero cost.", color = Color.White, fontSize = 28.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.size(74.dp).clip(CircleShape).background(Color(0xFF2A3550)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.CardGiftcard, null, tint = Mint, modifier = Modifier.size(37.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("${items.size} active drops · Games, loot & more", color = Color(0xFFB7C0D1), fontSize = 13.sp)
                    Spacer(Modifier.height(17.dp))
                    OutlinedTextField(value = search, onValueChange = onSearch, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text(if (bangla) "ফ্রি অফার খুঁজুন" else "Search free drops") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.White, focusedContainerColor = Color.White,
                            unfocusedBorderColor = Color.Transparent, focusedBorderColor = Mint))
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (bangla) "ব্রাউজ করুন" else "Browse", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
                Box {
                    TextButton(onClick = { sortMenu = true }) { Icon(Icons.Filled.Sort, null); Text(sort) }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        listOf("Featured", "Ending soon", "Value", "Newest", "Unclaimed").forEach { value -> DropdownMenuItem(text = { Text(value) }, onClick = { onSort(value); sortMenu = false }) }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FreeDataStore.PLATFORM_FILTERS.forEach { value ->
                    FilterChip(selected = selectedPlatform == value, onClick = { onPlatform(value); onBuzz() }, label = { Text(value) }, shape = RoundedCornerShape(50))
                }
            }
        }
        if (busy && items.isEmpty()) items(4) { SkeletonCard() }
        else if (filtered.isEmpty()) item { EmptyCard(if (offline) "No offline offers yet" else "Nothing here yet", "Try another platform or search term.") }
        else items(filtered, key = { it.id }) { giveaway ->
            GiveawayCard(giveaway, giveaway.id in claimed, giveaway.id in saved,
                onClaim = { onClaim(giveaway); onBuzz() }, onSave = { onToggleSaved(giveaway) }, onClaimed = { onToggleClaimed(giveaway) })
        }
    }
}

@Composable private fun SkeletonCard() {
    Surface(shape = RoundedCornerShape(22.dp), color = SurfaceWhite) {
        Column(Modifier.padding(16.dp)) {
            Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFE7EBF3)))
            Spacer(Modifier.height(12.dp)); Box(Modifier.fillMaxWidth(.7f).height(16.dp).clip(CircleShape).background(Color(0xFFE7EBF3)))
            Spacer(Modifier.height(9.dp)); Box(Modifier.fillMaxWidth(.42f).height(12.dp).clip(CircleShape).background(Color(0xFFE7EBF3)))
        }
    }
}

@Composable private fun GiveawayCard(item: Giveaway, claimed: Boolean, saved: Boolean, onClaim: () -> Unit, onSave: () -> Unit, onClaimed: () -> Unit) {
    Surface(shape = RoundedCornerShape(22.dp), color = SurfaceWhite, shadowElevation = 1.dp) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFE8ECFF)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.SportsEsports, null, tint = Blue)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(item.title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2)
                    Text(item.platforms.ifBlank { item.type }, color = Muted, fontSize = 12.sp, maxLines = 1)
                }
                IconButton(onClick = onSave) { Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, null, tint = if (saved) Blue else Muted) }
            }
            Spacer(Modifier.height(12.dp))
            Text(item.description.ifBlank { "A free offer is available for a limited time." }, color = Muted, fontSize = 13.sp, maxLines = 2)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (item.worth.isBlank() || item.worth == "N/A") "FREE" else "FREE · ${item.worth}", color = Mint, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (claimed) Text("CLAIMED", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onClaimed) { Text(if (claimed) "Undo" else "Mark claimed", fontSize = 11.sp) }
                Button(onClick = onClaim, shape = RoundedCornerShape(13.dp), contentPadding = PaddingValues(horizontal = 17.dp, vertical = 8.dp)) { Text("Claim") }
            }
        }
    }
}

@Composable private fun EmptyCard(title: String, body: String) {
    Surface(color = SurfaceWhite, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.SearchOff, null, tint = Muted, modifier = Modifier.size(28.dp)); Spacer(Modifier.height(8.dp))
            Text(title, color = Ink, fontWeight = FontWeight.Bold); Text(body, color = Muted, fontSize = 12.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClaimDialog(item: Giveaway, accounts: List<AccountSummary>, onDismiss: () -> Unit, onOpen: (Giveaway, AccountSummary?) -> Unit) {
    var chosen by remember { mutableStateOf<AccountSummary?>(null) }
    var expanded by remember { mutableStateOf(false) }
    val matching = accounts.filter { account -> item.platforms.contains(account.account_type, true) ||
        (item.platforms.contains("PC", true) && account.account_type in listOf("Steam", "Epic", "GOG", "Ubisoft", "EA")) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Ready to claim?") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(item.title, fontWeight = FontWeight.SemiBold)
            Text("FreeVault will open the provider's page in your system browser. Sign in there if needed; the browser may keep your official session.", color = Muted, fontSize = 13.sp)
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
            Surface(color = Color(0xFFFFF4D6), shape = RoundedCornerShape(12.dp)) {
                Text("At checkout, continue only if the total is ${'$'}0.00 / FREE. Stop if any amount is shown. CAPTCHA or expired session? Complete sign-in manually in the official browser.",
                    color = Color(0xFF775500), fontSize = 12.sp, modifier = Modifier.padding(12.dp))
            }
            Text("FreeVault cannot read or submit the checkout page. You confirm the result after returning.", color = Muted, fontSize = 11.sp)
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
    Surface(color = Color(0xFFE9EDFF), shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Text("$score", color = Blue, fontWeight = FontWeight.Bold, fontSize = 19.sp) }
            Column(Modifier.weight(1f).padding(start = 13.dp)) {
                Text("Vault health", color = Ink, fontWeight = FontWeight.Bold)
                Text(if (accounts.isEmpty()) "Add accounts, authenticator keys, and recovery codes to improve coverage." else "${accounts.count { it.has_totp }} with TOTP · ${accounts.count { it.backup_code_count > 0 }} with recovery codes", color = Muted, fontSize = 11.sp)
            }
            Icon(Icons.Filled.Shield, null, tint = Blue)
        }
    }
}

@Composable
private fun AccountsScreen(accounts: List<AccountSummary>, onCreate: (AccountSecret) -> Unit, onDelete: (AccountSummary) -> Unit,
                           onOpen: (String) -> Unit, onScanTotp: ((String) -> Unit) -> Unit, onEnableBiometric: (String) -> Unit) {
    var showAdd by remember { mutableStateOf(false) }
    var showBiometric by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 3.dp, 18.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { VaultHealthCard(accounts) }
        item {
            SectionIntro("Your accounts", "Encrypted locally. Sign in only on the provider's official site.")
            Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(15.dp)) { Icon(Icons.Filled.Add, null); Text("Add account") }
            OutlinedButton(onClick = { showBiometric = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) { Icon(Icons.Filled.Fingerprint, null); Text("Enable biometric unlock") }
        }
        if (accounts.isEmpty()) item { EmptyCard("No accounts yet", "Add Google, Meta, or gaming accounts to connect claims and authenticator codes.") }
        items(accounts, key = { it.id }) { account ->
            Surface(color = SurfaceWhite, shape = RoundedCornerShape(20.dp)) {
                Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFFE9EDFF)), contentAlignment = Alignment.Center) { Text(account.account_type.take(1), color = Blue, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(account.account_type, color = Ink, fontWeight = FontWeight.Bold)
                        Text(account.username, color = Muted, fontSize = 12.sp)
                        Text(buildString { if (account.has_totp) append("Authenticator · "); append("${account.backup_code_count} recovery codes") }, color = Muted, fontSize = 10.sp)
                    }
                    IconButton(onClick = { onOpen(account.account_type) }) { Icon(Icons.Filled.OpenInNew, "Open official security settings", tint = Blue) }
                    IconButton(onClick = { onDelete(account) }) { Icon(Icons.Filled.DeleteOutline, "Delete account", tint = Muted) }
                }
            }
        }
    }
    if (showAdd) AccountEditor(onDismiss = { showAdd = false }, onScanTotp = onScanTotp, onSave = { onCreate(it); showAdd = false })
    if (showBiometric) PasswordDialog("Enable biometric unlock", "Enter your master password once to bind it to this device's biometric key.", onDismiss = { showBiometric = false }, onConfirm = { onEnableBiometric(it); showBiometric = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun AccountEditor(onDismiss: () -> Unit, onScanTotp: ((String) -> Unit) -> Unit, onSave: (AccountSecret) -> Unit) {
    var type by remember { mutableStateOf(ACCOUNT_TEMPLATES.first()) }
    var username by remember { mutableStateOf("") }
    var totp by remember { mutableStateOf("") }
    var backup by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var passkey by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Add account") }, text = {
        Column(Modifier.heightIn(max = 510.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                OutlinedTextField(type, {}, readOnly = true, label = { Text("Service") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                ExposedDropdownMenu(expanded, onDismissRequest = { expanded = false }) { ACCOUNT_TEMPLATES.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { type = it; expanded = false }) } }
            }
            OutlinedTextField(username, { username = it }, label = { Text("Username or email") }, singleLine = true)
            if (type != "Steam") {
                OutlinedTextField(totp, { totp = it }, label = { Text("TOTP setup key or otpauth:// URI") }, singleLine = true)
                TextButton(onClick = { onScanTotp { scanned -> totp = scanned } }) { Icon(Icons.Filled.QrCodeScanner, null); Text("Scan authenticator QR") }
            } else Text("Steam Guard stays in the Steam app. FreeVault stores recovery codes only.", color = Muted, fontSize = 12.sp)
            OutlinedTextField(backup, { backup = it }, label = { Text("Recovery codes (one per line)") }, minLines = 2)
            OutlinedTextField(notes, { notes = it }, label = { Text("Private notes") }, minLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Passkey enabled", Modifier.weight(1f)); Switch(passkey, { passkey = it }) }
            Text("Provider login and security settings always open in your system browser.", color = Muted, fontSize = 11.sp)
        }
    }, confirmButton = { Button(onClick = { onSave(AccountSecret(UUID.randomUUID().toString(), type, username.trim(), totp, backup, passkey, notes)) }, enabled = username.isNotBlank()) { Text("Save encrypted") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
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
            Surface(color = Ink, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text("Secure pairing", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Pairing requests expire after five minutes. The QR does not contain account secrets.", color = Color(0xFFBEC6D7), fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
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
                    TextButton(onClick = { onRevoke(device.id) }) { Text("Revoke", color = Color(0xFFD04B58)) }
                }
            }
        }
        item {
            SetupGuideCard("Passkeys for Google & Meta", "Passkeys are managed by each provider and this device's OS. FreeVault never creates or stores provider passkey credentials.", onClick = {})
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
        language = context.getSharedPreferences("freevault_app", Context.MODE_PRIVATE).getString("language", "English") ?: "English"
    }
    val totalValue = claimedItems.sumOf { it.worthValue() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 3.dp, 18.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionIntro("More", "Tune alerts, build your wishlist, protect backups, and change app preferences.") }
        item {
            Surface(color = Ink, shape = RoundedCornerShape(20.dp)) {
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
                    Text("Export is encrypted with your vault password. Keep the password separately; FreeVault has no plaintext cloud sync.", color = Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { runCatching { NativeVault.exportEncryptedBackup() }.onSuccess { backupText = it; createBackup.launch("freevault-backup.json") }.onFailure { onMessage(it.message ?: "Vault is locked") } }) { Text("Export") }
                        OutlinedButton(onClick = { openBackup.launch(arrayOf("application/json", "text/*")) }) { Text("Import file") }
                    }
                    TextButton(onClick = {
                        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
                        val random = java.security.SecureRandom()
                        val code = (1..24).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { NativeVault.createRecoveryBackup(code) } }
                                .onSuccess { backupText = it; recoveryCode = code; createBackup.launch("freevault-recovery-backup.json") }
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
                context.getSharedPreferences("freevault_app", Context.MODE_PRIVATE).edit().putString("language", language).apply()
                onMessage(if (enabled) "বাংলা ভাষা চালু হয়েছে" else "English is enabled")
            }
        }
        item { PreferenceSwitch("Haptic feedback", "Gentle feedback on key actions", hapticsEnabled) { enabled ->
            onHapticsChanged(enabled); scope.launch { store.setHapticsEnabled(enabled) }
        } }
        item { Text("Add the FreeVault widget from your Android launcher's widget picker to see cached drops.", color = Muted, fontSize = 11.sp) }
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
            text = { Column { Text("This code unlocks the separate recovery export. Save it offline; FreeVault cannot recover it.", color = Muted, fontSize = 13.sp); Spacer(Modifier.height(12.dp)); Text(code.chunked(4).joinToString(" "), color = Blue, fontWeight = FontWeight.Bold, fontSize = 20.sp) } },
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
    val url = OFFICIAL_SECURITY_URLS[type] ?: return
    if (type == "Steam") {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("steam://open/main"))) }
            .onFailure { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://store.steampowered.com/account/"))) } }
        return
    }
    runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(url)) }
        .onFailure { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
}

@Suppress("DEPRECATION")
private fun haptic(context: Context) {
    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
    if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE)) else vibrator.vibrate(12)
}
