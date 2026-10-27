package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.dao.PreparationDao
import ca.weeklydeals.app.data.local.entity.MedicalInfoEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity

/** Only the alert-specific, explicitly enabled medical fields ever leave this encrypted store. */
class PreparationRepository(private val dao: PreparationDao) {
    fun observeMedical() = dao.observeMedical()
    fun observePlan() = dao.observePlan()
    suspend fun saveMedical(value: MedicalInfoEntity) {
        require(value.id == "me")
        validate(listOf(value.allergies, value.conditions, value.medications, value.notes))
        dao.saveMedical(value)
    }
    suspend fun savePlan(value: SafetyPlanEntity) {
        require(value.id == "me")
        validate(listOf(value.safePlace, value.supportPeople, value.transport, value.dependents, value.notes))
        require(value.checkedItems.all { it in CHECKLIST_IDS })
        dao.savePlan(value)
    }
    suspend fun medicalForAlert(): Map<String, String>? {
        val value = dao.medical() ?: return null
        if (!value.attachToAlerts) return null
        return mapOf("allergies" to value.allergies, "conditions" to value.conditions,
            "medications" to value.medications, "notes" to value.notes)
            .filterValues { it.isNotBlank() }.takeIf { it.isNotEmpty() }
    }
    private fun validate(fields: List<String>) {
        require(fields.all { it.length <= 1000 }) { "Use at most 1,000 characters per field." }
    }
    companion object {
        val CHECKLIST_IDS = setOf("identification", "health", "medication", "keys", "money", "phone", "clothes", "children", "documents", "contacts")
    }
}
