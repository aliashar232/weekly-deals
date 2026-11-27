package ca.weeklydeals.app.data.chapter

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaferSpacesLetterTest {
    private val template =
        "Date: %1\$s\nTo: %2\$s\nRe: Notice to Terminate Tenancy at %3\$s\n\n" +
            "I am giving 28 days' written notice to end my tenancy on %4\$s under Alberta's Safer Spaces legislation. " +
            "My Safer Spaces certificate from an authorized professional is attached to this notice.\n\n" +
            "Sincerely,\n%5\$s"

    @Test
    fun terminationDateAddsTwentyEightDaysAcrossMonthAndLeapYear() {
        assertEquals(LocalDate.of(2026, 4, 12), SaferSpacesLetter.terminationDate(LocalDate.of(2026, 3, 15)))
        assertEquals(LocalDate.of(2028, 3, 14), SaferSpacesLetter.terminationDate(LocalDate.of(2028, 2, 15)))
    }

    @Test
    fun generatePopulatesFieldsDatesAndCertificateNotice() {
        val input = SaferSpacesLetterInput(
            tenantName = "  Alex Rivera  ",
            rentalAddress = "  10120 Jasper Ave, Apt 402, Edmonton, AB ",
            landlordName = "  Northside Rentals Ltd. ",
            noticeDate = LocalDate.of(2026, 11, 27),
        )
        val letter = SaferSpacesLetter.generate(input, template, locale = Locale.CANADA)
        assertTrue(letter.contains("November 27, 2026"))
        assertTrue(letter.contains("December 25, 2026"))
        assertTrue(letter.contains("Alex Rivera"))
        assertTrue(letter.contains("10120 Jasper Ave, Apt 402, Edmonton, AB"))
        assertTrue(letter.contains("Northside Rentals Ltd."))
        assertTrue(letter.contains("Safer Spaces certificate"))
        assertFalse(letter.contains("[Your Name]"))
    }

    @Test
    fun generateUsesFallbacksWhenFieldsBlank() {
        val input = SaferSpacesLetterInput(
            tenantName = "   ",
            rentalAddress = "",
            landlordName = "\t",
            noticeDate = LocalDate.of(2026, 5, 1),
        )
        val letter = SaferSpacesLetter.generate(
            input = input,
            template = template,
            fallbackLandlord = "[Landlord]",
            fallbackAddress = "[Address]",
            fallbackTenant = "[Tenant]",
            locale = Locale.CANADA,
        )
        assertTrue(letter.contains("[Landlord]"))
        assertTrue(letter.contains("[Address]"))
        assertTrue(letter.contains("[Tenant]"))
        assertTrue(letter.contains("May 29, 2026"))
    }
}
