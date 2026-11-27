package ca.weeklydeals.app.ui.cover

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.res.stringResource
import ca.weeklydeals.app.R
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.data.cart.CartRepository
import ca.weeklydeals.app.data.deals.GroceryDeal
import ca.weeklydeals.app.ui.components.DealsIcon
import ca.weeklydeals.app.ui.components.DealsSymbol
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText

/**
 * The cover app's cart (backlog #54, design doc 3.3.1.a as proposed). Checkout hands the whole
 * cart to Amazon.ca in the private browser (#55); each item can also open its own Amazon page,
 * the fallback if the cart link ever stops working.
 */
@Composable
internal fun CoverCartContent(
    lines: List<Pair<GroceryDeal, Int>>,
    onIncrease: (String) -> Unit,
    onDecrease: (String) -> Unit,
    onRemove: (String) -> Unit,
    onBrowse: () -> Unit,
    onCheckout: () -> Unit = {},
    onViewProduct: (String) -> Unit = {},
    onShopLocal: (() -> Unit)? = null,
) {
    if (lines.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp).testTag("cartEmpty"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(64.dp).background(DealsSoftGreen, CircleShape), contentAlignment = Alignment.Center) {
                DealsIcon(DealsSymbol.Cart, DealsGreen, Modifier.size(28.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text("Your cart is empty", color = DealsText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Add deals you like and they'll wait here.",
                color = DealsMuted,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onBrowse,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            ) { Text("Browse deals") }
        }
        return
    }
    val count = lines.sumOf { (_, quantity) -> quantity }
    Column(Modifier.fillMaxSize()) {
        Text(
            if (count == 1) "1 item" else "$count items",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("cartList"),
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(lines, key = { (product, _) -> product.asin }) { (product, quantity) ->
                CartLineRow(
                    product = product,
                    quantity = quantity,
                    onIncrease = { onIncrease(product.asin) },
                    onDecrease = { onDecrease(product.asin) },
                    onRemove = { onRemove(product.asin) },
                    onView = { onViewProduct(product.asin) },
                )
            }
        }
        Button(
            onClick = onCheckout,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("checkoutButton"),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
        ) { Text("Check out on Amazon", fontWeight = FontWeight.SemiBold) }
        if (onShopLocal != null) {
            OutlinedButton(
                onClick = onShopLocal,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 8.dp).testTag("shopLocalButton"),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, DealsGreen),
            ) { Text(stringResource(R.string.instacart_shop_local), color = DealsGreen, fontWeight = FontWeight.SemiBold) }
        }
        Text(
            "Sample discounts are fictional. Amazon.ca confirms the actual price before you pay.",
            color = DealsMuted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
        )
    }
}

@Composable
private fun CartLineRow(
    product: GroceryDeal,
    quantity: Int,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    onRemove: () -> Unit,
    onView: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("cartLine_${product.asin}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, DealsBorder.copy(alpha = .8f)),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ProductPhoto(product, Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (product.sampleDiscountPercent > 0) Text("Sample ${product.sampleDiscountPercent}% off", color = ShopGold, fontSize = 10.sp)
                Text(product.name, color = DealsText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2)
                if (product.unit.isNotBlank()) {
                    Text(product.unit, color = DealsMuted, fontSize = 12.sp, maxLines = 1)
                }
                Text(
                    "View on Amazon",
                    color = DealsGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 2.dp)
                        .clickable(role = Role.Button, onClick = onView)
                        .semantics { contentDescription = "View ${product.name} on Amazon" },
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepButton("−", "Remove one ${product.name}", enabled = true, onClick = onDecrease)
                    Text(
                        "$quantity",
                        color = DealsText,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(32.dp).semantics { contentDescription = "Quantity $quantity" },
                        textAlign = TextAlign.Center,
                    )
                    StepButton(
                        "+",
                        "Add one ${product.name}",
                        enabled = quantity < CartRepository.MAX_QUANTITY,
                        onClick = onIncrease,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = onRemove,
                        modifier = Modifier.semantics { contentDescription = "Remove ${product.name} from cart" },
                    ) { Text("Remove", color = DealsMuted, fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
private fun StepButton(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp)
            .clip(CircleShape)
            .background(if (enabled) DealsSoftGreen else Color(0xFFF5F6F4))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, color = if (enabled) DealsGreen else DealsMuted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}
