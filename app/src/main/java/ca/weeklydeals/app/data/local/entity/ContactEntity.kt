package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A trusted contact (design doc 3.3.3.c). `pairedUid` is set once the contact accepts an invite. */
@Entity(tableName = "contacts", indices = [Index("priority")])
data class ContactEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phoneE164: String,
    val email: String? = null,
    val relationship: String,
    val privateNote: String = "",
    val safeToStay: SafeToStay = SafeToStay.UNKNOWN,
    val sosRecipient: Boolean = false,
    val sosTextStyle: SosTextStyle = SosTextStyle.PLAIN,
    val codePhrase: String? = null,
    val priority: Int = 0,
    val pairedUid: String? = null,
)
