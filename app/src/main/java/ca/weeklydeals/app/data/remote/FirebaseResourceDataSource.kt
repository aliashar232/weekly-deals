package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.repository.ResourceHours

import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import ca.weeklydeals.app.data.local.entity.ResourceSource
import ca.weeklydeals.app.data.remote.dto.ResourceDto
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.util.Locale
import kotlinx.coroutines.tasks.await

class FirebaseResourceDataSource(private val firestore: FirebaseFirestore) : ResourceDirectory {
    override suspend fun fetchDefaults(): List<ResourceEntity> =
        firestore.collection(FirestorePaths.RESOURCES).get(Source.SERVER).await().documents.map { document ->
            val dto = requireNotNull(document.toObject(ResourceDto::class.java)) { "Invalid resource record" }
            require(dto.name.isNotBlank()) { "Resource name is missing" }
            ResourceEntity(
                id = document.id,
                name = dto.name.trim(),
                category = ResourceCategory.valueOf(dto.category.trim().uppercase(Locale.ROOT)),
                phone = dto.phone.trim().takeIf { it.isNotEmpty() },
                website = dto.website.trim().takeIf { it.isNotEmpty() },
                address = dto.address.trim().takeIf { it.isNotEmpty() },
                open24h = dto.open24h,
                weeklyHours = dto.weeklyHours?.takeIf { ResourceHours.parse(it) != null },
                source = ResourceSource.DEFAULT,
            )
        }
}
