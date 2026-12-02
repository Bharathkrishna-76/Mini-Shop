package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ShopStatus(val label: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive");

    companion object {
        fun fromRaw(raw: String): ShopStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class WorkerStatus(val label: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive");

    companion object {
        fun fromRaw(raw: String): WorkerStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class AdminStatus(val label: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive");

    companion object {
        fun fromRaw(raw: String): AdminStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class CatalogCategory(val label: String) {
    SERVICES("Services"),
    PRODUCTS("Products"),
    PACKAGES("Packages");

    companion object {
        fun fromRaw(raw: String): CatalogCategory =
            entries.firstOrNull { it.name == raw } ?: SERVICES
    }
}

enum class PaymentMode(val label: String) {
    CASH("Cash"),
    UPI("UPI"),
    CARD("Card"),
    BANK_TRANSFER("Bank Transfer");

    companion object {
        fun fromRaw(raw: String): PaymentMode =
            entries.firstOrNull { it.name == raw } ?: CASH
    }
}

@Keep
@IgnoreExtraProperties
data class AppConfig(
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "System is currently undergoing scheduled maintenance. Please check back shortly.",
    val backupEnabled: Boolean = true,
    val lastBackupDate: String = "",
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdminAccount(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val adminUid: String = "",
    val name: String = "",
    val email: String = "",
    val businessName: String = "",
    val mobile: String = "",
    val role: String = "ADMIN",
    val status: String = AdminStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): AdminStatus = AdminStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class Workspace(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val ownerEmail: String = "",
    val businessName: String = "",
    val workerEmails: List<String> = emptyList(),
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "Workspace maintenance is currently active.",
    @ServerTimestamp val lastBackupAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Shop(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val shopName: String = "",
    val address: String = "",
    val phone: String = "",
    val status: String = ShopStatus.ACTIVE.name,
    val memberUids: List<String> = emptyList(),
    val memberEmails: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): ShopStatus = ShopStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class Worker(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val shopId: String = "",
    val shopName: String = "",
    val workerUid: String = "",
    val employeeId: String = "",
    val name: String = "",
    val email: String = "",
    val mobile: String = "",
    val pin: String = "0000",
    val role: String = "WORKER",
    val status: String = WorkerStatus.ACTIVE.name,
    val joiningDate: String = "",
    val totalSales: Double = 0.0,
    val firstLoginDone: Boolean = false,
    val photoUrl: String = "",
    val photoBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): WorkerStatus = WorkerStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class CatalogItem(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val category: String = CatalogCategory.SERVICES.name,
    val name: String = "",
    val description: String = "",
    val price: Double = 0.0,
    val active: Boolean = true,
    val memberEmails: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): CatalogCategory = CatalogCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class Sale(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val shopId: String = "",
    val shopName: String = "",
    val workerId: String = "",
    val workerUid: String = "",
    val workerName: String = "",
    val billNumber: String = "",
    val itemName: String = "",
    val category: String = CatalogCategory.SERVICES.name,
    val quantity: Long = 1L,
    val unitPrice: Double = 0.0,
    val discount: Double = 0.0,
    val amount: Double = 0.0,
    val paymentMode: String = PaymentMode.CASH.name,
    val date: String = "",
    val month: String = "",
    val notes: String = "",
    val shopMemberEmails: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun paymentModeEnum(): PaymentMode = PaymentMode.fromRaw(paymentMode)
}

data class SaleRecord(
    val sale: Sale,
    val isPendingSync: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val actorRole: String = "ADMIN",
    val action: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
