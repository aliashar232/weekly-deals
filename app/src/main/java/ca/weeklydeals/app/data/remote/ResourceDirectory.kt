package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.local.entity.ResourceEntity

/** Server-owned defaults only; personal resources never leave the device. */
fun interface ResourceDirectory {
    suspend fun fetchDefaults(): List<ResourceEntity>
}