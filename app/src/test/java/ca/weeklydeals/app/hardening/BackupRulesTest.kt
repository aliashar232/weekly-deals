package ca.weeklydeals.app.hardening

import ca.weeklydeals.app.data.chapter.ChapterStore
import ca.weeklydeals.app.data.checkin.EncryptedCheckInStore
import ca.weeklydeals.app.data.codesign.EncryptedCoDesignStore
import ca.weeklydeals.app.data.crypto.PendingAttempts
import ca.weeklydeals.app.data.crypto.PinOwner
import ca.weeklydeals.app.data.local.LocalDataEraser
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Every private file must be listed in both backup rule files (design doc 3.3.4). */
class BackupRulesTest {
    private fun excludes(path: String, section: String? = null): Set<String> {
        val file = listOf(File(path), File("app/$path")).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val scope = if (section == null) doc.documentElement
        else doc.getElementsByTagName(section).item(0) as Element
        val nodes = scope.getElementsByTagName("exclude")
        return (0 until nodes.length).map { (nodes.item(it) as Element).let { e -> e.getAttribute("domain") + ":" + e.getAttribute("path") } }.toSet()
    }

    private fun required(): Set<String> {
        val keyFiles = LocalDataEraser.KEY_FILES.map { "root:no_backup/$it" }
        val prefs = LocalDataEraser.PREFERENCES.map { "sharedpref:$it.xml" }
        val dbs = LocalDataEraser.DATABASES.flatMap { db -> listOf("", "-wal", "-shm", "-journal").map { "database:$db$it" } }
        return (keyFiles + prefs + dbs + listOf(
            "root:no_backup/${PendingAttempts.FILE_NAME}", "root:no_backup/${PinOwner.FILE_NAME}",
            "root:no_backup/${PrivateSettingsStore.FILE_NAME}", "root:no_backup/${EncryptedCheckInStore.FILE_NAME}",
            "root:no_backup/${EncryptedCoDesignStore.FILE_NAME}", "root:no_backup/voice_pending",
            "file:${ChapterStore.FILE_NAME}", "file:docs",
            "sharedpref:display_prefs.xml", "sharedpref:tech_safety_checkup.xml", "sharedpref:deal_alerts.xml",
            "sharedpref:private_browser_session.xml", "sharedpref:resource_links_notice.xml", "sharedpref:fake_call_time.xml",
        )).toSet()
    }

    @Test fun legacyBackupRulesListEveryPrivateFile() {
        val missing = required() - excludes("src/main/res/xml/backup_rules.xml")
        assertTrue("backup_rules.xml is missing $missing", missing.isEmpty())
    }

    @Test fun cloudBackupRulesListEveryPrivateFile() {
        val missing = required() - excludes("src/main/res/xml/data_extraction_rules.xml", "cloud-backup")
        assertTrue("cloud-backup is missing $missing", missing.isEmpty())
    }

    @Test fun deviceTransferRulesListEveryPrivateFile() {
        val missing = required() - excludes("src/main/res/xml/data_extraction_rules.xml", "device-transfer")
        assertTrue("device-transfer is missing $missing", missing.isEmpty())
    }
}
