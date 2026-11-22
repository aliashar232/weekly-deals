package ca.weeklydeals.app.ui.cover

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import ca.weeklydeals.app.ui.components.ScanButton

internal val shelfPacks = listOf("Golden flakes" to 375, "Oat squares" to 500, "Crisp grains" to 650)
internal val shelfPrices = listOf(399, 499, 599)
internal fun shelfLabel(raw: String): Pair<String,Int>? {
    val parts = raw.trim().uppercase(java.util.Locale.ROOT).removePrefix("WDS1:").split('-')
    if (parts.size != 2 || parts[0] !in listOf("BOX", "PRICE")) return null
    return parts[1].toIntOrNull()?.takeIf { it in 1..3 }?.let { parts[0] to it - 1 }
}

@Composable
internal fun ShelfScan() {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = !open }) { Text("Scan a grocery shelf") }
    if (!open) return
    var prices by rememberSaveable { mutableStateOf(IntArray(3)) }
    var active by rememberSaveable { mutableIntStateOf(-1) }
    var manual by rememberSaveable { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    fun read(raw: String) {
        val label = shelfLabel(raw)
        when {
            label == null -> notice = "Use a Weekly Deals shelf label."
            label.first == "BOX" -> { active = label.second; notice = "Now scan the price under " + shelfPacks[active].first }
            active < 0 -> notice = "Scan a box before its price."
            else -> {
                prices = prices.copyOf().also { it[active] = shelfPrices[label.second] }
                active = -1
                notice = "Price added. Scan the next box or change a label."
            }
        }
    }
    Text("Scan each package label, then its price label. All prices are fictional.")
    ScanButton("Scan shelf label", ::read)
    OutlinedTextField(manual, { manual = it.take(32) }, singleLine = true, label = { Text("Printed code, e.g. BOX-1") })
    TextButton(onClick = { read(manual); manual = "" }) { Text("Enter label manually") }
    if (notice.isNotEmpty()) Text(notice)
    val scanned = prices.indices.filter { prices[it] > 0 }
    val winner = scanned.minByOrNull { prices[it].toDouble() / shelfPacks[it].second }
    for (i in scanned) {
        val (name, grams) = shelfPacks[i]
        val best = winner != null && scanned.size >= 2 && prices[i] * shelfPacks[winner].second == prices[winner] * grams
        Text((if (best) "Best value · " else "") + name + " · " + money(Math.round(prices[i] * 100.0 / grams).toInt()) + " / 100 g",
            color = if (best) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
    TextButton(onClick = { prices = IntArray(3); active = -1; notice = "" }) { Text("Reset shelf") }
}
