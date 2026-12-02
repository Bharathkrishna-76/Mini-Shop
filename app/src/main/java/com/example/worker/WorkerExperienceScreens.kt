package com.example.worker

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.firebase.BillPulseRepository
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.StorageHelper
import com.example.firebase.Worker
import com.example.theme.LocalBillPulseColors
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.Formatters
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.StatusPill
import com.example.ui.components.WorkerAvatar
import com.example.ui.components.responsiveHorizontalPadding
import com.example.update.AppUpdateChecker
import com.example.update.AppUpdateReport
import com.example.update.AppUpdateStatusBannerCard
import com.example.firebase.AppConfig

@Composable
fun FirstLoginPhotoScreen(
    worker: Worker,
    isBusy: Boolean,
    errorMessage: String?,
    onCaptureCompleted: (Uri) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var permissionDeniedMsg by remember { mutableStateOf<String?>(null) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingUri
        if (success && uri != null) {
            onCaptureCompleted(uri)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedMsg = null
            val (uri, _) = StorageHelper.createTempCameraUri(context)
            pendingUri = uri
            cameraLauncher.launch(uri)
        } else {
            permissionDeniedMsg = "Camera permission is required on first login to verify your live worker photo."
        }
    }

    fun launchLiveCamera() {
        if (pinInput != worker.pin) {
            pinError = "Invalid 4-digit TPIN. Enter the TPIN set by your Admin."
            return
        }
        pinError = null
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            val (uri, _) = StorageHelper.createTempCameraUri(context)
            pendingUri = uri
            cameraLauncher.launch(uri)
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        val compactHeight = maxHeight < 460.dp
        val compactWidth = maxWidth < 340.dp
        GlassCard(modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(if (compactWidth) 16.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = "First login camera verification",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(if (compactHeight) 44.dp else 64.dp)
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "First-Login Verification",
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Welcome ${worker.name}! Enter the 4-digit TPIN set by your Admin and capture a live photo to activate ${worker.shopName}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { input ->
                        if (input.length <= 4 && input.all { it.isDigit() }) {
                            pinInput = input
                            pinError = null
                        }
                    },
                    label = { Text("4-Digit TPIN") },
                    singleLine = true,
                    isError = pinError != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("first_login_tpin_input")
                )

                val displayError = pinError ?: permissionDeniedMsg ?: errorMessage
                if (!displayError.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = displayError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(Modifier.height(18.dp))

                Button(
                    onClick = { launchLiveCamera() },
                    enabled = !isBusy && pinInput.length == 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("capture_first_login_photo_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Compressing & Uploading...", textAlign = TextAlign.Center)
                    } else {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text("Capture Live Photo", textAlign = TextAlign.Center)
                    }
                }

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onSignOut,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text("Sign Out")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkerDashboardScreen(
    worker: Worker,
    shop: Shop?,
    sales: List<SaleRecord>,
    onCreateNewBill: () -> Unit,
    updateReport: AppUpdateReport? = null,
    isCheckingUpdate: Boolean = false,
    onCheckUpdate: () -> Unit = {},
    onOpenUpdateDetails: () -> Unit = {}
) {
    val customColors = LocalBillPulseColors.current
    val effectiveUpdateReport = updateReport ?: remember {
        AppUpdateChecker.evaluateAppUpdateStatus(appConfig = AppConfig())
    }
    val today = remember { BillPulseRepository.todayString() }
    val month = remember { BillPulseRepository.monthString() }

    val todaySales = remember(sales, today) { sales.filter { it.sale.date == today } }
    val monthSales = remember(sales, month) { sales.filter { it.sale.month == month } }
    val todayTotal = remember(todaySales) { todaySales.sumOf { it.sale.amount } }
    val monthTotal = remember(monthSales) { monthSales.sumOf { it.sale.amount } }
    val pendingSyncCount = remember(sales) { sales.count { it.isPendingSync } }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "${Formatters.greetingForHour()}, ${worker.name.substringBefore(" ")}",
            subtitle = "${shop?.shopName ?: worker.shopName} • ID ${worker.employeeId}",
            badgeText = if (pendingSyncCount > 0) "$pendingSyncCount PENDING SYNC" else "SHOP ISOLATED",
            trailingContent = {
                WorkerAvatar(
                    name = worker.name,
                    photoUrl = worker.photoUrl,
                    photoBase64 = worker.photoBase64,
                    sizeDp = 48
                )
            }
        )

        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            val hPad = responsiveHorizontalPadding(maxWidth)
            val stackKpis = maxWidth < 320.dp || (maxWidth < 400.dp && fontScale >= 1.5f) || (maxWidth < 460.dp && fontScale >= 1.85f)
            val compactBillCard = maxWidth < 360.dp && fontScale >= 1.5f

            LazyColumn(
                contentPadding = PaddingValues(hPad),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("worker_dashboard_list")
            ) {
                item {
                    if (stackKpis) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            KpiMetricCard(
                                label = "Today's Collection",
                                value = Formatters.currency(todayTotal),
                                icon = Icons.Filled.Today,
                                accentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.fillMaxWidth()
                            )
                            KpiMetricCard(
                                label = "Monthly Collection",
                                value = Formatters.currency(monthTotal),
                                icon = Icons.Filled.Payments,
                                accentColor = customColors.success,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            KpiMetricCard(
                                label = "Today's Collection",
                                value = Formatters.currency(todayTotal),
                                icon = Icons.Filled.Today,
                                accentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                label = "Monthly Collection",
                                value = Formatters.currency(monthTotal),
                                icon = Icons.Filled.Payments,
                                accentColor = customColors.success,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item {
                    if (stackKpis) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            KpiMetricCard(
                                label = "Bills Created Today",
                                value = todaySales.size.toString(),
                                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                                accentColor = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.fillMaxWidth()
                            )
                            KpiMetricCard(
                                label = "Assigned Branch",
                                value = shop?.shopName ?: worker.shopName,
                                icon = Icons.Filled.Storefront,
                                accentColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            KpiMetricCard(
                                label = "Bills Created Today",
                                value = todaySales.size.toString(),
                                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                                accentColor = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                label = "Assigned Branch",
                                value = shop?.shopName ?: worker.shopName,
                                icon = Icons.Filled.Storefront,
                                accentColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item {
                    Button(
                        onClick = onCreateNewBill,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("worker_quick_bill_button")
                    ) {
                        Icon(Icons.Filled.AddCircle, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text("Create New Bill", style = MaterialTheme.typography.titleMedium)
                    }
                }

                item {
                    Text(
                        text = "Recent Bills (${shop?.shopName ?: worker.shopName})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                if (sales.isEmpty()) {
                    item {
                        EmptyStateBanner(
                            title = "No Bills Created Yet",
                            subtitle = "Tap Create New Bill above. Bills work offline and sync automatically when online."
                        )
                    }
                } else {
                    items(sales.take(10), key = { it.sale.id }) { record ->
                        val sale = record.sale
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            if (compactBillCard) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = sale.itemName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${sale.billNumber} • ${sale.paymentModeEnum().label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = Formatters.currency(sale.amount),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        StatusPill(
                                            text = if (record.isPendingSync) "Pending Sync" else "Synced",
                                            color = if (record.isPendingSync) customColors.warning else customColors.success
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = sale.itemName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${sale.billNumber} • ${sale.paymentModeEnum().label}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = Formatters.currency(sale.amount),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        StatusPill(
                                            text = if (record.isPendingSync) "Pending Sync" else "Synced",
                                            color = if (record.isPendingSync) customColors.warning else customColors.success
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    AppUpdateStatusBannerCard(
                        report = effectiveUpdateReport,
                        isChecking = isCheckingUpdate,
                        onCheckNow = onCheckUpdate,
                        onOpenDetails = onOpenUpdateDetails
                    )
                }

                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}
