package ca.weeklydeals.app.ui.supportcards

import ca.weeklydeals.app.data.chapter.ChapterRepository
import ca.weeklydeals.app.data.chapter.ChapterStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SupportResourcesTest {
    @get:Rule val folder = TemporaryFolder()

    private val asset = File("src/main/assets/wwf/resources.json")
    private val resources by lazy { SupportResourcesParser.parse(asset.readText(Charsets.UTF_8)) }

    @Test
    fun `bundled file has every pet and substance entry from the copy pack`() {
        assertEquals(4, resources.pets.size)
        assertEquals(7, resources.substanceUse.size)
    }

    @Test
    fun `bundled copy matches docs copy resources json when it is in the repo`() {
        val docs = File("../docs/copy/resources.json")
        assumeTrue("docs/copy is not merged on this branch yet", docs.isFile)
        assertTrue("app asset drifted from docs/copy/resources.json", docs.readBytes().contentEquals(asset.readBytes()))
    }

    @Test
    fun `verify placeholders never become a number or a link`() {
        val gears = resources.pets.single { it.name == "GEARS Guardian Angel Program" }
        assertNull(gears.phoneText)
        assertNull(gears.dialNumber)
        assertEquals("https://edmontonanimalrescue.org/guardian-angel-program/", gears.url)

        val shirleys = resources.substanceUse.single { it.name.startsWith("Shirley") }
        assertNull(shirleys.dialNumber)
        assertNull(shirleys.url)
        val all = resources.pets + resources.substanceUse
        assertTrue(all.none { it.phoneText.orEmpty().startsWith("VERIFY") || it.url.orEmpty().startsWith("VERIFY") })
    }

    @Test
    fun `unverified entries are all marked so the card shows call to confirm`() {
        assertTrue((resources.pets + resources.substanceUse).all { !it.verified })
    }

    @Test
    fun `phone text with extensions or notes still dials the main number`() {
        assertEquals("7804473600", SupportResourcesParser.dialNumber("780-447-3600 ext. 3750"))
        assertEquals("4032054455", SupportResourcesParser.dialNumber("403-205-4455 (Calgary Humane Society; confirm routing)"))
        assertEquals("211", SupportResourcesParser.dialNumber("211"))
        assertEquals("18663322322", SupportResourcesParser.dialNumber("1-866-332-2322"))
        assertNull(SupportResourcesParser.dialNumber("VERIFY: phone number not listed"))
        assertNull(SupportResourcesParser.dialNumber(null))
    }

    @Test
    fun `phone text is kept exactly as written for display`() {
        val spca = resources.pets.single { it.name == "Alberta SPCA Pet Safekeeping Program" }
        assertEquals("780-447-3600 ext. 3750", spca.phoneText)
        assertEquals("7804473600", spca.dialNumber)
    }

    @Test
    fun `every substance entry belongs to exactly one choice and every choice has an entry`() {
        val names = resources.substanceUse.map { it.name }.toSet()
        assertEquals(names, SupportResourcesParser.substanceChoices.keys)
        val grouped = SupportResourcesParser.byChoice(resources.substanceUse)
        assertTrue(SubstanceChoice.entries.all { grouped[it].orEmpty().isNotEmpty() })
        assertEquals(resources.substanceUse.size, grouped.values.sumOf { it.size })
    }

    @Test
    fun `only https links are kept`() {
        val parsed = SupportResourcesParser.parse(
            """{"pets":[{"name":"A","url":"http://example.test","phone":"555-0100","verified":true}],"substance_use":[]}""",
        )
        assertNull(parsed.pets.single().url)
        assertEquals("5550100", parsed.pets.single().dialNumber)
    }

    @Test
    fun `a byte order mark at the start of the file is ignored`() {
        val parsed = SupportResourcesParser.parse("﻿{\"pets\":[{\"name\":\"B\"}]}")
        assertEquals("B", parsed.pets.single().name)
        assertTrue(parsed.substanceUse.isEmpty())
    }

    @Test
    fun `pet checklist ticks are saved encrypted and survive a restart`() {
        val file = File(folder.root, ChapterStore.FILE_NAME)
        val key = ByteArray(32) { it.toByte() }
        val first = ChapterRepository(ChapterStore(file, key.copyOf()))
        first.toggleChecklist("petcard_vet_records")
        first.toggleChecklist("petcard_photo")

        val reopened = ChapterRepository(ChapterStore(file, key.copyOf()))

        assertEquals(setOf("petcard_vet_records", "petcard_photo"), reopened.state.value.checkedIds)
        assertNotNull(file.readBytes().takeIf { bytes -> !String(bytes, Charsets.ISO_8859_1).contains("petcard") })
    }

    @Test
    fun `pet checklist ids are unique and namespaced away from other chapter ticks`() {
        val ids = petCardChecklistIds.map { it.first }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it.startsWith("petcard_") })
    }
}
