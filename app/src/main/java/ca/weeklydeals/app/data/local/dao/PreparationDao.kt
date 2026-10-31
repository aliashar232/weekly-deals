package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ca.weeklydeals.app.data.local.entity.MedicalInfoEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanContactEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PreparationDao {
    @Query("SELECT * FROM medical_info WHERE id = 'me'")
    fun observeMedical(): Flow<MedicalInfoEntity?>
    @Query("SELECT * FROM medical_info WHERE id = 'me'")
    suspend fun medical(): MedicalInfoEntity?
    @Query("SELECT * FROM safety_plan WHERE id = 'me'")
    fun observePlan(): Flow<SafetyPlanEntity?>
    @Query("SELECT * FROM safety_plan WHERE id = 'me'")
    suspend fun plan(): SafetyPlanEntity?
    @Query("SELECT * FROM safety_plan_contacts ORDER BY position")
    fun observePlanContacts(): Flow<List<SafetyPlanContactEntity>>
    @Query("SELECT * FROM safety_plan_contacts ORDER BY position")
    suspend fun planContacts(): List<SafetyPlanContactEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePlanContact(value: SafetyPlanContactEntity)
    @Query("DELETE FROM safety_plan_contacts WHERE id = :id")
    suspend fun deletePlanContact(id: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveMedical(value: MedicalInfoEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePlan(value: SafetyPlanEntity)
}
