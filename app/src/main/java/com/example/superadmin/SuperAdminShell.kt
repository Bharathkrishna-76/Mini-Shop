package com.example.superadmin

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SupervisorAccount
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.admin.AdminControlScreen
import com.example.analytics.AnalyticsScreen
import com.example.billing.BillHistoryScreen
import com.example.firebase.BillPulseRepository
import com.example.firebase.UiState
import com.example.firebase.Workspace
import com.example.product.ProductMasterScreen
import com.example.profile.ProfileScreen
import com.example.reports.ReportsScreen
import com.example.settings.SettingsScreen
import com.example.share.InviteShareApkDialog
import com.example.shop.ShopManagementScreen
import com.example.theme.ThemeViewModel
import com.example.theme.UserSettingsState
import com.example.update.AppUpdateDetailsDialog
import com.example.update.AppUpdateNotificationBanner
import com.example.update.AppUpdateSeverity
import com.example.update.rememberAppUpdateController
import com.example.worker.WorkerManagementScreen
import com.google.firebase.auth.FirebaseUser
import kotlinx.serialization.Serializable

sealed interface SuperAdminDest {
    @Serializable data object Dashboard : SuperAdminDest
    @Serializable data object Admins : SuperAdminDest
    @Serializable data object Shops : SuperAdminDest
    @Serializable data object Workers : SuperAdminDest
    @Serializable data object Products : SuperAdminDest
    @Serializable data object History : SuperAdminDest
    @Serializable data object Analytics : SuperAdminDest
    @Serializable data object Reports : SuperAdminDest
    @Serializable data object Control : SuperAdminDest
    @Serializable data object Profile : SuperAdminDest
    @Serializable data object Settings : SuperAdminDest
}

private data class SuperAdminTabItem(
    val route: SuperAdminDest,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

@Composable
fun SuperAdminShell(
    user: FirebaseUser,
    initialWorkspace: Workspace,
    repository: BillPulseRepository,
    settings: UserSettingsState,
    themeViewModel: ThemeViewModel,
    onSignOut: () -> Unit
) {
    val superVm: SuperAdminViewModel = viewModel(
        key = "super_admin_${user.uid}",
        factory = viewModelFactory {
            initializer { SuperAdminViewModel(repository, user.uid) }
        }
    )

    val liveWorkspace by superVm.workspace.collectAsStateWithLifecycle()
    val workspace = liveWorkspace ?: initialWorkspace
    val appConfig by superVm.appConfig.collectAsStateWithLifecycle()
    val adminsState by superVm.adminsState.collectAsStateWithLifecycle()
    val workspacesState by superVm.workspacesState.collectAsStateWithLifecycle()
    val shopsState by superVm.shopsState.collectAsStateWithLifecycle()
    val workersState by superVm.workersState.collectAsStateWithLifecycle()
    val catalogState by superVm.catalogState.collectAsStateWithLifecycle()
    val salesState by superVm.salesState.collectAsStateWithLifecycle()
    val auditLogsState by superVm.auditLogsState.collectAsStateWithLifecycle()
    val actionMessage by superVm.actionMessage.collectAsStateWithLifecycle()

    val admins = (adminsState as? UiState.Success)?.data.orEmpty()
    val workspaces = (workspacesState as? UiState.Success)?.data.orEmpty()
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
            allowAdminInviteRole = true,
            onDismiss = { showInviteShareApk = false }
        )
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(actionMessage) {
        val msg = actionMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            superVm.clearMessage()
        }
    }
    val syncError = listOf(adminsState, workspacesState, shopsState, workersState, catalogState, salesState, auditLogsState)
        .filterIsInstance<UiState.Error>()
        .firstOrNull()?.message
    LaunchedEffect(syncError) {
        if (!syncError.isNullOrBlank()) {
            snackbarHostState.showSnackbar("Sync notice: $syncError")
        }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val topLevelTabs = remember {
        listOf(
            SuperAdminTabItem(SuperAdminDest.Dashboard, "Home", Icons.Filled.Dashboard, "nav_super_home"),
            SuperAdminTabItem(SuperAdminDest.Admins, "Admins", Icons.Filled.SupervisorAccount, "nav_super_admins"),
            SuperAdminTabItem(SuperAdminDest.Analytics, "Analytics", Icons.Filled.Analytics, "nav_super_analytics"),
            SuperAdminTabItem(SuperAdminDest.Profile, "Profile", Icons.Filled.Person, "nav_super_profile"),
            SuperAdminTabItem(SuperAdminDest.Settings, "Settings", Icons.Filled.Settings, "nav_super_settings")
        )
    }

    fun navigateTopTab(route: SuperAdminDest) {
        if (route == SuperAdminDest.Dashboard) {
            if (currentDest?.hasRoute(SuperAdminDest.Dashboard::class) == true) return
            val popped = navController.popBackStack(SuperAdminDest.Dashboard, inclusive = false)
            if (!popped) {
                navController.navigate(SuperAdminDest.Dashboard) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        } else {
            navController.navigate(route) {
                popUpTo(SuperAdminDest.Dashboard) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    fun navigateSubRoute(route: SuperAdminDest) {
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    val navigateBackToDashboard: () -> Unit = {
        if (navController.previousBackStackEntry != null) {
            navController.popBackStack()
        } else {
            navigateTopTab(SuperAdminDest.Dashboard)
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
                        startDestination = SuperAdminDest.Dashboard,
                        modifier = Modifier.weight(1f)
                    ) {
                    composable<SuperAdminDest.Dashboard> {
                        SuperAdminDashboardScreen(
                            workspace = workspace,
                            appConfig = appConfig,
                            admins = admins,
                            workspaces = workspaces,
                            shops = shops,
                            workers = workers,
                            sales = sales,
                            onNavigateAdmins = { navigateTopTab(SuperAdminDest.Admins) },
                            onNavigateShops = { navigateSubRoute(SuperAdminDest.Shops) },
                            onNavigateWorkers = { navigateSubRoute(SuperAdminDest.Workers) },
                            onNavigateProducts = { navigateSubRoute(SuperAdminDest.Products) },
                            onNavigateAnalytics = { navigateTopTab(SuperAdminDest.Analytics) },
                            onNavigateReports = { navigateSubRoute(SuperAdminDest.Reports) },
                            onNavigateControl = { navigateSubRoute(SuperAdminDest.Control) },
                            onNavigateHistory = { navigateSubRoute(SuperAdminDest.History) },
                            updateReport = updateController.report,
                            isCheckingUpdate = updateController.isChecking,
                            onCheckUpdate = updateController::checkNow,
                            onOpenUpdateDetails = updateController::openDetails,
                            onOpenInviteShareApk = { showInviteShareApk = true }
                        )
                    }
                    composable<SuperAdminDest.Admins> {
                        AdminManagementScreen(
                            admins = admins,
                            workspaces = workspaces,
                            shops = shops,
                            workers = workers,
                            sales = sales,
                            onAddAdmin = { n, e, b, m -> superVm.addAdmin(n, e, b, m) },
                            onUpdateAdmin = superVm::updateAdmin,
                            onToggleStatus = superVm::toggleAdminStatus,
                            onAddAdminWithLicense = superVm::addAdmin,
                            onActivateLicense = superVm::activateAdminLicense,
                            onDeactivateLicense = superVm::deactivateAdminLicense,
                            onRenewLicense = superVm::renewAdminLicense,
                            onDeleteAdmin = superVm::deleteAdmin
                        )
                    }
                    composable<SuperAdminDest.Shops> {
                        ShopManagementScreen(
                            shops = shops,
                            workers = workers,
                            sales = sales,
                            onAddShop = { n, a, p -> superVm.addShop(n, a, p) },
                            onUpdateShop = superVm::updateShop,
                            onToggleStatus = superVm::toggleShopStatus,
                            workspaceOptions = workspaces,
                            onAddShopToOwner = superVm::addShop,
                            onRequestDeleteShop = superVm::requestShopDelete,
                            onCancelDeleteRequest = superVm::cancelShopDeleteRequest,
                            onDeleteShop = superVm::deleteShop,
                            onBack = navigateBackToDashboard
                        )
                    }
                    composable<SuperAdminDest.Workers> {
                        val blockedEmails = remember(admins, workspaces) {
                            (admins.map { it.email } +
                                workspaces.map { it.ownerEmail } +
                                listOf(BillPulseRepository.SUPER_ADMIN_EMAIL))
                                .filter { it.isNotBlank() }
                                .toSet()
                        }
                        WorkerManagementScreen(
                            workers = workers,
                            shops = shops,
                            onAddWorker = superVm::addWorker,
                            onUpdateWorker = superVm::updateWorker,
                            onResetPin = superVm::resetWorkerPin,
                            onToggleStatus = superVm::toggleWorkerStatus,
                            blockedEmails = blockedEmails,
                            onRequestDeleteWorker = superVm::requestWorkerDelete,
                            onCancelDeleteRequest = superVm::cancelWorkerDeleteRequest,
                            onDeleteWorker = superVm::deleteWorker,
                            onBack = navigateBackToDashboard
                        )
                    }
                    composable<SuperAdminDest.Products> {
                        ProductMasterScreen(
                            items = catalog,
                            onAddItem = superVm::addCatalogItem,
                            onUpdateItem = superVm::updateCatalogItem,
                            onSetActive = superVm::setCatalogItemActive,
                            onBack = navigateBackToDashboard
                        )
                    }
                    composable<SuperAdminDest.History> {
                        BillHistoryScreen(
                            sales = sales,
                            title = "Platform Billing History"
                        )
                    }
                    composable<SuperAdminDest.Analytics> {
                        AnalyticsScreen(
                            sales = sales,
                            shops = shops,
                            workers = workers
                        )
                    }
                    composable<SuperAdminDest.Reports> {
                        ReportsScreen(
                            sales = sales,
                            onBack = navigateBackToDashboard
                        )
                    }
                    composable<SuperAdminDest.Control> {
                        AdminControlScreen(
                            workspace = workspace,
                            appConfig = appConfig,
                            auditLogs = auditLogs,
                            onToggleWorkspaceMaintenance = superVm::setWorkspaceMaintenance,
                            onToggleGlobalKillSwitch = superVm::setGlobalKillSwitch,
                            onRunDailyBackup = superVm::triggerDailyBackup,
                            isSuperAdmin = true,
                            onBack = navigateBackToDashboard,
                            updateReport = updateController.report,
                            isCheckingUpdate = updateController.isChecking,
                            onCheckUpdate = updateController::checkNow,
                            onResetWorkspaceData = superVm::resetWorkspaceData
                        )
                    }
                    composable<SuperAdminDest.Profile> {
                        ProfileScreen(
                            displayName = user.displayName ?: "Super Admin",
                            email = user.email ?: BillPulseRepository.SUPER_ADMIN_EMAIL,
                            roleLabel = "Super Admin • Platform Root",
                            worker = null,
                            isBusy = false,
                            onUploadPhoto = null,
                            onChangePin = null,
                            onSignOut = onSignOut
                        )
                    }
                    composable<SuperAdminDest.Settings> {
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
                            isSuperAdmin = true,
                            onResetWorkspaceData = superVm::resetWorkspaceData,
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
