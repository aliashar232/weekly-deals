package ca.weeklydeals.app.ui.cover

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.data.deals.GroceryDeal
import ca.weeklydeals.app.data.deals.isAmazonImageUrl
import ca.weeklydeals.app.ui.components.DealsIcon
import coil3.compose.SubcomposeAsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade

/** Public photos only. No cookies, account credentials or private content are attached. */
@Composable
internal fun ProductPhoto(product: GroceryDeal, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val request = remember(product.imageUrl, context) {
        ImageRequest.Builder(context).data(product.imageUrl.takeIf(::isAmazonImageUrl)).size(600).crossfade(180)
            .diskCachePolicy(CachePolicy.DISABLED).build()
    }
    Box(modifier.background(Color(0xFFFEFDFC)), contentAlignment = Alignment.Center) {
        SubcomposeAsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(12.dp),
            loading = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), color = ShopInk, strokeWidth = 2.dp)
            } },
            error = { Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                DealsIcon(categorySymbol(product.category), ShopCardMuted, Modifier.size(30.dp))
                Text("Photo unavailable", color = ShopCardMuted, fontSize = 10.sp)
            } },
        )
    }
}
