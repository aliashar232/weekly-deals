package ca.weeklydeals.app.data.checkin

import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import ca.weeklydeals.app.data.crypto.writeAtomically
import ca.weeklydeals.app.data.location.LocationReading
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/** Device-bound AES-GCM, available while the PIN database is locked; never backed up. */
class EncryptedCheckInStore(private val file: File, private val keys: WrapKeyProvider) : CheckInStorage {
    override fun read(): CheckInPlan? {
        if (!file.isFile) return null
        require(file.length() in 30..8192)
        val encoded = file.readBytes()
        return DataInputStream(encoded.inputStream()).use { input ->
            check(input.readInt() == MAGIC)
            val version = input.readUnsignedByte()
            check(version == 1 || version == 2)
            val iv = ByteArray(12).also(input::readFully)
            val encrypted = ByteArray(input.available()).also(input::readFully)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keys.key(KEY_ALIAS), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(encrypted)
            try {
                DataInputStream(plain.inputStream()).use { data ->
                    val id = data.readUTF(); val owner = data.readUTF()
                    val started = data.readLong(); val due = data.readLong(); val remind = data.readLong()
                    val note = data.readUTF(); val reminded = data.readBoolean()
                    val phase = CheckInPhase.valueOf(data.readUTF())
                    val location = if (data.readBoolean()) LocationReading(data.readDouble(), data.readDouble(), data.readDouble(), data.readLong()) else null
                    val destination = if (version >= 2) data.readUTF() else ""
                    val lowBattery = if (version >= 2) data.readBoolean() else false
                    check(destination.length <= CheckInCoordinator.MAX_DESTINATION)
                    check(id.isNotBlank() && owner.isNotBlank() && due > started && remind in started until due && note.length <= CheckInCoordinator.MAX_NOTE && data.available() == 0)
                    CheckInPlan(id, owner, started, due, remind, note, location, reminded, phase, destination, lowBattery)
                }
            } finally { plain.fill(0) }
        }
    }

    override fun write(plan: CheckInPlan?) {
        if (plan == null) { check(!file.exists() || file.delete()); return }
        val plain = ByteArrayOutputStream().also { bytes -> DataOutputStream(bytes).use { data ->
            data.writeUTF(plan.id); data.writeUTF(plan.owner)
            data.writeLong(plan.startedAt); data.writeLong(plan.dueAt); data.writeLong(plan.remindAt)
            data.writeUTF(plan.note); data.writeBoolean(plan.reminded); data.writeUTF(plan.phase.name)
            data.writeBoolean(plan.location != null)
            plan.location?.let { data.writeDouble(it.latitude); data.writeDouble(it.longitude); data.writeDouble(it.accuracyMeters); data.writeLong(it.recordedAt) }
            data.writeUTF(plan.destination); data.writeBoolean(plan.lowBatteryAlerted)
        } }.toByteArray()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keys.key(KEY_ALIAS))
            val encrypted = cipher.doFinal(plain)
            val output = ByteArrayOutputStream().also { bytes -> DataOutputStream(bytes).use {
                it.writeInt(MAGIC); it.writeByte(2); it.write(cipher.iv); it.write(encrypted)
            } }.toByteArray()
            writeAtomically(file, output)
        } finally { plain.fill(0) }
    }

    companion object {
        const val FILE_NAME = "check_in.bin"
        const val KEY_ALIAS = "deals_check_in"
        private const val MAGIC = 0x4443494e
    }
}
