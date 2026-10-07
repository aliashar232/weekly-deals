package ca.weeklydeals.app.ui.cover

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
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
    signedIn: Boolean = false,
    onSignOut: () -> Unit = {},
) {
    var category by remember { mutableStateOf("All") }
    val keyboard = LocalSoftwareKeyboardController.current
    val filtered = demoProducts.filter { product ->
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
                    onClick = { if (signedIn) onTabChange(CoverTab.Settings) else onOpenAccount() },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(6.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DealsGreen.copy(alpha = .5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DealsGreen),
                ) { Text(if (signedIn) "Account" else "Login / Sign up", fontSize = 11.sp) }
            }
            if (tab == CoverTab.Settings) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    CoverSettingsContent(signedIn = signedIn, onOpenAccount = onOpenAccount, onSignOut = onSignOut)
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
                if (filtered.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(when {
                            submittedQuery.isNotBlank() -> "No deals found"
                            tab == CoverTab.Saved -> "Your saved deals will appear here."
                            else -> "No deals found"
                        }, color = DealsMuted)
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                        items(filtered, key = { it.id }) { product ->
                            ProductRow(product, product.id in savedIds,
                                onToggleSaved = { onToggleSaved(product.id) })
                            HorizontalDivider(color = DealsBorder.copy(alpha = .65f))
                        }
                    }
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

@Preview(showBackground = true, widthDp = 393, heightDp = 820)
@Composable
private fun CoverPreview() {
    WeeklyDealsTheme {
        CoverScreen("", "", {}, {}, CoverTab.Home, {}, emptySet(), {}, {})
    }
}
