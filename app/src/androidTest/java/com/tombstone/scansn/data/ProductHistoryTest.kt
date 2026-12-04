package com.tombstone.scansn.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProductHistoryTest {
    private lateinit var database: ScanSNDatabase
    private lateinit var repository: ProductRepository

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, ScanSNDatabase::class.java).build()
        repository = ProductRepository(database.productDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun creatingProductWritesOneInitialHistoryEntry() = runBlocking {
        val id = repository.save(testProduct(createdAt = 1_000, updatedAt = 2_000))

        val history = repository.history(id).first()
        assertEquals(1, history.size)
        assertEquals(id, history[0].productId)
        assertNull(history[0].fromStatus)
        assertEquals(ProductStatus.IN_STOCK, history[0].toStatus)
        assertEquals(1_000, history[0].changedAt)
        assertEquals("", history[0].note)
    }

    @Test
    fun savingWithoutStatusChangeDoesNotDuplicateHistory() = runBlocking {
        val id = repository.save(testProduct())
        val existing = database.productDao().getById(id)!!

        repository.save(existing.copy(location = "Стеллаж А", updatedAt = 3_000))

        val history = repository.history(id).first()
        assertEquals(1, history.size)
        assertEquals("Стеллаж А", database.productDao().getById(id)?.location)
    }

    @Test
    fun changingStatusWritesFromToAndUpdateTimestamp() = runBlocking {
        val id = repository.save(testProduct())
        val existing = database.productDao().getById(id)!!

        repository.save(existing.copy(status = ProductStatus.RESERVED, updatedAt = 7_000))

        val history = repository.history(id).first()
        assertEquals(2, history.size)
        assertEquals(ProductStatus.IN_STOCK, history[0].fromStatus)
        assertEquals(ProductStatus.RESERVED, history[0].toStatus)
        assertEquals(7_000, history[0].changedAt)
    }

    @Test
    fun soldStatusKeepsSaleTimestampAndLeavingSoldPreservesIt() = runBlocking {
        val id = repository.save(testProduct())
        val existing = database.productDao().getById(id)!!
        val soldAt = 8_000L

        repository.save(existing.copy(status = ProductStatus.SOLD, soldAt = soldAt, updatedAt = 8_000))
        repository.save(database.productDao().getById(id)!!.copy(status = ProductStatus.RETURNED, updatedAt = 9_000))

        val current = database.productDao().getById(id)!!
        assertEquals(ProductStatus.RETURNED, current.status)
        assertEquals(soldAt, current.soldAt)
        assertEquals(3, repository.history(id).first().size)
    }

    @Test
    fun deletingProductCascadesOnlyItsStatusHistory() = runBlocking {
        val firstId = repository.save(testProduct(sn = "SN-1"))
        val secondId = repository.save(testProduct(sn = "SN-2"))

        repository.delete(firstId)

        assertTrue(repository.history(firstId).first().isEmpty())
        assertEquals(1, repository.history(secondId).first().size)
    }

    private fun testProduct(
        createdAt: Long = 1_000,
        updatedAt: Long = 1_000,
        sn: String = "SN-1",
    ) = ProductEntity(
        category = ProductCategory.PC_COMPONENT,
        componentType = "GPU",
        brand = "Бренд",
        model = "Модель",
        sn = sn,
        orderNumber = "ORDER-1",
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}
