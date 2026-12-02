package ru.lanwash.ui

import android.Manifest
import android.app.Activity
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.browser.customtabs.CustomTabsIntent
import android.content.Intent
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.lanwash.Edition
import ru.lanwash.R
import ru.lanwash.domain.*
import ru.lanwash.data.media.saveReceiptWithPhoto
import ru.lanwash.notifications.VisitReminder
import ru.lanwash.ui.auth.AuthScreen
import ru.lanwash.ui.business.*
import ru.lanwash.ui.client.*
import ru.lanwash.ui.components.*
import ru.lanwash.ui.map.*
import ru.lanwash.ui.session.*
import ru.lanwash.ui.theme.LanWashTheme
import ru.lanwash.ui.theme.extendedColors
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter

@Composable
fun LanWashApp(vm: AppViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val bookingId by vm.bookingId.collectAsStateWithLifecycle()
    val submittedApplicationIds by vm.submittedApplicationIds.collectAsStateWithLifecycle()
    val favoriteWashIds by vm.favoriteWashIds.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.reconcileReminders()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Данные на сервере: обновляем при открытии и раз в 30 секунд, пока приложение на экране (при ошибках реже).
    // В фоне цикл не работает.
    LaunchedEffect(lifecycleOwner, vm) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.pollWhileVisible() }
    }
    val checkoutContext = LocalContext.current
    LaunchedEffect(vm) {
        vm.checkoutUrls.collect { url ->
            // Без браузера с Custom Tabs — любой браузер; без браузера вовсе — сообщение, а не падение приложения.
            runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(checkoutContext, Uri.parse(url)) }
                .recoverCatching { checkoutContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) }
                .onFailure { vm.fail(checkoutContext.getString(R.string.ui_no_browser)) }
        }
    }
    LanWashTheme(state.themeMode) {
        val appContext = LocalContext.current
        val dark = MaterialTheme.extendedColors.dark
        SideEffect {
            (appContext as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !dark
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = !dark
            }
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                !state.ready -> SplashState(dark)
                state.loadError != null -> LoadErrorState(state.loadError.orEmpty(), onRetry = vm::refresh)
                // Аккаунт роли, которой нет в этом приложении, не открывается: AppViewModel выводит его с ошибкой.
                state.currentUser?.role?.let(Edition::allows) != true -> {
                    var business by rememberSaveable { mutableStateOf(false) }
                    val pendingAccounts by vm.pendingAccounts.collectAsStateWithLifecycle()
                    BackHandler(enabled = business) { business = false }
                    Box(Modifier.safeDrawingPadding()) {
                        if (business) {
                            val ownerCredentials by vm.ownerCredentials.collectAsStateWithLifecycle()
                            BusinessApplyScreen(state, submittedApplicationIds, loading, error,
                                onSubmit = { contactName, phone, washName, address, posts, services, logoPath, photoPaths, description, coverPath, success ->
                                    vm.action(onSuccess = success) { submitWashApplication(contactName, phone, washName, address, posts, services, logoPath, photoPaths, description, coverPath) }
                                }, onBack = { business = false }, credentials = ownerCredentials, onClaimCredentials = vm::claimOwnerCredentials)
                        }
                        else AuthScreen(error, loading, { phone, password -> vm.signIn(phone, password) },
                            { name, phone, password -> vm.action { register(name, phone, password) } },
                            onBusiness = { business = true })
                    }
                    if (pendingAccounts.isNotEmpty()) AccountPickerSheet(pendingAccounts, loading, onPick = { vm.signInAs(it) }, onDismiss = { vm.dismissAccountPicker() })
                }
                else -> key(state.currentUserId) { SignedInApp(state, vm, error, loading, bookingId, favoriteWashIds) }
            }
        }
    }
}

@Composable
private fun SplashState(dark: Boolean) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Image(painterResource(if (dark) R.drawable.lw_logo_circle_dark else R.drawable.lw_logo_circle), null, Modifier.size(84.dp))
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.loading), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(Modifier.width(120.dp).height(4.dp), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

@Composable
private fun LoadErrorState(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        LwIconTile(Icons.Rounded.ErrorOutline, tone = Tone.ERROR, size = 72.dp)
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.load_error_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.ui_load_error_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        LwButton(stringResource(R.string.ui_retry), onRetry, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AccountPickerSheet(accounts: List<User>, loading: Boolean, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(stringResource(R.string.auth_pick_account), stringResource(R.string.ui_pick_account_body), Icons.Rounded.People)
        accounts.forEach { account ->
            LwCard(onClick = { onPick(account.id) }, enabled = !loading, color = MaterialTheme.colorScheme.surfaceContainer,
                contentPadding = PaddingValues(0.dp), modifier = Modifier.fillMaxWidth()) {
                LwListRow(account.role.title, subtitle = account.name, icon = roleIcon(account.role))
            }
        }
        LwButton(stringResource(R.string.cancel), onDismiss, Modifier.fillMaxWidth(), LwButtonStyle.GHOST, enabled = !loading)
    }
}

internal fun roleIcon(role: Role): ImageVector = when (role) {
    Role.CLIENT -> Icons.Rounded.DirectionsCar
    Role.OWNER -> Icons.Rounded.Storefront
    Role.EMPLOYEE -> Icons.Rounded.Badge
    Role.ADMIN -> Icons.Rounded.AdminPanelSettings
}

private data class Destination(val route: String, val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val adminRoutes = listOf("applications" to AdminSection.APPLICATIONS, "platform" to AdminSection.WASHES, "complaints" to AdminSection.COMPLAINTS)

private fun destinations(role: Role) = when (role) {
    Role.CLIENT -> listOf(
        Destination("map", R.string.nav_washes, Icons.Outlined.Place, Icons.Rounded.Place),
        Destination("visits", R.string.nav_visits, Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
        Destination("wallet", R.string.nav_wallet, Icons.Outlined.AccountBalanceWallet, Icons.Rounded.AccountBalanceWallet),
        Destination("profile", R.string.nav_profile, Icons.Outlined.Person, Icons.Rounded.Person),
    )
    Role.OWNER -> listOf(
        Destination("dashboard", R.string.nav_dashboard, Icons.Outlined.Insights, Icons.Rounded.Insights),
        Destination("schedule", R.string.nav_schedule, Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
        Destination("manage", R.string.nav_manage, Icons.Outlined.Settings, Icons.Rounded.Settings),
        Destination("profile", R.string.nav_profile, Icons.Outlined.Person, Icons.Rounded.Person),
    )
    Role.EMPLOYEE -> listOf(
        Destination("employee", R.string.nav_today, Icons.Outlined.Today, Icons.Rounded.Today),
        Destination("schedule", R.string.nav_schedule, Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
        Destination("receipts", R.string.nav_receipts, Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Rounded.ReceiptLong),
        Destination("profile", R.string.nav_profile, Icons.Outlined.Person, Icons.Rounded.Person),
    )
    Role.ADMIN -> listOf(
        Destination("applications", R.string.nav_applications, Icons.Outlined.Inventory2, Icons.Rounded.Inventory2),
        Destination("platform", R.string.nav_washes, Icons.Outlined.LocalCarWash, Icons.Rounded.LocalCarWash),
        Destination("schedule", R.string.nav_schedule, Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
        Destination("invoices", R.string.nav_invoices, Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Rounded.ReceiptLong),
        Destination("complaints", R.string.nav_complaints, Icons.Outlined.Flag, Icons.Rounded.Flag),
        Destination("profile", R.string.nav_profile, Icons.Outlined.Person, Icons.Rounded.Person),
    )
}

private fun NavHostController.tab(route: String) {
    val start = graph.findStartDestination()
    if (route == start.route) {
        // Сохранённый стек соседней вкладки может числиться за стартовым экраном. Возвращаемся прямо к корню,
        // чтобы выбор стартовой вкладки не открыл другую вкладку или старую запись поверх неё.
        popBackStack(start.id, inclusive = false, saveState = true)
        return
    }
    navigate(route) {
        popUpTo(start.id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun FloatingNav(tabs: List<Destination>, route: String?, badges: Map<String, Int>, onSelect: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val dark = MaterialTheme.extendedColors.dark
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp), color = if (dark) cs.surfaceContainer else cs.surface,
            shadowElevation = if (dark) 0.dp else 12.dp, border = if (dark) BorderStroke(1.dp, cs.outlineVariant) else null) {
            Row(Modifier.fillMaxWidth().padding(6.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                tabs.forEach { dest ->
                    val selected = route == dest.route
                    val label = stringResource(dest.label)
                    val weight by animateFloatAsState(if (selected) 1.9f else 1f, label = "tab")
                    val count = badges[dest.route] ?: 0
                    Surface(
                        onClick = { onSelect(dest.route) },
                        modifier = Modifier.weight(weight).height(54.dp).semantics { this.selected = selected; role = SemanticsRole.Tab },
                        shape = CircleShape,
                        color = if (selected) cs.primary else Color.Transparent,
                        contentColor = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            BadgedBox(badge = { if (count > 0 && !selected) Badge { Text(count.toString()) } }) {
                                Icon(if (selected) dest.selectedIcon else dest.icon, if (selected) null else label, Modifier.size(24.dp))
                            }
                            if (selected) {
                                Spacer(Modifier.width(8.dp))
                                Text(if (count > 0) "$label · $count" else label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignedInApp(state: AppSnapshot, vm: AppViewModel, error: String?, loading: Boolean, bookingId: String?, favoriteWashIds: Set<String>) {
    val user = state.currentUser ?: return
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tabs = remember(user.role) { destinations(user.role) }
    val start = when (user.role) { Role.CLIENT -> "map"; Role.OWNER -> "dashboard"; Role.EMPLOYEE -> "employee"; Role.ADMIN -> "applications" }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.reconcileReminders()
    }
    var scannedAppointmentId by remember { mutableStateOf<String?>(null) }
    var repeatAppointment by remember { mutableStateOf<Appointment?>(null) }
    // Личный QR клиента без записи на сегодня — визит без записи.
    var walkInClientId by remember { mutableStateOf<String?>(null) }
    // Суточный код из личного QR: с ним сервер ещё раз проверяет клиента при проведении визита. Только в памяти.
    var walkInPass by remember { mutableStateOf<String?>(null) }
    val csvExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.action {
            val csv = exportOperationsCsv()
            withContext(Dispatchers.IO) {
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: error(context.getString(R.string.export_write_error))
                stream.bufferedWriter(Charsets.UTF_8).use { it.write("\uFEFF" + csv) }
            }
            scope.launch { snackbar.showSnackbar(context.getString(R.string.export_saved)) }
        }
    }
    val notify: (String) -> Unit = { message -> scope.launch { snackbar.showSnackbar(message) } }
    val ownerCredentials by vm.ownerCredentials.collectAsStateWithLifecycle()
    LaunchedEffect(route) { vm.clearError() }
    LaunchedEffect(error) { if (error != null) snackbar.showSnackbar(error) }
    val scanCode: (String) -> Unit = scan@{ code ->
        // Камера продолжает читать код, пока кассир смотрит лист оплаты.
        // Выбранный визит остаётся, пока кассир не подтвердит или не закроет лист.
        if (scannedAppointmentId != null || walkInClientId != null) return@scan
        val parts = code.split(':')
        val now = System.currentTimeMillis()
        when {
            user.role == Role.EMPLOYEE && parts.size == 3 && parts[0] == "lanwash" && parts[1] == "booking" -> {
                // Запись этой мойки на сегодня или на будущий день: клиент мог перепутать дату и приехать раньше.
                val appointment = state.appointments.find { it.id == parts[2] && it.washId == user.washId && AppointmentSelection.isPayableNow(it, now) }
                if (appointment != null) scannedAppointmentId = appointment.id else vm.fail(context.getString(R.string.scanner_invalid))
            }
            // Суточный личный QR: клиента определяет сервер по подписи кода, а не приложение по id внутри него.
            user.role == Role.EMPLOYEE && code.startsWith("lanwash:pass:") -> {
                var client: User? = null
                vm.action(onSuccess = {
                    client?.let { found ->
                        val appointment = AppointmentSelection.nearestToday(state.appointments, user.washId.orEmpty(), found.id, now)
                        if (appointment != null) scannedAppointmentId = appointment.id
                        else { walkInClientId = found.id; walkInPass = code }
                    }
                }) { client = resolveClientPass(code) }
            }
            // Постоянный QR приложений по 1.4: сервер принимает его, пока не отключена совместимость, затем отвечает 410 с текстом.
            user.role == Role.EMPLOYEE && parts.size == 3 && parts[0] == "lanwash" && parts[1] == "client" -> {
                val appointment = AppointmentSelection.nearestToday(state.appointments, user.washId.orEmpty(), parts[2], now)
                if (appointment != null) scannedAppointmentId = appointment.id
                else vm.action(onSuccess = { walkInClientId = parts[2]; walkInPass = null }) { loadClient(parts[2]) }
            }
            else -> vm.fail(context.getString(R.string.scanner_invalid))
        }
    }
    val badges = when (user.role) {
        Role.EMPLOYEE -> mapOf("receipts" to state.receiptClaims.count { it.washId == user.washId && it.approved == null })
        Role.ADMIN -> mapOf(
            "applications" to state.washApplications.count { it.status == ApplicationStatus.PENDING },
            "complaints" to state.complaints.count { !it.resolved },
        )
        else -> emptyMap()
    }
    val ownerContent: @Composable (OwnerSection) -> Unit = { section ->
        OwnerScreen(snapshot = state, repository = vm.backend, section = section,
            onSection = { next -> when (next) {
                OwnerSection.OVERVIEW -> nav.tab("dashboard")
                OwnerSection.MANAGEMENT -> nav.tab("manage")
                else -> nav.navigate("owner/${next.name}")
            } },
            onBack = { nav.popBackStack() },
            onAddWash = { nav.navigate("owner/addWash") },
            onAddService = { washId, name, description, price, duration, extra, success -> vm.action(onSuccess = success) { addService(washId, name, description, price, duration, extra) } },
            onActivateNetwork = { name, success -> vm.action(onSuccess = success) { activateNetwork(name) } },
            onCreateInvoice = { period, success ->
                var invoice: NetworkInvoice? = null
                vm.action(onSuccess = { invoice?.let(success) }) { invoice = createNetworkInvoice(period) } },
            onLoyaltyUpdate = { cashback, maxSpend, days, success -> vm.action(onSuccess = { success(); notify(context.getString(R.string.ui_saved)) }) { updateLoyaltyRules(cashback, maxSpend, days) } },
            onSavePlan = { id, title, visits, price, days, cap, active, success -> vm.action(onSuccess = { success(); notify(context.getString(R.string.ui_saved)) }) {
                saveSubscriptionPlan(id, title, visits, price, days, cap, active) } },
            onAddEmployee = { washId, name, position, phone, success ->
                var created: Employee? = null
                vm.action(onSuccess = { created?.let(success) }) { created = addEmployee(washId, name, position, phone) } },
            onEmployeeActive = { id, active -> vm.action { setEmployeeActive(id, active) } },
            onUpdateWashProfile = { washId, description, hours, coverPath, logoPath, success -> vm.action(onSuccess = success) { updateWashProfile(washId, description, hours, coverPath, logoPath) } },
            onRemoveWashCover = { washId -> vm.action { removeWashCover(washId) } },
            onUpdateServiceInfo = { id, name, description, price, duration, extra, enabled, success -> vm.action(onSuccess = success) { updateServiceInfo(id, name, description, price, duration, extra, enabled) } },
            onExport = { if (!loading) csvExporter.launch("lanwash-operations.csv") }, onMessage = notify, loading = loading, error = error,
            onOpenSchedule = { washId, day, staff -> nav.navigate("schedule?wash=${Uri.encode(washId)}&day=$day&staff=$staff") },
            loadOlderOperations = vm::olderOperations)
    }
    Scaffold(
        Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(data, shape = RoundedCornerShape(18.dp), containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface, actionColor = MaterialTheme.colorScheme.inversePrimary)
            }
        },
        bottomBar = { if (tabs.any { it.route == route }) FloatingNav(tabs, route, badges) { nav.tab(it) } },
    ) { padding ->
        val pulling by vm.pulling.collectAsStateWithLifecycle()
        // Потянуть вниз — обновить данные с сервера (на любом экране со списком).
        @OptIn(ExperimentalMaterial3Api::class)
        PullToRefreshBox(pulling, vm::pullRefresh, Modifier.padding(
            top = padding.calculateTopPadding(),
            bottom = if (route == "map") 0.dp else padding.calculateBottomPadding(),
        ).consumeWindowInsets(padding)) {
            NavHost(nav, startDestination = start) {
                composable("map") { MapScreen(state, favoriteWashIds, { nav.navigate("wash/$it") }, { id -> repeatAppointment = null; vm.resetBooking(); nav.navigate("booking/$id") },
                    { id -> vm.action { toggleFavorite(id) } }, onQr = { nav.navigate("qr/personal") }, onVisits = { nav.tab("visits") }, bottomPadding = padding.calculateBottomPadding()) }
                composable("wash/{washId}") { e ->
                    val id = e.arguments?.getString("washId").orEmpty()
                    WashScreen(state, id, { nav.popBackStack() }, { repeatAppointment = null; vm.resetBooking(); nav.navigate("booking/$id") },
                        favorite = id in favoriteWashIds, onToggleFavorite = { vm.action { toggleFavorite(id) } }, loadReviews = vm::reviews,
                        onSubmitReview = { rating, text, success -> vm.action(onSuccess = { success(); notify(context.getString(R.string.review_thanks)) }) {
                            submitReview(id, rating, text) } }, loading = loading, error = error)
                }
                composable("booking/{washId}") { e ->
                    BookingScreen(snapshot = state, washId = e.arguments?.getString("washId").orEmpty(), createdBookingId = bookingId,
                        repeatAppointment = repeatAppointment, error = error, loading = loading, onBack = { repeatAppointment = null; nav.popBackStack() },
                        onSubmit = { washId, carId, services, time, bonus -> vm.book(washId, carId, services, time, bonus) { booking ->
                            val wash = state.washes.find { it.id == booking.washId }
                            val text = Instant.ofEpochMilli(time).atZone(WashTime.zone).format(DateTimeFormatter.ofPattern("dd.MM · HH:mm"))
                            VisitReminder.schedule(context, booking.id, time, "${wash?.name} · $text")
                            if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } }, onVisits = { nav.navigate("visits") { popUpTo("map"); launchSingleTop = true } },
                        onMap = { nav.popBackStack("map", false) }, onQr = { nav.navigate("qr/$it") }, onGarage = { nav.navigate("garage") })
                }
                composable("visits") {
                    VisitsScreen(state, onCancelBooking = { id, success -> vm.action(onSuccess = { success(); notify(context.getString(R.string.ui_booking_cancelled)) }) { cancelAppointment(id); VisitReminder.cancel(context, id) } },
                        onQr = { nav.navigate("qr/$it") }, onMap = { nav.tab("map") },
                        onRepeat = { washId, appointment -> repeatAppointment = appointment; vm.resetBooking(); nav.navigate("booking/$washId") },
                        onWallet = { nav.tab("wallet") },
                        onUseSubscription = { id, subscription, success -> vm.action(onSuccess = success) { useSubscription(id, subscription) } },
                        onSubmitReview = { washId, rating, text, success -> vm.action(onSuccess = { success(); notify(context.getString(R.string.review_thanks)) }) {
                            submitReview(washId, rating, text) } },
                        loading = loading, error = error, loadOlderAppointments = vm::olderAppointments)
                }
                composable("wallet") {
                    WalletScreen(state, onQr = { nav.navigate("qr/personal") }, onMap = { nav.tab("map") },
                        onPurchaseSubscription = { owner, success -> vm.action(onSuccess = { success(); notify(context.getString(R.string.ui_subscription_bought)) }) { purchaseSubscription(owner) } },
                        onSubmitReceipt = { washId, amount, photoUri, success -> vm.action(onSuccess = { success(); notify(context.getString(R.string.ui_receipt_sent)) }) {
                            val repository = this
                            saveReceiptWithPhoto(
                                File(context.filesDir, "receipts"), photoUri,
                                openInput = { uri -> context.contentResolver.openInputStream(Uri.parse(uri)) },
                                isReferenced = { path -> repository.snapshot.first { it.ready }.receiptClaims.any { it.photoPath == path } },
                                submit = { path -> repository.submitReceipt(washId, amount, path) },
                            )
                        } }, loading = loading, error = error)
                }
                composable("profile") {
                    ProfileScreen(state, { nav.navigate("garage") }, { vm.action { setTheme(it) } },
                        { current, next, success -> vm.action(onSuccess = { success(); notify(context.getString(R.string.client_password_changed)) }) { changePassword(current, next) } },
                        { name, phone, success -> vm.action(onSuccess = { success(); notify(context.getString(R.string.ui_saved)) }) { updateProfile(name, phone) } },
                        { vm.action { signOut() } }, { nav.navigate("qr/personal") }, error, loading = loading)
                }
                composable("garage") {
                    GarageScreen(state, { nav.popBackStack() }, { brand, model, plate, region, success -> vm.action(onSuccess = success) { addCar(brand, model, plate, region) } },
                        { vm.action { setDefaultCar(it) } }, { id, success -> vm.action(onSuccess = success) { deleteCar(id) } }, error, loading)
                }
                composable("qr/{id}") { e ->
                    val pass by vm.clientPass.collectAsStateWithLifecycle()
                    QrScreen(state, e.arguments?.getString("id").takeUnless { it == "personal" }, { nav.popBackStack() }, pass, vm::loadClientPass)
                }
                composable("dashboard") { ownerContent(OwnerSection.OVERVIEW) }
                composable("schedule?wash={wash}&day={day}&staff={staff}") { e ->
                    val openedFromOverview = e.arguments?.getString("wash") != null || e.arguments?.getString("day") != null || e.arguments?.getString("staff") != null
                    BusinessScheduleScreen(state, vm.backend, notify, initialWashId = e.arguments?.getString("wash"),
                        initialDay = e.arguments?.getString("day"), initialStaff = e.arguments?.getString("staff") == "true",
                        onBack = if (openedFromOverview) ({ nav.popBackStack() }) else null)
                }
                composable("invoices") { AdminInvoicesScreen(state, vm.backend, notify) }
                composable("manage") { ownerContent(OwnerSection.MANAGEMENT) }
                composable("washes") { ownerContent(OwnerSection.WASHES) }
                composable("clients") { ownerContent(OwnerSection.CLIENTS) }
                composable("owner/{section}") { e ->
                    ownerContent(OwnerSection.entries.find { it.name == e.arguments?.getString("section") } ?: OwnerSection.OVERVIEW)
                }
                composable("owner/addWash") {
                    OwnerAddWashScreen(loading, error, onBack = { nav.popBackStack() },
                        onSubmit = { name, phone, washName, address, posts, services, logo, photos, description, cover, success ->
                            vm.action(onSuccess = {
                                success()
                                notify(context.getString(R.string.business_application_sent))
                            }) { submitWashApplication(name, phone, washName, address, posts, services, logo, photos, description, cover) }
                        })
                }
                composable("employee") { EmployeeScreen(state, EmployeeSection.BOOKINGS, onSection = { nav.tab("receipts") }, onScan = { nav.navigate("scanner") },
                    onComplete = { id, quote, success -> vm.action(onSuccess = { success(); notify(context.getString(R.string.ui_payment_done)) }) { completeAppointment(id, expectedQuote = quote); VisitReminder.cancel(context, id) } },
                    onDecideReceipt = { id, approve, success -> vm.action(onSuccess = success) { decideReceipt(id, approve) } },
                    onArrival = { id, arrived, success -> vm.action(onSuccess = success) { setArrived(id, arrived) } }, loading = loading, error = error) }
                composable("receipts") { EmployeeScreen(state, EmployeeSection.RECEIPTS, onSection = { nav.tab("employee") }, onScan = { nav.navigate("scanner") },
                    onComplete = { id, quote, success -> vm.action(onSuccess = success) { completeAppointment(id, expectedQuote = quote) } },
                    onDecideReceipt = { id, approve, success -> vm.action(onSuccess = { success(); notify(context.getString(if (approve) R.string.business_receipt_approved else R.string.business_receipt_rejected)) }) { decideReceipt(id, approve) } },
                    loading = loading, error = error) }
                Edition.scanner?.let { scanner -> composable("scanner") { scanner({ nav.popBackStack() }) { scanCode(it) } } }
                adminRoutes.forEach { (r, section) ->
                    composable(r) { AdminScreen(state, section,
                        { id, published -> vm.action { setWashPublished(id, published) } }, { vm.action { resolveComplaint(it) } },
                        onDecideWashApplication = { id, approve, reason, latitude, longitude, success ->
                            vm.action(onSuccess = success) { decideWashApplication(id, approve, reason, latitude, longitude) } },
                        onEditApplication = { id, contact, name, address, posts, description, success ->
                            vm.action(onSuccess = { success(); notify(context.getString(R.string.ui_saved)) }) { updateWashApplication(id, contact, name, address, posts, description) } },
                        onEditWash = { id, name, address, lat, lng, posts, hours, description, success ->
                            vm.action(onSuccess = { success(); notify(context.getString(R.string.ui_saved)) }) { adminUpdateWash(id, name, address, lat, lng, posts, hours, description) } },
                        loading = loading, error = error, ownerCredentials = ownerCredentials,
                        onResetOwnerPassword = { id, success -> vm.resetOwnerPassword(id, success) }) }
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
                color = MaterialTheme.colorScheme.primary, trackColor = Color.Transparent)
        }
    }
    walkInClientId?.let { clientId ->
        val pass = walkInPass
        WalkInSheet(state, clientId, loading, error, onDismiss = { walkInClientId = null; walkInPass = null }) { services, spend, channel, subscriptionId ->
            vm.action(onSuccess = { walkInClientId = null; walkInPass = null; nav.tab("employee"); notify(context.getString(R.string.walkin_done)) }) {
                completeWalkIn(clientId, services, spend, channel, subscriptionId, pass)
            }
        }
    }
    val scanned = state.appointments.find { it.id == scannedAppointmentId }
    if (scanned != null) PaymentConfirmation(state, scanned, { scannedAppointmentId = null }, loading, error,
        onArrival = { arrived -> vm.action { setArrived(scanned.id, arrived) } }) { quote ->
        vm.action(onSuccess = { scannedAppointmentId = null; nav.tab("employee"); notify(context.getString(R.string.ui_payment_done)) }) {
            completeAppointment(scanned.id, expectedQuote = quote)
            VisitReminder.cancel(context, scanned.id)
        }
    }
}
