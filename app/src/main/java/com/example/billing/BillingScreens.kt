package com.example.billing

import android.content.Context
import android.content.Intent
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.rememberLottieComposition
import com.example.R
import com.example.firebase.BillPulseRepository
import com.example.firebase.CatalogItem
import com.example.firebase.PaymentMode
import com.example.firebase.Sale
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.ShopStatus
import com.example.theme.LocalBillPulseColors
import com.example.theme.MonoFontFamily
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.Formatters
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.responsiveHorizontalPadding

internal data class GeneratedReceiptPreview(
    val billNumber: String,
    val shopName: String,
    val itemName: String,
    val quantity: Int,
    val unitPrice: Double,
    val discount: Double,
    val netAmount: Double,
    val paymentMode: PaymentMode,
    val date: String,
    val notes: String
)

internal fun formatReceiptText(
    billNumber: String,
    shopName: String,
    workerName: String,
    itemName: String,
    quantity: Long,
    unitPrice: Double,
    discount: Double,
    netAmount: Double,
    paymentMode: PaymentMode,
    date: String,
    notes: String
): String {
    val subtotal = BillPulseRepository.roundCurrency(quantity * unitPrice)
    return buildString {
        appendLine("BillPulse Digital Receipt")
        appendLine("--------------------------")
        appendLine("Bill #: $billNumber")
        appendLine("Date: $date")
        appendLine("Branch: $shopName")
        if (workerName.isNotBlank()) appendLine("Billed By: $workerName")
        appendLine("Item: $itemName")
        appendLine("Qty x Price: $quantity x ${Formatters.currency(unitPrice)}")
        appendLine("Subtotal: ${Formatters.currency(subtotal)}")
        if (discount > 0.0) {
            appendLine("Discount: -${Formatters.currency(discount)}")
        }
        appendLine("Net Paid: ${Formatters.currency(netAmount)}")
        appendLine("Payment Mode: ${paymentMode.label}")
        if (notes.isNotBlank()) appendLine("Note: $notes")
        appendLine("--------------------------")
        append("Thank you for your business!")
    }
}

private fun shareReceiptText(context: Context, billNumber: String, receiptText: String) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "BillPulse Receipt $billNumber")
        putExtra(Intent.EXTRA_TEXT, receiptText)
    }
    context.startActivity(Intent.createChooser(shareIntent, "Share Digital Receipt"))
}

private fun sanitizeDecimalInput(input: String): String {
    var dotSeen = false
    return buildString {
        for (ch in input) {
            if (ch.isDigit()) {
                append(ch)
            } else if (ch == '.' && !dotSeen) {
                dotSeen = true
                append(ch)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewBillScreen(
    shops: List<Shop>,
    lockedShop: Shop?,
    catalogItems: List<CatalogItem>,
    onSubmitBill: (
        shop: Shop,
        itemName: String,
        category: String,
        quantity: Int,
        unitPrice: Double,
        discount: Double,
        paymentMode: PaymentMode,
        notes: String,
        onSuccess: (String) -> Unit
    ) -> Unit,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val customColors = LocalBillPulseColors.current

    val activeShops = remember(shops, lockedShop) {
        if (lockedShop != null) listOf(lockedShop) else shops.filter { it.status == ShopStatus.ACTIVE.name }
    }
    var selectedShop by remember(activeShops) { mutableStateOf(lockedShop ?: activeShops.firstOrNull()) }
    var shopExpanded by remember { mutableStateOf(false) }

    val activeCatalog = remember(catalogItems) { catalogItems.filter { it.active } }
    var useCustomEntry by remember(activeCatalog) { mutableStateOf(activeCatalog.isEmpty()) }
    var selectedCatalogItem by remember(activeCatalog) { mutableStateOf(activeCatalog.firstOrNull()) }
    var catalogExpanded by remember { mutableStateOf(false) }

    var customItemName by remember { mutableStateOf("") }
    var quantityText by remember { mutableStateOf("1") }
    var unitPriceText by remember(selectedCatalogItem, useCustomEntry) {
        val initialPrice = if (!useCustomEntry) selectedCatalogItem?.price?.toString().orEmpty() else ""
        mutableStateOf(initialPrice)
    }
    var discountText by remember { mutableStateOf("0") }
    var paymentMode by remember { mutableStateOf(PaymentMode.UPI) }
    var notes by remember { mutableStateOf("") }

    var generatedReceipt by remember { mutableStateOf<GeneratedReceiptPreview?>(null) }

    val qty = quantityText.toIntOrNull() ?: 0
    val parsedUnitPrice = unitPriceText.toDoubleOrNull()
    val parsedDiscount = if (discountText.isBlank()) 0.0 else discountText.toDoubleOrNull()
    val unitPrice = parsedUnitPrice ?: 0.0
    val discount = parsedDiscount ?: 0.0
    val grossAmount = BillPulseRepository.roundCurrency(qty.coerceAtLeast(0) * unitPrice.coerceAtLeast(0.0))
    val finalAmount = BillPulseRepository.calculateNetBillAmount(qty, unitPrice, discount)
    val discountExceedsGross = parsedDiscount != null && parsedDiscount > grossAmount && grossAmount > 0.0

    val itemName = if (useCustomEntry) customItemName.trim() else selectedCatalogItem?.name.orEmpty()
    val category = if (useCustomEntry) "CUSTOM" else selectedCatalogItem?.category ?: "SERVICES"

    val isShopInactive = selectedShop?.statusEnum() == ShopStatus.INACTIVE
    val canSubmit = selectedShop != null &&
        !isShopInactive &&
        itemName.length >= 2 &&
        qty in 1..10000 &&
        parsedUnitPrice != null &&
        parsedUnitPrice >= 0.0 &&
        parsedDiscount != null &&
        parsedDiscount >= 0.0

    fun resetFormAfterBill() {
        generatedReceipt = null
        customItemName = ""
        quantityText = "1"
        discountText = "0"
        notes = ""
        if (useCustomEntry) {
            unitPriceText = ""
        } else {
            unitPriceText = selectedCatalogItem?.price?.toString() ?: ""
        }
    }

    generatedReceipt?.let { receipt ->
        val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.anim_billing_success))
        AlertDialog(
            onDismissRequest = { resetFormAfterBill() },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            icon = {
                LottieAnimation(
                    composition = composition,
                    iterations = 1,
                    modifier = Modifier.size(90.dp)
                )
            },
            title = { Text("Bill Generated") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = receipt.billNumber,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${receipt.itemName} (${receipt.quantity} x ${Formatters.currency(receipt.unitPrice)})",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Paid ${Formatters.currency(receipt.netAmount)} via ${receipt.paymentMode.label}",
                        style = MaterialTheme.typography.titleSmall,
                        color = customColors.success
                    )
                    Text(
                        text = "Saved to Firestore offline-ready queue. Syncs automatically when online.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { resetFormAfterBill() },
                    modifier = Modifier.testTag("bill_success_done_button")
                ) {
                    Text("Done")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        val text = formatReceiptText(
                            billNumber = receipt.billNumber,
                            shopName = receipt.shopName,
                            workerName = "",
                            itemName = receipt.itemName,
                            quantity = receipt.quantity.toLong(),
                            unitPrice = receipt.unitPrice,
                            discount = receipt.discount,
                            netAmount = receipt.netAmount,
                            paymentMode = receipt.paymentMode,
                            date = receipt.date,
                            notes = receipt.notes
                        )
                        shareReceiptText(context, receipt.billNumber, text)
                    },
                    modifier = Modifier.testTag("bill_share_receipt_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Receipt", textAlign = TextAlign.Center)
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "New Billing",
            subtitle = selectedShop?.let { "Counter: ${it.shopName}" } ?: "Select a shop to bill",
            badgeText = if (isShopInactive) "SHOP INACTIVE" else "OFFLINE READY",
            onBackClick = onBack
        )

        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .imePadding()
        ) {
            val hPad = responsiveHorizontalPadding(maxWidth, maxContentWidth = 760.dp)
            val stackInputs = maxWidth < 340.dp || fontScale >= 1.4f
            val stackPayBar = maxWidth < 360.dp || fontScale >= 1.3f

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = hPad, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (activeShops.isEmpty() || isShopInactive) {
                    EmptyStateBanner(
                        title = if (isShopInactive) "Assigned Shop Is Inactive" else "No Active Shop Available",
                        subtitle = if (isShopInactive) {
                            "Your branch (${selectedShop?.shopName}) is currently deactivated by the Administrator. Billing is paused until reactivated."
                        } else {
                            "Create or activate a shop branch before creating sales bills."
                        }
                    )
                } else {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (lockedShop == null) {
                                ExposedDropdownMenuBox(
                                    expanded = shopExpanded,
                                    onExpandedChange = { shopExpanded = it }
                                ) {
                                    OutlinedTextField(
                                        value = selectedShop?.shopName ?: "Select Shop",
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Shop Branch") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = shopExpanded) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                            .testTag("bill_shop_dropdown")
                                    )
                                    ExposedDropdownMenu(
                                        expanded = shopExpanded,
                                        onDismissRequest = { shopExpanded = false }
                                    ) {
                                        activeShops.forEach { shop ->
                                            DropdownMenuItem(
                                                text = { Text(shop.shopName) },
                                                onClick = {
                                                    selectedShop = shop
                                                    shopExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Custom Service / Product Entry",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = useCustomEntry,
                                    onCheckedChange = { useCustomEntry = it },
                                    modifier = Modifier.testTag("custom_entry_switch")
                                )
                            }

                            if (useCustomEntry || activeCatalog.isEmpty()) {
                                OutlinedTextField(
                                    value = customItemName,
                                    onValueChange = { customItemName = it },
                                    label = { Text("Service / Product Name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("bill_custom_name_input")
                                )
                            } else {
                                ExposedDropdownMenuBox(
                                    expanded = catalogExpanded,
                                    onExpandedChange = { catalogExpanded = it }
                                ) {
                                    OutlinedTextField(
                                        value = selectedCatalogItem?.let { "${it.name} (${Formatters.currency(it.price)})" } ?: "Choose Item",
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Service / Product") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catalogExpanded) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                            .testTag("bill_catalog_dropdown")
                                    )
                                    ExposedDropdownMenu(
                                        expanded = catalogExpanded,
                                        onDismissRequest = { catalogExpanded = false }
                                    ) {
                                        activeCatalog.forEach { item ->
                                            DropdownMenuItem(
                                                text = { Text("${item.name} • ${Formatters.currency(item.price)}") },
                                                onClick = {
                                                    selectedCatalogItem = item
                                                    unitPriceText = item.price.toString()
                                                    catalogExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            // Quantity Stepper Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = {
                                        val next = (qty - 1).coerceAtLeast(1)
                                        quantityText = next.toString()
                                    },
                                    enabled = qty > 1,
                                    modifier = Modifier.size(48.dp).testTag("bill_qty_minus")
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Decrease quantity")
                                }
                                OutlinedTextField(
                                    value = quantityText,
                                    onValueChange = { if (it.length <= 5 && it.all { ch -> ch.isDigit() }) quantityText = it },
                                    label = { Text("Qty") },
                                    singleLine = true,
                                    isError = quantityText.isNotEmpty() && qty !in 1..10000,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f).testTag("bill_qty_input")
                                )
                                FilledTonalIconButton(
                                    onClick = {
                                        val next = (qty + 1).coerceAtMost(10000)
                                        quantityText = next.toString()
                                    },
                                    modifier = Modifier.size(48.dp).testTag("bill_qty_plus")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Increase quantity")
                                }
                            }

                            if (stackInputs) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = unitPriceText,
                                        onValueChange = { unitPriceText = sanitizeDecimalInput(it) },
                                        label = { Text("Unit Price (₹)") },
                                        singleLine = true,
                                        isError = unitPriceText.isNotEmpty() && parsedUnitPrice == null,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.fillMaxWidth().testTag("bill_price_input")
                                    )
                                    OutlinedTextField(
                                        value = discountText,
                                        onValueChange = { discountText = sanitizeDecimalInput(it) },
                                        label = { Text("Discount (₹)") },
                                        singleLine = true,
                                        isError = discountExceedsGross,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.fillMaxWidth().testTag("bill_discount_input")
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedTextField(
                                        value = unitPriceText,
                                        onValueChange = { unitPriceText = sanitizeDecimalInput(it) },
                                        label = { Text("Unit Price (₹)") },
                                        singleLine = true,
                                        isError = unitPriceText.isNotEmpty() && parsedUnitPrice == null,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1.2f).testTag("bill_price_input")
                                    )
                                    OutlinedTextField(
                                        value = discountText,
                                        onValueChange = { discountText = sanitizeDecimalInput(it) },
                                        label = { Text("Discount (₹)") },
                                        singleLine = true,
                                        isError = discountExceedsGross,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f).testTag("bill_discount_input")
                                    )
                                }
                            }

                            if (discountExceedsGross) {
                                Text(
                                    text = "Discount exceeds subtotal; net payable is capped at ₹0.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = customColors.warning
                                )
                            }

                            Text("Payment Mode", style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                PaymentMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = paymentMode == mode,
                                        onClick = { paymentMode = mode },
                                        label = { Text(mode.label) },
                                        modifier = Modifier.testTag("pay_mode_${mode.name}")
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text("Customer / Reference Note (Optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("bill_notes_input")
                            )
                        }
                    }

                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Subtotal (${qty.coerceAtLeast(0)} x ${Formatters.currency(unitPrice)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Text(
                                    text = Formatters.currency(grossAmount),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily)
                                )
                            }
                            if (discount > 0.0) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Discount",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = customColors.warning,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Text(
                                        text = "-${Formatters.currency(discount)}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        color = customColors.warning
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                            val onGenerateClick: () -> Unit = {
                                val shop = selectedShop
                                if (shop != null) {
                                    val submittedItem = itemName
                                    val submittedQty = qty
                                    val submittedPrice = unitPrice
                                    val submittedDiscount = discount
                                    val submittedNet = finalAmount
                                    val submittedMode = paymentMode
                                    val submittedNotes = notes.trim()
                                    onSubmitBill(
                                        shop,
                                        submittedItem,
                                        category,
                                        submittedQty,
                                        submittedPrice,
                                        submittedDiscount,
                                        submittedMode,
                                        submittedNotes
                                    ) { billNo ->
                                        generatedReceipt = GeneratedReceiptPreview(
                                            billNumber = billNo,
                                            shopName = shop.shopName,
                                            itemName = submittedItem,
                                            quantity = submittedQty,
                                            unitPrice = submittedPrice,
                                            discount = submittedDiscount,
                                            netAmount = submittedNet,
                                            paymentMode = submittedMode,
                                            date = BillPulseRepository.todayString(),
                                            notes = submittedNotes
                                        )
                                    }
                                }
                            }

                            if (stackPayBar) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column {
                                        Text("Net Payable", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = Formatters.currency(finalAmount),
                                            style = MaterialTheme.typography.headlineMedium.copy(
                                                fontFamily = MonoFontFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Button(
                                        onClick = onGenerateClick,
                                        enabled = canSubmit,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .testTag("generate_bill_button")
                                    ) {
                                        Icon(Icons.Filled.Receipt, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Generate Bill", textAlign = TextAlign.Center)
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Net Payable", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = Formatters.currency(finalAmount),
                                            style = MaterialTheme.typography.headlineLarge.copy(
                                                fontFamily = MonoFontFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Button(
                                        onClick = onGenerateClick,
                                        enabled = canSubmit,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .heightIn(min = 52.dp)
                                            .testTag("generate_bill_button")
                                    ) {
                                        Icon(Icons.Filled.Receipt, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Generate Bill", textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

enum class BillDateFilter(val label: String) {
    TODAY("Daily"),
    MONTH("Monthly"),
    ALL("All Time")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillHistoryScreen(
    sales: List<SaleRecord>,
    title: String = "Billing History"
) {
    val context = LocalContext.current
    val customColors = LocalBillPulseColors.current
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(BillDateFilter.TODAY) }
    var selectedSaleForReceipt by remember { mutableStateOf<Sale?>(null) }
    val today = remember { BillPulseRepository.todayString() }
    val month = remember { BillPulseRepository.monthString() }

    val filteredSales = remember(sales, query, filter, today, month) {
        sales.filter { rec ->
            val s = rec.sale
            val dateOk = when (filter) {
                BillDateFilter.TODAY -> s.date == today
                BillDateFilter.MONTH -> s.month == month
                BillDateFilter.ALL -> true
            }
            val q = query.trim().lowercase()
            val queryOk = q.isEmpty() ||
                s.billNumber.lowercase().contains(q) ||
                s.itemName.lowercase().contains(q) ||
                s.shopName.lowercase().contains(q) ||
                s.workerName.lowercase().contains(q) ||
                s.paymentModeEnum().label.lowercase().contains(q)
            dateOk && queryOk
        }
    }

    val totalAmount = remember(filteredSales) { filteredSales.sumOf { it.sale.amount } }
    val pendingCount = remember(filteredSales) { filteredSales.count { it.isPendingSync } }

    selectedSaleForReceipt?.let { sale ->
        val receiptText = remember(sale) {
            formatReceiptText(
                billNumber = sale.billNumber,
                shopName = sale.shopName,
                workerName = sale.workerName,
                itemName = sale.itemName,
                quantity = sale.quantity,
                unitPrice = sale.unitPrice,
                discount = sale.discount,
                netAmount = sale.amount,
                paymentMode = sale.paymentModeEnum(),
                date = sale.date,
                notes = sale.notes
            )
        }
        AlertDialog(
            onDismissRequest = { selectedSaleForReceipt = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            icon = { Icon(Icons.Filled.Receipt, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Digital Receipt") },
            text = {
                val stackReceiptNet = LocalDensity.current.fontScale >= 1.5f
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = sale.billNumber,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    ReceiptLine("Date", sale.date)
                    ReceiptLine("Branch", sale.shopName)
                    ReceiptLine("Staff", sale.workerName)
                    ReceiptLine("Item", sale.itemName)
                    ReceiptLine("Quantity", "${sale.quantity} x ${Formatters.currency(sale.unitPrice)}")
                    if (sale.discount > 0.0) {
                        ReceiptLine("Discount", "-${Formatters.currency(sale.discount)}")
                    }
                    ReceiptLine("Payment", sale.paymentModeEnum().label)
                    if (sale.notes.isNotBlank()) {
                        ReceiptLine("Note", sale.notes)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    if (stackReceiptNet) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("Net Paid", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = Formatters.currency(sale.amount),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = customColors.success
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Net Paid", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = Formatters.currency(sale.amount),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = customColors.success
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { shareReceiptText(context, sale.billNumber, receiptText) },
                    modifier = Modifier.testTag("receipt_dialog_share_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedSaleForReceipt = null }) { Text("Close") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = title,
            subtitle = "${filteredSales.size} bills • Total ${Formatters.currency(totalAmount)}",
            badgeText = if (pendingCount > 0) "$pendingCount OFFLINE QUEUED" else "ALL SYNCED"
        )

        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .imePadding()
        ) {
            val hPad = responsiveHorizontalPadding(maxWidth)
            val compactBillCard = maxWidth < 360.dp && fontScale >= 1.5f
            Column(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.padding(horizontal = hPad, vertical = 10.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        placeholder = { Text("Search bill #, item, shop, worker, mode...") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("bill_search_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BillDateFilter.entries.forEach { f ->
                            FilterChip(
                                selected = filter == f,
                                onClick = { filter = f },
                                label = { Text(f.label) },
                                modifier = Modifier.testTag("bill_filter_${f.name}")
                            )
                        }
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = hPad, end = hPad, top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    if (filteredSales.isEmpty()) {
                        item {
                            EmptyStateBanner(
                                title = "No Matching Bills",
                                subtitle = "Adjust your Daily/Monthly filter or search query to inspect invoices."
                            )
                        }
                    }
                    items(filteredSales, key = { it.sale.id }) { record ->
                        val sale = record.sale
                        GlassCard(
                            onClick = { selectedSaleForReceipt = sale },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bill_history_card_${sale.id}")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = sale.billNumber,
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    StatusPill(
                                        text = if (record.isPendingSync) "Pending Sync" else "Synced",
                                        color = if (record.isPendingSync) customColors.warning else customColors.success
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                val billDetailsColumn: @Composable (Modifier) -> Unit = { colMod ->
                                    Column(modifier = colMod) {
                                        Text(
                                            text = sale.itemName,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${sale.quantity} x ${Formatters.currency(sale.unitPrice)} • ${sale.paymentModeEnum().label}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${sale.shopName} • ${sale.workerName} • ${sale.date}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (compactBillCard) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        billDetailsColumn(Modifier.fillMaxWidth())
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = Formatters.currency(sale.amount),
                                                style = MaterialTheme.typography.titleLarge.copy(
                                                    fontFamily = MonoFontFamily,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Tap for receipt",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.align(Alignment.CenterVertically)
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        billDetailsColumn(Modifier.weight(1f))
                                        Spacer(Modifier.width(8.dp))
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = Formatters.currency(sale.amount),
                                                style = MaterialTheme.typography.titleLarge.copy(
                                                    fontFamily = MonoFontFamily,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Tap for receipt",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptLine(label: String, value: String) {
    val stackLines = LocalDensity.current.fontScale >= 1.5f
    if (stackLines) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
