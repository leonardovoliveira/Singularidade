package br.com.singularidade

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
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
    var menuApp by remember { mutableStateOf<AppInfo?>(null) }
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
        LazyVerticalGrid(
            columns = GridCells.Adaptive(84.dp),
            contentPadding = PaddingValues(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(shownFolders, key = { "pasta:" + it.name }) { folder ->
                FolderTile(
                    folder.name,
                    folder.apps.mapNotNull { byId[it] },
                    onClick = { openFolder = folder.name },
                    onLongClick = { renaming = folder.name }
                )
            }
            items(loose, key = { it.component.flattenToString() }) { app ->
                AppTile(app, onClick = { launch(app) }, onLongClick = { menuApp = app })
            }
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
                        AppTile(app, onClick = { openFolder = null; launch(app) }, onLongClick = { menuApp = app })
                    }
                }
            },
            confirmButton = { TextButton({ openFolder = null }) { Text("Fechar") } }
        )
    }

    menuApp?.let { app ->
        val id = app.component.flattenToString()
        var name by remember(id) { mutableStateOf("") }
        val current = folders.firstOrNull { id in it.apps }
        val done = { menuApp = null }
        AlertDialog(
            onDismissRequest = done,
            title = { Text(app.label) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    folders.filter { it.name != current?.name }.forEach { folder ->
                        TextButton({ save(Folders.add(folders, folder.name, id)); done() }) {
                            Text("Mover para ${folder.name}")
                        }
                    }
                    if (current != null) {
                        TextButton({ save(Folders.remove(folders, id)); done() }) { Text("Tirar de ${current.name}") }
                    }
                    OutlinedTextField(name, { name = it.take(30) }, label = { Text("Nova pasta") }, singleLine = true)
                    TextButton({ save(Folders.add(folders, name, id)); done() }, enabled = name.isNotBlank()) {
                        Text("Criar pasta")
                    }
                    TextButton({ done(); Apps.details(context, app) }) { Text("Informações do app") }
                }
            },
            confirmButton = { TextButton(done) { Text("Fechar") } }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(app: AppInfo, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(app.icon, contentDescription = null, modifier = Modifier.size(52.dp))
        TileLabel(app.label)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderTile(name: String, apps: List<AppInfo>, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(vertical = 12.dp),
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
