package ca.weeklydeals.app.ui.resources

import androidx.annotation.StringRes
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import ca.weeklydeals.app.data.repository.Availability
import ca.weeklydeals.app.data.repository.ResourceHours
import java.time.Instant

/** "What do you need right now?" filters for the Resources directory (story 116). */
enum class Need(@StringRes val labelRes: Int) {
    SafePlaceTonight(R.string.resneed_safe_place),
    TalkNow(R.string.resneed_talk_now),
    Legal(R.string.resneed_legal),
    Money(R.string.resneed_money),
    Campus(R.string.resources_category_campus),
}

object ResourceNeedFilter {
    private val moneyWords = listOf("benefit", "income", "financial", "supports", "211", "money")
    private val shelterWords = listOf("shelter", "win house", "second-stage", "second stage", "la salle", "wings", "housing")

    fun matches(resource: ResourceEntity, need: Need): Boolean {
        val name = resource.name.lowercase()
        return when (need) {
            Need.SafePlaceTonight -> resource.category == ResourceCategory.SHELTER || shelterWords.any { it in name }
            Need.TalkNow -> resource.category == ResourceCategory.HOTLINE || resource.category == ResourceCategory.CRISIS ||
                resource.category == ResourceCategory.COUNSELLING && resource.open24h
            Need.Legal -> resource.category == ResourceCategory.LEGAL || "legal" in name
            Need.Money -> moneyWords.any { it in name }
            Need.Campus -> resource.category == ResourceCategory.CAMPUS
        }
    }

    /** 24-hour services first, then those open at [now], then the rest. Order within a group is by name. */
    fun sortOpenFirst(resources: List<ResourceEntity>, now: Instant): List<ResourceEntity> =
        resources.sortedWith(
            compareBy<ResourceEntity> {
                when {
                    it.open24h -> 0
                    ResourceHours.status(it, now) == Availability.OPEN -> 1
                    else -> 2
                }
            }.thenBy { it.name.lowercase() },
        )
}
