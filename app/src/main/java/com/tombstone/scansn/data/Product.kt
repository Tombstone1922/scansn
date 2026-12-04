package com.tombstone.scansn.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

enum class ProductCategory(val title: String, val requiresImei: Boolean) {
    PHONE("Телефон", true),
    TABLET("Планшет", false),
    PC_COMPONENT("Комплектующее ПК", false),
}

enum class ProductStatus(val title: String) {
    IN_STOCK("На складе"),
    RESERVED("Резерв"),
    SOLD("Продан"),
    RETURNED("Возвращён"),
    IN_REPAIR("В ремонте"),
    DEFECTIVE("Брак"),
    WRITTEN_OFF("Списан"),
}

@Entity(
    tableName = "products",
    indices = [
        Index(value = ["sn"]),
        Index(value = ["imei"]),
        Index(value = ["orderNumber"]),
        Index(value = ["status"]),
        Index(value = ["soldAt"]),
    ],
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: ProductCategory = ProductCategory.PHONE,
    val componentType: String = "",
    val marketplace: String = "WB",
    val brand: String = "",
    val model: String = "",
    val color: String = "",
    val account: String = "",
    val price: String = "",
    val customsDuty: String = "",
    val sn: String = "",
    val imei: String = "",
    val orderNumber: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "IN_STOCK") val status: ProductStatus = ProductStatus.IN_STOCK,
    @ColumnInfo(defaultValue = "") val location: String = "",
    @ColumnInfo(defaultValue = "") val salePrice: String = "",
    val soldAt: Long? = null,
    @ColumnInfo(defaultValue = "") val marketplaceFee: String = "",
    @ColumnInfo(defaultValue = "") val deliveryCost: String = "",
    @ColumnInfo(defaultValue = "") val otherExpenses: String = "",
)

@Entity(
    tableName = "product_status_history",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["productId"]), Index(value = ["productId", "changedAt"])],
)
data class ProductStatusHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val fromStatus: ProductStatus?,
    val toStatus: ProductStatus,
    val changedAt: Long,
    @ColumnInfo(defaultValue = "") val note: String = "",
)

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ProductEntity?

    @Insert
    suspend fun insert(product: ProductEntity): Long

    @Update
    suspend fun update(product: ProductEntity)

    @Insert
    suspend fun insertHistory(entry: ProductStatusHistoryEntity): Long

    @Query("SELECT * FROM product_status_history WHERE productId = :productId ORDER BY changedAt DESC, id DESC")
    fun observeHistory(productId: Long): Flow<List<ProductStatusHistoryEntity>>

    @Transaction
    suspend fun insertWithHistory(product: ProductEntity): Long {
        val id = insert(product)
        insertHistory(
            ProductStatusHistoryEntity(
                productId = id,
                fromStatus = null,
                toStatus = product.status,
                changedAt = product.createdAt,
            ),
        )
        return id
    }

    @Transaction
    suspend fun updateWithHistory(product: ProductEntity, note: String = "") {
        val previous = getById(product.id) ?: error("Товар ${product.id} не найден")
        update(product)
        if (previous.status != product.status) {
            insertHistory(
                ProductStatusHistoryEntity(
                    productId = product.id,
                    fromStatus = previous.status,
                    toStatus = product.status,
                    changedAt = product.updatedAt,
                    note = note,
                ),
            )
        }
    }

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM products WHERE sn = :value AND id != :excludeId AND sn != '' LIMIT 1")
    suspend fun findSnDuplicate(value: String, excludeId: Long): ProductEntity?

    @Query("SELECT * FROM products WHERE imei = :value AND id != :excludeId AND imei != '' LIMIT 1")
    suspend fun findImeiDuplicate(value: String, excludeId: Long): ProductEntity?
}

class ProductRepository(private val dao: ProductDao) {
    val products = dao.observeAll()

    fun history(productId: Long): Flow<List<ProductStatusHistoryEntity>> = dao.observeHistory(productId)

    suspend fun save(product: ProductEntity): Long = if (product.id == 0L) {
        dao.insertWithHistory(product)
    } else {
        dao.updateWithHistory(product)
        product.id
    }

    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun findSnDuplicate(value: String, excludeId: Long) = dao.findSnDuplicate(value, excludeId)
    suspend fun findImeiDuplicate(value: String, excludeId: Long) = dao.findImeiDuplicate(value, excludeId)
}
