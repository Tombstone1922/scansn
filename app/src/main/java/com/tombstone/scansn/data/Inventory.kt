package com.tombstone.scansn.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class InventorySessionState {
    ACTIVE,
    COMPLETED,
    CANCELLED,
}

enum class InventoryCodeType {
    SN,
    IMEI,
    ORDER_NUMBER,
    UNKNOWN,
}

enum class InventoryScanResult {
    MATCHED_EXPECTED,
    DUPLICATE_IN_SESSION,
    EXISTS_OUTSIDE_EXPECTED,
    UNKNOWN,
    AMBIGUOUS,
}

@Entity(tableName = "inventory_sessions")
data class InventorySessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val state: InventorySessionState,
    val marketplace: String?,
    val location: String?,
    val startedAt: Long,
    val finishedAt: Long?,
)

@Entity(
    tableName = "inventory_expected",
    primaryKeys = ["sessionId", "productId"],
    foreignKeys = [
        ForeignKey(
            entity = InventorySessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class InventoryExpectedEntity(
    val sessionId: Long,
    val productId: Long,
    val matchedAt: Long?,
)

@Entity(
    tableName = "inventory_scans",
    foreignKeys = [
        ForeignKey(
            entity = InventorySessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["sessionId", "normalizedValue"]),
        Index(value = ["sessionId", "scannedAt"]),
    ],
)
data class InventoryScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val rawValue: String,
    val normalizedValue: String,
    val codeType: InventoryCodeType,
    val productId: Long?,
    val result: InventoryScanResult,
    val scannedAt: Long,
)
