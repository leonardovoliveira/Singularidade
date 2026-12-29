package br.com.singularidade

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawer(apps: List<AppInfo>, onClose: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val visible = remember(apps, query) {
        val wanted = Commands.plain(query)
        apps.filter { Commands.plain(it.label).contains(wanted) }
    }
    val close by rememberUpdatedState(onClose)

    val settings = remember { Settings(context) }
    var folders by remember { mutableStateOf(settings.folders) }
    var openFolder by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<List<String>>(emptyList()) }
    var dragAt by remember { mutableStateOf<Offset?>(null) }
    var target by remember { mutableStateOf<String?>(null) }
    var areaHeight by remember { mutableIntStateOf(0) }
    var dragBoxCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val itemBounds = remember { mutableStateMapOf<String, Rect>() }
    val grid = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current
    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }
    var renaming by remember { mutableStateOf<String?>(null) }
    fun save(new: List<Folder>) {
        folders = new
        settings.folders = new
    }
    val byId = remember(apps) { apps.associateBy { it.component.flattenToString() } }
    val searching = query.isNotBlank()
    // pasta sem nenhum app instalado não aparece
    val shownFolders = if (searching) emptyList() else folders
        .filter { folder -> folder.apps.any { it in byId } }
        .sortedBy { Commands.plain(it.name) }
    val grouped = remember(folders) { folders.flatMap { it.apps }.toSet() }
    val loose = if (searching) visible else visible.filter { it.component.flattenToString() !in grouped }
    val launch: (AppInfo) -> Unit = { onClose(); Apps.open(context, it) }

    BackHandler(enabled = selected.isNotEmpty()) { selected = emptyList() }

    /** Chave do item da grade sob o dedo, usando os limites reais desenhados na tela. */
    fun itemAt(localPos: Offset): String? {
        val coords = dragBoxCoords?.takeIf { it.isAttached } ?: return null
        val size = coords.size
        if (localPos.x < 0f || localPos.x > size.width || localPos.y < 0f || localPos.y > size.height) {
            return null
        }
        val rootPos = coords.localToRoot(localPos)
        return itemBounds.entries.firstOrNull { (_, rect) -> rect.contains(rootPos) }?.key
    }

    fun drop(on: String) {
        if (on.startsWith("pasta:")) {
            save(Folders.addAll(folders, on.removePrefix("pasta:"), selected))
        } else {
            val name = Folders.freshName(folders)
            save(Folders.addAll(folders, name, listOf(on) + selected))
            renaming = name // já oferece o nome da pasta nova
        }
        selected = emptyList()
    }
    val dropOn by rememberUpdatedState(::drop)

    // arrastando perto das bordas, a lista rola sozinha
    val edge = with(LocalDensity.current) { 80.dp.toPx() }
    LaunchedEffect(dragAt != null) {
        while (dragAt != null) {
            val y = dragAt?.y ?: break
            val step = if (areaHeight <= 0) 0f
            else if (y < edge) -18f
            else if (y > areaHeight - edge) 18f
            else 0f
            if (step != 0f) {
                grid.scrollBy(step)
            }
            target = dragAt?.let { itemAt(it) }?.takeIf { it !in selected }
            delay(16)
        }
    }

    // Arrastar para baixo (no topo, na busca ou com a lista já no começo) volta à tela inicial.
    val distance = with(LocalDensity.current) { 72.dp.toPx() }
    val pullToClose = remember(distance) {
        object : NestedScrollConnection {
            private var pulled = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // soma o que sobra ao longo do gesto, mesmo arrastando devagar
                if (source == NestedScrollSource.UserInput) {
                    if (consumed.y != 0f || available.y < 0f) pulled = 0f
                    else pulled += available.y
                    if (pulled > distance) {
                        pulled = 0f
                        close()
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pulled = 0f
                return Velocity.Zero
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF07080C))
            .safeDrawingPadding()
            .nestedScroll(pullToClose)
    ) {
        Column(
            Modifier.pointerInput(distance) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total > distance) close() }
                ) { _, amount -> total += amount }
            }
        ) {
        Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 40.dp, height = 4.dp).background(Color.DarkGray))
        }
        OutlinedTextField(
            query, { query = it },
            placeholder = { Text("Buscar apps") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
        )
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { areaHeight = it.height }
                .onGloballyPositioned { dragBoxCoords = it }
                // segurar seleciona e arrasta; app já selecionado arrasta direto sem precisar segurar de novo
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val downKey = itemAt(down.position)
                        if (downKey != null && !downKey.startsWith("pasta:") && downKey in selected) {
                            var dragging = false
                            try {
                                while (true) {
                                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                        .firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (dragging) {
                                            change.consume()
                                            itemAt(change.position)?.takeIf { it !in selected }?.let { dropOn(it) }
                                        }
                                        break
                                    }
                                    val far = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                    if (!dragging && far) {
                                        dragging = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    if (dragging) {
                                        change.consume()
                                        dragAt = change.position
                                        target = itemAt(change.position)?.takeIf { it !in selected }
                                    }
                                }
                            } finally {
                                dragAt = null
                                target = null
                            }
                            return@awaitEachGesture
                        }

                        val moved = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                    .firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed ||
                                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                ) break
                            }
                            true
                        }
                        if (moved != null) return@awaitEachGesture // toque ou rolagem
                        val key = itemAt(down.position) ?: return@awaitEachGesture
                        if (key.startsWith("pasta:")) {
                            if (selected.isEmpty()) renaming = key.removePrefix("pasta:")
                        } else if (key !in selected) selected = selected + key
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        try {
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                    .firstOrNull { it.id == down.id } ?: break
                                change.consume() // não vira toque nem rolagem
                                if (!change.pressed) {
                                    if (dragAt != null) {
                                        itemAt(change.position)?.takeIf { it !in selected }?.let { dropOn(it) }
                                    }
                                    break
                                }
                                val far = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                if (!key.startsWith("pasta:") && (dragAt != null || far)) {
                                    dragAt = change.position
                                    target = itemAt(change.position)?.takeIf { it !in selected }
                                }
                            }
                        } finally {
                            dragAt = null
                            target = null
                        }
                    }
                }
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(84.dp),
                state = grid,
                contentPadding = PaddingValues(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(shownFolders, key = { "pasta:" + it.name }) { folder ->
                    val folderKey = "pasta:" + folder.name
                    DisposableEffect(folderKey) {
                        onDispose { itemBounds.remove(folderKey) }
                    }
                    FolderTile(
                        folder.name,
                        folder.apps.mapNotNull { byId[it] },
                        highlighted = target == folderKey,
                        modifier = Modifier.onGloballyPositioned { itemBounds[folderKey] = it.boundsInRoot() },
                        onClick = { openFolder = folder.name }
                    )
                }
                items(loose, key = { it.component.flattenToString() }) { app ->
                    val id = app.component.flattenToString()
                    DisposableEffect(id) {
                        onDispose { itemBounds.remove(id) }
                    }
                    AppTile(
                        app,
                        selected = id in selected,
                        highlighted = target == id,
                        modifier = Modifier.onGloballyPositioned { itemBounds[id] = it.boundsInRoot() }
                    ) {
                        if (selected.isEmpty()) launch(app) else toggle(id)
                    }
                }
            }
            dragAt?.let { at ->
                val half = with(LocalDensity.current) { 26.dp.roundToPx() }
                Box(Modifier.offset { IntOffset(at.x.toInt() - half, at.y.toInt() - half * 2) }) {
                    selected.mapNotNull { byId[it] }.takeLast(3).forEachIndexed { index, app ->
                        Image(app.icon, null, Modifier.padding(start = (index * 8).dp).size(52.dp))
                    }
                    Badge(Modifier.align(Alignment.TopEnd)) { Text("${selected.size}") }
                }
            }
        }

        if (selected.isNotEmpty()) {
            SelectionBar(
                count = selected.size,
                folders = folders.map { it.name }.sortedBy { Commands.plain(it) },
                inFolder = selected.any { it in grouped },
                onCreate = {
                    val name = Folders.freshName(folders)
                    save(Folders.addAll(folders, name, selected))
                    selected = emptyList()
                    renaming = name
                },
                onMove = { drop("pasta:$it") },
                onRemove = {
                    save(selected.fold(folders) { list, id -> Folders.remove(list, id) })
                    selected = emptyList()
                },
                onInfo = byId[selected.singleOrNull()]?.let { app -> { selected = emptyList(); Apps.details(context, app) } },
                onCancel = { selected = emptyList() }
            )
        }
    }

    folders.firstOrNull { it.name == openFolder }?.let { folder ->
        val inside = folder.apps.mapNotNull { byId[it] }.sortedBy { Commands.plain(it.label) }
        AlertDialog(
            onDismissRequest = { openFolder = null },
            title = { Text(folder.name) },
            text = {
                LazyVerticalGrid(GridCells.Adaptive(76.dp), Modifier.heightIn(max = 360.dp)) {
                    items(inside, key = { it.component.flattenToString() }) { app ->
                        val id = app.component.flattenToString()
                        AppTile(
                            app, id in selected, false,
                            // segurar seleciona e volta à gaveta, onde dá para mover
                            onLongClick = { selected = (selected - id) + id; openFolder = null }
                        ) {
                            if (selected.isEmpty()) { openFolder = null; launch(app) } else toggle(id)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ openFolder = null }) { Text("Fechar") } }
        )
    }

    renaming?.let { old ->
        var name by remember(old) { mutableStateOf(old) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Pasta") },
            text = { OutlinedTextField(name, { name = it.take(30) }, label = { Text("Nome") }, singleLine = true) },
            confirmButton = {
                TextButton({ save(Folders.rename(folders, old, name)); renaming = null }) { Text("Salvar") }
            },
            dismissButton = {
                // os apps voltam para a gaveta
                TextButton({ save(Folders.delete(folders, old)); renaming = null }) { Text("Desfazer pasta") }
            }
        )
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    folders: List<String>,
    inFolder: Boolean,
    onCreate: () -> Unit,
    onMove: (String) -> Unit,
    onRemove: () -> Unit,
    onInfo: (() -> Unit)?,
    onCancel: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(Color(0xFF12141C)).padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (count == 1) "1 selecionado" else "$count selecionados",
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            TextButton(onCancel) { Text("Cancelar") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onCreate) { Text("Criar pasta") }
            if (folders.isNotEmpty()) {
                Box {
                    TextButton({ menu = true }) { Text("Mover para") }
                    DropdownMenu(menu, { menu = false }) {
                        folders.forEach { name ->
                            DropdownMenuItem({ Text(name) }, onClick = { menu = false; onMove(name) })
                        }
                    }
                }
            }
            if (inFolder) TextButton(onRemove) { Text("Tirar da pasta") }
            if (onInfo != null) TextButton(onInfo) { Text("Informações") }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    app: AppInfo,
    selected: Boolean,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .background(
                when {
                    highlighted -> Color(0xFF283454)
                    selected -> Color(0xFF232741)
                    else -> Color.Transparent
                },
                shape
            )
            .then(
                if (highlighted) Modifier.border(1.5.dp, Color(0xFF00E5FF), shape)
                else Modifier
            )
            // na grade, o gesto de segurar é tratado pela área toda
            .then(
                if (onLongClick == null) Modifier.clickable(onClick = onClick)
                else Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
            )
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            Image(app.icon, contentDescription = null, modifier = Modifier.size(52.dp))
            if (selected) Badge(Modifier.align(Alignment.TopEnd)) { Text("✓") }
        }
        TileLabel(app.label)
    }
}

@Composable
private fun FolderTile(
    name: String,
    apps: List<AppInfo>,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .background(if (highlighted) Color(0xFF283454) else Color.Transparent, shape)
            .then(
                if (highlighted) Modifier.border(1.5.dp, Color(0xFF00E5FF), shape)
                else Modifier
            )
            .clickable(onClick = onClick)
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.size(52.dp).background(Color(0xFF1A1D27), RoundedCornerShape(14.dp)).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            apps.take(4).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    row.forEach { Image(it.icon, contentDescription = null, modifier = Modifier.size(19.dp)) }
                }
            }
        }
        TileLabel(name)
    }
}

@Composable
private fun TileLabel(text: String) {
    Spacer(Modifier.height(6.dp))
    Text(
        text,
        color = Color.LightGray,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center
    )
}
