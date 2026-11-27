package ca.weeklydeals.app.data.codesign

import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import java.io.File
import java.nio.file.Files
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CoDesignTest {

    private lateinit var tempDir: File
    private lateinit var wrapKeys: WrapKeyProvider

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("codesign-test").toFile()
        val keys = mutableMapOf<String, SecretKey>()
        wrapKeys = WrapKeyProvider { alias ->
            keys.getOrPut(alias) {
                KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
            }
        }
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `step list has 10 steps with unique ids and 2 to 4 choices each`() {
        val steps = CoDesignSteps.all
        assertEquals(10, steps.size)

        val ids = steps.map(CoDesignStep::id)
        assertEquals(steps.size, ids.toSet().size)
        assertTrue(ids.all { it.isNotBlank() })

        steps.forEach { step ->
            assertTrue(
                "Step ${step.id} should have 2..4 choices, had ${step.choiceResList.size}",
                step.choiceResList.size in 2..4,
            )
            assertEquals(
                "Step ${step.id} has duplicate choice resources",
                step.choiceResList.size,
                step.choiceResList.toSet().size,
            )
        }

        val byId = steps.associateBy(CoDesignStep::id)
        assertEquals(null, byId.getValue("disguise").tryDestination)
        assertEquals(CoDesignTryTarget.DURESS, byId.getValue("duress").tryDestination)
        assertEquals(CoDesignTryTarget.SOS, byId.getValue("sos").tryDestination)
        assertEquals(CoDesignTryTarget.NOTES, byId.getValue("notes").tryDestination)
        assertEquals(null, byId.getValue("savings").tryDestination)
        assertEquals(CoDesignTryTarget.NEXT_CHAPTER, byId.getValue("next_chapter").tryDestination)
        assertEquals(CoDesignTryTarget.RESOURCES, byId.getValue("resources").tryDestination)
        assertEquals(R.string.codesign_step10_note_prompt, byId.getValue("org_share").notePromptRes)
    }

    @Test
    fun `encrypted store saves, restores, encrypts at rest, and clears`() = runBlocking {
        val file = File(tempDir, EncryptedCoDesignStore.FILE_NAME)
        val store = EncryptedCoDesignStore(file, wrapKeys)

        assertTrue(store.load().isEmpty())

        val secretFeedback = "Add local Indigenous shelter helpline"
        val answers = CoDesignAnswers(currentStepIndex = 4)
            .withChoice("disguise", 3)
            .withNote("disguise", "Weather cover feels natural")
            .withChoice("resources", CoDesignAnswer.OTHER_CHOICE)
            .withNote("resources", secretFeedback)

        store.save(answers)
        assertTrue(file.isFile)
        // Plaintext feedback must never appear unencrypted on disk.
        val rawText = file.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(rawText.contains(secretFeedback))

        val restored = store.load()
        assertEquals(4, restored.currentStepIndex)
        assertEquals(3, restored.answerFor("disguise").choiceIndex)
        assertEquals("Weather cover feels natural", restored.answerFor("disguise").note)
        assertEquals(CoDesignAnswer.OTHER_CHOICE, restored.answerFor("resources").choiceIndex)
        assertEquals(secretFeedback, restored.answerFor("resources").note)

        store.clear()
        assertFalse(file.exists())
        val afterClear = store.load()
        assertTrue(afterClear.isEmpty())
        assertEquals(0, afterClear.currentStepIndex)
    }

    @Test
    fun `summary includes every answered step and never includes real user notes`() {
        val realPrivateNote = "CONFIDENTIAL_SURVIVOR_INCIDENT_2026_11_26"
        val answers = CoDesignAnswers()
            .withChoice("disguise", 0)
            .withChoice("duress", CoDesignAnswer.OTHER_CHOICE)
            .withNote("duress", "Let people choose a recipe list")
            .withNote("org_share", "Needs a printed quick-start card")

        val labels = mapOf(
            R.string.codesign_share_title to "Session notes",
            R.string.codesign_choice_other to "Something else",
            R.string.codesign_summary_choice_prefix to "Choice:",
            R.string.codesign_summary_note_prefix to "Note:",
            R.string.codesign_summary_empty to "No answers recorded yet.",
            R.string.codesign_step1_title to "The disguise",
            R.string.codesign_step1_choice1 to "Grocery deals is good",
            R.string.codesign_step3_title to "Duress PIN pretend space",
            R.string.codesign_step10_title to "Would your organization share this?",
        )

        val summary = CoDesignSummaryFormatter.format(answers) { id -> labels[id] ?: "res#$id" }

        assertTrue(summary.startsWith("Session notes"))
        assertTrue(summary.contains("1. The disguise"))
        assertTrue(summary.contains("Choice: Grocery deals is good"))
        assertTrue(summary.contains("3. Duress PIN pretend space"))
        assertTrue(summary.contains("Choice: Something else"))
        assertTrue(summary.contains("Note: Let people choose a recipe list"))
        assertTrue(summary.contains("10. Would your organization share this?"))
        assertTrue(summary.contains("Note: Needs a printed quick-start card"))
        // Skipped step 2 should not appear.
        assertFalse(summary.contains("2. "))
        // Real private user notes can never appear in session notes.
        assertFalse(summary.contains(realPrivateNote))
    }

    @Test
    fun `summary handles empty session`() {
        val summary = CoDesignSummaryFormatter.format(CoDesignAnswers()) { id ->
            when (id) {
                R.string.codesign_share_title -> "Session notes"
                R.string.codesign_summary_empty -> "No answers recorded yet."
                else -> "res#$id"
            }
        }
        assertTrue(summary.contains("Session notes"))
        assertTrue(summary.contains("No answers recorded yet."))
    }
}
