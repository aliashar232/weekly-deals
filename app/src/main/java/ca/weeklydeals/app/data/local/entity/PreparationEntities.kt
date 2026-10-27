package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "medical_info")
data class MedicalInfoEntity(
    @PrimaryKey val id: String = "me",
    val allergies: String = "",
    val conditions: String = "",
    val medications: String = "",
    val notes: String = "",
    val attachToAlerts: Boolean = false,
)

@Entity(tableName = "safety_plan")
data class SafetyPlanEntity(
    @PrimaryKey val id: String = "me",
    val safePlace: String = "",
    val supportPeople: String = "",
    val transport: String = "",
    val dependents: String = "",
    val notes: String = "",
    val checkedItems: Set<String> = emptySet(),
)
