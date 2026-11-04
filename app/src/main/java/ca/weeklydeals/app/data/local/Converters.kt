package ca.weeklydeals.app.data.local

import androidx.room.TypeConverter
import ca.weeklydeals.app.data.local.entity.ConversationKind
import ca.weeklydeals.app.data.local.entity.DeliveryStatus
import ca.weeklydeals.app.data.local.entity.DocCategory
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceSource
import ca.weeklydeals.app.data.local.entity.SafeToStay
import ca.weeklydeals.app.data.local.entity.SosTextStyle
import ca.weeklydeals.app.data.nearby.NearbyCategory

/**
 * Room type converters for [DealsDatabase]. Enums are stored by `name`.
 *
 * `Set<String>` is stored as one string with an escaping scheme that round-trips every set
 * exactly. Do not "simplify" it to a plain join: element values are user-controlled and may
 * contain the separator.
 * - Elements are joined by [SEPARATOR] (U+001F, unit separator), sorted for stable output.
 * - Inside an element, [ESCAPE] (`\`) and [SEPARATOR] are each preceded by [ESCAPE].
 * - An empty element is written as `\0` ([ESCAPE] + [EMPTY_MARK]) so that `{""}` does not
 *   collide with the empty set, which is the empty string.
 */
class Converters {
    @TypeConverter
    fun fromStringSet(value: Set<String>): String = encode(value)

    @TypeConverter
    fun toStringSet(value: String): Set<String> = decode(value)

    @TypeConverter
    fun fromSafeToStay(value: SafeToStay): String = value.name

    @TypeConverter
    fun toSafeToStay(value: String): SafeToStay = SafeToStay.valueOf(value)

    @TypeConverter
    fun fromSosTextStyle(value: SosTextStyle): String = value.name

    @TypeConverter
    fun toSosTextStyle(value: String): SosTextStyle = SosTextStyle.valueOf(value)

    @TypeConverter
    fun fromNoteType(value: NoteType): String = value.name

    @TypeConverter
    fun toNoteType(value: String): NoteType = NoteType.valueOf(value)

    @TypeConverter
    fun fromDocCategory(value: DocCategory): String = value.name

    @TypeConverter
    fun toDocCategory(value: String): DocCategory = DocCategory.valueOf(value)

    @TypeConverter
    fun fromConversationKind(value: ConversationKind): String = value.name

    @TypeConverter
    fun toConversationKind(value: String): ConversationKind = ConversationKind.valueOf(value)

    @TypeConverter
    fun fromDeliveryStatus(value: DeliveryStatus): String = value.name

    @TypeConverter
    fun toDeliveryStatus(value: String): DeliveryStatus = DeliveryStatus.valueOf(value)

    @TypeConverter
    fun fromResourceCategory(value: ResourceCategory): String = value.name

    @TypeConverter
    fun toResourceCategory(value: String): ResourceCategory = ResourceCategory.valueOf(value)

    @TypeConverter
    fun fromResourceSource(value: ResourceSource): String = value.name

    @TypeConverter
    fun toResourceSource(value: String): ResourceSource = ResourceSource.valueOf(value)

    @TypeConverter
    fun fromNearbyCategory(value: NearbyCategory): String = value.name

    @TypeConverter
    fun toNearbyCategory(value: String): NearbyCategory = NearbyCategory.valueOf(value)

    companion object {
        const val SEPARATOR: Char = '\u001F'
        const val ESCAPE: Char = '\\'
        const val EMPTY_MARK: Char = '0'

        /** Encodes [set] per the scheme in the class KDoc. The empty set encodes to "". */
        fun encode(set: Set<String>): String {
            if (set.isEmpty()) return ""
            val out = StringBuilder()
            set.sorted().forEachIndexed { index, element ->
                if (index > 0) out.append(SEPARATOR)
                if (element.isEmpty()) {
                    out.append(ESCAPE).append(EMPTY_MARK)
                } else {
                    for (c in element) {
                        if (c == ESCAPE || c == SEPARATOR) out.append(ESCAPE)
                        out.append(c)
                    }
                }
            }
            return out.toString()
        }

        /** Exact inverse of [encode]. */
        fun decode(value: String): Set<String> {
            if (value.isEmpty()) return emptySet()
            val result = LinkedHashSet<String>()
            val current = StringBuilder()
            var escaping = false
            for (c in value) {
                when {
                    escaping -> {
                        // `\0` marks an empty element and contributes no characters.
                        if (c != EMPTY_MARK) current.append(c)
                        escaping = false
                    }
                    c == ESCAPE -> escaping = true
                    c == SEPARATOR -> {
                        result.add(current.toString())
                        current.setLength(0)
                    }
                    else -> current.append(c)
                }
            }
            result.add(current.toString())
            return result
        }
    }
}
