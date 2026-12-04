package com.tombstone.scansn.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProductStatusTest {
    @Test
    fun storedStatusNamesAreStable() {
        assertEquals(
            listOf("IN_STOCK", "RESERVED", "SOLD", "RETURNED", "IN_REPAIR", "DEFECTIVE", "WRITTEN_OFF"),
            ProductStatus.entries.map { it.name },
        )
    }

    @Test
    fun newProductUsesSafeAccountingDefaults() {
        val product = ProductEntity()

        assertEquals(ProductStatus.IN_STOCK, product.status)
        assertEquals("", product.location)
        assertEquals("", product.salePrice)
        assertNull(product.soldAt)
        assertEquals("", product.marketplaceFee)
        assertEquals("", product.deliveryCost)
        assertEquals("", product.otherExpenses)
    }
}
