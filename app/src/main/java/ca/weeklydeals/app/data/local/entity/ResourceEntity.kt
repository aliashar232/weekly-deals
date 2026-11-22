package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A support resource (design doc 3.3.3.c). DEFAULT rows ship with the app; USER rows are editable. */
@Entity(tableName = "resources", indices = [Index("category")])
data class ResourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: ResourceCategory,
    val phone: String? = null,
    val website: String? = null,
    val address: String? = null,
    val open24h: Boolean = false,
    val source: ResourceSource = ResourceSource.USER,
    val weeklyHours: String? = null,
    val privateReminder: String? = null,
    val savedAt: Long? = null,
)
