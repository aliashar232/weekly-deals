package ca.weeklydeals.app.ui.redesign

import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import ca.weeklydeals.app.ui.cover.*
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.help.*
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.ColorImage
import coil3.asImage
import coil3.test.FakeImageLoaderEngine
import org.robolectric.RuntimeEnvironment
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Laptop-only render and interaction checks; no app accounts, phone settings or live data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RedesignFlowTest {
    @get:Rule val ui = createComposeRule()

    @OptIn(coil3.annotation.DelicateCoilApi::class)
    @Before fun configurePhotos() {
        val engine = FakeImageLoaderEngine.Builder().default(ColorImage(android.graphics.Color.rgb(245, 240, 229)))
        val directory = System.getenv("WEEKLY_DEALS_PHOTO_FIXTURES")?.takeIf { it.isNotBlank() }?.let(::File)
        if (directory != null) demoProducts.forEach { product ->
            val photo = File(directory, "${product.asin}.jpg")
            if (photo.isFile) android.graphics.BitmapFactory.decodeFile(photo.absolutePath)?.let { engine.intercept(product.imageUrl, it.asImage()) }
        }
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(RuntimeEnvironment.getApplication()).components { add(engine.build()) }.build())
    }

    private lateinit var rootView: android.view.View

    private fun screenshot(name: String) {
        val file = File("build/reports/redesign/$name.png")
        file.parentFile?.mkdirs()
        ui.waitForIdle()
        val bitmap = android.graphics.Bitmap.createBitmap(rootView.width, rootView.height, android.graphics.Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { rootView.draw(android.graphics.Canvas(bitmap)) }
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun shoppingCanSaveAddAndReviewCart() {
        ui.setContent { rootView = androidx.compose.ui.platform.LocalView.current.rootView;
            var tab by remember { mutableStateOf(CoverTab.Home) }
            var saved by remember { mutableStateOf(emptySet<String>()) }
            var cart by remember { mutableStateOf(emptyMap<String, Int>()) }
            WeeklyDealsTheme {
                CoverScreen("", "", {}, {}, tab, { tab = it }, saved,
                    { id -> saved = if (id in saved) saved - id else saved + id }, {},
                    cartQuantities = cart, onAddToCart = { id -> cart = cart + (id to ((cart[id] ?: 0) + 1)) })
            }
        }
        screenshot("cover-home")
        val product = demoProducts.first()
        ui.onNodeWithTag("coverTabDeals").performClick()
        screenshot("cover-collection")
        ui.onNodeWithTag("coverProducts").performScrollToNode(hasTestTag("dealCard_${product.id}"))
        ui.onNodeWithContentDescription("Save ${product.name}").performClick()
        ui.onNodeWithTag("addToCart_${product.asin}").performClick()
        ui.onNodeWithTag("coverTabSaved").performClick()
        ui.onNodeWithTag("dealCard_${product.id}").assertExists()
        screenshot("saved-finds")
        ui.onNodeWithText("Sample ${product.sampleDiscountPercent}% off").assertExists()
        ui.onNodeWithTag("coverTabCart").performClick()
        ui.onNodeWithTag("cartLine_${product.asin}").assertExists()
        ui.onNodeWithTag("checkoutButton").assertIsEnabled()
        screenshot("shopping-cart")
    }

    @Test fun peopleAndRecordsReturnToTheirOwnSections() {
        ui.setContent { rootView = androidx.compose.ui.platform.LocalView.current.rootView; WeeklyDealsTheme { DashboardScreen(onQuickExit = {}) } }
        screenshot("private-safety")
        ui.onNodeWithTag("dashboardTabPeople").performClick()
        ui.onNodeWithTag("dashboardTabPeople").assertIsSelected()
        screenshot("private-people")
        ui.onNodeWithText("Trusted contacts").performClick()
        ui.onNodeWithTag("trustedContactsBackHome").performClick()
        ui.onNodeWithTag("dashboardTabPeople").assertIsSelected()
        ui.onNodeWithTag("dashboardTabRecords").performClick()
        ui.onNodeWithTag("dashboardTabRecords").assertIsSelected()
        screenshot("private-records")
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Notes & incidents"))
        ui.onNodeWithText("Notes & incidents").performClick()
        ui.onNodeWithTag("notesBackHome").performClick()
        ui.onNodeWithTag("dashboardTabRecords").assertIsSelected()
    }

    @Test fun onlinePrivateHelpSendsFixedTopicsWhileTypedTextStaysLocal() {
        val requests = mutableListOf<Pair<AssistantMode, String>>()
        val gateway = AssistantGateway { mode, text -> requests += mode to text; "A fixed app-help answer." }
        ui.setContent { rootView = androidx.compose.ui.platform.LocalView.current.rootView; WeeklyDealsTheme { AssistantScreen(AssistantMode.Guide, gateway) } }
        ui.onNodeWithTag("assistantConsent").performClick()
        ui.onNodeWithText("Pairing a trusted contact").performClick()
        ui.waitForIdle()
        assertEquals(listOf(AssistantMode.Guide to "pairing"), requests)
        ui.onNodeWithTag("assistantInput").performTextInput("my sample private note #000000")
        ui.onNodeWithTag("assistantSend").performClick()
        ui.waitForIdle()
        assertEquals(1, requests.size)
        screenshot("private-help")
    }
}
