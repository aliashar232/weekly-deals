package ca.weeklydeals.app.ui.cover

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.ui.components.DealsIcon
import ca.weeklydeals.app.ui.components.DealsSymbol
import ca.weeklydeals.app.data.cart.CartLine
import ca.weeklydeals.app.data.cart.CartRepository
import ca.weeklydeals.app.data.deals.DemoDeals
import ca.weeklydeals.app.data.deals.GroceryDeal as GroceryProduct
import ca.weeklydeals.app.ui.theme.*

enum class CoverTab(val label: String, val symbol: DealsSymbol) {
    Home("Home", DealsSymbol.Home), Deals("Deals", DealsSymbol.Deals),
    Saved("Saved", DealsSymbol.Heart), Cart("Cart", DealsSymbol.Cart), Settings("Settings", DealsSymbol.Settings)
}

val demoProducts = DemoDeals.products

/** Generic category icons stand in for product photos; Amazon's photos are not used (backlog #53). */
internal fun categorySymbol(category: String): DealsSymbol = when (category) {
    "Produce" -> DealsSymbol.Produce
    "Dairy" -> DealsSymbol.Dairy
    "Bakery" -> DealsSymbol.Bakery
    "Holiday" -> DealsSymbol.Holiday
    "Baby" -> DealsSymbol.Baby
    "Electronics" -> DealsSymbol.Electronics
    else -> DealsSymbol.Deals
}

@Composable
fun CoverScreen(
    query: String,
    submittedQuery: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    tab: CoverTab,
    onTabChange: (CoverTab) -> Unit,
    savedIds: Set<String>,
    onToggleSaved: (String) -> Unit,
    onOpenAccount: () -> Unit,
    signedIn: Boolean = false,
    onSignOut: () -> Unit = {},
    onResetPin: (() -> Unit)? = null,
    uiState: CoverUiState = CoverUiState(),
    onRetry: () -> Unit = {},
    onClearSearch: () -> Unit = {},
    products: List<GroceryProduct> = demoProducts,
    cartQuantities: Map<String, Int> = emptyMap(),
    onAddToCart: (String) -> Unit = {},
    onDecreaseInCart: (String) -> Unit = {},
    onRemoveFromCart: (String) -> Unit = {},
    onCheckout: (List<CartLine>) -> Unit = {},
    onViewProduct: (String) -> Unit = {},
) {
    var category by remember { mutableStateOf("All") }
    // Only lines whose product is still in the catalogue are shown or counted (backlog #54).
    val cartLines = cartQuantities.mapNotNull { (asin, quantity) ->
        products.firstOrNull { it.asin == asin }?.let { it to quantity }
    }
    val cartCount = cartLines.sumOf { (_, quantity) -> quantity }
    val keyboard = LocalSoftwareKeyboardController.current
    val filtered = products.filter { product ->
        val inTab = when (tab) {
            CoverTab.Saved -> product.id in savedIds
            else -> true
        }
        inTab && (category == "All" || category == product.category) &&
            (submittedQuery.isBlank() || product.name.contains(submittedQuery, ignoreCase = true))
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = Color.White,
        bottomBar = {
            Column {
                HorizontalDivider(color = DealsBorder)
                NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
                    CoverTab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { category = "All"; onTabChange(item) },
                            // The bar hides its icons from TalkBack, so the cart count is read from the tab itself.
                            modifier = Modifier.testTag("coverTab${item.name}").semantics {
                                if (item == CoverTab.Cart && cartCount > 0) {
                                    stateDescription = if (cartCount == 1) "1 item in cart" else "$cartCount items in cart"
                                }
                            },
                            icon = {
                                val icon = @Composable {
                                    DealsIcon(item.symbol, if (tab == item) DealsGreen else DealsMuted, Modifier.size(22.dp))
                                }
                                if (item == CoverTab.Cart && cartCount > 0) {
                                    BadgedBox(
                                        badge = { Badge(containerColor = DealsGreen) { Text("$cartCount", color = Color.White) } },
                                    ) { icon() }
                                } else {
                                    icon()
                                }
                            },
                            label = { Text(item.label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = DealsGreen, selectedTextColor = DealsGreen,
                                unselectedIconColor = DealsMuted, unselectedTextColor = DealsMuted,
                                indicatorColor = DealsSoftGreen,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Weekly Deals", color = DealsText, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f))
                if (tab != CoverTab.Settings) {
                    OutlinedButton(
                        onClick = { if (signedIn) onTabChange(CoverTab.Settings) else onOpenAccount() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                        shape = RoundedCornerShape(8.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DealsGreen.copy(alpha = .5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DealsGreen),
                    ) { Text(if (signedIn) "Account" else "Login / Sign up", fontSize = 12.sp) }
                }
            }
            if (tab == CoverTab.Settings) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    CoverSettingsContent(
                        signedIn = signedIn,
                        onOpenAccount = onOpenAccount,
                        onSignOut = onSignOut,
                        onResetPin = onResetPin,
                    )
                }
            } else if (tab == CoverTab.Cart) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    CoverCartContent(
                        lines = cartLines,
                        onIncrease = onAddToCart,
                        onDecrease = onDecreaseInCart,
                        onRemove = onRemoveFromCart,
                        onBrowse = { category = "All"; onTabChange(CoverTab.Home) },
                        onCheckout = { onCheckout(cartLines.map { (product, quantity) -> CartLine(product.asin, quantity) }) },
                        onViewProduct = onViewProduct,
                    )
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().border(1.dp, DealsBorder, RoundedCornerShape(8.dp))
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DealsIcon(DealsSymbol.Search, DealsMuted, Modifier.size(18.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp).testTag("grocerySearch")
                            .semantics { contentDescription = "Search deals" },
                        singleLine = true,
                        textStyle = TextStyle(color = DealsText, fontSize = 14.sp),
                        cursorBrush = SolidColor(DealsGreen),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSearch() }),
                        decorationBox = { input ->
                            Box { if (query.isEmpty()) Text("Search deals...", color = DealsMuted, fontSize = 14.sp); input() }
                        },
                    )
                    IconButton(onClick = { keyboard?.hide(); onSearch() },
                        modifier = Modifier.size(48.dp).testTag("submitSearch")
                            .semantics { contentDescription = "Search" }) {
                        Box(Modifier.size(36.dp).background(DealsGreen, CircleShape), contentAlignment = Alignment.Center) {
                            DealsIcon(DealsSymbol.Arrow, Color.White, Modifier.size(18.dp))
                        }
                    }
                }
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Chips follow the catalogue, so a category added in Firestore needs no app update.
                    items(listOf("All") + products.map { it.category }.distinct()) { label ->
                        val symbol = if (label == "All") DealsSymbol.All else categorySymbol(label)
                        FilterChip(
                            selected = category == label,
                            onClick = { category = label },
                            label = { Text(label, fontSize = 12.sp) },
                            leadingIcon = { DealsIcon(symbol, if (category == label) Color.White else DealsGreen, Modifier.size(16.dp)) },
                            shape = RoundedCornerShape(24.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = Color.White, selectedContainerColor = DealsGreen,
                                selectedLabelColor = Color.White, labelColor = DealsText,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true, selected = category == label,
                                borderColor = DealsBorder, selectedBorderColor = DealsGreen,
                            ),
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        when (tab) {
                            CoverTab.Home -> "This week's picks"
                            CoverTab.Deals -> "Exclusive deals"
                            CoverTab.Saved -> "Saved deals"
                            CoverTab.Cart, CoverTab.Settings -> "Deals"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (uiState.status == CoverStatus.Ready) {
                        Surface(shape = CircleShape, color = DealsSoftGreen) {
                            Text(
                                text = if (filtered.size == 1) "1 deal" else "${filtered.size} deals",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                color = DealsGreen,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
                if (uiState.status == CoverStatus.Ready && !uiState.message.isNullOrBlank()) {
                    Text(
                        uiState.message,
                        color = DealsMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        uiState.status == CoverStatus.Loading -> CoverLoadingContent()
                        uiState.status == CoverStatus.Error -> CoverStateContent(
                            symbol = DealsSymbol.Deals,
                            title = "Couldn't load deals",
                            description = uiState.message?.takeIf { it.isNotBlank() }
                                ?: "Please try again in a moment.",
                            actionLabel = "Try again",
                            onAction = onRetry,
                            announce = true,
                            stateTag = "coverError",
                        )
                        filtered.isNotEmpty() -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 12.dp, top = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(filtered, key = { it.id }) { product ->
                                    ProductRow(product, product.id in savedIds,
                                        onToggleSaved = { onToggleSaved(product.id) },
                                        inCart = cartQuantities[product.asin] ?: 0,
                                        onAddToCart = { onAddToCart(product.asin) })
                                }
                            }
                        }
                        submittedQuery.isNotBlank() -> CoverStateContent(
                            symbol = DealsSymbol.Search,
                            title = "No deals found",
                            description = "Try another search or browse all deals.",
                            actionLabel = "Clear search",
                            onAction = { category = "All"; onClearSearch() },
                        )
                        tab == CoverTab.Saved && products.none { it.id in savedIds } -> CoverStateContent(
                            symbol = DealsSymbol.Heart,
                            title = "No saved deals yet",
                            description = "Tap a heart on a deal to save it here.",
                            actionLabel = "Browse deals",
                            onAction = { category = "All"; onTabChange(CoverTab.Home) },
                        )
                        products.isEmpty() -> CoverStateContent(
                            symbol = DealsSymbol.Deals,
                            title = "No deals available",
                            description = "Check back soon.",
                        )
                        else -> CoverStateContent(
                            symbol = DealsSymbol.Search,
                            title = "No deals found",
                            description = "Try another search or browse all deals.",
                            actionLabel = "Clear filters",
                            onAction = { category = "All"; onClearSearch() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductRow(
    product: GroceryProduct, saved: Boolean, onToggleSaved: () -> Unit,
    inCart: Int, onAddToCart: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("dealCard_${product.id}"),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = androidx.compose.foundation.BorderStroke(1.dp, DealsBorder.copy(alpha = .8f)),
    ) {
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(width = 112.dp, height = 116.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFF4F6F2)),
                contentAlignment = Alignment.Center,
            ) {
                DealsIcon(categorySymbol(product.category), DealsGreen, Modifier.size(52.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            product.name,
                            color = DealsText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 2,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(product.unit, color = DealsMuted, fontSize = 12.sp, maxLines = 1)
                    }
                    IconToggleButton(
                        checked = saved,
                        onCheckedChange = { onToggleSaved() },
                        modifier = Modifier.size(44.dp).semantics {
                            contentDescription = "${if (saved) "Unsave" else "Save"} ${product.name}"
                        },
                    ) {
                        Box(
                            Modifier.size(32.dp)
                                .background(if (saved) DealsSoftGreen else Color(0xFFF5F6F4), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            DealsIcon(
                                DealsSymbol.Heart,
                                if (saved) DealsGreen else DealsMuted,
                                Modifier.size(18.dp),
                            )
                        }
                    }
                }
                if (product.description.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(product.description, color = DealsMuted, fontSize = 12.sp, maxLines = 2)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // No typed prices: they go stale, and the live price is on Amazon (backlog #53).
                    Text(
                        "See today's price",
                        color = DealsGreen,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    val atLimit = inCart >= CartRepository.MAX_QUANTITY
                    OutlinedButton(
                        onClick = onAddToCart,
                        enabled = !atLimit,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(8.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DealsGreen.copy(alpha = .5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DealsGreen),
                        modifier = Modifier.heightIn(min = 36.dp).testTag("addToCart_${product.id}").semantics {
                            contentDescription = if (inCart == 0) "Add ${product.name} to cart"
                            else "Add another ${product.name} to cart, $inCart in cart"
                        },
                    ) {
                        Text(if (inCart == 0) "Add to cart" else "In cart · $inCart", fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverLoadingContent() {
    Column(
        modifier = Modifier.fillMaxSize()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("coverLoading"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = DealsGreen, modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
        Spacer(Modifier.height(16.dp))
        Text("Loading deals...", color = DealsText, fontWeight = FontWeight.Medium)
        Text("Please wait a moment.", color = DealsMuted, fontSize = 13.sp)
    }
}

@Composable
private fun CoverStateContent(
    symbol: DealsSymbol,
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    announce: Boolean = false,
    stateTag: String? = null,
) {
    val stateModifier = Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState())
        .semantics {
            if (announce) liveRegion = LiveRegionMode.Polite
        }
        .then(if (stateTag == null) Modifier else Modifier.testTag(stateTag))
    Column(
        modifier = stateModifier.padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(64.dp).background(DealsSoftGreen, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            DealsIcon(symbol, DealsGreen, Modifier.size(28.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            title,
            color = DealsText,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            description,
            color = DealsMuted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun CoverMockup(
    tab: CoverTab = CoverTab.Home,
    query: String = "",
    submittedQuery: String = "",
    savedIds: Set<String> = emptySet(),
    signedIn: Boolean = false,
    uiState: CoverUiState = CoverUiState(),
    products: List<GroceryProduct> = demoProducts,
    cartQuantities: Map<String, Int> = emptyMap(),
) {
    WeeklyDealsTheme {
        CoverScreen(
            query = query,
            submittedQuery = submittedQuery,
            onQueryChange = {},
            onSearch = {},
            tab = tab,
            onTabChange = {},
            savedIds = savedIds,
            onToggleSaved = {},
            onOpenAccount = {},
            signedIn = signedIn,
            onSignOut = {},
            uiState = uiState,
            onRetry = {},
            onClearSearch = {},
            products = products,
            cartQuantities = cartQuantities,
        )
    }
}

@Preview(name = "Cart - empty", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun CartEmptyPreview() = CoverMockup(tab = CoverTab.Cart)

@Preview(name = "Cart - two products", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun CartPreview() = CoverMockup(tab = CoverTab.Cart, cartQuantities = mapOf("B0BS1QCFHX" to 1, "B08D6J85L8" to 3))

@Preview(name = "Home - items in cart", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun HomeWithCartPreview() = CoverMockup(cartQuantities = mapOf("B0BS1QCFHX" to 2))

@Preview(name = "Home - weekly picks", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun CoverHomePreview() = CoverMockup()

@Preview(name = "Deals - exclusive", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun CoverDealsPreview() = CoverMockup(tab = CoverTab.Deals)

@Preview(name = "Saved - empty", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun SavedEmptyPreview() = CoverMockup(tab = CoverTab.Saved)

@Preview(name = "Saved - selected deals", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun SavedDealsPreview() = CoverMockup(tab = CoverTab.Saved, savedIds = setOf("B0BS1QCFHX", "B0CSDVLYVS"))

@Preview(name = "Settings - signed out", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun CoverSettingsPreview() = CoverMockup(tab = CoverTab.Settings)

@Preview(name = "Settings - signed in", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun CoverSettingsSignedInPreview() = CoverMockup(tab = CoverTab.Settings, signedIn = true)

@Preview(name = "Search - matching deals", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun CoverSearchPreview() = CoverMockup(query = "milk", submittedQuery = "milk")

@Preview(name = "Search - no results", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun NoSearchResultsPreview() = CoverMockup(query = "apples", submittedQuery = "apples")

@Preview(name = "Deals - loading", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun LoadingDealsPreview() = CoverMockup(uiState = CoverUiState(status = CoverStatus.Loading))

@Preview(name = "Deals - connection error", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun DealsErrorPreview() = CoverMockup(
    uiState = CoverUiState(status = CoverStatus.Error, message = "Please try again in a moment."),
)

@Preview(name = "Deals - catalogue empty", group = "Cover app", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun NoCataloguePreview() = CoverMockup(products = emptyList())
