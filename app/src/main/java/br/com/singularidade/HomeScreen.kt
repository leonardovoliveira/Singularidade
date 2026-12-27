package br.com.singularidade

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(vm: AssistantViewModel, onOrbTap: () -> Unit) {
    var showSettings by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            time = LocalTime.now()
            delay(1_000)
        }
    }
    val threshold = with(LocalDensity.current) { 80.dp.toPx() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total < -threshold) vm.drawerOpen = true }
                ) { _, amount -> total += amount }
            }
            .safeDrawingPadding()
    ) {
        // Funciona na tela externa e na interna (quase quadrada) do Fold.
        val orb = minOf(maxWidth * 0.9f, maxHeight * 0.55f, 460.dp)

        Text(
            time.format(DateTimeFormatter.ofPattern("HH:mm")),
            color = Color.White,
            fontSize = 48.sp,
            fontWeight = FontWeight.Thin,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp)
        )

        Singularity(
            vm.mode,
            vm.level,
            Modifier
                .align(Alignment.Center)
                .size(orb)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Falar com o assistente",
                    onClick = onOrbTap,
                    onLongClick = {
                        vm.openSettings()
                        showSettings = true
                    }
                )
        )

        Column(
            Modifier.align(Alignment.BottomCenter).padding(horizontal = 32.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (vm.captions) {
                Text(vm.heard, color = Color.Gray, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2)
                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        vm.mode != Mode.LISTENING || vm.reply.isNotEmpty() -> vm.reply
                        vm.micReady -> "Pode falar…"
                        else -> "Um instante…"
                    },
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Light,
                    textAlign = TextAlign.Center,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (vm.session) {
                Spacer(Modifier.height(12.dp))
                Text("● Escuta ativa · diga \"parar\"", color = Color(0xFF00E5FF), fontSize = 12.sp)
            }
            Spacer(Modifier.height(20.dp))
            Box(Modifier.size(width = 40.dp, height = 3.dp).background(Color.DarkGray))
        }
    }

    vm.choices?.let { choices ->
        AlertDialog(
            onDismissRequest = vm::dismissChoices,
            title = { Text(choices.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    choices.items.forEach { item ->
                        TextButton(onClick = { vm.choose(item) }, modifier = Modifier.fillMaxWidth()) {
                            Text(item.label, textAlign = TextAlign.Center)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = vm::dismissChoices) { Text("Cancelar") } }
        )
    }

    if (showSettings) SettingsDialog(vm) {
        showSettings = false
        vm.closeSettings()
    }
}

@Composable
private fun SettingsDialog(vm: AssistantViewModel, onClose: () -> Unit) {
    val settings = vm.settings
    var captions by remember { mutableStateOf(settings.captions) }
    var ai by remember { mutableStateOf(settings.useAi) }
    var wake by remember { mutableStateOf(settings.wakeEnabled) }
    var url by remember { mutableStateOf(settings.url) }
    var url2 by remember { mutableStateOf(settings.url2) }
    var continuous by remember { mutableStateOf(settings.continuous) }
    var token by remember { mutableStateOf(settings.token) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Configurações (0.6)") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(url, { url = it }, label = { Text("URL (http://192.168.x.x:8123)") }, singleLine = true)
                OutlinedTextField(url2, { url2 = it }, label = { Text("URL alternativa (opcional)") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    token, { token = it },
                    label = { Text("Token de longa duração") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                TextButton(onClick = {
                    settings.url = url
                    settings.url2 = url2
                    settings.token = token
                    vm.testConnection()
                }) { Text("Testar conexão") }
                if (vm.diagnosis.isNotEmpty()) Text(vm.diagnosis, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Escuta contínua", Modifier.weight(1f))
                    Switch(continuous, { continuous = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ouvir \"Sexta-feira\"", Modifier.weight(1f))
                    Switch(wake, { wake = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Usar a IA do Home Assistant", Modifier.weight(1f))
                    Switch(ai, { ai = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mostrar legendas", Modifier.weight(1f))
                    Switch(captions, { captions = it })
                }
                TextButton(onClick = vm::nextVoice) { Text("Trocar e testar a voz") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                settings.url = url
                settings.url2 = url2
                settings.continuous = continuous
                settings.token = token
                settings.wakeEnabled = wake
                settings.useAi = ai
                settings.captions = captions
                onClose()
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } }
    )
}
