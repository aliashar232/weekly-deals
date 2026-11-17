package ca.weeklydeals.app.ui.cover

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.cart.CartLine
import ca.weeklydeals.app.data.cart.CartRepository
import ca.weeklydeals.app.data.deals.GroceryDeal
import ca.weeklydeals.app.ui.components.DealsIcon
import ca.weeklydeals.app.ui.components.DealsSymbol
import ca.weeklydeals.app.ui.theme.*

private val ShopCream = Color(0xFFFAF8F3)
private val ShopInk = Color(0xFF233F32)
private val ShopSage = Color(0xFFE8EEE3)

@Composable
fun CoverScreen(
    query: String, submittedQuery: String, onQueryChange: (String) -> Unit,
    onSearch: () -> Unit, tab: CoverTab, onTabChange: (CoverTab) -> Unit,
    savedIds: Set<String>, onToggleSaved: (String) -> Unit, onOpenAccount: () -> Unit,
    signedIn: Boolean = false, onSignOut: () -> Unit = {}, onResetPin: (() -> Unit)? = null,
    uiState: CoverUiState = CoverUiState(), onRetry: () -> Unit = {}, onClearSearch: () -> Unit = {},
    products: List<GroceryDeal> = demoProducts, cartQuantities: Map<String, Int> = emptyMap(),
    onAddToCart: (String) -> Unit = {}, onDecreaseInCart: (String) -> Unit = {},
    onRemoveFromCart: (String) -> Unit = {}, onCheckout: (List<CartLine>) -> Unit = {},
    onViewProduct: (String) -> Unit = {}, assistant: (@Composable (() -> Unit) -> Unit)? = null,
) {
    var category by remember { mutableStateOf("All") }
    var sortByName by remember { mutableStateOf(false) }
    var showAssistant by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val lines = cartQuantities.mapNotNull { (asin, count) -> products.firstOrNull { it.asin == asin }?.let { it to count } }
    val cartCount = lines.sumOf { it.second }
    val filtered = products.filter {
        (tab != CoverTab.Saved || it.id in savedIds) && (category == "All" || category == it.category) &&
            (submittedQuery.isBlank() || "${it.name} ${it.category} ${it.description}".contains(submittedQuery, true))
    }.let { if (sortByName) it.sortedBy { product -> product.name } else it }

    if (showAssistant && assistant != null) {
        androidx.activity.compose.BackHandler { showAssistant = false }
        assistant { showAssistant = false }
        return
    }
    Scaffold(
        containerColor = ShopCream, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
                CoverTab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = item == tab, onClick = { category = "All"; onTabChange(item) },
                        modifier = Modifier.testTag("coverTab${item.name}").semantics {
                            if (item == CoverTab.Cart) stateDescription = if (cartCount == 1) "1 item in cart" else "$cartCount items in cart"
                        },
                        icon = {
                            BadgedBox(badge = {
                                if (item == CoverTab.Cart && cartCount > 0) Badge(containerColor = ShopInk) { Text("$cartCount", color = Color.White) }
                            }) { DealsIcon(item.symbol, if (item == tab) ShopInk else DealsMuted, Modifier.size(22.dp)) }
                        }, label = { Text(item.label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedTextColor = ShopInk, indicatorColor = ShopSage),
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("GOOD FINDS. EVERY WEEK.", color = DealsMuted, fontSize = 9.sp, letterSpacing = 1.7.sp)
                    Text("Weekly Deals", color = ShopInk, fontFamily = FontFamily.Serif, fontSize = 29.sp)
                }
                OutlinedButton(
                    onClick = { if (signedIn) onTabChange(CoverTab.Settings) else onOpenAccount() },
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, ShopSage), colors = ButtonDefaults.outlinedButtonColors(contentColor = ShopInk),
                ) { Text(if (signedIn) "Account" else "Login / Sign up", fontSize = 11.sp) }
            }
            Crossfade(targetState = tab, label = "shoppingSection", modifier = Modifier.weight(1f)) { selectedTab ->
                when (selectedTab) {
                    CoverTab.Settings -> Box(Modifier.padding(horizontal = 20.dp)) {
                        CoverSettingsContent(signedIn, onOpenAccount, onSignOut, onResetPin)
                    }
                    CoverTab.Cart -> Box(Modifier.padding(horizontal = 20.dp)) {
                        CoverCartContent(lines, onAddToCart, onDecreaseInCart, onRemoveFromCart,
                            onBrowse = { category = "All"; onTabChange(CoverTab.Home) },
                            onCheckout = { onCheckout(lines.map { CartLine(it.first.asin, it.second) }) }, onViewProduct = onViewProduct)
                    }
                    else -> Column(Modifier.fillMaxSize()) {
                        Surface(Modifier.fillMaxWidth().padding(horizontal = 20.dp), shape = RoundedCornerShape(18.dp), color = Color.White,
                            border = BorderStroke(1.dp, Color(0xFFE4E6DF))) {
                            Row(Modifier.padding(start = 15.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                DealsIcon(DealsSymbol.Search, DealsMuted, Modifier.size(20.dp))
                                BasicTextField(query, onQueryChange,
                                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp).testTag("grocerySearch").semantics { contentDescription = "Search deals" },
                                    singleLine = true, textStyle = TextStyle(color = ShopInk, fontSize = 15.sp), cursorBrush = SolidColor(ShopInk),
                                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSearch() }),
                                    decorationBox = { input -> Box { if (query.isEmpty()) Text("Find something good…", color = DealsMuted, fontSize = 14.sp); input() } })
                                IconButton(onClick = { keyboard?.hide(); onSearch() }, modifier = Modifier.testTag("submitSearch").semantics { contentDescription = "Search" }) {
                                    Box(Modifier.size(38.dp).background(ShopInk, CircleShape), contentAlignment = Alignment.Center) {
                                        DealsIcon(DealsSymbol.Arrow, Color.White, Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        LazyColumn(Modifier.fillMaxSize().testTag("coverProducts"), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (selectedTab == CoverTab.Home && submittedQuery.isBlank() && category == "All") {
                                item(key = "editorial") {
                                    Surface(shape = RoundedCornerShape(24.dp), color = ShopSage) {
                                        Column {
                                            Image(painterResource(R.drawable.grocery_editorial), null, Modifier.fillMaxWidth().height(180.dp), contentScale = ContentScale.Crop)
                                            Column(Modifier.padding(20.dp)) {
                                                Text("A little inspiration", fontSize = 11.sp, letterSpacing = 1.sp, color = ShopInk)
                                                Text("Make room for\ngood finds.", fontFamily = FontFamily.Serif, fontSize = 31.sp, lineHeight = 33.sp, color = ShopInk)
                                                Text("Explore a curated collection for everyday life.", Modifier.padding(top = 9.dp), color = DealsMuted, fontSize = 13.sp)
                                                TextButton(onClick = { onTabChange(CoverTab.Deals) }, contentPadding = PaddingValues(0.dp)) { Text("Explore the collection  →", color = ShopInk) }
                                            }
                                        }
                                    }
                                }
                                if (assistant != null) item(key = "assistant") {
                                    Surface(onClick = { showAssistant = true }, shape = RoundedCornerShape(18.dp), color = Color.White, border = BorderStroke(1.dp, ShopSage)) {
                                        Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
                                            DealsIcon(DealsSymbol.Search, ShopInk, Modifier.size(24.dp))
                                            Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                                                Text("A hand finding your next pick?", color = ShopInk, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                                Text("Ask the shopping assistant", color = DealsMuted, fontSize = 12.sp)
                                            }
                                            Text("↗", color = ShopInk, fontSize = 22.sp)
                                        }
                                    }
                                }
                            }
                            item(key = "categories") {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(listOf("All") + products.map { it.category }.distinct()) { label ->
                                        FilterChip(selected = category == label, onClick = { category = label }, label = { Text(label) }, shape = CircleShape,
                                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ShopInk, selectedLabelColor = Color.White, containerColor = Color.White))
                                    }
                                }
                            }
                            item(key = "heading") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(when (selectedTab) { CoverTab.Saved -> "Your saved finds"; CoverTab.Deals -> "The collection"; else -> "This week's picks" },
                                            fontFamily = FontFamily.Serif, fontSize = 25.sp, color = ShopInk)
                                        Text("${filtered.size} finds · Prices shown on Amazon.ca", color = DealsMuted, fontSize = 11.sp)
                                    }
                                    TextButton(onClick = { sortByName = !sortByName }) { Text(if (sortByName) "A–Z ↓" else "Curated ↓", color = ShopInk, fontSize = 11.sp) }
                                }
                                uiState.message?.takeIf { it.isNotBlank() }?.let { Text(it, color = DealsMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp)) }
                            }
                            when {
                                uiState.status == CoverStatus.Loading -> item { Column(Modifier.fillMaxWidth().testTag("coverLoading").padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = ShopInk); Text("Finding good things…", Modifier.padding(top = 14.dp), color = DealsMuted)
                                } }
                                uiState.status == CoverStatus.Error -> item { ShoppingEmpty("Couldn’t load deals", "Check your connection and try again.", "Try again", onRetry, "coverError") }
                                filtered.isEmpty() -> item { ShoppingEmpty(
                                    if (selectedTab == CoverTab.Saved && submittedQuery.isBlank()) "No saved deals yet" else "No deals found",
                                    if (selectedTab == CoverTab.Saved) "Save a find with the heart and come back to it anytime." else "Try another search or browse the collection.",
                                    "Browse deals", { category = "All"; onClearSearch(); onTabChange(CoverTab.Deals) }) }
                                else -> items(filtered, key = { it.id }) { product ->
                                    PremiumProductCard(product, product.id in savedIds, { onToggleSaved(product.id) }, cartQuantities[product.asin] ?: 0,
                                        { onAddToCart(product.asin) }, { onViewProduct(product.asin) })
                                }
                            }
                            if (assistant != null && selectedTab != CoverTab.Home) item {
                                OutlinedButton(onClick = { showAssistant = true }, modifier = Modifier.fillMaxWidth()) { Text("Ask the shopping assistant", color = ShopInk) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShoppingEmpty(title: String, body: String, action: String, onAction: () -> Unit, tag: String = "coverEmpty") {
    Surface(Modifier.fillMaxWidth().testTag(tag).semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(24.dp), color = Color.White) {
        Column(Modifier.padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontFamily = FontFamily.Serif, color = ShopInk, fontSize = 24.sp)
            Text(body, Modifier.padding(vertical = 12.dp), color = DealsMuted)
            Button(onAction, colors = ButtonDefaults.buttonColors(containerColor = ShopInk)) { Text(action) }
        }
    }
}

@Composable
private fun PremiumProductCard(product: GroceryDeal, saved: Boolean, onSaved: () -> Unit, count: Int, onAdd: () -> Unit, onView: () -> Unit) {
    var expanded by remember(product.id) { mutableStateOf(false) }
    val savedScale by animateFloatAsState(if (saved) 1.12f else 1f, label = "saveFeedback")
    Surface(Modifier.fillMaxWidth().testTag("dealCard_${product.id}").animateContentSize(), color = Color.White, shape = RoundedCornerShape(23.dp), border = BorderStroke(1.dp, Color(0xFFE9EAE3))) {
        Column(Modifier.padding(17.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(74.dp).background(ShopSage, RoundedCornerShape(19.dp)), contentAlignment = Alignment.Center) {
                    DealsIcon(categorySymbol(product.category), ShopInk, Modifier.size(38.dp))
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(product.category.uppercase(), color = DealsMuted, letterSpacing = .8.sp, fontSize = 9.sp)
                    Text(product.name, color = ShopInk, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                    Text(product.unit, color = DealsMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
                IconToggleButton(saved, { onSaved() }, Modifier.size(48.dp).semantics { contentDescription = "${if (saved) "Unsave" else "Save"} ${product.name}" }) {
                    DealsIcon(DealsSymbol.Heart, if (saved) ShopInk else DealsMuted, Modifier.size(23.dp).graphicsLayer { scaleX = savedScale; scaleY = savedScale })
                }
            }
            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) { Text(if (expanded) "Less detail −" else "More about this find +", fontSize = 11.sp, color = DealsMuted) }
            if (expanded) {
                Text(product.description, color = DealsMuted, fontSize = 13.sp, lineHeight = 19.sp)
                TextButton(onClick = onView) { Text("View on Amazon.ca ↗", color = ShopInk) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("See today’s price", color = ShopInk, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("On Amazon.ca", color = DealsMuted, fontSize = 10.sp)
                }
                Button(onAdd, enabled = count < CartRepository.MAX_QUANTITY, modifier = Modifier.heightIn(min = 48.dp).testTag("addToCart_${product.asin}").semantics { contentDescription = if (count == 0) "Add ${product.name} to cart" else "Add another ${product.name} to cart, $count in cart" },
                    colors = ButtonDefaults.buttonColors(containerColor = ShopInk), contentPadding = PaddingValues(horizontal = 16.dp)) {
                    Text(if (count > 0) "Added ($count)  +" else "Add to cart  +", fontSize = 12.sp)
                }
            }
        }
    }
}
