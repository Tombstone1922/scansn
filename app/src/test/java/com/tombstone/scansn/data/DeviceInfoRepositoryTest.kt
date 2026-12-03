package com.tombstone.scansn.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceInfoRepositoryTest {
    @Test
    fun normalizeTacKeepsEightDigitTac() {
        assertEquals("12345678", DeviceInfoRepository.normalizeTac("12345678"))
    }

    @Test
    fun normalizeTacUsesFirstEightDigitsOfImei() {
        assertEquals("12345678", DeviceInfoRepository.normalizeTac("123456789012345"))
    }

    @Test
    fun normalizeTacIgnoresFormattingCharacters() {
        assertEquals("12345678", DeviceInfoRepository.normalizeTac("12-345-678-901-234-5"))
    }

    @Test
    fun normalizeTacRejectsOtherLengths() {
        assertNull(DeviceInfoRepository.normalizeTac("1234567"))
        assertNull(DeviceInfoRepository.normalizeTac("123456789"))
        assertNull(DeviceInfoRepository.normalizeTac(""))
    }
}
