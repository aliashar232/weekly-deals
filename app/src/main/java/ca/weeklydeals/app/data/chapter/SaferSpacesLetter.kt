package ca.weeklydeals.app.data.chapter

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class SaferSpacesLetterInput(
    val tenantName: String,
    val rentalAddress: String,
    val landlordName: String,
    val noticeDate: LocalDate = LocalDate.now(),
)

object SaferSpacesLetter {
    const val NOTICE_DAYS: Long = 28L

    fun terminationDate(noticeDate: LocalDate): LocalDate = noticeDate.plusDays(NOTICE_DAYS)

    fun formatDate(date: LocalDate, locale: Locale = Locale.CANADA): String =
        date.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", locale))

    /**
     * Builds the plain-text 28-day notice letter from a localized template with placeholders:
     * `%1$s` = noticeDate, `%2$s` = landlordName, `%3$s` = rentalAddress,
     * `%4$s` = terminationDate, `%5$s` = tenantName.
     */
    fun generate(
        input: SaferSpacesLetterInput,
        template: String,
        fallbackLandlord: String = "[Landlord Name]",
        fallbackAddress: String = "[Rental Address]",
        fallbackTenant: String = "[Your Name]",
        locale: Locale = Locale.CANADA,
    ): String {
        val cleanLandlord = input.landlordName.trim().ifEmpty { fallbackLandlord }
        val cleanAddress = input.rentalAddress.trim().ifEmpty { fallbackAddress }
        val cleanTenant = input.tenantName.trim().ifEmpty { fallbackTenant }
        val noticeDateText = formatDate(input.noticeDate, locale)
        val endDateText = formatDate(terminationDate(input.noticeDate), locale)
        return String.format(
            locale,
            template,
            noticeDateText,
            cleanLandlord,
            cleanAddress,
            endDateText,
            cleanTenant,
        )
    }
}
