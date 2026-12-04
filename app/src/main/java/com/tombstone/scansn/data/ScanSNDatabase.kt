package com.tombstone.scansn.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "device_info_cache")
data class DeviceInfoCacheEntity(
    @PrimaryKey val deviceKey: String,
    val brand: String,
    val model: String,
    val fieldsJson: String,
    val sourceUrl: String,
    val fetchedAt: Long,
)

@Dao
interface DeviceInfoDao {
    @Query("SELECT * FROM device_info_cache WHERE deviceKey = :deviceKey LIMIT 1")
    suspend fun get(deviceKey: String): DeviceInfoCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(info: DeviceInfoCacheEntity)
}

@Database(
    entities = [
        ProductEntity::class,
        ProductStatusHistoryEntity::class,
        DeviceInfoCacheEntity::class,
        InventorySessionEntity::class,
        InventoryExpectedEntity::class,
        InventoryScanEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class ScanSNDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun deviceInfoDao(): DeviceInfoDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN componentType TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS device_info_cache (
                        deviceKey TEXT NOT NULL PRIMARY KEY, brand TEXT NOT NULL, model TEXT NOT NULL,
                        fieldsJson TEXT NOT NULL, sourceUrl TEXT NOT NULL, fetchedAt INTEGER NOT NULL
                    )""".trimIndent(),
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN status TEXT NOT NULL DEFAULT 'IN_STOCK'")
                db.execSQL("ALTER TABLE products ADD COLUMN location TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN salePrice TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN soldAt INTEGER")
                db.execSQL("ALTER TABLE products ADD COLUMN marketplaceFee TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN deliveryCost TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN otherExpenses TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS product_status_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        productId INTEGER NOT NULL,
                        fromStatus TEXT,
                        toStatus TEXT NOT NULL,
                        changedAt INTEGER NOT NULL,
                        note TEXT NOT NULL DEFAULT '',
                        FOREIGN KEY(productId) REFERENCES products(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )""".trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_product_status_history_productId ON product_status_history(productId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_product_status_history_productId_changedAt ON product_status_history(productId, changedAt)")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS inventory_sessions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        state TEXT NOT NULL,
                        marketplace TEXT,
                        location TEXT,
                        startedAt INTEGER NOT NULL,
                        finishedAt INTEGER
                    )""".trimIndent(),
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS inventory_expected (
                        sessionId INTEGER NOT NULL,
                        productId INTEGER NOT NULL,
                        matchedAt INTEGER,
                        PRIMARY KEY(sessionId, productId),
                        FOREIGN KEY(sessionId) REFERENCES inventory_sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )""".trimIndent(),
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS inventory_scans (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sessionId INTEGER NOT NULL,
                        rawValue TEXT NOT NULL,
                        normalizedValue TEXT NOT NULL,
                        codeType TEXT NOT NULL,
                        productId INTEGER,
                        result TEXT NOT NULL,
                        scannedAt INTEGER NOT NULL,
                        FOREIGN KEY(sessionId) REFERENCES inventory_sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )""".trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_scans_sessionId ON inventory_scans(sessionId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_scans_sessionId_normalizedValue ON inventory_scans(sessionId, normalizedValue)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_scans_sessionId_scannedAt ON inventory_scans(sessionId, scannedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_products_status ON products(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_products_soldAt ON products(soldAt)")

                db.execSQL(
                    """INSERT INTO product_status_history
                        (productId, fromStatus, toStatus, changedAt, note)
                        SELECT id, NULL, 'IN_STOCK', updatedAt, '' FROM products""".trimIndent(),
                )
            }
        }

        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)

        @Volatile
        private var instance: ScanSNDatabase? = null

        fun get(context: Context): ScanSNDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, ScanSNDatabase::class.java, "scansn.db")
                .addMigrations(*MIGRATIONS)
                .build()
                .also { instance = it }
        }
    }
}
