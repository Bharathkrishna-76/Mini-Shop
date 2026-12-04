package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.admin.AdminControlScreen
import com.example.admin.AdminDashboardScreen
import com.example.admin.AdminWorkspaceViewModel
import com.example.analytics.AnalyticsScreen
import com.example.auth.AuthRouteState
import com.example.auth.AuthViewModel
import com.example.auth.BiometricUnlockScreen
import com.example.auth.LoginScreen
import com.example.auth.MaintenanceLockScreen
import com.example.auth.SplashScreen
import com.example.auth.authStateFlow
import com.example.billing.BillHistoryScreen
import com.example.billing.NewBillScreen
import com.example.firebase.AdminAccount
import com.example.firebase.AdminStatus
import com.example.firebase.AppConfig
import com.example.firebase.BillPulseRepository
import com.example.firebase.FirebaseClient
import com.example.firebase.UiState
import com.example.firebase.Worker
import com.example.firebase.WorkerStatus
import com.example.firebase.Workspace
import com.example.product.ProductMasterScreen
import com.example.profile.ProfileScreen
import com.example.reports.ReportsScreen
import com.example.settings.SettingsScreen
import com.example.share.InviteShareApkDialog
import com.example.shop.ShopManagementScreen
import com.example.superadmin.SuperAdminShell
import com.example.theme.BillPulseTheme
import com.example.theme.ThemePreferences
import com.example.theme.ThemeViewModel
import com.example.theme.UserSettingsState
import com.example.update.AppUpdateDetailsDialog
import com.example.update.AppUpdateNotificationBanner
import com.example.update.AppUpdateSeverity
import com.example.update.rememberAppUpdateController
import com.example.worker.FirstLoginPhotoScreen
import com.example.worker.WorkerDashboardScreen
import com.example.worker.WorkerManagementScreen
import com.example.worker.WorkerWorkspaceViewModel
import com.google.firebase.auth.FirebaseUser
import kotlinx.serialization.Serializable

// --- Type-Safe Navigation Compose Destinations ---
sealed interface AdminDest {
    @Serializable data object Dashboard : AdminDest
    @Serializable data object Shops : AdminDest
    @Serializable data object Workers : AdminDest
    @Serializable data object Products : AdminDest
    @Serializable data object History : AdminDest
    @Serializable data object Analytics : AdminDest
    @Serializable data object Reports : AdminDest
    @Serializable data object Control : AdminDest
    @Serializable data object Profile : AdminDest
    @Serializable data object Settings : AdminDest
}

sealed interface WorkerDest {
    @Serializable data object Dashboard : WorkerDest
    @Serializable data object NewBill : WorkerDest
    @Serializable data object History : WorkerDest
    @Serializable data object Profile : WorkerDest
    @Serializable data object Settings : WorkerDest
}

private data class NavTabItem<T : Any>(
    val route: T,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

@Composable
fun BillPulseApp() {
    val context = LocalContext.current
    val appContext = context.applicationContext

    val repository = remember { BillPulseRepository(appContext) }
    val auth = remember { FirebaseClient.getAuth() }
    val prefs = remember { ThemePreferences(appContext) }

    val themeViewModel: ThemeViewModel = viewModel(
        factory = viewModelFactory {
            initializer { ThemeViewModel(prefs) }
        }
    )
    val authViewModel: AuthViewModel = viewModel(
        factory = viewModelFactory {
            initializer { AuthViewModel(repository, auth, appContext) }
        }
    )

    val settings by themeViewModel.settings.collectAsStateWithLifecycle()
    val routeState by authViewModel.routeState.collectAsStateWithLifecycle()
    val authLoading by authViewModel.authLoading.collectAsStateWithLifecycle()
    val authError by authViewModel.authError.collectAsStateWithLifecycle()

    LaunchedEffect(auth, settings.biometricEnabled) {
        auth.authStateFlow().collect { user ->
            authViewModel.onAuthStateUpdated(user, settings.biometricEnabled)
        }
    }

    // Observe remote kill-switch & maintenance recovery whenever signed in past splash/gate
    val sessionUid = when (val st = routeState) {
        AuthRouteState.Splash,
        AuthRouteState.Unauthenticated,
        is AuthRouteState.BiometricGate -> null
        else -> auth.currentUser?.uid
    }
    var latestAppConfig by remember(sessionUid) { mutableStateOf(AppConfig()) }
    val appScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(sessionUid) {
        if (sessionUid != null) {
            // Immediate server check so remote kill-switch takes effect right away on startup
            repository.fetchAppConfigFromServer().getOrNull()?.let { fresh ->
                latestAppConfig = fresh
                authViewModel.checkGlobalKillSwitch(fresh, authViewModel.routeState.value)
            }
            repository.observeAppConfig().collect { config ->
                latestAppConfig = config
                authViewModel.checkGlobalKillSwitch(config, authViewModel.routeState.value)
            }
        }
    }
    LaunchedEffect(sessionUid, latestAppConfig, routeState) {
        if (sessionUid != null) {
            authViewModel.checkGlobalKillSwitch(latestAppConfig, routeState)
        }
    }
    // Re-verify Super Admin Remote Kill-Switch from server every time app returns to foreground
    DisposableEffect(lifecycleOwner, sessionUid) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && sessionUid != null) {
                appScope.launch {
                    repository.fetchAppConfigFromServer().getOrNull()?.let { fresh ->
                        latestAppConfig = fresh
                        authViewModel.checkGlobalKillSwitch(fresh, authViewModel.routeState.value)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val blockedWorkspaceOwnerId = (routeState as? AuthRouteState.MaintenanceBlocked)
        ?.takeIf { !it.isGlobal }
        ?.workspaceOwnerId
    LaunchedEffect(blockedWorkspaceOwnerId) {
        val ownerId = blockedWorkspaceOwnerId
        if (!ownerId.isNullOrBlank()) {
            repository.observeWorkspace(ownerId).collect { ws ->
                authViewModel.checkWorkspaceKillSwitch(ws, authViewModel.routeState.value)
            }
        }
    }

    BillPulseTheme(
        palette = settings.palette,
        themeMode = settings.themeMode
    ) {
        when (val state = routeState) {
            AuthRouteState.Splash -> {
                SplashScreen(
                    onFinished = {
                        authViewModel.onSplashComplete(settings.biometricEnabled)
                    }
                )
            }

            AuthRouteState.Unauthenticated -> {
                LaunchedEffect(Unit) {
                    authViewModel.attemptAutoSignIn(context)
                }
                LoginScreen(
                    termsAccepted = settings.termsAccepted,
                    isLoading = authLoading,
                    errorMessage = authError,
                    onAcceptTerms = { themeViewModel.setTermsAccepted(true) },
                    onGoogleSignIn = { authViewModel.onGoogleSignInClicked(context) },
                    onClearError = { authViewModel.clearError() }
                )
            }

            is AuthRouteState.BiometricGate -> {
                BiometricUnlockScreen(
                    userEmail = state.user.email ?: "Account",
                    onUnlocked = { authViewModel.onBiometricVerified() },
                    onSignOut = { authViewModel.signOut(context) }
                )
            }

            is AuthRouteState.ResolvingRole -> {
                FullScreenLoader("Verifying workspace role...")
            }

            is AuthRouteState.MaintenanceBlocked -> {
                MaintenanceLockScreen(
                    message = state.message,
                    onRetry = { authViewModel.refreshSession() },
                    onSignOut = { authViewModel.signOut(context) }
                )
            }

            is AuthRouteState.SuperAdminReady -> {
                key(state.user.uid) {
                    SuperAdminShell(
                        user = state.user,
                        initialWorkspace = state.workspace,
                        repository = repository,
                        settings = settings,
                        themeViewModel = themeViewModel,
                        onSignOut = { authViewModel.signOut(context) }
                    )
                }
            }

            is AuthRouteState.AdminReady -> {
                key(state.user.uid) {
                    AdminShell(
                        user = state.user,
                        initialWorkspace = state.workspace,
                        adminAccount = state.adminAccount,
                        repository = repository,
                        settings = settings,
                        themeViewModel = themeViewModel,
                        onGlobalMaintenance = { cfg ->
                            authViewModel.checkGlobalKillSwitch(cfg, authViewModel.routeState.value)
                        },
                        onAdminDeactivated = { authViewModel.refreshSession() },
                        onSignOut = { authViewModel.signOut(context) }
                    )
                }
            }

            is AuthRouteState.WorkerFirstLoginPhoto -> {
                key(state.user.uid, state.worker.id) {
                    val workerVm: WorkerWorkspaceViewModel = viewModel(
                        key = "worker_first_${state.user.uid}_${state.worker.id}",
                        factory = viewModelFactory {
                            initializer { WorkerWorkspaceViewModel(repository, state.worker) }
                        }
                    )
                    val isBusy by workerVm.isBusy.collectAsStateWithLifecycle()
                    val msg by workerVm.message.collectAsStateWithLifecycle()

                    FirstLoginPhotoScreen(
                        worker = state.worker,
                        isBusy = isBusy,
                        errorMessage = msg,
                        onCaptureCompleted = { uri ->
                            workerVm.uploadCapturedPhoto(context, uri) {
                                authViewModel.refreshSession()
                            }
                        },
                        onSignOut = { authViewModel.signOut(context) }
                    )
                }
            }

            is AuthRouteState.WorkerReady -> {
                key(state.user.uid, state.worker.id) {
                    WorkerShell(
                        user = state.user,
                        initialWorker = state.worker,
                        repository = repository,
                        settings = settings,
                        themeViewModel = themeViewModel,
                        onGlobalMaintenance = { cfg ->
                            authViewModel.checkGlobalKillSwitch(cfg, authViewModel.routeState.value)
                        },
                        onWorkspaceMaintenance = { ws ->
                            authViewModel.checkWorkspaceKillSwitch(
                                ws,
                                AuthRouteState.WorkerReady(state.user, state.worker)
                            )
                        },
                        onWorkerDeactivated = { authViewModel.refreshSession() },
                        onSignOut = { authViewModel.signOut(context) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FullScreenLoader(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(14.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AdminShell(
    user: FirebaseUser,
    initialWorkspace: Workspace,
    adminAccount: AdminAccount?,
    repository: BillPulseRepository,
    settings: UserSettingsState,
    themeViewModel: ThemeViewModel,
    onGlobalMaintenance: (AppConfig) -> Unit,
    onAdminDeactivated: () -> Unit,
    onSignOut: () -> Unit
) {
    var liveAdminAccount by remember(adminAccount?.id) { mutableStateOf(adminAccount) }
    LaunchedEffect(adminAccount?.id) {
        val adminId = adminAccount?.id
        if (!adminId.isNullOrBlank()) {
            repository.observeAdminAccount(adminId).collect { latest ->
                liveAdminAccount = latest
                if (latest == null || !latest.isAccessAllowed()) {
                    onAdminDeactivated()
                }
            }
        }
    }
    LaunchedEffect(liveAdminAccount) {
        val acct = liveAdminAccount
        if (acct != null) {
            if (!com.example.firebase.FirebaseServerClock.isSynced) {
                repository.syncFirebaseServerTimeMillis()
            }
            if (!acct.isAccessAllowed(com.example.firebase.FirebaseServerClock.nowMillis())) {
                onAdminDeactivated()
            } else if (acct.licenseExpiresAtMillis > 0L) {
                var lastResyncElapsed = System.nanoTime() / 1_000_000L
                while (true) {
                    val nowServerMillis = com.example.firebase.FirebaseServerClock.nowMillis()
                    val remaining = acct.licenseExpiresAtMillis - nowServerMillis
                    if (remaining <= 0L) {
                        onAdminDeactivated()
                        break
                    }
                    kotlinx.coroutines.delay(remaining.coerceAtMost(30_000L) + 250L)
                    val elapsedNow = System.nanoTime() / 1_000_000L
                    val wallClockTampered = com.example.firebase.FirebaseServerClock.detectLiveWallClockTampering()
                    if (wallClockTampered ||
                        elapsedNow - lastResyncElapsed >= com.example.firebase.FirebaseServerClock.PERIODIC_RESYNC_INTERVAL_MILLIS
                    ) {
                        repository.syncFirebaseServerTimeMillis()
                        lastResyncElapsed = elapsedNow
                    }
                    if (!acct.isAccessAllowed(com.example.firebase.FirebaseServerClock.nowMillis())) {
                        onAdminDeactivated()
                        break
                    }
                }
            }
        }
    }

    val adminVm: AdminWorkspaceViewModel = viewModel(
        key = "admin_${user.uid}",
        factory = viewModelFactory {
            initializer { AdminWorkspaceViewModel(repository, user.uid) }
        }
    )

    val liveWorkspace by adminVm.workspace.collectAsStateWithLifecycle()
    val workspace = liveWorkspace ?: initialWorkspace
    val appConfig by adminVm.appConfig.collectAsStateWithLifecycle()
    val shopsState by adminVm.shopsState.collectAsStateWithLifecycle()
    val workersState by adminVm.workersState.collectAsStateWithLifecycle()
    val catalogState by adminVm.catalogState.collectAsStateWithLifecycle()
    val salesState by adminVm.salesState.collectAsStateWithLifecycle()
    val auditLogsState by adminVm.auditLogsState.collectAsStateWithLifecycle()
    val actionMessage by adminVm.actionMessage.collectAsStateWithLifecycle()

    val shops = (shopsState as? UiState.Success)?.data.orEmpty()
    val workers = (workersState as? UiState.Success)?.data.orEmpty()
    val catalog = (catalogState as? UiState.Success)?.data.orEmpty()
    val sales = (salesState as? UiState.Success)?.data.orEmpty()
    val auditLogs = (auditLogsState as? UiState.Success)?.data.orEmpty()
    val updateController = rememberAppUpdateController(
        repository = repository,
        appConfig = appConfig,
        autoPromptOnStartup = true
    )

    LaunchedEffect(appConfig) {
        if (appConfig.maintenanceMode) {
            onGlobalMaintenance(appConfig)
        }
    }

    var showInviteShareApk by remember { mutableStateOf(false) }

    if (updateController.showDetailsDialog) {
        AppUpdateDetailsDialog(
            report = updateController.report,
            isChecking = updateController.isChecking,
            onCheckNow = updateController::checkNow,
            onDismiss = updateController::dismissDetails,
            isMandatory = updateController.report.severity == AppUpdateSeverity.REQUIRED_UPDATE,
            autoStartInstall = updateController.autoStartInstallInDialog,
            onAutoStartConsumed = updateController::consumeAutoStartInstall
        )
    }

    if (showInviteShareApk) {
        InviteShareApkDialog(
            businessName = workspace.businessName,
            downloadUrl = updateController.report.downloadUrl,
            allowAdminInviteRole = false,
            onDismiss = { showInviteShareApk = false }
        )
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(actionMessage) {
        val msg = actionMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            adminVm.clearMessage()
        }
    }
    val adminSyncError = listOf(shopsState, workersState, catalogState, salesState, auditLogsState)
        .filterIsInstance<UiState.Error>()
        .firstOrNull()?.message
    LaunchedEffect(adminSyncError) {
        if (!adminSyncError.isNullOrBlank()) {
            snackbarHostState.showSnackbar("Sync notice: $adminSyncError")
        }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val topLevelTabs = remember {
        listOf(
            NavTabItem(AdminDest.Dashboard, "Home", Icons.Filled.Dashboard, "nav_admin_home"),
            NavTabItem(AdminDest.History, "History", Icons.Filled.History, "nav_admin_history"),
            NavTabItem(AdminDest.Analytics, "Analytics", Icons.Filled.Analytics, "nav_admin_analytics"),
            NavTabItem(AdminDest.Profile, "Profile", Icons.Filled.Person, "nav_admin_profile"),
            NavTabItem(AdminDest.Settings, "Settings", Icons.Filled.Settings, "nav_admin_settings")
        )
    }

    fun navigateTopTab(route: AdminDest) {
        if (route == AdminDest.Dashboard) {
            if (currentDest?.hasRoute(AdminDest.Dashboard::class) == true) return
            val popped = navController.popBackStack(AdminDest.Dashboard, inclusive = false)
            if (!popped) {
                navController.navigate(AdminDest.Dashboard) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        } else {
            navController.navigate(route) {
                popUpTo(AdminDest.Dashboard) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    fun navigateSubRoute(route: AdminDest) {
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    val navigateBackToDashboard: () -> Unit = {
        if (navController.previousBackStackEntry != null) {
            navController.popBackStack()
        } else {
            navigateTopTab(AdminDest.Dashboard)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        val navHostBottomInsets = if (useRail) {
            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        } else {
            WindowInsets(0.dp)
        }

        Scaffold(
            contentWindowInsets = WindowInsets(0.dp),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = if (useRail) Modifier.windowInsetsPadding(navHostBottomInsets) else Modifier
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        topLevelTabs.forEach { tab ->
                            val selected = currentDest?.hierarchy?.any {
                                it.hasRoute(tab.route::class)
                            } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopTab(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = {
                                    Text(
                                        text = tab.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(min = 80.dp, max = 104.dp)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Vertical + WindowInsetsSides.Start
                                )
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Spacer(Modifier.height(12.dp))
                            topLevelTabs.forEach { tab ->
                                val selected = currentDest?.hierarchy?.any {
                                    it.hasRoute(tab.route::class)
                                } == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(navHostBottomInsets)
                ) {
                    val rep = updateController.report
                    if (rep.severity == AppUpdateSeverity.UPDATE_AVAILABLE ||
                        rep.severity == AppUpdateSeverity.REQUIRED_UPDATE
                    ) {
                        AppUpdateNotificationBanner(
                            report = rep,
                            onOpenDetails = updateController::openDetails,
                            onUpdateNow = updateController::openAndStartLiveUpdate,
                            modifier = Modifier
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    NavHost(
                        navController = navController,
                        startDestination = AdminDest.Dashboard,
                        modifier = Modifier.weight(1f)
                    ) {
                    composable<AdminDest.Dashboard> {
                        AdminDashboardScreen(
                            workspace = workspace,
                            shops = shops,
                            workers = workers,
                            sales = sales,
                            onNavigateShops = { navigateSubRoute(AdminDest.Shops) },
                            onNavigateWorkers = { navigateSubRoute(AdminDest.Workers) },
                            onNavigateProducts = { navigateSubRoute(AdminDest.Products) },
                            onNavigateAnalytics = { navigateTopTab(AdminDest.Analytics) },
                            onNavigateReports = { navigateSubRoute(AdminDest.Reports) },
                            onNavigateAdminControl = { navigateSubRoute(AdminDest.Control) },
                            onNavigateHistory = { navigateTopTab(AdminDest.History) },
                            adminAccount = liveAdminAccount,
                            updateReport = updateController.report,
                            isCheckingUpdate = updateController.isChecking,
                            onCheckUpdate = updateController::checkNow,
                            onOpenUpdateDetails = updateController::openDetails,
                            onOpenInviteShareApk = { showInviteShareApk = true }
                        )
                    }
                    composable<AdminDest.Shops> {
                        ShopManagementScreen(
                            shops = shops,
                            workers = workers,
                            sales = sales,
                            onAddShop = adminVm::addShop,
                            onUpdateShop = adminVm::updateShop,
                            onToggleStatus = adminVm::toggleShopStatus,
                            onRequestDeleteShop = adminVm::requestShopDelete,
                            onCancelDeleteRequest = adminVm::cancelShopDeleteRequest,
                            onDeleteShop = adminVm::deleteShop,
                            onBack = navigateBackToDashboard
                        )
                    }
                    composable<AdminDest.Workers> {
                        val blockedEmails = remember(workspace.ownerEmail, user.email) {
                            listOfNotNull(
                                workspace.ownerEmail,
                                user.email,
                                BillPulseRepository.SUPER_ADMIN_EMAIL
                            ).filter { it.isNotBlank() }.toSet()
                        }
                        WorkerManagementScreen(
                            workers = workers,
                            shops = shops,
                            onAddWorker = adminVm::addWorker,
                            onUpdateWorker = adminVm::updateWorker,
                            onResetPin = adminVm::resetWorkerPin,
                            onToggleStatus = adminVm::toggleWorkerStatus,
                            blockedEmails = blockedEmails,
                            onRequestDeleteWorker = adminVm::requestWorkerDelete,
                            onCancelDeleteRequest = adminVm::cancelWorkerDeleteRequest,
                            onDeleteWorker = adminVm::deleteWorker,
                            onBack = navigateBackToDashboard
                        )
                    }
                    composable<AdminDest.Products> {
                        ProductMasterScreen(
                            items = catalog,
                            onAddItem = adminVm::addCatalogItem,
                            onUpdateItem = adminVm::updateCatalogItem,
                            onSetActive = adminVm::setCatalogItemActive,
                            onBack = navigateBackToDashboard
                        )
                    }
                    composable<AdminDest.History> {
                        BillHistoryScreen(
                            sales = sales,
                            title = "Enterprise Billing History"
                        )
                    }
                    composable<AdminDest.Analytics> {
                        AnalyticsScreen(
                            sales = sales,
                            shops = shops,
                            workers = workers
                        )
                    }
                    composable<AdminDest.Reports> {
                        ReportsScreen(
                            sales = sales,
                            onBack = navigateBackToDashboard
                        )
                    }
                    composable<AdminDest.Control> {
                        AdminControlScreen(
                            workspace = workspace,
                            appConfig = appConfig,
                            auditLogs = auditLogs,
                            onToggleWorkspaceMaintenance = adminVm::setWorkspaceMaintenance,
                            onToggleGlobalKillSwitch = adminVm::setGlobalKillSwitch,
                            onRunDailyBackup = adminVm::triggerDailyBackup,
                            isSuperAdmin = false,
                            onBack = navigateBackToDashboard,
                            updateReport = updateController.report,
                            isCheckingUpdate = updateController.isChecking,
                            onCheckUpdate = updateController::checkNow,
                            onResetWorkspaceData = adminVm::resetWorkspaceData
                        )
                    }
                    composable<AdminDest.Profile> {
                        val licLabel = liveAdminAccount?.let {
                            val clockBadge = if (it.isCloudClockVerified()) " • Cloud Clock" else ""
                            " • ${it.effectiveLicenseStatus().label} (${it.daysRemaining()}d$clockBadge)"
                        }.orEmpty()
                        ProfileScreen(
                            displayName = user.displayName ?: workspace.ownerName,
                            email = user.email ?: workspace.ownerEmail,
                            roleLabel = "Administrator • ${workspace.businessName}$licLabel",
                            worker = null,
                            isBusy = false,
                            onUploadPhoto = null,
                            onChangePin = null,
                            onSignOut = onSignOut
                        )
                    }
                    composable<AdminDest.Settings> {
                        SettingsScreen(
                            settings = settings,
                            onSelectPalette = themeViewModel::setPalette,
                            onSelectThemeMode = themeViewModel::setThemeMode,
                            onToggleBiometric = themeViewModel::setBiometricEnabled,
                            onToggleNotifications = themeViewModel::setNotificationsEnabled,
                            onAcceptTerms = { themeViewModel.setTermsAccepted(true) },
                            appConfig = appConfig,
                            updateReport = updateController.report,
                            isCheckingUpdate = updateController.isChecking,
                            onCheckUpdate = updateController::checkNow,
                            isSuperAdmin = false,
                            onResetWorkspaceData = adminVm::resetWorkspaceData,
                            showInviteShareApk = true,
                            inviteBusinessName = workspace.businessName,
                            inviteDownloadUrl = updateController.report.downloadUrl
                        )
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkerShell(
    user: FirebaseUser,
    initialWorker: Worker,
    repository: BillPulseRepository,
    settings: UserSettingsState,
    themeViewModel: ThemeViewModel,
    onGlobalMaintenance: (AppConfig) -> Unit,
    onWorkspaceMaintenance: (Workspace) -> Unit,
    onWorkerDeactivated: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val workerVm: WorkerWorkspaceViewModel = viewModel(
        key = "worker_${user.uid}_${initialWorker.id}",
        factory = viewModelFactory {
            initializer { WorkerWorkspaceViewModel(repository, initialWorker) }
        }
    )

    val worker by workerVm.workerState.collectAsStateWithLifecycle()
    val workerDeleted by workerVm.workerDeleted.collectAsStateWithLifecycle()
    val shop by workerVm.shopState.collectAsStateWithLifecycle()
    val catalogState by workerVm.catalogState.collectAsStateWithLifecycle()
    val salesState by workerVm.salesState.collectAsStateWithLifecycle()
    val appConfig by workerVm.appConfig.collectAsStateWithLifecycle()
    val isBusy by workerVm.isBusy.collectAsStateWithLifecycle()
    val message by workerVm.message.collectAsStateWithLifecycle()
    val updateController = rememberAppUpdateController(
        repository = repository,
        appConfig = appConfig,
        autoPromptOnStartup = true
    )

    LaunchedEffect(appConfig) {
        if (appConfig.maintenanceMode) {
            onGlobalMaintenance(appConfig)
        }
    }

    if (updateController.showDetailsDialog) {
        AppUpdateDetailsDialog(
            report = updateController.report,
            isChecking = updateController.isChecking,
            onCheckNow = updateController::checkNow,
            onDismiss = updateController::dismissDetails,
            isMandatory = updateController.report.severity == AppUpdateSeverity.REQUIRED_UPDATE,
            autoStartInstall = updateController.autoStartInstallInDialog,
            onAutoStartConsumed = updateController::consumeAutoStartInstall
        )
    }

    // Live check on worker existence/status: immediately revoke session if Admin deletes or deactivates this worker
    LaunchedEffect(worker.status, workerDeleted) {
        if (workerDeleted || worker.statusEnum() == WorkerStatus.INACTIVE) {
            onWorkerDeactivated()
        }
    }

    // Live check on Admin workspace maintenance kill-switch
    LaunchedEffect(worker.ownerId) {
        if (worker.ownerId.isNotBlank()) {
            repository.observeWorkspace(worker.ownerId).collect { ws ->
                if (ws != null && ws.maintenanceMode) {
                    onWorkspaceMaintenance(ws)
                }
            }
        }
    }

    val catalog = (catalogState as? UiState.Success)?.data.orEmpty()
    val sales = (salesState as? UiState.Success)?.data.orEmpty()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        val msg = message
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            workerVm.clearMessage()
        }
    }
    val workerSyncError = listOf(catalogState, salesState)
        .filterIsInstance<UiState.Error>()
        .firstOrNull()?.message
    LaunchedEffect(workerSyncError) {
        if (!workerSyncError.isNullOrBlank()) {
            snackbarHostState.showSnackbar("Sync notice: $workerSyncError")
        }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val tabs = remember {
        listOf(
            NavTabItem(WorkerDest.Dashboard, "Home", Icons.Filled.Dashboard, "nav_worker_home"),
            NavTabItem(WorkerDest.NewBill, "Bill", Icons.Filled.Receipt, "nav_worker_bill"),
            NavTabItem(WorkerDest.History, "History", Icons.Filled.History, "nav_worker_history"),
            NavTabItem(WorkerDest.Profile, "Profile", Icons.Filled.Person, "nav_worker_profile"),
            NavTabItem(WorkerDest.Settings, "Settings", Icons.Filled.Settings, "nav_worker_settings")
        )
    }

    fun navigateTab(route: WorkerDest) {
        if (route == WorkerDest.Dashboard) {
            if (currentDest?.hasRoute(WorkerDest.Dashboard::class) == true) return
            val popped = navController.popBackStack(WorkerDest.Dashboard, inclusive = false)
            if (!popped) {
                navController.navigate(WorkerDest.Dashboard) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        } else {
            navController.navigate(route) {
                popUpTo(WorkerDest.Dashboard) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        val navHostBottomInsets = if (useRail) {
            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        } else {
            WindowInsets(0.dp)
        }

        Scaffold(
            contentWindowInsets = WindowInsets(0.dp),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = if (useRail) Modifier.windowInsetsPadding(navHostBottomInsets) else Modifier
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hierarchy?.any {
                                it.hasRoute(tab.route::class)
                            } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTab(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = {
                                    Text(
                                        text = tab.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(min = 80.dp, max = 104.dp)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Vertical + WindowInsetsSides.Start
                                )
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Spacer(Modifier.height(12.dp))
                            tabs.forEach { tab ->
                                val selected = currentDest?.hierarchy?.any {
                                    it.hasRoute(tab.route::class)
                                } == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(navHostBottomInsets)
                ) {
                    val rep = updateController.report
                    if (rep.severity == AppUpdateSeverity.UPDATE_AVAILABLE ||
                        rep.severity == AppUpdateSeverity.REQUIRED_UPDATE
                    ) {
                        AppUpdateNotificationBanner(
                            report = rep,
                            onOpenDetails = updateController::openDetails,
                            onUpdateNow = updateController::openAndStartLiveUpdate,
                            modifier = Modifier
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    NavHost(
                        navController = navController,
                        startDestination = WorkerDest.Dashboard,
                        modifier = Modifier.weight(1f)
                    ) {
                    composable<WorkerDest.Dashboard> {
                        WorkerDashboardScreen(
                            worker = worker,
                            shop = shop,
                            sales = sales,
                            onCreateNewBill = { navigateTab(WorkerDest.NewBill) },
                            updateReport = updateController.report,
                            isCheckingUpdate = updateController.isChecking,
                            onCheckUpdate = updateController::checkNow,
                            onOpenUpdateDetails = updateController::openDetails
                        )
                    }
                    composable<WorkerDest.NewBill> {
                        val activeShop = shop ?: com.example.firebase.Shop(
                            id = worker.shopId,
                            ownerId = worker.ownerId,
                            shopName = worker.shopName,
                            memberEmails = listOf(worker.email)
                        )
                        NewBillScreen(
                            shops = listOf(activeShop),
                            lockedShop = activeShop,
                            catalogItems = catalog,
                            onSubmitBill = { _, itemName, cat, qty, price, disc, mode, notes, onSuccess ->
                                workerVm.createBill(itemName, cat, qty, price, disc, mode, notes, onSuccess)
                            }
                        )
                    }
                    composable<WorkerDest.History> {
                        BillHistoryScreen(
                            sales = sales,
                            title = "${worker.shopName} Bills"
                        )
                    }
                    composable<WorkerDest.Profile> {
                        ProfileScreen(
                            displayName = worker.name,
                            email = worker.email,
                            roleLabel = "Worker",
                            worker = worker,
                            isBusy = isBusy,
                            onUploadPhoto = { uri -> workerVm.uploadCapturedPhoto(context, uri) },
                            onChangePin = workerVm::updatePin,
                            onSignOut = onSignOut
                        )
                    }
                    composable<WorkerDest.Settings> {
                        SettingsScreen(
                            settings = settings,
                            onSelectPalette = themeViewModel::setPalette,
                            onSelectThemeMode = themeViewModel::setThemeMode,
                            onToggleBiometric = themeViewModel::setBiometricEnabled,
                            onToggleNotifications = themeViewModel::setNotificationsEnabled,
                            onAcceptTerms = { themeViewModel.setTermsAccepted(true) },
                            appConfig = appConfig,
                            updateReport = updateController.report,
                            isCheckingUpdate = updateController.isChecking,
                            onCheckUpdate = updateController::checkNow,
                            isSuperAdmin = false,
                            showInviteShareApk = false
                        )
                    }
                    }
                }
            }
        }
    }
}
