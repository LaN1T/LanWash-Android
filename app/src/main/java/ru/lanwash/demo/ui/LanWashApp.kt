package ru.lanwash.demo.ui

import android.Manifest
import android.widget.Toast
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import android.app.Activity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import androidx.navigation.NavGraph.Companion.findStartDestination
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.notifications.VisitReminder
import ru.lanwash.demo.ui.auth.AuthScreen
import ru.lanwash.demo.ui.business.*
import ru.lanwash.demo.ui.client.*
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.map.*
import ru.lanwash.demo.ui.session.*
import ru.lanwash.demo.ui.theme.LanWashTheme
import java.io.File
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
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
    LanWashTheme(state.themeMode) {
        val appContext = LocalContext.current
        val dark = MaterialTheme.colorScheme.background.red < .2f
        SideEffect {
            (appContext as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !dark
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = !dark
            }
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (!state.ready) Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) { CircularProgressIndicator() }
            else if (state.loadError != null) Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.load_error_title), style = MaterialTheme.typography.headlineSmall)
                Text(state.loadError.orEmpty())
            }
            else if (state.currentUser == null) {
                var business by rememberSaveable { mutableStateOf(false) }
                val pendingAccounts by vm.pendingAccounts.collectAsStateWithLifecycle()
                Box(Modifier.safeDrawingPadding()) {
                    if (business) BusinessApplyScreen(state, submittedApplicationIds, loading, error,
                        onSubmit = { contactName, phone, washName, address, posts, services, logoPath, photoPaths, description, coverPath, success ->
                            vm.action(onSuccess = success) { submitWashApplication(contactName, phone, washName, address, posts, services, logoPath, photoPaths, description, coverPath) }
                        }, onBack = { business = false })
                    else AuthScreen(error, loading, { phone, password -> vm.signIn(phone, password) },
                        { name, phone, password -> vm.action { register(name, phone, password) } }, { role -> vm.action { signInDemo(role) } },
                        onBusiness = { business = true })
                }
                if (pendingAccounts.isNotEmpty()) AlertDialog(onDismissRequest = { vm.dismissAccountPicker() },
                    title = { Text(stringResource(R.string.auth_pick_account)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            pendingAccounts.forEach { account ->
                                OutlinedCard(onClick = { vm.signInAs(account.id) }, enabled = !loading, shape = RoundedCornerShape(12.dp)) {
                                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(account.role.title, style = MaterialTheme.typography.titleSmall)
                                        Text(account.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { vm.dismissAccountPicker() }) { Text(stringResource(R.string.cancel)) } })
            }
            else key(state.currentUserId) { SignedInApp(state, vm, error, loading, bookingId, favoriteWashIds) }
        }
    }
}

private data class Destination(val route: String, val label: Int, val icon: ImageVector)
private val adminRoutes = listOf("applications" to AdminSection.APPLICATIONS, "platform" to AdminSection.WASHES, "complaints" to AdminSection.COMPLAINTS)
private fun destinations(role: Role) = when (role) {
    Role.CLIENT -> listOf(Destination("visits", R.string.nav_visits, Icons.Outlined.CalendarMonth), Destination("map", R.string.nav_map, Icons.Outlined.Map), Destination("profile", R.string.nav_profile, Icons.Outlined.PersonOutline))
    Role.OWNER -> listOf(Destination("washes", R.string.nav_washes, Icons.Outlined.WaterDrop), Destination("dashboard", R.string.nav_dashboard, Icons.Outlined.BarChart), Destination("clients", R.string.nav_clients, Icons.Outlined.Groups), Destination("profile", R.string.nav_profile, Icons.Outlined.PersonOutline))
    Role.EMPLOYEE -> listOf(Destination("employee", R.string.nav_visits, Icons.Outlined.CalendarMonth), Destination("scanner", R.string.nav_scanner, Icons.Outlined.QrCodeScanner), Destination("profile", R.string.nav_profile, Icons.Outlined.PersonOutline))
    Role.ADMIN -> listOf(Destination("applications", R.string.nav_applications, Icons.AutoMirrored.Outlined.FactCheck), Destination("platform", R.string.nav_washes, Icons.Outlined.WaterDrop), Destination("complaints", R.string.nav_complaints, Icons.Outlined.Report), Destination("profile", R.string.nav_profile, Icons.Outlined.PersonOutline))
}
private fun NavHostController.tab(route: String) {
    val start = graph.findStartDestination()
    if (route == start.route) {
        // A saved sibling stack can be indexed by the start destination. Restore the live root
        // entry directly so selecting Map cannot restore Visits or an old booking above it.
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
    val csvExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.action {
            val csv = exportOperationsCsv()
            withContext(Dispatchers.IO) {
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: error(context.getString(R.string.export_write_error))
                stream.bufferedWriter(Charsets.UTF_8).use { it.write("\uFEFF" + csv) }
            }
            Toast.makeText(context, R.string.export_saved, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(route) { vm.clearError() }
    LaunchedEffect(error) { if (error != null) snackbar.showSnackbar(error) }
    val scanCode: (String) -> Unit = scan@{ code ->
        // The camera can keep reading while the cashier reviews the dialog.
        // Preserve that selected visit until the cashier confirms or dismisses it.
        if (scannedAppointmentId != null) return@scan
        val parts = code.split(':')
        when {
            user.role == Role.EMPLOYEE && parts.size == 3 && parts[0] == "lanwash" && parts[1] in listOf("booking", "client") -> {
                val appointment = if (parts[1] == "booking") AppointmentSelection.nearestToday(
                    state.appointments.filter { it.id == parts[2] }, user.washId.orEmpty())
                    else AppointmentSelection.nearestToday(state.appointments, user.washId.orEmpty(), parts[2])
                if (appointment != null) scannedAppointmentId = appointment.id else vm.fail(context.getString(R.string.scanner_invalid))
            }
            else -> vm.fail(context.getString(R.string.scanner_invalid))
        }
    }
    val ownerContent: @Composable (OwnerSection) -> Unit = { section ->
        OwnerScreen(snapshot = state, section = section,
            onSection = { next -> if (next == OwnerSection.OVERVIEW) nav.tab("dashboard") else nav.navigate("owner/${next.name}") },
            onAddWash = { nav.navigate("owner/addWash") },
            onAddService = { washId, name, description, price, duration, extra, success -> vm.action(onSuccess = success) { addService(washId, name, description, price, duration, extra) } },
            onActivateNetwork = { name, success -> vm.action(onSuccess = success) { activateNetwork(name) } },
            onLoyaltyUpdate = { cashback, maxSpend, days, success -> vm.action(onSuccess = success) { updateLoyaltyRules(cashback, maxSpend, days) } },
            onAddEmployee = { washId, name, position, phone, password, success -> vm.action(onSuccess = success) { addEmployee(washId, name, position, phone, password) } },
            onEmployeeActive = { id, active -> vm.action { setEmployeeActive(id, active) } },
            onUpdateWashProfile = { washId, description, hours, coverPath, logoPath, success -> vm.action(onSuccess = success) { updateWashProfile(washId, description, hours, coverPath, logoPath) } },
            onRemoveWashCover = { washId -> vm.action { removeWashCover(washId) } },
            onUpdateServiceInfo = { id, name, description, price, duration, extra, enabled, success -> vm.action(onSuccess = success) { updateServiceInfo(id, name, description, price, duration, extra, enabled) } },
            onExport = { if (!loading) csvExporter.launch("lanwash-operations.csv") }, loading = loading, error = error)
    }
    Scaffold(Modifier.fillMaxSize(), snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
        if (tabs.any { it.route == route }) NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
            tabs.forEach { dest -> NavigationBarItem(selected = route == dest.route, onClick = { nav.tab(dest.route) },
                icon = { Icon(dest.icon, null, Modifier.size(23.dp)) }, label = { Text(stringResource(dest.label), style = MaterialTheme.typography.labelMedium) }) }
        }
    }) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).background(MaterialTheme.colorScheme.background)) {
            NavHost(nav, startDestination = start) {
                composable("map") { MapScreen(state, favoriteWashIds, { nav.navigate("wash/$it") }, { id -> vm.resetBooking(); nav.navigate("booking/$id") },
                    { id -> vm.action { toggleFavorite(id) } }) }
                composable("wash/{washId}") { e ->
                    val id = e.arguments?.getString("washId").orEmpty()
                    WashScreen(state, id, { nav.popBackStack() }, { vm.resetBooking(); nav.navigate("booking/$id") })
                }
                composable("booking/{washId}") { e ->
                    BookingScreen(snapshot = state, washId = e.arguments?.getString("washId").orEmpty(), createdBookingId = bookingId,
                        error = error, loading = loading, onBack = { nav.popBackStack() },
                        onSubmit = { washId, carId, services, time, bonus -> vm.book(washId, carId, services, time, bonus) { booking ->
                            val wash = state.washes.find { it.id == booking.washId }
                            val text = Instant.ofEpochMilli(time).atZone(WashTime.zone).format(DateTimeFormatter.ofPattern("dd.MM · HH:mm"))
                            VisitReminder.schedule(context, booking.id, time, "${wash?.name} · $text")
                            if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } }, onVisits = { nav.navigate("visits") { popUpTo("map"); launchSingleTop = true } },
                        onMap = { nav.popBackStack("map", false) }, onQr = { nav.navigate("qr/$it") }, onGarage = { nav.navigate("garage") })
                }
                composable("visits") {
                    VisitsWalletScreen(state, onCancelBooking = { id, success -> vm.action(onSuccess = success) { cancelAppointment(id); VisitReminder.cancel(context, id) } },
                        onQr = { nav.navigate("qr/$it") }, onMap = { nav.tab("map") },
                        onPurchaseSubscription = { vm.action { purchaseSubscription(it) } }, onSubmitReceipt = { washId, amount, photoUri, success -> vm.action(onSuccess = success) {
                            val repository = this
                            saveReceiptWithPhoto(
                                File(context.filesDir, "receipts"), photoUri,
                                openInput = { uri -> context.contentResolver.openInputStream(Uri.parse(uri)) },
                                isReferenced = { path -> repository.snapshot.first { it.ready }.receiptClaims.any { it.photoPath == path } },
                                submit = { path -> repository.submitReceipt(washId, amount, path) },
                            )
                        } }, onUseSubscription = { id, subscription, success -> vm.action(onSuccess = success) { useSubscription(id, subscription) } },
                        loading = loading, error = error)
                }
                composable("profile") {
                    ProfileScreen(state, { nav.navigate("garage") }, { vm.action { setTheme(it) } },
                        { current, next, success -> vm.action(onSuccess = success) { changePassword(current, next) } },
                        { name, phone, success -> vm.action(onSuccess = success) { updateProfile(name, phone) } }, { vm.action { signOut() } }, { nav.navigate("qr/personal") }, error, loading = loading)
                }
                composable("garage") {
                    GarageScreen(state, { nav.popBackStack() }, { brand, model, plate, region, success -> vm.action(onSuccess = success) { addCar(brand, model, plate, region) } },
                        { vm.action { setDefaultCar(it) } }, { id, success -> vm.action(onSuccess = success) { deleteCar(id) } }, error, loading)
                }
                composable("qr/{id}") { e -> QrScreen(state, e.arguments?.getString("id").takeUnless { it == "personal" }, { nav.popBackStack() }) }
                composable("dashboard") { ownerContent(OwnerSection.OVERVIEW) }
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
                                scope.launch { snackbar.showSnackbar(context.getString(R.string.business_application_sent)) }
                            }) { submitWashApplication(name, phone, washName, address, posts, services, logo, photos, description, cover) }
                        })
                }
                composable("employee") { EmployeeScreen(state, EmployeeSection.BOOKINGS, onSection = { nav.navigate("receipts") }, onScan = { nav.tab("scanner") },
                    onComplete = { id, quote, success -> vm.action(onSuccess = success) { completeAppointment(id, expectedQuote = quote); VisitReminder.cancel(context, id) } }, onDecideReceipt = { id, approve, success -> vm.action(onSuccess = success) { decideReceipt(id, approve) } }, loading = loading, error = error) }
                composable("receipts") { EmployeeScreen(state, EmployeeSection.RECEIPTS, onSection = { nav.popBackStack() }, onScan = { nav.navigate("scanner") },
                        onComplete = { id, quote, success -> vm.action(onSuccess = success) { completeAppointment(id, expectedQuote = quote) } }, onDecideReceipt = { id, approve, success -> vm.action(onSuccess = success) { decideReceipt(id, approve) } }, loading = loading, error = error) }
                composable("scanner") { ScannerScreen(state, { nav.popBackStack() }) { scanCode(it) } }
                adminRoutes.forEach { (r, section) ->
                    composable(r) { AdminScreen(state, section,
                        { id, published -> vm.action { setWashPublished(id, published) } }, { vm.action { resolveComplaint(it) } },
                        onDecideWashApplication = { id, approve, reason, latitude, longitude, success ->
                            vm.action(onSuccess = success) { decideWashApplication(id, approve, reason, latitude, longitude) } },
                        loading = loading, error = error) }
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    val scanned = state.appointments.find { it.id == scannedAppointmentId }
    if (scanned != null) PaymentConfirmation(state, scanned, { scannedAppointmentId = null }, loading, error) { quote ->
        vm.action(onSuccess = { scannedAppointmentId = null; nav.tab("employee") }) {
            completeAppointment(scanned.id, expectedQuote = quote)
            VisitReminder.cancel(context, scanned.id)
        }
    }
}
