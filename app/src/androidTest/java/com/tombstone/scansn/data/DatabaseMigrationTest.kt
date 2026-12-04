package com.tombstone.scansn.data

import android.content.Context
import android.database.Cursor
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        ScanSNDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        context.deleteDatabase(TEST_DB)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun migrate1To4PreservesAllExistingData() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            LEGACY_PRODUCTS.forEach { product -> insertVersion1(db, product) }
        }

        helper.runMigrationsAndValidate(TEST_DB, 4, true, *ScanSNDatabase.MIGRATIONS).use { db ->
            assertMigratedProducts(db, sourceVersion = 1)
            assertInitialHistory(db)
            assertDeviceCache(db, expected = false)
        }
        verifyRoomCanReadMigratedDatabase(expectCachedDevice = false)
    }

    @Test
    fun migrate2To4PreservesAllExistingData() {
        helper.createDatabase(TEST_DB, 2).use { db ->
            LEGACY_PRODUCTS.forEach { product -> insertVersion2(db, product) }
        }

        helper.runMigrationsAndValidate(TEST_DB, 4, true, *ScanSNDatabase.MIGRATIONS).use { db ->
            assertMigratedProducts(db, sourceVersion = 2)
            assertInitialHistory(db)
            assertDeviceCache(db, expected = false)
        }
        verifyRoomCanReadMigratedDatabase(expectCachedDevice = false)
    }

    @Test
    fun migrate3To4PreservesProductsAndDeviceCache() {
        createVersion3Database()

        helper.runMigrationsAndValidate(TEST_DB, 4, true, *ScanSNDatabase.MIGRATIONS).use { db ->
            assertMigratedProducts(db, sourceVersion = 3)
            assertInitialHistory(db)
            assertDeviceCache(db, expected = true)
        }
        verifyRoomCanReadMigratedDatabase(expectCachedDevice = true)
    }

    private fun createVersion3Database() {
        context.openOrCreateDatabase(TEST_DB, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(PRODUCTS_VERSION_2_SQL)
            db.execSQL("CREATE INDEX IF NOT EXISTS index_products_sn ON products(sn)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_products_imei ON products(imei)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_products_orderNumber ON products(orderNumber)")
            db.execSQL(DEVICE_CACHE_SQL)
            LEGACY_PRODUCTS.forEach { product ->
                db.execSQL(INSERT_VERSION_2_SQL, product.bindArgs(includeComponentType = true))
            }
            db.execSQL(
                "INSERT INTO device_info_cache VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf(
                    CACHE_KEY,
                    "Марка",
                    "Телефон 😀",
                    "{\"display\":\"6,7 дюйма\"}",
                    "https://example.test/device",
                    5_500L,
                ),
            )
            db.version = 3
        }
    }

    private fun assertMigratedProducts(db: SupportSQLiteDatabase, sourceVersion: Int) {
        db.query("SELECT * FROM products ORDER BY id").use { cursor ->
            assertEquals(LEGACY_PRODUCTS.size, cursor.count)
            LEGACY_PRODUCTS.forEach { expected ->
                assertTrue(cursor.moveToNext())
                assertProduct(cursor, expected, sourceVersion)
            }
        }
    }

    private fun assertProduct(cursor: Cursor, expected: LegacyProduct, sourceVersion: Int) {
        assertEquals(expected.id, cursor.long("id"))
        assertEquals(expected.category, cursor.string("category"))
        assertEquals(if (sourceVersion == 1) "" else expected.componentType, cursor.string("componentType"))
        assertEquals(expected.marketplace, cursor.string("marketplace"))
        assertEquals(expected.brand, cursor.string("brand"))
        assertEquals(expected.model, cursor.string("model"))
        assertEquals(expected.color, cursor.string("color"))
        assertEquals(expected.account, cursor.string("account"))
        assertEquals(expected.price, cursor.string("price"))
        assertEquals(expected.customsDuty, cursor.string("customsDuty"))
        assertEquals(expected.sn, cursor.string("sn"))
        assertEquals(expected.imei, cursor.string("imei"))
        assertEquals(expected.orderNumber, cursor.string("orderNumber"))
        assertEquals(expected.notes, cursor.string("notes"))
        assertEquals(expected.createdAt, cursor.long("createdAt"))
        assertEquals(expected.updatedAt, cursor.long("updatedAt"))

        assertEquals(ProductStatus.IN_STOCK.name, cursor.string("status"))
        assertEquals("", cursor.string("location"))
        assertEquals("", cursor.string("salePrice"))
        assertTrue(cursor.isNull(cursor.getColumnIndexOrThrow("soldAt")))
        assertEquals("", cursor.string("marketplaceFee"))
        assertEquals("", cursor.string("deliveryCost"))
        assertEquals("", cursor.string("otherExpenses"))
    }

    private fun assertInitialHistory(db: SupportSQLiteDatabase) {
        LEGACY_PRODUCTS.forEach { product ->
            db.query(
                "SELECT fromStatus, toStatus, changedAt, note FROM product_status_history WHERE productId = ?",
                arrayOf(product.id),
            ).use { cursor ->
                assertEquals(1, cursor.count)
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.isNull(cursor.getColumnIndexOrThrow("fromStatus")))
                assertEquals(ProductStatus.IN_STOCK.name, cursor.string("toStatus"))
                assertEquals(product.updatedAt, cursor.long("changedAt"))
                assertEquals("", cursor.string("note"))
            }
        }
        assertEquals(LEGACY_PRODUCTS.size, scalarCount(db, "SELECT COUNT(*) FROM product_status_history"))
    }

    private fun assertDeviceCache(db: SupportSQLiteDatabase, expected: Boolean) {
        assertEquals(if (expected) 1 else 0, scalarCount(db, "SELECT COUNT(*) FROM device_info_cache"))
        if (!expected) return
        db.query("SELECT * FROM device_info_cache WHERE deviceKey = ?", arrayOf(CACHE_KEY)).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Марка", cursor.string("brand"))
            assertEquals("Телефон 😀", cursor.string("model"))
            assertEquals("{\"display\":\"6,7 дюйма\"}", cursor.string("fieldsJson"))
            assertEquals("https://example.test/device", cursor.string("sourceUrl"))
            assertEquals(5_500L, cursor.long("fetchedAt"))
        }
    }

    private fun verifyRoomCanReadMigratedDatabase(expectCachedDevice: Boolean) {
        val database = Room.databaseBuilder(context, ScanSNDatabase::class.java, TEST_DB)
            .addMigrations(*ScanSNDatabase.MIGRATIONS)
            .build()
        try {
            runBlocking {
                assertEquals(LEGACY_PRODUCTS.size, database.productDao().observeAll().first().size)
                LEGACY_PRODUCTS.forEach { product ->
                    assertEquals(1, database.productDao().observeHistory(product.id).first().size)
                }
                val cached = database.deviceInfoDao().get(CACHE_KEY)
                if (expectCachedDevice) {
                    assertEquals("Телефон 😀", cached?.model)
                } else {
                    assertNull(cached)
                }
            }
        } finally {
            database.close()
        }
    }

    private fun scalarCount(db: SupportSQLiteDatabase, sql: String): Int = db.query(sql).use { cursor ->
        assertTrue(cursor.moveToFirst())
        cursor.getInt(0)
    }

    private fun insertVersion1(db: SupportSQLiteDatabase, product: LegacyProduct) {
        db.execSQL(INSERT_VERSION_1_SQL, product.bindArgs(includeComponentType = false))
    }

    private fun insertVersion2(db: SupportSQLiteDatabase, product: LegacyProduct) {
        db.execSQL(INSERT_VERSION_2_SQL, product.bindArgs(includeComponentType = true))
    }

    private fun Cursor.string(column: String): String = getString(getColumnIndexOrThrow(column))
    private fun Cursor.long(column: String): Long = getLong(getColumnIndexOrThrow(column))

    private data class LegacyProduct(
        val id: Long,
        val category: String,
        val componentType: String,
        val marketplace: String,
        val brand: String,
        val model: String,
        val color: String,
        val account: String,
        val price: String,
        val customsDuty: String,
        val sn: String,
        val imei: String,
        val orderNumber: String,
        val notes: String,
        val createdAt: Long,
        val updatedAt: Long,
    ) {
        fun bindArgs(includeComponentType: Boolean): Array<Any> = buildList {
            add(id)
            add(category)
            if (includeComponentType) add(componentType)
            add(marketplace)
            add(brand)
            add(model)
            add(color)
            add(account)
            add(price)
            add(customsDuty)
            add(sn)
            add(imei)
            add(orderNumber)
            add(notes)
            add(createdAt)
            add(updatedAt)
        }.toTypedArray()
    }

    companion object {
        private const val TEST_DB = "migration-test.db"
        private const val CACHE_KEY = "марка|телефон"

        private val LEGACY_PRODUCTS = listOf(
            LegacyProduct(
                id = 1,
                category = "PHONE",
                componentType = "",
                marketplace = "Wildberries • СПБ",
                brand = "Марка",
                model = "Телефон 😀",
                color = "Серый",
                account = "Основной",
                price = "",
                customsDuty = "",
                sn = "SN-${"X".repeat(180)}",
                imei = "001234567890123",
                orderNumber = "ORDER-001",
                notes = "Строка 1\nСтрока 2 — проверка",
                createdAt = 1_000,
                updatedAt = 2_000,
            ),
            LegacyProduct(
                id = 2,
                category = "PC_COMPONENT",
                componentType = "GPU",
                marketplace = "Ozon",
                brand = "Бренд",
                model = "Видеокарта",
                color = "",
                account = "",
                price = "16934,50",
                customsDuty = "",
                sn = "SN-2",
                imei = "",
                orderNumber = "ЗАКАЗ-2",
                notes = "",
                createdAt = 3_000,
                updatedAt = 4_000,
            ),
        )

        private const val PRODUCTS_VERSION_2_SQL =
            "CREATE TABLE IF NOT EXISTS products (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "category TEXT NOT NULL, componentType TEXT NOT NULL, marketplace TEXT NOT NULL, " +
                "brand TEXT NOT NULL, model TEXT NOT NULL, color TEXT NOT NULL, account TEXT NOT NULL, " +
                "price TEXT NOT NULL, customsDuty TEXT NOT NULL, sn TEXT NOT NULL, imei TEXT NOT NULL, " +
                "orderNumber TEXT NOT NULL, notes TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"

        private const val DEVICE_CACHE_SQL =
            "CREATE TABLE IF NOT EXISTS device_info_cache (" +
                "deviceKey TEXT NOT NULL PRIMARY KEY, brand TEXT NOT NULL, model TEXT NOT NULL, " +
                "fieldsJson TEXT NOT NULL, sourceUrl TEXT NOT NULL, fetchedAt INTEGER NOT NULL)"

        private const val INSERT_VERSION_1_SQL =
            "INSERT INTO products (id, category, marketplace, brand, model, color, account, price, customsDuty, " +
                "sn, imei, orderNumber, notes, createdAt, updatedAt) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"

        private const val INSERT_VERSION_2_SQL =
            "INSERT INTO products (id, category, componentType, marketplace, brand, model, color, account, price, customsDuty, " +
                "sn, imei, orderNumber, notes, createdAt, updatedAt) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
    }
}
