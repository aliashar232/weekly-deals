package ca.weeklydeals.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import ca.weeklydeals.app.data.local.entity.OnboardingEntity

@Dao
interface OnboardingDao {
    @Query("SELECT * FROM onboarding WHERE id = 'me'")
    suspend fun get(): OnboardingEntity?

    @Upsert
    suspend fun upsert(progress: OnboardingEntity)
}
