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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.ui.components.DealsIcon
import ca.weeklydeals.app.ui.components.DealsSymbol
import ca.weeklydeals.app.ui.theme.*

enum class CoverTab(val label: String, val symbol: DealsSymbol) {
    Home("Home", DealsSymbol.Home), Deals("Deals", DealsSymbol.Deals),
    Saved("Saved", DealsSymbol.Heart), Settings("Settings", DealsSymbol.Settings)
}

data class GroceryProduct(
    val id: String, val name: String, val unit: String, val category: String,
    val priceCents: Int, val originalPriceCents: Int,
)

val demoProducts = listOf(
    GroceryProduct("strawberries", "Strawberries", "1 lb container", "Produce", 299, 449),
    GroceryProduct("milk", "Whole Milk", "1 gallon", "Dairy", 349, 499),
    GroceryProduct("bread", "Whole Grain Bread", "24 oz", "Bakery", 219, 349),
)

private fun money(cents: Int) = "$${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"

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
    promoCodeMiss: Boolean = false,
    uiState: CoverUiState = CoverUiState(),
    onRetry: () -> Unit = {},
    onClearSearch: () -> Unit = {},
    products: List<GroceryProduct> = demoProducts,
) {
    var category by remember { mutableStateOf("All") }
    val keyboard = LocalSoftwareKeyboardController.current
    val filtered = products.filter { product ->
        val inTab = when (tab) {
            CoverTab.Saved -> product.id in savedIds
            else -> true
        }
        inTab && (category == "All" || category == product.category) &&
            !promoCodeMiss &&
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
                            modifier = Modifier.testTag("coverTab${item.name}"),
                            icon = {
                                DealsIcon(item.symbol, if (tab == item) DealsGreen else DealsMuted, Modifier.size(22.dp))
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
                OutlinedButton(
                    onClick = onOpenAccount,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DealsGreen.copy(alpha = .5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DealsGreen),
                ) { Text("Login / Sign up", fontSize = 11.sp) }
            }
            if (tab == CoverTab.Settings) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    CoverSettingsContent(onOpenAccount = onOpenAccount)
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
                            .semantics { contentDescription = "Search groceries" },
                        singleLine = true,
                        textStyle = TextStyle(color = DealsText, fontSize = 14.sp),
                        cursorBrush = SolidColor(DealsGreen),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSearch() }),
                        decorationBox = { input ->
                            Box { if (query.isEmpty()) Text("Search groceries...", color = DealsMuted, fontSize = 14.sp); input() }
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
                    items(listOf("All", "Produce", "Dairy", "Bakery")) { label ->
                        val symbol = when (label) {
                            "Produce" -> DealsSymbol.Produce; "Dairy" -> DealsSymbol.Dairy
                            "Bakery" -> DealsSymbol.Bakery; else -> DealsSymbol.All
                        }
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
                if (tab != CoverTab.Home) {
                    Text(if (tab == CoverTab.Saved) "Saved deals" else "Exclusive deals",
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        uiState.status == CoverStatus.Loading -> CoverLoadingContent()
                        uiState.status == CoverStatus.Error -> CoverStateContent(
                            symbol = DealsSymbol.Deals,
                            title = "Couldn’t load deals",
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
                                contentPadding = PaddingValues(bottom = 12.dp),
                            ) {
                                items(filtered, key = { it.id }) { product ->
                                    ProductRow(product, product.id in savedIds,
                                        onToggleSaved = { onToggleSaved(product.id) })
                                    HorizontalDivider(color = DealsBorder.copy(alpha = .65f))
                                }
                            }
                        }
                        submittedQuery.isNotBlank() || promoCodeMiss -> CoverStateContent(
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
private fun CoverLoadingContent() {
    Box(Modifier.fillMaxSize().testTag("coverLoading"), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                color = DealsGreen,
                strokeWidth = 3.dp,
            )
            Text("Loading deals...", style = MaterialTheme.typography.bodyMedium, color = DealsMuted)
        }
    }
}

@Composable
private fun CoverStateContent(
    symbol: DealsSymbol,
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    announce: Boolean = false,
    stateTag: String = "coverEmpty",
) {
    Box(Modifier.fillMaxSize().testTag(stateTag), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 24.dp)
                .then(if (announce) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(64.dp).background(DealsSoftGreen, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                DealsIcon(symbol, DealsGreen, Modifier.size(28.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(
                title,
                color = DealsText,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                description,
                color = DealsMuted,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null) {
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = onAction,
                    modifier = Modifier.heightIn(min = 52.dp).widthIn(min = 160.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun ProductRow(
    product: GroceryProduct, saved: Boolean, onToggleSaved: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        ProductArtwork(product.id, Modifier.size(100.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFF3F4F1)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(product.name, color = DealsText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                    modifier = Modifier.weight(1f))
                IconToggleButton(checked = saved, onCheckedChange = { onToggleSaved() },
                    modifier = Modifier.size(48.dp).semantics {
                        contentDescription = "${if (saved) "Unsave" else "Save"} ${product.name}"
                    }) {
                    Box(Modifier.size(22.dp).background(if (saved) DealsSoftGreen else Color.Transparent, CircleShape)) {
                        DealsIcon(DealsSymbol.Heart, if (saved) DealsGreen else DealsMuted, Modifier.fillMaxSize())
                    }
                }
            }
            Text(product.unit, color = DealsMuted, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(money(product.priceCents), color = DealsGreen, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text(money(product.originalPriceCents), color = DealsMuted, fontSize = 11.sp, textDecoration = TextDecoration.LineThrough)
                }
            }
        }
    }
}

@Preview(name = "Ready deals", showBackground = true, widthDp = 393, heightDp = 820)
@Composable
private fun CoverPreview() {
    WeeklyDealsTheme {
        CoverScreen("", "", {}, {}, CoverTab.Home, {}, emptySet(), {}, {})
    }
}

@Preview(name = "Saved empty", showBackground = true, widthDp = 393, heightDp = 820)
@Composable
private fun SavedEmptyPreview() {
    WeeklyDealsTheme {
        CoverScreen("", "", {}, {}, CoverTab.Saved, {}, emptySet(), {}, {})
    }
}

@Preview(name = "No search results", showBackground = true, widthDp = 393, heightDp = 820)
@Composable
private fun NoSearchResultsPreview() {
    WeeklyDealsTheme {
        CoverScreen("Apples", "Apples", {}, {}, CoverTab.Home, {}, emptySet(), {}, {})
    }
}

@Preview(name = "Loading deals", showBackground = true, widthDp = 393, heightDp = 820)
@Composable
private fun LoadingDealsPreview() {
    WeeklyDealsTheme {
        CoverScreen(
            "", "", {}, {}, CoverTab.Home, {}, emptySet(), {}, {},
            uiState = CoverUiState(status = CoverStatus.Loading),
        )
    }
}

@Preview(name = "Deals error", showBackground = true, widthDp = 393, heightDp = 820)
@Composable
private fun DealsErrorPreview() {
    WeeklyDealsTheme {
        CoverScreen(
            "", "", {}, {}, CoverTab.Home, {}, emptySet(), {}, {},
            uiState = CoverUiState(
                status = CoverStatus.Error,
                message = "Please try again in a moment.",
            ),
        )
    }
}

@Preview(name = "No catalogue", showBackground = true, widthDp = 393, heightDp = 820)
@Composable
private fun NoCataloguePreview() {
    WeeklyDealsTheme {
        CoverScreen("", "", {}, {}, CoverTab.Home, {}, emptySet(), {}, {}, products = emptyList())
    }
}
