package br.com.singularidade

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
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
            items(visible, key = { it.component.flattenToString() }) { app ->
                Column(
                    Modifier
                        .combinedClickable(
                            onClick = { onClose(); Apps.open(context, app) },
                            onLongClick = { Apps.details(context, app) }
                        )
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(app.icon, contentDescription = null, modifier = Modifier.size(52.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        app.label,
                        color = Color.LightGray,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
