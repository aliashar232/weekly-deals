package ca.weeklydeals.app.data.sound

import java.io.File
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoskModelInstallerTest {

    @get:Rule
    val temp = TemporaryFolder()

    /** A fake APK asset tree: folder paths list their children, file paths hold text. */
    private class FakeAssets(var files: Map<String, String>) {
        var opened = 0

        fun list(path: String): Array<String> =
            files.keys.filter { it.startsWith("$path/") }
                .map { it.removePrefix("$path/").substringBefore('/') }
                .distinct().toTypedArray()

        fun open(path: String): InputStream {
            opened++
            return (files[path] ?: throw java.io.FileNotFoundException(path)).byteInputStream()
        }
    }

    private fun model(version: String) = mapOf(
        "vosk-model-en/version" to version,
        "vosk-model-en/am/final.mdl" to "acoustic $version",
        "vosk-model-en/conf/model.conf" to "conf",
    )

    private fun installer(assets: FakeAssets, target: File) =
        VoskModelInstaller(assets::list, assets::open, target)

    @Test
    fun `first use copies the model and writes the version last`() {
        val target = File(temp.root, "vosk-model-en")
        val dir = installer(FakeAssets(model("abc")), target).install()

        assertEquals(target, dir)
        assertEquals("acoustic abc", File(dir, "am/final.mdl").readText())
        assertEquals("conf", File(dir, "conf/model.conf").readText())
        assertEquals("abc", File(dir, "version").readText())
    }

    @Test
    fun `an installed model of the same version is not copied again`() {
        val target = File(temp.root, "vosk-model-en")
        val assets = FakeAssets(model("abc"))
        installer(assets, target).install()
        assets.opened = 0

        installer(assets, target).install()

        assertEquals("only the version file is read", 1, assets.opened)
    }

    @Test
    fun `a new model version replaces the old files`() {
        val target = File(temp.root, "vosk-model-en")
        installer(FakeAssets(model("abc") + ("vosk-model-en/old.txt" to "old")), target).install()

        installer(FakeAssets(model("def")), target).install()

        assertEquals("acoustic def", File(target, "am/final.mdl").readText())
        assertFalse(File(target, "old.txt").exists())
        assertEquals("def", File(target, "version").readText())
    }

    @Test
    fun `a copy cut short is redone`() {
        val target = File(temp.root, "vosk-model-en")
        File(target, "am").mkdirs()
        File(target, "am/final.mdl").writeText("half")

        installer(FakeAssets(model("abc")), target).install()

        assertEquals("acoustic abc", File(target, "am/final.mdl").readText())
        assertTrue(File(target, "version").isFile)
    }
}
