package ca.weeklydeals.app.ui.cover

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale

internal data class PantryPack(val name: String, val grams: Int, val cents: Int, val group: String)
internal val pantry = listOf(
    PantryPack("Golden oats", 500, 475, "oats"), PantryPack("Everyday oats", 500, 325, "oats"),
    PantryPack("Market granola", 450, 625, "granola"), PantryPack("Classic granola", 500, 470, "granola"),
    PantryPack("Harvest raisins", 250, 340, "raisins"), PantryPack("Everyday raisins", 250, 250, "raisins"),
    PantryPack("Roasted seeds", 200, 440, "seeds"), PantryPack("Simple seeds", 225, 335, "seeds"),
)
internal fun basketTotal(counts: List<Int>) = pantry.indices.sumOf { pantry[it].cents * counts[it] }
internal fun money(cents: Int): String = NumberFormat.getCurrencyInstance(Locale.CANADA).format(cents / 100.0)

internal fun comparePacks(a: PantryPack, b: PantryPack): Int =
    (a.cents.toLong() * b.grams).compareTo(b.cents.toLong() * a.grams)

internal data class PackSwap(val from: Int, val to: Int, val count: Int, val savings: Int)

internal fun rescueBasket(counts: List<Int>, target: Int, pinned: Set<Int>): List<PackSwap>? {
    var gap = basketTotal(counts) - target
    if (gap <= 0) return emptyList()
    val offers = pantry.mapIndexedNotNull { index, pack ->
        val count = counts[index]
        if (count == 0 || index in pinned) return@mapIndexedNotNull null
        val alternative = pantry.indices.filter { other ->
            pantry[other].group == pack.group && pantry[other].grams >= pack.grams &&
                pantry[other].cents < pack.cents && counts[other] + count <= 99
        }.minByOrNull { pantry[it].cents } ?: return@mapIndexedNotNull null
        PackSwap(index, alternative, count, count * (pack.cents - pantry[alternative].cents))
    }.sortedByDescending { it.savings }
    // Each sample category has one cheaper alternative. Taking the largest independent
    // savings first minimizes the number of product lines that must change.
    val chosen = mutableListOf<PackSwap>()
    for (swap in offers) {
        chosen += swap
        gap -= swap.savings
        if (gap <= 0) return chosen
    }
    return null
}

@Composable
private fun BasketRescue(counts: IntArray, limit: Int, apply: (IntArray) -> Unit) {
    var pinned by remember { mutableStateOf(emptySet<Int>()) }
    var expanded by remember { mutableStateOf(false) }
    var previous by remember { mutableStateOf<IntArray?>(null) }
    var applied by remember { mutableStateOf<IntArray?>(null) }
    OutlinedButton(onClick = { expanded = !expanded }) { Text("Rescue my basket") }
    if (!expanded) return
    Text("Pin the products you want to keep. Swaps keep the quantity and pack weight or increase it.")
    pantry.indices.filter { counts[it] > 0 }.forEach { i ->
        FilterChip(i in pinned, { pinned = if (i in pinned) pinned - i else pinned + i }, { Text("Keep " + pantry[i].name) })
    }
    val swaps = rescueBasket(counts.toList(), limit, pinned)
    when {
        swaps == null -> Text("No combination of these swaps meets your budget.")
        swaps.isEmpty() -> Text("This basket is within budget.")
        else -> {
            for (swap in swaps) Text(pantry[swap.from].name + " → " + pantry[swap.to].name + " · save " + money(swap.savings))
            Button(onClick = {
                previous = counts.copyOf()
                val next = counts.copyOf()
                swaps.forEach { next[it.from] -= it.count; next[it.to] += it.count }
                applied = next.copyOf()
                apply(next)
            }) { Text("Apply " + swaps.size + " swaps") }
        }
    }
    if (previous != null && applied?.contentEquals(counts) == true) TextButton(onClick = {
        previous?.let(apply)
        previous = null
    }) { Text("Undo swaps") }
}

private data class SampleRecipe(val name: String, val gramsPerServing: Map<Int, Int>)
private val recipes = listOf(
    SampleRecipe("Overnight oat bowl", mapOf(1 to 75, 5 to 20, 7 to 15)),
    SampleRecipe("Granola trail mix", mapOf(3 to 60, 5 to 25, 7 to 25)),
)
internal fun recipePacks(grams: Int, servings: Int, packGrams: Int): Int =
    (grams * servings + packGrams - 1) / packGrams

@Composable
private fun RecipeBasket(quantities: IntArray, add: (IntArray) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = !open }) { Text("Build a recipe basket") }
    if (!open) return
    var recipe by remember { mutableStateOf(recipes.first()) }
    var servings by remember { mutableIntStateOf(2) }
    var have by remember { mutableStateOf(emptySet<Int>()) }
    Text("Choose a recipe", style = MaterialTheme.typography.titleMedium)
    recipes.forEach { item -> FilterChip(item == recipe, { recipe = item; have = emptySet() }, { Text(item.name) }) }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        TextButton(enabled = servings > 1, onClick = { servings-- }) { Text("−") }
        Text("$servings servings")
        TextButton(enabled = servings < 12, onClick = { servings++ }) { Text("+") }
    }
    val target = quantities.copyOf()
    recipe.gramsPerServing.forEach { (index, grams) ->
        val pack = pantry[index]
        val needed = recipePacks(grams, servings, pack.grams)
        if (index !in have) target[index] = maxOf(quantities[index], needed)
        Text(pack.name + " · " + grams * servings + " g needed")
        FilterChip(index in have, { have = if (index in have) have - index else have + index }, { Text("Already in my pantry") })
    }
    Button(enabled = !target.contentEquals(quantities), onClick = { add(target); open = false }) { Text("Add missing packs to basket") }
}

@Composable
private fun UnitComparison() {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = !open }) { Text("Compare price per 100 g") }
    if (!open) return
    var first by rememberSaveable { mutableIntStateOf(2) }
    var second by rememberSaveable { mutableIntStateOf(3) }
    for ((slot, index) in listOf(first, second).withIndex()) {
        var expanded by remember { mutableStateOf(false) }
        val pack = pantry[index]
        Box {
            TextButton(onClick = { expanded = true }) { Text(pack.name + " · " + pack.grams + " g · " + money(pack.cents)) }
            DropdownMenu(expanded, { expanded = false }) {
                pantry.forEachIndexed { choice, product ->
                    DropdownMenuItem(text = { Text(product.name) }, enabled = choice != (if (slot == 0) second else first),
                        onClick = { if (slot == 0) first = choice else second = choice; expanded = false })
                }
            }
        }
        Text(money(Math.round(pack.cents * 100.0 / pack.grams).toInt()) + " per 100 g")
    }
    val result = comparePacks(pantry[first], pantry[second])
    Text(if (result == 0) "Same unit price" else pantry[if (result < 0) first else second].name + " costs less per 100 g.")
}

@Composable
internal fun BasketChallenge() {
    var open by rememberSaveable { mutableStateOf(false) }
    var quantities by rememberSaveable { mutableStateOf(IntArray(pantry.size)) }
    var baseline by rememberSaveable { mutableStateOf<IntArray?>(null) }
    var budget by rememberSaveable { mutableStateOf("25.00") }
    OutlinedButton(onClick = { open = true }) { Text("Grocery basket challenge") }
    if (!open) return
    val limit = budget.toBigDecimalOrNull()?.movePointRight(2)?.toInt()
    val total = basketTotal(quantities.toList())
    AlertDialog(onDismissRequest = { open = false }, title = { Text("Build a sample basket") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Fictional Canadian prices for comparing baskets.")
            OutlinedTextField(budget, { if (it.matches(Regex("[0-9]{0,5}(\\.[0-9]{0,2})?"))) budget = it },
                label = { Text("Budget (CAD)") }, singleLine = true)
            Text("Basket total  " + money(total), style = MaterialTheme.typography.titleLarge)
            if (limit != null) Text(if (total <= limit) money(limit - total) + " left" else money(total - limit) + " over budget")
            if (limit != null && limit > 0) BasketRescue(quantities, limit) { quantities = it }
            RecipeBasket(quantities) { quantities = it }
            SharedReceipt(quantities)
            UnitComparison()
            ShelfScan()
            baseline?.let { saved ->
                val before = basketTotal(saved.toList())
                Text("Saved basket " + money(before) + " · Difference " + money(total - before))
                TextButton(onClick = { quantities = saved.copyOf() }) { Text("Restore saved basket") }
            }
            for ((index, pack) in pantry.withIndex()) {
                Text(pack.name + " · " + pack.grams + " g · " + money(pack.cents))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = quantities[index] > 0, onClick = {
                        quantities = quantities.copyOf().also { it[index]-- }
                    }) { Text("−") }
                    Text(quantities[index].toString(), Modifier.padding(top = 12.dp))
                    OutlinedButton(enabled = quantities[index] < 99, onClick = {
                        quantities = quantities.copyOf().also { it[index]++ }
                    }) { Text("+") }
                }
            }
            Button(onClick = { baseline = quantities.copyOf() }) { Text("Save basket for comparison") }
        }
    }, confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } })
}
