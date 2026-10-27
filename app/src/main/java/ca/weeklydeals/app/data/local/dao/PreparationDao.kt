package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ca.weeklydeals.app.data.local.entity.MedicalInfoEntity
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
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveMedical(value: MedicalInfoEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePlan(value: SafetyPlanEntity)
}
