package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** The single-row survivor profile (design doc 3.3.3.c). The id is always "me". */
@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: String = "me",
    val situationSummary: String = "",
    val documentsToGather: String = "",
    val medicalInfo: String = "",
    val sharedFields: Set<String> = emptySet(),
    @androidx.room.ColumnInfo(defaultValue = "''")
    val emergencyAddress: String = "",
)
