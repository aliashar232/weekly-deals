package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.dao.PreparationDao
import ca.weeklydeals.app.data.local.entity.MedicalInfoEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanContactEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import java.util.UUID

/** Only the alert-specific, explicitly enabled medical fields ever leave this encrypted store. */
class PreparationRepository(private val dao: PreparationDao) {
    fun observeMedical() = dao.observeMedical()
    fun observePlan() = dao.observePlan()
    fun observePlanContacts() = dao.observePlanContacts()
    suspend fun plan() = dao.plan()
    suspend fun saveMedical(value: MedicalInfoEntity) {
        require(value.id == "me")
        validate(listOf(value.allergies, value.conditions, value.medications, value.notes))
        dao.saveMedical(value)
    }
    suspend fun savePlan(value: SafetyPlanEntity) {
        require(value.id == "me")
        validate(planText(value))
        require(value.lastStep >= 0)
        require(value.checkedItems.all { it in CHECKLIST_IDS })
        dao.savePlan(value)
    }

    /** Adds someone to the plan; a number that is already there is not added twice. */
    suspend fun addPlanContact(name: String, phone: String) {
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= MAX_NAME)
        require(PHONE.matches(cleanPhone))
        val existing = dao.planContacts()
        if (existing.any { digits(it.phone) == digits(cleanPhone) }) return
        val position = (existing.maxOfOrNull { it.position } ?: -1) + 1
        dao.savePlanContact(SafetyPlanContactEntity(UUID.randomUUID().toString(), cleanName, cleanPhone, position))
    }

    suspend fun removePlanContact(id: String) = dao.deletePlanContact(id)

    suspend fun medicalForAlert(): Map<String, String>? {
        val value = dao.medical() ?: return null
        if (!value.attachToAlerts) return null
        return mapOf("allergies" to value.allergies, "conditions" to value.conditions,
            "medications" to value.medications, "notes" to value.notes)
            .filterValues { it.isNotBlank() }.takeIf { it.isNotEmpty() }
    }
    private fun validate(fields: List<String>) {
        require(fields.all { it.length <= MAX_FIELD }) { "Use at most 1,000 characters per field." }
    }
    private fun digits(phone: String) = phone.filter(Char::isDigit)
    companion object {
        private const val MAX_FIELD = 1000
        private const val MAX_NAME = 200
        private val PHONE = Regex("[+0-9() .-]{3,30}")

        private fun planText(plan: SafetyPlanEntity) = with(plan) {
            listOf(safePlace, supportPeople, transport, dependents, notes, warningSigns, copingSteps, services, saferSteps, reasons)
        }

        fun tooLong(plan: SafetyPlanEntity) = planText(plan).any { it.length > MAX_FIELD }

        val CHECKLIST_IDS = setOf("identification", "health", "medication", "keys", "money", "phone", "clothes", "children", "documents", "contacts")
    }
}
