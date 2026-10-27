package ru.lanwash.demo.domain

import org.junit.Assert.*
import org.junit.Test

class ValidationTest {
    @Test fun latinPlateLettersNormalizeToCyrillic() {
        assertEquals("Т437КК", normalizePlate(" t 437 kk "))
        assertTrue(isValidPlate("T437KK"))
    }
    @Test fun invalidPlateLettersAndPunctuationAreRejected() {
        assertFalse(isValidPlate("Z437KK"))
        assertFalse(isValidPlate("Т43КК"))
        assertFalse(isValidPlate("Т437-КК"))
        assertFalse(isValidPlate("Т437КК797"))
    }
    @Test fun regionAcceptsOnlyRealRussianCodes() {
        assertTrue(isValidRegion("77"))
        assertTrue(isValidRegion("797"))
        assertTrue(isValidRegion("799"))
        assertTrue(isValidRegion("01"))
        assertTrue(isValidRegion("99"))
        assertTrue(isValidRegion("777"))
        assertFalse(isValidRegion("0"))
        assertFalse(isValidRegion("7"))
        assertFalse(isValidRegion("00"))
        assertFalse(isValidRegion("100"))
        assertFalse(isValidRegion("300"))
        assertFalse(isValidRegion("1234"))
        assertFalse(isValidRegion("43x"))
        assertFalse(isValidRegion("ab"))
    }
    @Test fun phonesWithDifferentFormattingNormalizeToOneIdentity() {
        assertEquals("+79851955116", normalizePhone("8 (985) 195-51-16"))
        assertEquals("+79851955116", normalizePhone("+7 985 1955116"))
        assertEquals("+79851955116", normalizePhone("9851955116"))
    }
    @Test fun invalidPhonesAreRejected() {
        assertFalse(isValidPhone("123"))
        assertFalse(isValidPhone("+12025550123"))
        assertTrue(isValidPhone("+7 (985) 195-51-16"))
    }
    @Test fun passwordStrengthUsesLengthCaseDigitAndSpecialCharacter() {
        assertEquals(0, passwordScore(""))
        assertEquals(1, passwordScore("weak"))
        assertEquals(4, passwordScore("LanWash_2026"))
        assertTrue(isValidPassword("LanWash_2026"))
        assertTrue(isValidPassword("LanWash8"))
        assertFalse(isValidPassword("weak1234"))
        assertFalse(isValidPassword("Lw_2"))
        assertFalse(isValidPassword("Lan Wash_2026"))
    }
    @Test fun longSingleCasePasswordCannotBypassTheStrengthThreshold() {
        assertEquals(2, passwordScore("abcdefghijkl1"))
        assertFalse(isValidPassword("abcdefghijkl1"))
        assertEquals(1, passwordScore("abcdefghijkl"))
        assertEquals(3, passwordScore("Abcdefghij1"))
        assertEquals(4, passwordScore("Abcdefghijk1"))
        assertTrue(isValidPassword("Abcdefghijk1"))
    }
    @Test fun shortPasswordDoesNotReceiveTheLengthPoint() {
        assertEquals(3, passwordScore("Ab1!"))
        assertFalse(isValidPassword("Ab1!"))
        assertEquals(1, passwordScore("1"))
        assertEquals(2, passwordScore("aB1"))
        assertEquals(4, passwordScore("Abcdef1!"))
    }
    @Test fun catalogHasDependentBrandModels() {
        assertTrue("Toyota" in CarCatalog.brands)
        assertTrue("Camry" in CarCatalog.models("Toyota"))
        assertFalse("Rio" in CarCatalog.models("Toyota"))
        assertTrue(CarCatalog.models("Unknown").isEmpty())
    }
    @Test fun catalogCoversPopularRussianMarketBrands() {
        assertTrue(CarCatalog.brands.size >= 25)
        assertEquals("Lada", CarCatalog.brands.first())
        assertTrue("Priora" in CarCatalog.models("Lada"))
        assertTrue("Niva Travel" in CarCatalog.models("Lada"))
        assertTrue("Patriot" in CarCatalog.models("UAZ"))
        assertTrue("6" in CarCatalog.models("Москвич"))
        assertTrue("Tiggo 7 Pro Max" in CarCatalog.models("Chery"))
        assertTrue("Jolion" in CarCatalog.models("Haval"))
        CarCatalog.modelsByBrand.forEach { (brand, models) -> assertTrue("$brand must list models", models.size in 2..12) }
    }
    @Test fun taxIdChecksLegalEntityAndIndividualChecksums() {
        assertTrue(isValidTaxId("7700000009"))
        assertTrue(isValidTaxId("770000000082"))
        assertFalse(isValidTaxId("7700000008"))
        assertFalse(isValidTaxId("770000000083"))
        assertFalse(isValidTaxId("0000000000"))
        assertFalse(isValidTaxId("7700000"))
    }
}
