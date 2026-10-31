package ca.weeklydeals.app.data.local.entity

import androidx.room.ColumnInfo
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
    @ColumnInfo(defaultValue = "") val warningSigns: String = "",
    @ColumnInfo(defaultValue = "") val copingSteps: String = "",
    @ColumnInfo(defaultValue = "") val services: String = "",
    @ColumnInfo(defaultValue = "") val saferSteps: String = "",
    @ColumnInfo(defaultValue = "") val reasons: String = "",
    /** Where the guided builder resumes (#52). */
    @ColumnInfo(defaultValue = "0") val lastStep: Int = 0,
    /** Once finished, the home tile opens the plan rather than the builder. */
    @ColumnInfo(defaultValue = "0") val completed: Boolean = false,
)

/** A person the survivor can call from their plan. A copy, so it outlives the trusted contact. */
@Entity(tableName = "safety_plan_contacts")
data class SafetyPlanContactEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String,
    val position: Int,
)
