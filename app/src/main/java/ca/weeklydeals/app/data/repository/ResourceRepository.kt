package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.dao.ResourceDao
import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import ca.weeklydeals.app.data.local.entity.ResourceSource
import java.util.UUID
import ca.weeklydeals.app.data.remote.ResourceDirectory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Support resources (design doc 3.3.3.c, backlog #9/#25).
 *
 * DEFAULT rows are bundled with the app and refreshed from Firestore; they are read-only
 * here. USER rows are the survivor's own and are the only ones that can be edited or removed.
 */
public class ResourceRepository(
    private val resourceDao: ResourceDao,
    private val directory: ResourceDirectory? = null,
    private val clock: Clock = System::currentTimeMillis,
) {
    private val seedLock = Mutex()

    public fun observeAll(): Flow<List<ResourceEntity>> = resourceDao.observeAll()

    /** The survivor's own saved services (backlog #25.2). */
    public fun observePersonal(): Flow<List<ResourceEntity>> = resourceDao.observeBySource(ResourceSource.USER)

    /** The bundled / server-refreshed default directory (backlog #25.2). */
    public fun observeDirectory(): Flow<List<ResourceEntity>> = resourceDao.observeBySource(ResourceSource.DEFAULT)

    public fun observeByCategory(category: ResourceCategory): Flow<List<ResourceEntity>> =
        resourceDao.observeByCategory(category)

    public suspend fun get(id: String): ResourceEntity? = resourceDao.get(id)

    /** Fill missing bundled defaults without overwriting locally cached server updates. */
    public suspend fun seedDefaults(): Int = seedLock.withLock {
        resourceDao.seedMissingDefaults(DEFAULTS)
    }

    /**
     * Bundled services remain available offline; published records take precedence on matching
     * ids. Failed, empty, or invalid responses leave the saved directory intact.
     * Personal resources are neither uploaded nor replaced.
     */
    public suspend fun refreshDefaults(): Boolean {
        val remote = directory ?: error("Resource refresh is unavailable")
        val published = remote.fetchDefaults()
        if (published.isEmpty()) return false
        require(published.all { it.id.isNotBlank() && it.name.isNotBlank() && it.source == ResourceSource.DEFAULT })
        require(published.map { it.id }.distinct().size == published.size)
        val refreshed = (DEFAULTS.associateBy { it.id } + published.associateBy { it.id }).values.toList()
        seedLock.withLock { resourceDao.replaceDefaults(refreshed) }
        return true
    }

    suspend fun saveOfflineCard(id: String, reminder: String) {
        require(reminder.length <= 240)
        val original = requireNotNull(resourceDao.get(id))
        require(original.source == ResourceSource.DEFAULT)
        resourceDao.insert(original.copy(id = UUID.randomUUID().toString(), source = ResourceSource.USER,
            privateReminder = reminder.trim(), savedAt = clock()))
    }

    /** Adds one of the survivor's own resources. */
    public suspend fun add(
        name: String,
        category: ResourceCategory,
        phone: String? = null,
        website: String? = null,
        address: String? = null,
        open24h: Boolean = false,
    ): ResourceEntity {
        val resource = ResourceEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            category = category,
            phone = phone,
            website = website,
            address = address,
            open24h = open24h,
            source = ResourceSource.USER,
        )
        resourceDao.insert(resource)
        return resource
    }

    /**
     * Saves changes to a USER resource. Unknown ids and DEFAULT rows throw
     * [IllegalArgumentException]; the stored source is always forced to USER.
     */
    public suspend fun update(resource: ResourceEntity): ResourceEntity {
        val current = requireUserRow(resource.id)
        val updated = resource.copy(id = current.id, source = ResourceSource.USER)
        resourceDao.update(updated)
        return updated
    }

    /** Removes a USER resource. Unknown ids are ignored; DEFAULT rows throw [IllegalArgumentException]. */
    public suspend fun remove(id: String) {
        val current = resourceDao.get(id) ?: return
        require(current.source == ResourceSource.USER) { "Built-in resources cannot be removed" }
        resourceDao.delete(id)
    }

    private suspend fun requireUserRow(id: String): ResourceEntity =
        resourceDao.get(id)?.takeIf { it.source == ResourceSource.USER }
            ?: throw IllegalArgumentException("Built-in resources cannot be edited")

    public companion object {
        /**
         * Bundled support services, including an Edmonton emergency shelter. Edmonton 211 is a community
         * information line rather than counselling, and is filed as HOTLINE because it is
         * answered as a phone line. Victim Services varies by police service, so it carries no
         * single phone number.
         */
        public val DEFAULTS: List<ResourceEntity> = listOf(
            ResourceEntity(
                id = "default-fvil",
                name = "Family Violence Info Line",
                category = ResourceCategory.HOTLINE,
                phone = "310-1818",
                website = "https://www.alberta.ca/family-violence",
                open24h = true,
                source = ResourceSource.DEFAULT,
            ),
            ResourceEntity(
                id = "default-988",
                name = "Canada Suicide Crisis Helpline",
                category = ResourceCategory.CRISIS,
                phone = "988",
                open24h = true,
                source = ResourceSource.DEFAULT,
            ),
            ResourceEntity(
                id = "default-awh",
                name = "Assaulted Women's Helpline",
                category = ResourceCategory.HOTLINE,
                phone = "1-866-863-0511",
                website = "https://www.awhl.org/our-services",
                open24h = true,
                source = ResourceSource.DEFAULT,
            ),
            ResourceEntity(
                id = "default-211",
                name = "Edmonton 211",
                category = ResourceCategory.HOTLINE,
                phone = "211",
                website = "https://ab.211.ca/",
                open24h = true,
                source = ResourceSource.DEFAULT,
            ),
            ResourceEntity(
                id = "default-distress",
                name = "Distress Line",
                category = ResourceCategory.CRISIS,
                phone = "780-482-4357",
                website = "https://edmonton.cmha.ca/find-help/",
                open24h = true,
                source = ResourceSource.DEFAULT,
            ),
            ResourceEntity(
                id = "default-victim-services",
                name = "Victim Services",
                category = ResourceCategory.LEGAL,
                phone = null,
                website = "https://www.alberta.ca/victim-serving-organizations",
                open24h = false,
                source = ResourceSource.DEFAULT,
            ),
            ResourceEntity(
                id = "default-winhouse",
                name = "WIN House",
                category = ResourceCategory.SHELTER,
                phone = "780-479-0058",
                website = "https://www.winhouse.org/our-programs",
                open24h = true,
                source = ResourceSource.DEFAULT,
            ),
            ResourceEntity(
                id = "default-lurana",
                name = "Lurana Shelter — emergency line",
                category = ResourceCategory.SHELTER,
                phone = "780-424-5875",
                website = "https://www.cssalberta.ca/Our-Services/Domestic-Abuse-Shelters-Support/Lurana-Shelter",
                open24h = true,
                source = ResourceSource.DEFAULT,
            ),
            ResourceEntity(
                id = "default-legal-aid-alberta",
                name = "Legal Aid Alberta — phone applications",
                category = ResourceCategory.LEGAL,
                phone = "1-866-845-3425",
                website = "https://www.legalaid.ab.ca/contact/",
                weeklyHours = "1-5 08:15-16:15",
                source = ResourceSource.DEFAULT,
            ),
            ResourceEntity(
                id = "default-drop-in-cmha-edmonton",
                name = "Drop-in Counselling — CMHA Edmonton",
                category = ResourceCategory.COUNSELLING,
                address = "10232 106 St, Edmonton, AB",
                website = "https://www.dropinyeg.ca/locations/",
                weeklyHours = "2 12:00-15:00",
                source = ResourceSource.DEFAULT,
            ),
        )
    }
}
