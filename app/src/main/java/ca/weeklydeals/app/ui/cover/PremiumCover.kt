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
    onShopLocal: ((List<ca.weeklydeals.app.data.cart.InstacartItem>) -> Unit)? = null,
) = ShoppingTheme {
    var category by remember { mutableStateOf("All") }
    var sortByName by remember { mutableStateOf(false) }
    var showAssistant by remember { mutableStateOf(false) }
    val cartState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val keyboard = LocalSoftwareKeyboardController.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val columns = if (configuration.screenWidthDp < 360 || configuration.fontScale >= 1.4f) 1 else 2
    val lines = cartQuantities.mapNotNull { (asin, count) -> products.firstOrNull { it.asin == asin }?.let { it to count } }
    val cartCount = lines.sumOf { it.second }
    val filtered = products.filter {
        (tab != CoverTab.Saved || it.id in savedIds) && (category == "All" || category == it.category) &&
            (submittedQuery.isBlank() || "${it.name} ${it.category} ${it.description}".contains(submittedQuery, true))
    }.let { if (sortByName) it.sortedBy { product -> product.name } else it }

    if (showAssistant && assistant != null) {
        androidx.activity.compose.BackHandler { showAssistant = false }
        assistant { showAssistant = false }
    } else Scaffold(
        containerColor = ShopCanvas, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar(containerColor = ShopPanel, tonalElevation = 0.dp) {
                CoverTab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = item == tab, onClick = { category = "All"; onTabChange(item) },
                        modifier = Modifier.testTag("coverTab${item.name}").semantics {
                            if (item == CoverTab.Cart) stateDescription = if (cartCount == 1) "1 item in cart" else "$cartCount items in cart"
                        },
                        icon = {
                            BadgedBox(badge = {
                                if (item == CoverTab.Cart && cartCount > 0) Badge(containerColor = ShopGold) { Text("$cartCount", color = ShopInk) }
                            }) { DealsIcon(item.symbol, if (item == tab) ShopCream else ShopMuted, Modifier.size(22.dp)) }
                        }, label = { Text(item.label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedTextColor = ShopCream, unselectedTextColor = ShopMuted, indicatorColor = ShopBorder),
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Image(painterResource(R.drawable.weekly_deals_mark), contentDescription = null,
                        modifier = Modifier.size(36.dp))
                    Text("Weekly Deals", color = ShopCream, fontFamily = FontFamily.Serif,
                        fontSize = 29.sp, lineHeight = 32.sp)
                }
                OutlinedButton(
                    onClick = { if (signedIn) onTabChange(CoverTab.Settings) else onOpenAccount() },
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, ShopBorder), colors = ButtonDefaults.outlinedButtonColors(contentColor = ShopCream),
                ) { Text(if (signedIn) "Account" else "Login / Sign up", fontSize = 11.sp) }
            }
            Crossfade(targetState = tab, animationSpec = androidx.compose.animation.core.tween(160), label = "shoppingSection", modifier = Modifier.weight(1f)) { selectedTab ->
                when (selectedTab) {
                    CoverTab.Settings -> Box(Modifier.padding(horizontal = 20.dp)) {
                        CoverSettingsContent(signedIn, onOpenAccount, onSignOut, onResetPin)
                    }
                    CoverTab.Cart -> Column(Modifier.padding(horizontal = 20.dp)) {
                        cartState.SaveableStateProvider("basketChallenge") { BasketChallenge() }
                        CoverCartContent(lines, onAddToCart, onDecreaseInCart, onRemoveFromCart,
                            onBrowse = { category = "All"; onTabChange(CoverTab.Home) },
                            onCheckout = { onCheckout(lines.map { CartLine(it.first.asin, it.second) }) }, onViewProduct = onViewProduct,
                            onShopLocal = onShopLocal?.let { shop ->
                                { shop(lines.map { ca.weeklydeals.app.data.cart.InstacartItem(it.first.name, it.second) }) }
                            })
                    }
                    else -> Column(Modifier.fillMaxSize()) {
                        Surface(Modifier.fillMaxWidth().padding(horizontal = 20.dp), shape = RoundedCornerShape(18.dp), color = ShopPanel,
                            border = BorderStroke(1.dp, ShopBorder)) {
                            Row(Modifier.padding(start = 15.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                DealsIcon(DealsSymbol.Search, ShopMuted, Modifier.size(20.dp))
                                BasicTextField(query, onQueryChange,
                                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp).testTag("grocerySearch").semantics { contentDescription = "Search deals" },
                                    singleLine = true, textStyle = TextStyle(color = ShopCream, fontSize = 15.sp), cursorBrush = SolidColor(ShopSage),
                                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSearch() }),
                                    decorationBox = { input -> Box { if (query.isEmpty()) Text("Find something good…", color = ShopMuted, fontSize = 14.sp); input() } })
                                IconButton(onClick = { keyboard?.hide(); onSearch() }, modifier = Modifier.testTag("submitSearch").semantics { contentDescription = "Search" }) {
                                    Box(Modifier.size(38.dp).background(ShopSage, CircleShape), contentAlignment = Alignment.Center) {
                                        DealsIcon(DealsSymbol.Arrow, ShopInk, Modifier.size(18.dp))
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
                                            Image(painterResource(R.drawable.grocery_editorial), null, Modifier.fillMaxWidth().height(155.dp), contentScale = ContentScale.Crop)
                                            Column(Modifier.padding(20.dp)) {
                                                Text("A little inspiration", fontSize = 11.sp, letterSpacing = 1.sp, color = ShopInk)
                                                Text("Make room for\ngood finds.", fontFamily = FontFamily.Serif, fontSize = 31.sp, lineHeight = 33.sp, color = ShopInk)
                                                Text("${products.size} finds for home, family and everyday life.", Modifier.padding(top = 9.dp), color = ShopCardMuted, fontSize = 13.sp)
                                                TextButton(onClick = { onTabChange(CoverTab.Deals) }, contentPadding = PaddingValues(0.dp)) { Text("Explore the collection  →", color = ShopInk) }
                                            }
                                        }
                                    }
                                }
                                item(key = "categoryOverview") {
                                    CategoryOverview(products, onCategory = { category = it })
                                }
                                if (assistant != null) item(key = "assistant") {
                                    Surface(onClick = { showAssistant = true }, shape = RoundedCornerShape(18.dp), color = ShopPanel, border = BorderStroke(1.dp, ShopBorder)) {
                                        Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
                                            DealsIcon(DealsSymbol.Search, ShopSage, Modifier.size(24.dp))
                                            Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                                                Text("A hand finding your next pick?", color = ShopCream, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                                Text("Ask the shopping assistant", color = ShopMuted, fontSize = 12.sp)
                                            }
                                            Text("↗", color = ShopSage, fontSize = 22.sp)
                                        }
                                    }
                                }
                            }
                            item(key = "categories") {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(listOf("All") + products.map { it.category }.distinct()) { label ->
                                        FilterChip(selected = category == label, onClick = { category = label }, label = { Text(label) }, shape = CircleShape,
                                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ShopSage, selectedLabelColor = ShopInk, containerColor = ShopPanel, labelColor = ShopMuted))
                                    }
                                }
                            }
                            item(key = "heading") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(when (selectedTab) { CoverTab.Saved -> "Your saved finds"; CoverTab.Deals -> "The collection"; else -> "This week's picks" },
                                            fontFamily = FontFamily.Serif, fontSize = 25.sp, color = ShopCream)
                                        Text("${filtered.size} finds · ${products.map { it.category }.distinct().size} categories", color = ShopMuted, fontSize = 11.sp)
                                    }
                                    TextButton(onClick = { sortByName = !sortByName }) { Text(if (sortByName) "A–Z ↓" else "Curated ↓", color = ShopSage, fontSize = 11.sp) }
                                }
                                Text("Sample discounts · Actual prices and availability on Amazon.ca", color = ShopGold, fontSize = 10.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 7.dp))
                                uiState.message?.takeIf { it.isNotBlank() }?.let { Text(it, color = ShopMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp)) }
                            }
                            when {
                                uiState.status == CoverStatus.Loading -> item { Column(Modifier.fillMaxWidth().testTag("coverLoading").padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = ShopSage); Text("Finding good things…", Modifier.padding(top = 14.dp), color = ShopMuted)
                                } }
                                uiState.status == CoverStatus.Error -> item { ShoppingEmpty("Couldn’t load deals", "Check your connection and try again.", "Try again", onRetry, "coverError") }
                                filtered.isEmpty() -> item { ShoppingEmpty(
                                    if (selectedTab == CoverTab.Saved && submittedQuery.isBlank()) "No saved deals yet" else "No deals found",
                                    if (selectedTab == CoverTab.Saved) "Save a find with the heart and come back to it anytime." else "Try another search or browse the collection.",
                                    "Browse deals", { category = "All"; onClearSearch(); onTabChange(CoverTab.Deals) }) }
                                else -> items(filtered.chunked(columns), key = { row -> row.joinToString { it.id } }) { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        row.forEach { product ->
                                            PremiumProductCard(product, product.id in savedIds, { onToggleSaved(product.id) }, cartQuantities[product.asin] ?: 0,
                                                { onAddToCart(product.asin) }, { onViewProduct(product.asin) }, Modifier.weight(1f))
                                        }
                                        if (row.size < columns) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                            if (assistant != null && selectedTab != CoverTab.Home) item {
                                OutlinedButton(onClick = { showAssistant = true }, modifier = Modifier.fillMaxWidth()) { Text("Ask the shopping assistant", color = ShopSage) }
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
    Surface(Modifier.fillMaxWidth().testTag(tag).semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(24.dp), color = ShopPanel) {
        Column(Modifier.padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontFamily = FontFamily.Serif, color = ShopCream, fontSize = 24.sp)
            Text(body, Modifier.padding(vertical = 12.dp), color = ShopMuted)
            Button(onAction, colors = ButtonDefaults.buttonColors(containerColor = ShopSage, contentColor = ShopInk)) { Text(action) }
        }
    }
}

@Composable
private fun PremiumProductCard(product: GroceryDeal, saved: Boolean, onSaved: () -> Unit, count: Int, onAdd: () -> Unit, onView: () -> Unit, modifier: Modifier) {
    var expanded by remember(product.id) { mutableStateOf(false) }
    val savedScale by animateFloatAsState(if (saved) 1.12f else 1f, animationSpec = androidx.compose.animation.core.tween(150), label = "saveFeedback")
    Surface(modifier.testTag("dealCard_${product.id}").animateContentSize(), color = ShopCream, shape = RoundedCornerShape(21.dp)) {
        Column {
            Box {
                ProductPhoto(product, Modifier.fillMaxWidth().height(160.dp).clickable(role = Role.Button, onClick = onView).semantics { contentDescription = "View ${product.name} on Amazon" })
                if (product.sampleDiscountPercent > 0) Surface(color = ShopInk, shape = RoundedCornerShape(bottomEnd = 12.dp), modifier = Modifier.align(Alignment.TopStart)) {
                    Text("Sample ${product.sampleDiscountPercent}% off", color = ShopCream, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp))
                }
                IconToggleButton(saved, { onSaved() }, Modifier.align(Alignment.BottomEnd).padding(4.dp).size(48.dp).background(ShopCream.copy(alpha = .94f), CircleShape)
                    .semantics { contentDescription = "${if (saved) "Unsave" else "Save"} ${product.name}" }) {
                    DealsIcon(DealsSymbol.Heart, if (saved) ShopInk else ShopCardMuted, Modifier.size(21.dp).graphicsLayer { scaleX = savedScale; scaleY = savedScale })
                }
            }
            Column(Modifier.padding(12.dp)) {
                Text(product.category.uppercase(), color = ShopCardMuted, letterSpacing = .6.sp, fontSize = 11.sp, maxLines = 1)
                Text(product.name, color = ShopInk, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, minLines = 3, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
                Text(product.unit, color = ShopCardMuted, fontSize = 10.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp), modifier = Modifier.heightIn(min = 44.dp)) { Text(if (expanded) "Less detail −" else "Details +", fontSize = 11.sp, color = ShopCardMuted) }
                if (expanded) {
                    Text(product.description, color = ShopCardMuted, fontSize = 12.sp, lineHeight = 17.sp)
                    Text("Discount shown is fictional. Amazon confirms the actual offer.", color = ShopCardMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
                    TextButton(onClick = onView, contentPadding = PaddingValues(0.dp)) { Text("View on Amazon ↗", color = ShopInk, fontSize = 11.sp) }
                }
                Button(onAdd, enabled = count < CartRepository.MAX_QUANTITY, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("addToCart_${product.asin}")
                    .semantics { contentDescription = if (count == 0) "Add ${product.name} to cart" else "Add another ${product.name} to cart, $count in cart" },
                    colors = ButtonDefaults.buttonColors(containerColor = ShopInk, contentColor = ShopCream, disabledContainerColor = ShopSage, disabledContentColor = ShopCardMuted), contentPadding = PaddingValues(horizontal = 7.dp), shape = RoundedCornerShape(12.dp)) {
                    Text(if (count > 0) "Added ($count)  +" else "Add to cart  +", fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun CategoryOverview(products: List<GroceryDeal>, onCategory: (String) -> Unit) {
    val categories = products.map { it.category }.distinct().sorted()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Find your everyday", color = ShopCream, fontFamily = FontFamily.Serif, fontSize = 24.sp)
        categories.chunked(3).forEach { group ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                group.forEach { name ->
                    val sample = products.first { it.category == name }
                    Surface(onClick = { onCategory(name) }, modifier = Modifier.weight(1f).testTag("category_$name"), color = ShopPanel, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, ShopBorder)) {
                        Column(Modifier.padding(10.dp)) {
                            ProductPhoto(sample, Modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(12.dp)))
                            Text(name, Modifier.padding(top = 9.dp), color = ShopCream, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, minLines = 2)
                            Text("${products.count { it.category == name }} finds", color = ShopMuted, fontSize = 10.sp)
                        }
                    }
                }
                repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
