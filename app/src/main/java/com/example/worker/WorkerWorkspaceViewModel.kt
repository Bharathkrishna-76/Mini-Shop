package com.example.worker

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.firebase.AppConfig
import com.example.firebase.BillPulseRepository
import com.example.firebase.CatalogItem
import com.example.firebase.PaymentMode
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.ShopStatus
import com.example.firebase.StorageHelper
import com.example.firebase.UiState
import com.example.firebase.Worker
import com.example.firebase.WorkerStatus
import com.example.firebase.extractRootFirestoreError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WorkerWorkspaceViewModel(
    private val repository: BillPulseRepository,
    initialWorker: Worker
) : ViewModel() {

    private val _workerDeleted = MutableStateFlow(false)
    val workerDeleted: StateFlow<Boolean> = _workerDeleted.asStateFlow()

    val workerState: StateFlow<Worker> = repository.observeWorkerProfile(initialWorker.id)
        .map { latest ->
            if (latest == null) {
                _workerDeleted.value = true
                initialWorker
            } else {
                _workerDeleted.value = false
                latest
            }
        }
        .catch { emit(initialWorker) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), initialWorker)

    val shopState: StateFlow<Shop?> = repository.observeWorkerShop(initialWorker.shopId, initialWorker.email)
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val appConfig: StateFlow<AppConfig> = repository.observeAppConfig()
        .catch { emit(AppConfig()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppConfig())

    val catalogState: StateFlow<UiState<List<CatalogItem>>> = repository.observeWorkerCatalog()
        .map<List<CatalogItem>, UiState<List<CatalogItem>>> { UiState.Success(it) }
        .catch { error ->
            val root = extractRootFirestoreError(error)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load catalog"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val salesState: StateFlow<UiState<List<SaleRecord>>> = repository.observeWorkerShopSales(initialWorker.shopId)
        .map<List<SaleRecord>, UiState<List<SaleRecord>>> { UiState.Success(it) }
        .catch { error ->
            val root = extractRootFirestoreError(error)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load shop bills"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun clearMessage() {
        _message.value = null
    }

    fun uploadCapturedPhoto(context: Context, imageUri: Uri, onCompleted: () -> Unit = {}) {
        val currentWorker = workerState.value
        viewModelScope.launch {
            _isBusy.value = true
            val compressed = StorageHelper.compressAndUploadWorkerPhoto(context, imageUri, currentWorker.id)
            compressed.fold(
                onSuccess = { upload ->
                    repository.saveWorkerPhoto(currentWorker, upload).fold(
                        onSuccess = {
                            _isBusy.value = false
                            _message.value = if (upload.uploadedToStorage) {
                                "Photo compressed & uploaded to Firebase Storage."
                            } else {
                                "Photo compressed & verified for your profile."
                            }
                            onCompleted()
                        },
                        onFailure = { err ->
                            _isBusy.value = false
                            _message.value = err.localizedMessage ?: "Failed to save photo."
                        }
                    )
                },
                onFailure = { err ->
                    _isBusy.value = false
                    _message.value = err.localizedMessage ?: "Failed to process captured photo."
                }
            )
        }
    }

    fun updatePin(currentPin: String, newPin: String) {
        val worker = workerState.value
        if (currentPin != worker.pin) {
            _message.value = "Current 4-digit PIN is incorrect."
            return
        }
        if (!newPin.matches(Regex("^[0-9]{4}$"))) {
            _message.value = "New PIN must be exactly 4 numeric digits."
            return
        }
        if (newPin == currentPin) {
            _message.value = "New PIN must be different from your current PIN."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            repository.resetWorkerPin(worker, newPin).fold(
                onSuccess = {
                    _isBusy.value = false
                    _message.value = "Your 4-digit PIN has been updated."
                },
                onFailure = { err ->
                    _isBusy.value = false
                    _message.value = err.localizedMessage ?: "Failed to update PIN."
                }
            )
        }
    }

    fun createBill(
        itemName: String,
        category: String,
        quantity: Int,
        unitPrice: Double,
        discount: Double,
        paymentMode: PaymentMode,
        notes: String,
        onBillCreated: (String) -> Unit
    ) {
        val worker = workerState.value
        if (worker.statusEnum() == WorkerStatus.INACTIVE) {
            _message.value = "Your worker account is currently inactive."
            return
        }
        val shop = shopState.value ?: Shop(
            id = worker.shopId,
            ownerId = worker.ownerId,
            shopName = worker.shopName,
            memberEmails = listOf(worker.email)
        )
        if (shop.statusEnum() == ShopStatus.INACTIVE) {
            _message.value = "${shop.shopName} is currently inactive. Billing is paused by Admin."
            return
        }
        viewModelScope.launch {
            repository.createSale(
                shop = shop,
                worker = worker,
                itemName = itemName,
                category = category,
                quantity = quantity,
                unitPrice = unitPrice,
                discount = discount,
                paymentMode = paymentMode,
                notes = notes
            ).fold(
                onSuccess = { billNo -> onBillCreated(billNo) },
                onFailure = { err -> _message.value = err.localizedMessage ?: "Failed to create bill." }
            )
        }
    }
}
