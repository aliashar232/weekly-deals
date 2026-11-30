package ca.weeklydeals.app.ui.supportcards

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * One provider from `docs/copy/resources.json` (#130/#131). Fields the research could not confirm
 * are `VERIFY:` placeholders in the file; they become null here so no number or link is invented.
 */
data class SupportResource(
    val name: String,
    val what: String,
    /** The phone text exactly as written, e.g. "780-447-3600 ext. 3750"; null when unverified. */
    val phoneText: String?,
    /** Digits the dialer can use, taken from [phoneText]; null when there is no usable number. */
    val dialNumber: String?,
    /** An `https://` link for the private browser; null when unverified or unsafe. */
    val url: String?,
    val area: String,
    val note: String,
    val verified: Boolean,
)

data class SupportResources(
    val pets: List<SupportResource>,
    val substanceUse: List<SupportResource>,
)

/** The three separate substance-use choices (#131). Sobriety is never a condition for browsing. */
enum class SubstanceChoice { TREATMENT, HARM_REDUCTION, HOUSING }

object SupportResourcesParser {
    const val ASSET_PATH = "wwf/resources.json"
    private const val VERIFY_PREFIX = "VERIFY:"
    private val BYTE_ORDER_MARK = Char(0xFEFF).toString()

    /**
     * Which choice each substance-use entry belongs to. The JSON has no field for this yet, so it
     * is kept here by name; a test checks every entry in the file is listed.
     */
    val substanceChoices: Map<String, SubstanceChoice> = mapOf(
        "Alberta Addiction Helpline" to SubstanceChoice.TREATMENT,
        "Virtual Opioid Dependency Program and VRAAM" to SubstanceChoice.TREATMENT,
        "Adeara Recovery Centre" to SubstanceChoice.TREATMENT,
        "National Overdose Response Service (NORS)" to SubstanceChoice.HARM_REDUCTION,
        "211 Alberta" to SubstanceChoice.HOUSING,
        "WEAC emergency shelter" to SubstanceChoice.HOUSING,
        "Shirley’s Place (Elizabeth Fry Society of Northern Alberta)" to SubstanceChoice.HOUSING,
    )

    fun load(context: Context): SupportResources =
        context.assets.open(ASSET_PATH).use { parse(it.readBytes().toString(Charsets.UTF_8)) }

    fun parse(json: String): SupportResources {
        val root = JSONObject(json.removePrefix(BYTE_ORDER_MARK))
        return SupportResources(
            pets = entries(root.optJSONArray("pets")),
            substanceUse = entries(root.optJSONArray("substance_use")),
        )
    }

    /** Groups substance-use entries by choice, keeping file order; unmapped entries are left out. */
    fun byChoice(entries: List<SupportResource>): Map<SubstanceChoice, List<SupportResource>> =
        SubstanceChoice.entries.associateWith { choice -> entries.filter { substanceChoices[it.name] == choice } }

    /** The leading phone number in [text], e.g. "403-205-4455" from "403-205-4455 (Calgary …)". */
    fun dialNumber(text: String?): String? {
        val match = Regex("""^\s*(\+?[0-9][0-9 ().-]*[0-9])""").find(text ?: return null) ?: return null
        val digits = match.groupValues[1].filter { it.isDigit() || it == '+' }
        return digits.takeIf { it.count(Char::isDigit) >= 3 }
    }

    private fun entries(array: JSONArray?): List<SupportResource> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("name").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val phone = confirmed(item.optString("phone"))
            SupportResource(
                name = name,
                what = item.optString("what").trim(),
                phoneText = phone,
                dialNumber = dialNumber(phone),
                url = confirmed(item.optString("url"))?.takeIf { it.startsWith("https://") },
                area = confirmed(item.optString("area")).orEmpty(),
                note = confirmed(item.optString("note")).orEmpty(),
                verified = item.optBoolean("verified", false),
            )
        }
    }

    private fun confirmed(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith(VERIFY_PREFIX, ignoreCase = true) }
}
