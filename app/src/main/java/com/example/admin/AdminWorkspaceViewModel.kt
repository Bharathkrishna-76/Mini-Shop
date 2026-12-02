package com.example.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.firebase.AppConfig
import com.example.firebase.AuditLog
import com.example.firebase.BillPulseRepository
import com.example.firebase.CatalogCategory
import com.example.firebase.CatalogItem
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.UiState
import com.example.firebase.Worker
import com.example.firebase.Workspace
import com.example.firebase.extractRootFirestoreError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminWorkspaceViewModel(
    private val repository: BillPulseRepository,
    val ownerId: String
) : ViewModel() {

    val workspace: StateFlow<Workspace?> = repository.observeWorkspace(ownerId)
        .catch { error ->
            extractRootFirestoreError(error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val appConfig: StateFlow<AppConfig> = repository.observeAppConfig()
        .catch { emit(AppConfig()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppConfig())

    val shopsState: StateFlow<UiState<List<Shop>>> = repository.observeAdminShops(ownerId)
        .map<List<Shop>, UiState<List<Shop>>> { UiState.Success(it) }
        .catch { error ->
            val root = extractRootFirestoreError(error)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load shops"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val workersState: StateFlow<UiState<List<Worker>>> = repository.observeAdminWorkers(ownerId)
        .map<List<Worker>, UiState<List<Worker>>> { UiState.Success(it) }
        .catch { error ->
            val root = extractRootFirestoreError(error)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load workers"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val catalogState: StateFlow<UiState<List<CatalogItem>>> = repository.observeAdminCatalog(ownerId)
        .map<List<CatalogItem>, UiState<List<CatalogItem>>> { UiState.Success(it) }
        .catch { error ->
            val root = extractRootFirestoreError(error)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load catalog"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val salesState: StateFlow<UiState<List<SaleRecord>>> = repository.observeAdminSales(ownerId)
        .map<List<SaleRecord>, UiState<List<SaleRecord>>> { UiState.Success(it) }
        .catch { error ->
            val root = extractRootFirestoreError(error)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load sales"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val auditLogsState: StateFlow<UiState<List<AuditLog>>> = repository.observeAuditLogs(ownerId)
        .map<List<AuditLog>, UiState<List<AuditLog>>> { UiState.Success(it) }
        .catch { error ->
            val root = extractRootFirestoreError(error)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load audit logs"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    fun clearMessage() {
        _actionMessage.value = null
    }

    // --- SHOPS ---
    fun addShop(name: String, address: String, phone: String) {
        viewModelScope.launch {
            repository.addShop(name, address, phone).fold(
                onSuccess = { _actionMessage.value = "Shop '$name' created." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to create shop." }
            )
        }
    }

    fun updateShop(shopId: String, name: String, address: String, phone: String) {
        viewModelScope.launch {
            repository.updateShop(shopId, name, address, phone).fold(
                onSuccess = { _actionMessage.value = "Shop '$name' updated." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to update shop." }
            )
        }
    }

    fun toggleShopStatus(shop: Shop) {
        viewModelScope.launch {
            repository.toggleShopStatus(shop).fold(
                onSuccess = { _actionMessage.value = "Updated status for ${shop.shopName}." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to update status." }
            )
        }
    }

    fun requestShopDelete(shop: Shop, reason: String) {
        viewModelScope.launch {
            repository.requestShopDelete(shop, reason).fold(
                onSuccess = { _actionMessage.value = "Delete request submitted for ${shop.shopName}." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to request deletion." }
            )
        }
    }

    fun cancelShopDeleteRequest(shop: Shop) {
        viewModelScope.launch {
            repository.cancelShopDeleteRequest(shop).fold(
                onSuccess = { _actionMessage.value = "Cancelled delete request for ${shop.shopName}." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to cancel delete request." }
            )
        }
    }

    fun deleteShop(shop: Shop) {
        viewModelScope.launch {
            repository.deleteShop(shop).fold(
                onSuccess = { _actionMessage.value = "Deleted shop '${shop.shopName}'." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to delete shop." }
            )
        }
    }

    // --- WORKERS ---
    fun addWorker(
        shop: Shop,
        name: String,
        email: String,
        mobile: String,
        employeeId: String,
        pin: String,
        joiningDate: String
    ) {
        viewModelScope.launch {
            repository.addWorker(shop, name, email, mobile, employeeId, pin, joiningDate).fold(
                onSuccess = { _actionMessage.value = "Worker '$name' assigned to ${shop.shopName}." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to add worker." }
            )
        }
    }

    fun updateWorker(
        worker: Worker,
        shop: Shop,
        name: String,
        email: String,
        mobile: String,
        employeeId: String = worker.employeeId,
        joiningDate: String = worker.joiningDate
    ) {
        viewModelScope.launch {
            repository.updateWorker(worker, shop, name, email, mobile, employeeId, joiningDate).fold(
                onSuccess = { _actionMessage.value = "Worker '$name' updated." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to update worker." }
            )
        }
    }

    fun resetWorkerPin(worker: Worker, newPin: String) {
        viewModelScope.launch {
            repository.resetWorkerPin(worker, newPin).fold(
                onSuccess = { _actionMessage.value = "PIN reset for ${worker.name}." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to reset PIN." }
            )
        }
    }

    fun toggleWorkerStatus(worker: Worker) {
        viewModelScope.launch {
            repository.toggleWorkerStatus(worker).fold(
                onSuccess = { _actionMessage.value = "Status updated for ${worker.name}." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to update status." }
            )
        }
    }

    fun requestWorkerDelete(worker: Worker, reason: String) {
        viewModelScope.launch {
            repository.requestWorkerDelete(worker, reason).fold(
                onSuccess = { _actionMessage.value = "Delete request submitted for ${worker.name}." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to request deletion." }
            )
        }
    }

    fun cancelWorkerDeleteRequest(worker: Worker) {
        viewModelScope.launch {
            repository.cancelWorkerDeleteRequest(worker).fold(
                onSuccess = { _actionMessage.value = "Cancelled delete request for ${worker.name}." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to cancel delete request." }
            )
        }
    }

    fun deleteWorker(worker: Worker) {
        viewModelScope.launch {
            repository.deleteWorker(worker).fold(
                onSuccess = { _actionMessage.value = "Deleted worker '${worker.name}'." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to delete worker." }
            )
        }
    }

    // --- PRODUCT / SERVICE MASTER ---
    fun addCatalogItem(category: CatalogCategory, name: String, description: String, price: Double) {
        viewModelScope.launch {
            repository.addCatalogItem(category, name, description, price).fold(
                onSuccess = { _actionMessage.value = "'$name' added to ${category.label}." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to add item." }
            )
        }
    }

    fun updateCatalogItem(
        item: CatalogItem,
        category: CatalogCategory,
        name: String,
        description: String,
        price: Double
    ) {
        viewModelScope.launch {
            repository.updateCatalogItem(item, category, name, description, price).fold(
                onSuccess = { _actionMessage.value = "'$name' updated." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to update item." }
            )
        }
    }

    fun setCatalogItemActive(item: CatalogItem, active: Boolean) {
        viewModelScope.launch {
            repository.setCatalogItemActive(item, active).fold(
                onSuccess = {
                    _actionMessage.value = if (active) "'${item.name}' restored." else "'${item.name}' archived (soft-deleted)."
                },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Operation failed." }
            )
        }
    }

    // --- KILL-SWITCH & BACKUPS ---
    fun setWorkspaceMaintenance(enabled: Boolean, message: String) {
        viewModelScope.launch {
            repository.setWorkspaceMaintenance(ownerId, enabled, message).fold(
                onSuccess = {
                    _actionMessage.value = if (enabled) "Kill-switch activated for workers." else "Kill-switch disabled."
                },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to update kill-switch." }
            )
        }
    }

    fun setGlobalKillSwitch(enabled: Boolean, message: String) {
        viewModelScope.launch {
            repository.updateGlobalKillSwitch(enabled, message, true).fold(
                onSuccess = {
                    _actionMessage.value = if (enabled) "Global kill-switch enabled." else "Global kill-switch disabled."
                },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Requires global admin privileges." }
            )
        }
    }

    fun triggerDailyBackup() {
        viewModelScope.launch {
            repository.runDailyBackup(ownerId).fold(
                onSuccess = { stamp -> _actionMessage.value = "Backup verified at $stamp." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Backup failed." }
            )
        }
    }

    fun resetWorkspaceData(selection: DataResetSelection) {
        viewModelScope.launch {
            repository.resetWorkspaceData(
                ownerId = ownerId,
                clearSales = selection.clearSales,
                clearAuditLogs = selection.clearAuditLogs,
                resetWorkerTotals = selection.resetWorkerTotals,
                clearArchivedCatalog = selection.clearArchivedCatalog
            ).fold(
                onSuccess = { summary ->
                    _actionMessage.value =
                        "Data reset complete: ${summary.deletedSalesCount} bills, ${summary.deletedAuditLogsCount} logs, ${summary.resetWorkersCount} worker totals, ${summary.purgedArchivedCatalogCount} archived items."
                },
                onFailure = { err ->
                    _actionMessage.value = err.localizedMessage ?: "Data reset failed."
                }
            )
        }
    }
}
