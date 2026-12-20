package com.biomeria.launcher.engine.java

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biomeria.launcher.ui.theme.PixelFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val GAP = 8.dp

// ---------------------------------------------------------------- Inventory

/**
 * The inventory as it opens: the 27 backpack slots in big Minecraft slots, the hotbar under a line,
 * and above them three small cards: crafting, what you can do with the chosen item, and the character.
 */
@Composable
internal fun InventoryPage(
    live: PanelInventory,
    bridge: DualScreenBridge,
    interactive: Boolean,
    chosen: Int?,
    padFocus: PanelPadSlot?,
    matchingSlots: Set<Int>?,
    query: String,
    editingSearch: Boolean,
    onTap: (Int) -> Unit,
    onCommand: (PanelCommand, Int) -> Unit,
    onOpenCraft: () -> Unit,
    onCustomize: () -> Unit,
    onSearch: () -> Unit,
    onClearSearch: () -> Unit,
    keyboard: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier
) {
    val look = LocalPanelLook.current
    // Two columns that start and end together: the character and crafting on the left,
    // the backpack, the hotbar and the chosen item on the right, all on one slot size.
    BoxWithConstraints(modifier) {
        val gap = 4.dp
        val side = (maxWidth * .23f).coerceIn(140.dp, 250.dp)
        val right = maxWidth - side - 10.dp
        val byWidth = (right - 30.dp - gap * 8) / 9
        val byHeight = (maxHeight - 40.dp - 22.dp - 64.dp - 124.dp - 20.dp - gap * 3) / 4
        val slot = minOf(byWidth, byHeight, 96.dp).coerceAtLeast(32.dp)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.width(side).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CharacterCorner(live, bridge, interactive, padFocus, onTap, onCustomize, Modifier.fillMaxWidth().weight(1f))
                CraftShortcut(live, Modifier.fillMaxWidth(), onOpenCraft)
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.fillMaxWidth().panelFrame().padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(gap)) {
                    Row(Modifier.width(slot * 9 + gap * 8).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (editingSearch || query.isNotBlank()) {
                            Box(Modifier.weight(1f).heightIn(min = 40.dp).background(if (look.classic) Color.White else Color(0xFF0B0E11))
                                .border(3.dp, Color(0xFFF5E663)).clickable(onClick = onSearch).padding(horizontal = 12.dp),
                                contentAlignment = Alignment.CenterStart) {
                                Text(query.ifBlank { "Buscar: escribe “pico”, “madera”…" }, color = if (query.isBlank()) look.muted else look.ink,
                                    fontWeight = FontWeight.ExtraBold, style = PanelText.section, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                            }
                            PanelButton(onClearSearch, Modifier.semantics { contentDescription = "Cerrar búsqueda" }) {
                                Text("✕", color = look.ink, fontWeight = FontWeight.ExtraBold, style = PanelText.section)
                            }
                        } else {
                            Text("Inventario", Modifier.weight(1f), color = look.ink, fontFamily = PixelFont, fontSize = TypeScale.title,
                                fontWeight = FontWeight.Bold)
                            PanelButton(onSearch, Modifier.semantics { contentDescription = "Buscar objeto" }) {
                                SearchGlyph(look.ink)
                                Text("Buscar", color = look.ink, fontWeight = FontWeight.ExtraBold, style = PanelText.body)
                            }
                        }
                    }
                    for (first in live.layout.inventoryStart until live.layout.hotbarStart step 9) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (number in first until first + 9) McSlot(number, live, slot, interactive, onTap,
                                chosen = chosen == number, focused = padFocus?.number == number,
                                dim = matchingSlots != null && number !in matchingSlots)
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().panelFrame().padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Barra rápida", Modifier.width(slot * 9 + gap * 8), color = look.muted, fontFamily = PixelFont, fontSize = TypeScale.body)
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        val start = live.layout.hotbarStart
                        for (number in start until start + 9) McSlot(number, live, slot, interactive, onTap,
                            chosen = chosen == number, inHand = number == start + live.selectedSlot,
                            focused = padFocus?.number == number, dim = matchingSlots != null && number !in matchingSlots)
                    }
                }
                if (editingSearch) keyboard(Modifier.fillMaxWidth().weight(1f))
                else ItemActions(live, chosen, interactive, onCommand, Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

@Composable
private fun SearchGlyph(color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
        val w = 3.5.dp.toPx()
        drawRect(color, topLeft = androidx.compose.ui.geometry.Offset(3.dp.toPx(), 3.dp.toPx()),
            size = androidx.compose.ui.geometry.Size(12.dp.toPx(), 12.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(w))
        drawLine(color, androidx.compose.ui.geometry.Offset(15.dp.toPx(), 15.dp.toPx()),
            androidx.compose.ui.geometry.Offset(22.dp.toPx(), 22.dp.toPx()), strokeWidth = 4.dp.toPx())
    }
}

@Composable
private fun CraftShortcut(live: PanelInventory, modifier: Modifier, onOpen: () -> Unit) {
    val look = LocalPanelLook.current
    val side = live.layout.craftSize
    Column(modifier.panelCard().clickable(role = Role.Button, onClick = onOpen).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        Text("Crafteo", color = look.ink, fontFamily = PixelFont, fontSize = TypeScale.section, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(side) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(side) { column ->
                            val item = live.slots.getOrNull(1 + row * side + column)
                            McIcon(item?.takeIf { it.count > 0 }?.id.orEmpty(), if (side == 3) 22.dp else 30.dp)
                        }
                    }
                }
            }
            Text("→", color = look.ink, fontWeight = FontWeight.ExtraBold, fontSize = TypeScale.section)
            val result = live.slots.getOrNull(0)?.takeIf { it.count > 0 }
            McIcon(result?.id.orEmpty(), 38.dp, count = result?.count ?: 0)
        }
        Text("Abrir crafteo y recetas →", color = look.muted, fontWeight = FontWeight.ExtraBold,
            style = PanelText.detail, maxLines = 2)
    }
}

/** What you can do with the chosen item, in plain words, each with its controller button. */
@Composable
private fun ItemActions(
    live: PanelInventory,
    chosen: Int?,
    interactive: Boolean,
    onCommand: (PanelCommand, Int) -> Unit,
    modifier: Modifier
) {
    val look = LocalPanelLook.current
    val held = live.held.takeIf { it.count > 0 }
    val item = chosen?.let { live.slots.getOrNull(it) }?.takeIf { it.count > 0 }
    Column(modifier.panelFrame().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            held != null -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    McIcon(held.id, 48.dp, count = held.count)
                    Column(Modifier.weight(1f)) {
                        Text("Llevas ${held.name}", color = look.ink, fontWeight = FontWeight.ExtraBold,
                            style = PanelText.section, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("Toca la casilla donde lo quieres dejar.", color = look.muted, fontWeight = FontWeight.Bold,
                            style = PanelText.body)
                    }
                }
            }
            item != null && chosen != null -> {
                val start = live.layout.hotbarStart
                val inHotbar = chosen in start until start + 9
                val worn = chosen in 5..8 || chosen == 45
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    McIcon(item.id, 48.dp)
                    Column(Modifier.weight(1f)) {
                        Text(item.name, color = look.ink, fontFamily = PixelFont, fontSize = TypeScale.section, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Tienes ${item.count} · " + when {
                            worn -> "lo llevas puesto"
                            inHotbar -> "en la barra rápida"
                            else -> "en la mochila"
                        }, color = look.muted, fontWeight = FontWeight.ExtraBold, style = PanelText.body)
                    }
                }
                val actions = listOf(
                    Triple("A", "Tomar", PanelCommand.PICK),
                    Triple("X", when {
                        worn -> "Quitar"
                        inHotbar -> "A la mochila"
                        else -> "A la barra"
                    }, PanelCommand.QUICK_MOVE),
                    Triple("Y", if (item.count > 1) "Mitad (${(item.count + 1) / 2})" else "La mitad", PanelCommand.SPLIT),
                    Triple("L2", "Tirar 1", PanelCommand.THROW)
                )
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((key, label, command) in actions) {
                        PanelButton({ onCommand(command, chosen) }, Modifier.weight(1f),
                            enabled = interactive && (command != PanelCommand.SPLIT || item.count > 1),
                            face = when (command) {
                                PanelCommand.PICK -> Color(0xFF7BC74D)
                                PanelCommand.QUICK_MOVE -> Color(0xFF4FB3D9)
                                PanelCommand.SPLIT -> Color(0xFFF5E663)
                                else -> null
                            }) {
                            PadKey(key)
                            Text(label, color = if (command == PanelCommand.THROW) look.ink else Color(0xFF0B0E11),
                                fontWeight = FontWeight.ExtraBold, style = PanelText.body, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Toca un objeto o elígelo con A para ver qué puedes hacer con él.", color = look.muted,
                    fontWeight = FontWeight.ExtraBold, style = PanelText.body,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

/** The character with its armour down one side and the off hand under it. Tap the figure to change your look. */
@Composable
private fun CharacterCorner(
    live: PanelInventory,
    bridge: DualScreenBridge,
    interactive: Boolean,
    padFocus: PanelPadSlot?,
    onTap: (Int) -> Unit,
    onCustomize: () -> Unit,
    modifier: Modifier
) {
    val panel = LocalPanelLook.current
    val look = rememberCharacterLook()
    Column(modifier.panelFrame().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Personaje", color = panel.ink, fontFamily = PixelFont, fontSize = TypeScale.section, fontWeight = FontWeight.Bold, maxLines = 1)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val small = minOf((maxHeight - 4.dp * 4) / 5, maxWidth * .32f, 64.dp).coerceAtLeast(26.dp)
            val figureHeight = (maxHeight - 34.dp).coerceIn(70.dp, 220.dp)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (live.layout == PanelLayout.PERSONAL) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(5, 6, 7, 8, 45).forEach { number ->
                            McSlot(number, live, small, interactive, onTap, focused = padFocus?.number == number,
                                placeholder = when (number) { 5 -> "Casco"; 6 -> "Pechera"; 7 -> "Pantalones"; 8 -> "Botas"; else -> "Segunda mano" })
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight().panelCard()
                    .clickable(enabled = !bridge.portable, onClickLabel = "Cambiar el aspecto de tu personaje", onClick = onCustomize),
                    contentAlignment = Alignment.Center) {
                    CharacterFigure(look, bridge, back = false, height = figureHeight)
                    Text(if (bridge.portable) "Equipo" else "Aspecto", Modifier.align(Alignment.BottomCenter).padding(4.dp), color = panel.muted,
                        fontWeight = FontWeight.ExtraBold, style = PanelText.detail)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Crafting

private enum class RecipeShelf(val label: String, val glyph: Glyph) {
    ALL("Todo", Glyph.ALL), TOOLS("Herram.", Glyph.TOOL), BLOCKS("Bloques", Glyph.BLOCK), FOOD("Comida", Glyph.FOOD), FURNACE("Horno", Glyph.FLAME)
}

private val toolWords = listOf("pickaxe", "_axe", "shovel", "_hoe", "sword", "bow", "shield", "helmet", "chestplate", "leggings",
    "boots", "fishing_rod", "shears", "flint_and_steel", "compass", "clock", "bucket", "arrow", "spyglass", "brush", "lead",
    "saddle", "mace", "trident", "carrot_on_a_stick", "map")
private val foodWords = listOf("bread", "cake", "cookie", "pie", "stew", "soup", "golden_apple", "golden_carrot", "honey_bottle",
    "sugar", "dried_kelp", "glistering", "suspicious")

private fun shelfOf(recipe: PanelRecipe): RecipeShelf {
    if (recipe.state == PanelRecipeState.COOKING) return RecipeShelf.FURNACE
    val path = recipe.resultId.substringAfter(':')
    return when {
        toolWords.any { path.contains(it) } -> RecipeShelf.TOOLS
        foodWords.any { path.contains(it) } -> RecipeShelf.FOOD
        else -> RecipeShelf.BLOCKS
    }
}

private data class PendingCraft(val resultId: String, val until: Long)

/**
 * Crafting on its own page: recipes on the left by shelf, the real grid on the right with the
 * result, what is missing, and two buttons: craft one or craft everything the inventory allows.
 */
@Composable
internal fun CraftPage(
    bridge: DualScreenBridge,
    live: PanelInventory,
    interactive: Boolean,
    controllerActive: Boolean,
    padFocus: PanelPadSlot?,
    onTap: (Int) -> Unit,
    onPadInput: (((PanelPadAction) -> Unit)?) -> Unit,
    modifier: Modifier = Modifier
) {
    val look = LocalPanelLook.current
    val recipesHere = live.recipeBookAvailable
    var manual by remember(live.layout) { mutableStateOf(!recipesHere) }
    val showRecipes = recipesHere && !manual
    var book by remember(live.generation) { mutableStateOf<PanelRecipeBook?>(null) }
    if (showRecipes) {
        DisposableEffect(bridge, live.generation) {
            bridge.viewRecipes(live.generation)
            onDispose { bridge.viewRecipes(null) }
        }
        LaunchedEffect(bridge, live.generation) {
            while (true) {
                val previous = book
                book = withContext(Dispatchers.IO) { bridge.readRecipeBook(live.generation, previous) }
                delay(250)
            }
        }
    }
    var shelf by remember { mutableStateOf(RecipeShelf.ALL) }
    var onlyReady by remember { mutableStateOf(false) }
    var selectedId by remember(live.generation, shelf, onlyReady) { mutableStateOf<Int?>(null) }
    var selectedIndex by remember(live.generation, shelf, onlyReady) { mutableIntStateOf(0) }
    var focusIndex by remember(live.generation, shelf, onlyReady) { mutableIntStateOf(0) }
    val snapshot = book
    val results = remember(snapshot?.recipes, shelf, onlyReady, selectedId, selectedIndex) {
        val matches = snapshot?.recipes.orEmpty().filter {
            (shelf == RecipeShelf.ALL || shelfOf(it) == shelf) && (!onlyReady || it.state == PanelRecipeState.READY)
        }
        prioritizeCraftable(matches, selectedId, selectedIndex)
    }
    val selected = results.firstOrNull { it.id == selectedId }
    var pending by remember(live.generation) { mutableStateOf<PendingCraft?>(null) }
    val busy = pending != null

    fun inspect(recipe: PanelRecipe) {
        selectedIndex = results.indexOfFirst { it.id == recipe.id }.coerceAtLeast(0)
        selectedId = recipe.id
        bridge.send(live, PanelCommand.INSPECT_RECIPE, recipe.id)
    }
    fun craft(all: Boolean) {
        val recipe = selected ?: return
        if (recipe.state != PanelRecipeState.READY || live.held.count > 0 || !interactive || busy) return
        if (bridge.send(live, if (all) PanelCommand.PLACE_ALL else PanelCommand.PLACE_RECIPE, recipe.id)) {
            pending = PendingCraft(recipe.resultId, SystemClock.elapsedRealtime() + 2500L)
        }
    }
    // Once Minecraft fills the grid, the result goes straight into the inventory, like shift-clicking it.
    LaunchedEffect(live, pending) {
        val wait = pending ?: return@LaunchedEffect
        val result = live.slots.getOrNull(0)
        if (result != null && result.count > 0 && (wait.resultId.isBlank() || result.id == wait.resultId)) {
            bridge.send(live, PanelCommand.QUICK_MOVE, 0)
            pending = null
        } else {
            delay((wait.until - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            pending = null
        }
    }

    var columns by remember { mutableIntStateOf(5) }
    val gridState = rememberLazyGridState()
    val padAction by rememberUpdatedState<(PanelPadAction) -> Unit>({ action ->
        val focused = results.getOrNull(focusIndex.coerceIn(0, (results.size - 1).coerceAtLeast(0)))
        when (action) {
            PanelPadAction.LEFT -> focusIndex = (focusIndex - 1).coerceAtLeast(0)
            PanelPadAction.RIGHT -> focusIndex = (focusIndex + 1).coerceAtMost((results.size - 1).coerceAtLeast(0))
            PanelPadAction.UP -> focusIndex = (focusIndex - columns).coerceAtLeast(0)
            PanelPadAction.DOWN -> focusIndex = (focusIndex + columns).coerceAtMost((results.size - 1).coerceAtLeast(0))
            PanelPadAction.PICK -> if (focused != null) { if (focused.id == selectedId) craft(false) else inspect(focused) }
            PanelPadAction.SPLIT -> craft(true)
            PanelPadAction.TRANSFER -> shelf = RecipeShelf.entries[(shelf.ordinal + 1) % RecipeShelf.entries.size]
            else -> Unit
        }
        Unit
    })
    val register by rememberUpdatedState(onPadInput)
    DisposableEffect(showRecipes) {
        register(if (showRecipes) { action: PanelPadAction -> padAction(action) } else null)
        onDispose { register(null) }
    }
    LaunchedEffect(results.size, selectedId, selected) {
        focusIndex = focusIndex.coerceIn(0, results.lastIndex.coerceAtLeast(0))
        if (selected == null) selectedId = null
    }
    LaunchedEffect(shelf, onlyReady) { gridState.scrollToItem(0) }
    LaunchedEffect(controllerActive, focusIndex, showRecipes, results.size) {
        if (controllerActive && showRecipes && results.isNotEmpty()) gridState.animateScrollToItem(focusIndex.coerceIn(0, results.lastIndex))
    }

    // Shelves down the side, the recipes in the middle, and the chosen recipe with its grid on the right.
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showRecipes) {
            Column(Modifier.width(76.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RecipeShelf.entries.forEach { entry ->
                    val on = shelf == entry
                    Column(Modifier.fillMaxWidth().heightIn(min = 58.dp)
                        .background(if (on) Color(0xFFF5E663) else Color(0xFF1E252C), RoundedCornerShape(8.dp))
                        .border(2.dp, if (on) Color(0xFFC9B93A) else Color(0xFF2C343A), RoundedCornerShape(8.dp))
                        .clickable(role = Role.Tab, onClickLabel = entry.label) { shelf = entry }.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
                        PixelGlyph(entry.glyph, if (on) Color(0xFF2A2508) else Color(0xFFA9B6BD), Modifier.size(24.dp))
                        Text(entry.label, color = if (on) Color(0xFF2A2508) else Color(0xFFA9B6BD), fontWeight = FontWeight.ExtraBold,
                            fontSize = TypeScale.detail, maxLines = 1)
                    }
                }
            }
        }
        Column(Modifier.weight(.52f).fillMaxHeight().panelFrame().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (showRecipes) {
                    FilterChip("Todas", !onlyReady) { onlyReady = false }
                    FilterChip("Puedo hacer", onlyReady) { onlyReady = true }
                } else {
                    Text("Tu inventario", color = look.ink, fontFamily = PixelFont, fontSize = TypeScale.section, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(1f))
                if (recipesHere) PanelButton({ manual = !manual }) {
                    Text(if (manual) "Ver recetas" else "A mano", color = look.ink, fontWeight = FontWeight.ExtraBold,
                        style = PanelText.body, maxLines = 1)
                }
            }
            if (showRecipes) {
                when {
                    snapshot == null -> Text("Leyendo las recetas de Minecraft…", color = look.muted)
                    results.isEmpty() -> Text(when {
                        snapshot.recipes.isEmpty() -> "Todavía no tienes recetas. Minecraft te las da al recoger materiales."
                        onlyReady -> "Aún no puedes hacer nada de esta categoría. Junta materiales."
                        else -> "No hay recetas en esta categoría."
                    }, color = look.muted, fontWeight = FontWeight.Bold)
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val tile = 54.dp
                    columns = ((maxWidth + GAP) / (tile + GAP)).toInt().coerceAtLeast(3)
                    LazyVerticalGrid(GridCells.Fixed(columns), state = gridState, horizontalArrangement = Arrangement.spacedBy(GAP),
                        verticalArrangement = Arrangement.spacedBy(GAP), contentPadding = PaddingValues(top = 4.dp, end = 4.dp, bottom = 4.dp)) {
                        itemsIndexed(results, key = { _, recipe -> recipe.id }) { index, recipe ->
                            RecipeTile(recipe, recipe.id == selectedId, controllerActive && index == focusIndex) {
                                focusIndex = index
                                if (recipe.id == selectedId && recipe.state == PanelRecipeState.READY) craft(false) else inspect(recipe)
                            }
                        }
                    }
                }
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val small = minOf((maxWidth - 4.dp * 8) / 9, 52.dp)
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (first in live.layout.inventoryStart until live.layout.hotbarStart step 9) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (number in first until first + 9) McSlot(number, live, small, interactive, onTap,
                                    focused = padFocus?.number == number)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            val start = live.layout.hotbarStart
                            for (number in start until start + 9) McSlot(number, live, small, interactive, onTap,
                                inHand = number == start + live.selectedSlot, focused = padFocus?.number == number)
                        }
                    }
                }
            }
        }

        Column(Modifier.weight(.48f).fillMaxHeight().panelFrame().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val side = live.layout.craftSize
            Column {
                Text(selected?.name ?: if (side == 3) "Mesa de crafteo" else "Crafteo 2×2", color = look.ink,
                    fontFamily = PixelFont, fontSize = TypeScale.section, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(selected?.let { recipeWhere(it, side) } ?: "Elige una receta o pon los materiales tú", color = look.muted,
                    fontWeight = FontWeight.ExtraBold, style = PanelText.detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cell = minOf((maxWidth * .62f - 6.dp * (side - 1)) / side, 64.dp).coerceAtLeast(32.dp)
                val pattern = snapshot?.takeIf { selected != null && it.selectedId == selected.id && it.pattern.size == 9 }?.pattern
                val gridEmpty = (1..side * side).all { (live.slots.getOrNull(it)?.count ?: 0) == 0 }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(side) { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                repeat(side) { column ->
                                    val number = 1 + row * side + column
                                    // A 2×2 grid shows the top-left corner of the recipe's 3×3 pattern.
                                    val ghost = if (gridEmpty) pattern?.getOrNull(row * 3 + column) else null
                                    McSlot(number, live, cell, interactive, onTap, focused = padFocus?.number == number, ghostId = ghost)
                                }
                            }
                        }
                    }
                    Text("→", color = look.ink, fontSize = TypeScale.title, fontWeight = FontWeight.ExtraBold)
                    McSlot(0, live, cell * 1.25f, interactive, onTap, focused = padFocus?.number == 0,
                        ghostId = selected?.resultId, placeholder = "Resultado")
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (selected != null) {
                    when (selected.state) {
                        PanelRecipeState.READY -> NeedRow(look.good, "Tienes todo lo necesario", null)
                        PanelRecipeState.MISSING -> {
                            val missing = snapshot?.takeIf { it.selectedId == selected.id }?.missing.orEmpty()
                            if (missing.isEmpty()) NeedRow(look.muted, "Comprobando…", null)
                            missing.forEach { NeedRow(look.bad, "Te faltan ${it.count}", it.name.ifBlank { "Ingrediente" }, it.id) }
                        }
                        PanelRecipeState.NEEDS_TABLE -> NeedRow(look.bad, "Necesita una mesa de crafteo", null)
                        PanelRecipeState.COOKING -> NeedRow(look.muted, "Se hace en el horno: ingrediente arriba, combustible abajo", null)
                        PanelRecipeState.MANUAL -> NeedRow(look.muted, "Colócala a mano en la cuadrícula", null)
                    }
                } else if (live.held.count > 0) {
                    NeedRow(look.muted, "Llevas ${live.held.name}: toca una casilla para dejarlo", null)
                }
            }
            val ready = selected?.state == PanelRecipeState.READY && interactive && live.held.count == 0 && !busy
            if (selected != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PanelButton({ craft(false) }, Modifier.weight(1f).heightIn(min = 50.dp), enabled = ready, face = Color(0xFF7BC74D)) {
                        PadKey("A")
                        Text("Craftear 1", color = Color(0xFF0E1A08), fontWeight = FontWeight.ExtraBold, style = PanelText.body,
                            maxLines = 1)
                    }
                    PanelButton({ craft(true) }, Modifier.weight(1f).heightIn(min = 50.dp), enabled = ready, face = Color(0xFFF5E663)) {
                        PadKey("Y")
                        Text("Todo", color = Color(0xFF2A2508), fontWeight = FontWeight.ExtraBold, style = PanelText.body,
                            maxLines = 1)
                    }
                }
            } else {
                val result = live.slots.getOrNull(0)?.takeIf { it.count > 0 }
                PanelButton({ bridge.send(live, PanelCommand.QUICK_MOVE, 0) }, Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    enabled = result != null && interactive, face = Color(0xFF7BC74D)) {
                    Text(if (result != null) "Tomar ${result.name}" else "Tomar el resultado", color = Color(0xFF0E1A08),
                        fontWeight = FontWeight.ExtraBold, style = PanelText.section, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 40.dp).background(if (on) Color(0xFFF2F5EF) else Color(0xFF2A333B), RoundedCornerShape(20.dp))
        .border(2.dp, Color(0xFF0B0E11), RoundedCornerShape(20.dp))
        .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (on) Color(0xFF0B0E11) else Color(0xFFF2F5EF), fontWeight = FontWeight.ExtraBold,
            style = PanelText.body, maxLines = 1)
    }
}

private fun recipeWhere(recipe: PanelRecipe, side: Int) = when (recipe.state) {
    PanelRecipeState.COOKING -> "Se hace en el horno"
    PanelRecipeState.NEEDS_TABLE -> "Necesita mesa de crafteo"
    else -> if (side == 3) "Mesa de crafteo" else "Crafteo 2×2"
}

@Composable
private fun RecipeTile(recipe: PanelRecipe, selected: Boolean, focused: Boolean, onClick: () -> Unit) {
    val ready = recipe.state == PanelRecipeState.READY
    Box(Modifier.aspectRatio(1f)
        .then(if (selected || focused) Modifier.border(3.dp, Color(0xFFF5E663)).padding(3.dp) else Modifier)
        .then(if (ready) Modifier.border(3.dp, Color(0xFF7BC74D)) else Modifier)
        .clickable(role = Role.Button, onClickLabel = recipe.name, onClick = onClick)
        .semantics { contentDescription = recipe.name }) {
        McIcon(recipe.resultId, 64.dp, Modifier.fillMaxSize(), count = recipe.resultCount, faded = !ready)
        if (recipe.isNew) Text("NUEVA", Modifier.align(Alignment.TopEnd).background(Color(0xFFF5E663), RoundedCornerShape(2.dp))
            .border(2.dp, Color(0xFF0B0E11), RoundedCornerShape(2.dp)).padding(horizontal = 3.dp),
            color = Color(0xFF0B0E11), fontWeight = FontWeight.ExtraBold, fontSize = TypeScale.detail)
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    val look = LocalPanelLook.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(14.dp).background(color).border(2.dp, Color(0xFF0B0E11)))
        Text(label, color = look.muted, fontWeight = FontWeight.ExtraBold, style = PanelText.detail)
    }
}

@Composable
private fun NeedRow(color: Color, text: String, name: String?, id: String = "") {
    val look = LocalPanelLook.current
    Row(Modifier.fillMaxWidth().panelCard().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (id.isNotBlank()) McIcon(id, 32.dp)
        if (name != null) Text(name, Modifier.weight(1f), color = look.ink, fontWeight = FontWeight.ExtraBold,
            style = PanelText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(text, if (name == null) Modifier.weight(1f) else Modifier, color = color, fontWeight = FontWeight.ExtraBold,
            style = PanelText.body)
    }
}

// ---------------------------------------------------------------- Containers

/** Chests, hoppers, dispensers and furnaces: the container on top, the inventory below. */
@Composable
internal fun StoragePage(
    live: PanelInventory,
    interactive: Boolean,
    padFocus: PanelPadSlot?,
    matchingSlots: Set<Int>?,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val look = LocalPanelLook.current
    BoxWithConstraints(modifier.panelFrame().padding(horizontal = 16.dp, vertical = 12.dp)) {
        val rows = (live.layout.hotbarStart - live.layout.inventoryStart) / 9 + 1 + maxOf(live.layout.chestRows, 1)
        val slot = minOf((maxWidth - GAP * 8) / 9, (maxHeight - 120.dp) / (rows + .4f), 96.dp).coerceAtLeast(34.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(GAP)) {
            Text(live.menuTitle.ifBlank { "Contenedor" }, Modifier.width(slot * 9 + GAP * 8), color = look.ink, fontFamily = PixelFont,
                fontSize = TypeScale.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val furnace = live.furnace
            if (furnace != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        McSlot(0, live, slot, interactive, onTap, focused = padFocus?.number == 0, placeholder = "Material")
                        Meter(if (furnace.burning) furnace.fuel else 0f, Color(0xFFF07D4A), slot)
                        McSlot(1, live, slot, interactive, onTap, focused = padFocus?.number == 1, placeholder = "Combustible")
                    }
                    Meter(furnace.cook, Color.White, slot * 1.4f)
                    McSlot(2, live, slot * 1.3f, interactive, onTap, focused = padFocus?.number == 2, placeholder = "Resultado")
                }
            } else {
                val columns = live.layout.containerColumns
                repeat(live.layout.chestRows) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        for (number in row * columns until (row + 1) * columns) McSlot(number, live, slot, interactive, onTap,
                            focused = padFocus?.number == number, dim = matchingSlots != null && number !in matchingSlots)
                    }
                }
            }
            Text("Tu inventario", Modifier.width(slot * 9 + GAP * 8).padding(top = 6.dp), color = look.muted, fontFamily = PixelFont, fontSize = TypeScale.body)
            for (first in live.layout.inventoryStart until live.layout.hotbarStart step 9) {
                Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    for (number in first until first + 9) McSlot(number, live, slot, interactive, onTap,
                        focused = padFocus?.number == number, dim = matchingSlots != null && number !in matchingSlots)
                }
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                val start = live.layout.hotbarStart
                for (number in start until start + 9) McSlot(number, live, slot, interactive, onTap,
                    inHand = number == start + live.selectedSlot, focused = padFocus?.number == number,
                    dim = matchingSlots != null && number !in matchingSlots)
            }
        }
    }
}

@Composable
private fun Meter(progress: Float, color: Color, length: Dp) {
    Box(Modifier.width(length).height(10.dp).background(Color(0xFF373737)).border(2.dp, Color(0xFF0B0E11))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(color))
    }
}

// ---------------------------------------------------------------- Options

internal enum class OptionGroup(val label: String, val detail: String, val glyph: Glyph, val color: Color) {
    TEXT("Apariencia", "Tamaño, letra y contraste", Glyph.TEXT, Kit.lilac),
    HUD("Pantalla de arriba", "FPS, coordenadas y logros", Glyph.SUN, Kit.sky),
    CONTROLS("Controles", "Cámara y botones táctiles", Glyph.PAD, Kit.gold),
    MAP("Mapa", "Minimapa y criaturas", Glyph.MAP, Kit.grass),
    SCREENS("Doble pantalla", "Qué se abre aquí abajo", Glyph.SCREENS, Kit.ember),
    PERFORMANCE("Rendimiento", "FPS y batería", Glyph.BOLT, Kit.wood)
}

/**
 * Ajustes: quick field of view and shaders on top, then one tile per section. A tile opens its
 * section on its own page, with a way back.
 */
@Composable
internal fun OptionsPage(
    hud: GameHudSettings,
    onHud: (GameHudSettings) -> Unit,
    group: OptionGroup?,
    onGroup: (OptionGroup?) -> Unit,
    focus: Int?,
    canTurnOff: Boolean,
    fov: Int?,
    onFov: (Int) -> Unit,
    status: String?,
    shaderCard: @Composable (Modifier) -> Unit,
    onFullOptions: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (group == null) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ajustes rápidos", Modifier.weight(1f), color = Kit.text, fontFamily = PixelFont, fontSize = TypeScale.title,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                com.biomeria.launcher.ui.components.BlockButton(onFullOptions, Modifier.heightIn(min = 44.dp),
                    com.biomeria.launcher.ui.components.BlockButtons.primary, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) {
                    Text("Ajustes completos", fontWeight = FontWeight.ExtraBold, style = PanelText.body, maxLines = 1)
                    Spacer(Modifier.width(8.dp))
                    PadKey("Select")
                }
            }
            Row(Modifier.fillMaxWidth().weight(.95f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val ring = { index: Int -> if (focus == index) Modifier.border(3.dp, Kit.gold, RoundedCornerShape(10.dp)) else Modifier }
                if (fov != null) FovCard(fov, onFov, Modifier.weight(1.3f).fillMaxHeight().then(ring(0)), compact = true)
                else Box(Modifier.weight(1.3f).fillMaxHeight().kitCard().padding(12.dp), contentAlignment = Alignment.Center) {
                    Text("Entra a un mundo para cambiar el campo de visión.", color = Kit.muted, fontWeight = FontWeight.Bold)
                }
                shaderCard(Modifier.weight(1f).fillMaxHeight().then(ring(1)))
            }
            OptionGroup.entries.chunked(3).forEachIndexed { row, entries ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    entries.forEachIndexed { column, entry ->
                        MenuTile(entry.label, entry.detail, entry.glyph, entry.color, { onGroup(entry) },
                            Modifier.weight(1f).fillMaxHeight(), focused = focus == 2 + row * 3 + column)
                    }
                }
            }
            if (status != null) Text(status, color = Kit.grass, fontWeight = FontWeight.ExtraBold, style = PanelText.body)
        }
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            com.biomeria.launcher.ui.components.BlockButton({ onGroup(null) }, Modifier.heightIn(min = 44.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) {
                Text("‹ Ajustes rápidos", fontWeight = FontWeight.ExtraBold, style = PanelText.body, maxLines = 1)
                Spacer(Modifier.width(6.dp))
                PadKey("B")
            }
            Box(Modifier.size(40.dp).background(group.color, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                PixelGlyph(group.glyph, Kit.ink, Modifier.size(26.dp))
            }
            Text(group.label, Modifier.weight(1f), color = Kit.text, fontFamily = PixelFont, fontSize = TypeScale.title, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (group) {
                OptionGroup.TEXT -> {
                    ChoiceRow("Tamaño de la interfaz", "Achica o agranda todo este panel", InterfaceSize.entries, hud.interfaceSize,
                        { it.label }) { onHud(hud.copy(interfaceSize = it)) }
                    ChoiceRow("Tamaño del texto", "Para los paneles de esta pantalla", PanelTextSize.entries, hud.textSize, { it.label }) {
                        onHud(hud.copy(textSize = it))
                    }
                    ChoiceRow("Contraste", "Alto hace el texto más fácil de leer", listOf(false, true), hud.highContrast,
                        { if (it) "Alto" else "Normal" }) { onHud(hud.copy(highContrast = it)) }
                    ChoiceRow("Estilo del inventario", "Gris como Minecraft u oscuro de Biomeria", PanelStyle.entries, hud.panelStyle,
                        { it.label }) { onHud(hud.copy(panelStyle = it)) }
                    SwitchRow("Menos animaciones", "Quita movimientos y destellos de los logros", hud.reduceMotion) {
                        onHud(hud.copy(reduceMotion = it))
                    }
                }
                OptionGroup.HUD -> {
                    ChoiceRow("Tamaño de los indicadores", "FPS, coordenadas y batería", listOf(.85f, 1f, 1.25f),
                        listOf(.85f, 1f, 1.25f).minBy { kotlin.math.abs(it - hud.widgetScale) },
                        { when (it) { .85f -> "Chico"; 1f -> "Normal"; else -> "Grande" } }) { onHud(hud.copy(widgetScale = it)) }
                    SwitchRow("Mostrar FPS", "Pequeño, arriba a la izquierda", hud.showFps) { onHud(hud.copy(showFps = it)) }
                    SwitchRow("Mostrar coordenadas", "Dónde estás en el mundo", hud.showCoordinates) { onHud(hud.copy(showCoordinates = it)) }
                    SwitchRow("Nivel de batería", "Junto a los otros indicadores", hud.showBattery) { onHud(hud.copy(showBattery = it)) }
                    ChoiceRow("Logros", "Cómo se anuncian arriba", AchievementStyle.entries, hud.achievements, { it.label }) {
                        onHud(hud.copy(achievements = it))
                    }
                    SwitchRow("Consejos de Biomeria", "Avisos con los botones de tu mando, solo la primera vez", hud.biomeriaTips) {
                        onHud(hud.copy(biomeriaTips = it))
                    }
                    SwitchRow("Consejos de abajo", "La franja con consejos en esta pantalla", hud.panelTips) {
                        onHud(hud.copy(panelTips = it))
                    }
                    ChoiceRow("Dónde salen los consejos", "Esquina de la pantalla de arriba", TipCorner.entries, hud.tipCorner,
                        { it.label }) { onHud(hud.copy(tipCorner = it)) }
                    SwitchRow("Tutorial de Minecraft", "Los avisos de teclado. Cambia al volver a entrar al mundo", hud.minecraftTutorial) {
                        onHud(hud.copy(minecraftTutorial = it))
                    }
                }
                OptionGroup.CONTROLS -> {
                    ChoiceRow("Velocidad de la cámara", "Qué tan rápido gira con el stick derecho", CameraSpeed.entries, hud.cameraSpeed,
                        { it.label }) { onHud(hud.copy(cameraSpeed = it)) }
                    SwitchRow("Controles táctiles", "Botones en pantalla para jugar sin mando", hud.showTouch) { onHud(hud.copy(showTouch = it)) }
                }
                OptionGroup.MAP -> {
                    ChoiceRow("Mapa de esta pantalla", "El de Biomeria o el mapa que llevas en la mano", PanelMapSource.entries, hud.panelMap,
                        { if (it == PanelMapSource.BIOMERIA) "Biomeria" else "Equipado" }) { onHud(hud.copy(panelMap = it)) }
                    SwitchRow("Mapa flotante", "Cuando juegas con una sola pantalla", hud.showMinimap) { onHud(hud.copy(showMinimap = it)) }
                    SwitchRow("Criaturas en el mapa", "Solo en tus mundos, nunca en servidores", hud.showEntities) { onHud(hud.copy(showEntities = it)) }
                }
                OptionGroup.SCREENS -> {
                    SwitchRow("Mesa de crafteo abajo", "Se abre en esta pantalla", hud.routeCrafting) { onHud(hud.copy(routeCrafting = it)) }
                    SwitchRow("Cofres, tolvas y dispensadores abajo", "Se abren en esta pantalla", hud.routeChests) { onHud(hud.copy(routeChests = it)) }
                    SwitchRow("Hornos abajo", "Se abren en esta pantalla", hud.routeFurnaces) { onHud(hud.copy(routeFurnaces = it)) }
                    SwitchRow("Indicador del mando", "Muestra abajo a la derecha quién usa el mando", hud.showPadChip) {
                        onHud(hud.copy(showPadChip = it))
                    }
                    SwitchRow("Indicadores en esta pantalla", "FPS y coordenadas aquí en vez de arriba", hud.widgetsBelow) {
                        onHud(hud.copy(widgetsBelow = it))
                    }
                    PanelButton({ onHud(hud.copy(dualScreen = false)) }, Modifier.fillMaxWidth(), enabled = canTurnOff,
                        face = Color(0xFF3A1F19)) {
                        Text(if (canTurnOff) "Desactivar doble pantalla" else "Guarda el objeto que llevas antes de desactivarla",
                            color = Color(0xFFFFD2C4), fontWeight = FontWeight.ExtraBold, style = PanelText.body)
                    }
                }
                OptionGroup.PERFORMANCE -> {
                    ChoiceRow("Límite de FPS", "Menos FPS gasta menos batería", javaFpsLimits, hud.fpsLimit,
                        { if (it == 0) "Del juego" else it.toString() }) { onHud(hud.copy(fpsLimit = it)) }
                    SwitchRow("Ahorro en segundo plano", "15 FPS cuando el juego no está al frente", hud.batterySaver) {
                        onHud(hud.copy(batterySaver = it))
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).background(Color(0xFF1E252C), RoundedCornerShape(5.dp))
        .clickable(role = Role.Switch, onClick = { onChange(!on) }).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        OptionText(label, detail, Modifier.weight(1f))
        KitSwitch(on)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceRow(label: String, detail: String, options: List<T>, selected: T, name: (T) -> String, onPick: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF1E252C), RoundedCornerShape(5.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OptionText(label, detail)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                val on = option == selected
                Box(Modifier.heightIn(min = 42.dp).background(if (on) Color(0xFF7BC74D) else Color(0xFF2A333B), RoundedCornerShape(3.dp))
                    .border(2.dp, Color(0xFF0B0E11), RoundedCornerShape(3.dp))
                    .clickable(role = Role.RadioButton, onClick = { onPick(option) }).padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center) {
                    Text(name(option), color = if (on) Color(0xFF0E1A08) else Color(0xFFF2F5EF), fontWeight = FontWeight.ExtraBold,
                        style = PanelText.body)
                }
            }
        }
    }
}

@Composable
private fun OptionText(label: String, detail: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = Color(0xFFF2F5EF), fontWeight = FontWeight.ExtraBold, style = PanelText.body)
        Text(detail, color = Color(0xFFB9C4CA), fontWeight = FontWeight.Bold, style = PanelText.detail)
    }
}

// ---------------------------------------------------------------- Tips

/** One piece of a tip: plain words, or a controller button drawn as a key. */
internal data class TipPart(val text: String, val key: Boolean = false)

private fun tip(vararg parts: String) = parts.map { if (it.startsWith("[") && it.endsWith("]")) TipPart(it.trim('[', ']'), true) else TipPart(it) }

internal fun panelTips(page: PanelPage): List<List<TipPart>> = when (page) {
    PanelPage.INVENTORY -> listOf(
        tip("En el juego pulsa", "[X]", "y tu inventario aparece aquí abajo. Cambia de sección con", "[LB]", "y", "[RB]"),
        tip("Elige un objeto con", "[A]", "y luego la casilla donde lo quieres dejar."),
        tip("Mantén", "[Select]", "para usar el mando en esta pantalla; vuelve al juego con", "[B]")
    )
    PanelPage.CRAFT -> listOf(
        tip("Con", "[A]", "crafteas una vez y con", "[Y]", "todo lo que te alcance. Vuelve con", "[B]"),
        tip("Las recetas en verde se pueden hacer ya. Cambia de categoría con", "[X]")
    )
    PanelPage.MAP -> listOf(
        tip("Mueve el mapa con el stick derecho.", "[X]", "acerca,", "[Y]", "aleja y", "[A]", "vuelve a ti."),
        tip("Marca tu casa con", "[R3]", "para no perderte.")
    )
    PanelPage.OPTIONS -> listOf(tip("Pulsa", "[Start]", "en el juego para pausar; los cambios de aquí se guardan solos."))
    PanelPage.STORAGE -> listOf(tip("Toca un objeto para tomarlo y otra casilla para dejarlo. Cierra con", "[B]"))
}

/** The strip at the bottom: a tip for this page, or what each button does while the controller is here. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PanelTipStrip(parts: List<TipPart>, label: String, onNext: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().background(Color(0xFF0B0E11)).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, color = Color(0xFFF5E663), fontFamily = PixelFont, fontSize = TypeScale.body)
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            parts.forEach { part ->
                if (part.key) PadKey(part.text)
                else Text(part.text, color = Color(0xFFDCE3E6), fontWeight = FontWeight.Bold,
                    style = PanelText.body)
            }
        }
        if (onNext != null) Box(Modifier.heightIn(min = 40.dp).background(Color(0xFF2A333B), RoundedCornerShape(4.dp))
            .border(2.dp, Color(0xFF0B0E11), RoundedCornerShape(4.dp)).clickable(onClick = onNext).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center) {
            Text("Otro consejo", color = Color(0xFFF2F5EF), fontWeight = FontWeight.ExtraBold, style = PanelText.detail)
        }
    }
}
