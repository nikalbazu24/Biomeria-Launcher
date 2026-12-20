package com.biomeria.launcher.ui.launch

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.biomeria.launcher.engine.java.GameHudSettings
import com.biomeria.launcher.engine.java.GamepadAction
import com.biomeria.launcher.engine.java.PanelMapSource
import com.biomeria.launcher.engine.java.PanelPage
import com.biomeria.launcher.engine.java.defaultGamepadActions
import com.biomeria.launcher.engine.java.remappableGamepadButtons
import com.biomeria.launcher.engine.java.javaFpsLimits
import com.biomeria.launcher.ui.components.BiomeriaDialog
import com.biomeria.launcher.ui.components.LauncherButton

@Composable
internal fun GameControlsDialog(
    bindings: Map<Int, GamepadAction>,
    onBindings: (Map<Int, GamepadAction>) -> Unit,
    hud: GameHudSettings,
    onHud: (GameHudSettings) -> Unit,
    onDismiss: () -> Unit,
    portable: Boolean = false
) {
    BiomeriaDialog(
        width = 680.dp,
        accent = com.biomeria.launcher.ui.theme.Biomeria.colors.engineJava,
        onDismissRequest = onDismiss,
        title = { Text("Controles y HUD") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("En menús, mueve el cursor con un stick, pulsa A para confirmar y B para volver.")
                Text("En partida, el stick izquierdo mueve al jugador y el derecho controla la cámara. Select abre el menú de Biomeria.")
                GameHudControls(hud, onHud)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Doble pantalla", Modifier.weight(1f))
                    Switch(hud.dualScreen, { onHud(hud.copy(dualScreen = it)) })
                }
                if (hud.dualScreen) {
                    Text(if (portable) "Panel experimental de Java. En Mapa puedes mover u ocultar la barra rápida. El libro de recetas y algunos contenedores dependen de la versión."
                        else "Inventario, crafteo y mapas disponibles en Java 1.21.4 con Fabric.",
                        style = MaterialTheme.typography.bodySmall)
                    PanelPreferenceControls(hud, onHud, portable)
                }
                HorizontalDivider()
                Text("Botones en partida", style = MaterialTheme.typography.titleSmall)
                remappableGamepadButtons.forEach { (code, button) ->
                    var expanded by remember(code) { mutableStateOf(false) }
                    val action = bindings[code] ?: defaultGamepadActions.getValue(code)
                    Box {
                        LauncherButton("$button · " + action.label, { expanded = true }, Modifier.fillMaxWidth())
                        DropdownMenu(expanded, { expanded = false }) {
                            GamepadAction.entries.filter { it.bindable }.forEach { option ->
                                DropdownMenuItem(text = { Text(option.label) }, onClick = {
                                    expanded = false
                                    onBindings(bindings + (code to option))
                                })
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { LauncherButton("Listo", onDismiss, primary = true) },
        dismissButton = { LauncherButton("Restablecer mando", { onBindings(emptyMap()) }) }
    )
}

@Composable
internal fun PanelPreferenceControls(settings: GameHudSettings, onChange: (GameHudSettings) -> Unit, portable: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PanelSwitch("Mesa de crafteo abajo", settings.routeCrafting) { onChange(settings.copy(routeCrafting = it)) }
        PanelSwitch("Cofres, tolvas y dispensadores abajo", settings.routeChests) { onChange(settings.copy(routeChests = it)) }
        PanelSwitch("Hornos abajo", settings.routeFurnaces) { onChange(settings.copy(routeFurnaces = it)) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Ranuras compactas", Modifier.weight(1f))
            Switch(settings.compactPanel, { onChange(settings.copy(compactPanel = it)) })
        }
        Text("Pestaña al iniciar", style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PanelPage.entries.filter { it.canStart }.forEach { page ->
                FilterChip(settings.panelHome == page, { onChange(settings.copy(panelHome = page)) },
                    label = { Text(page.label) })
            }
        }
        if (portable) return@Column
        Text("Fuente del mapa", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PanelMapSource.entries.forEach { source ->
                FilterChip(settings.panelMap == source, { onChange(settings.copy(panelMap = source)) },
                    label = { Text(source.label) })
            }
        }
    }
}

@Composable
private fun PanelSwitch(label: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(enabled, onChange)
    }
}

@Composable
internal fun GameHudControls(settings: GameHudSettings, onChange: (GameHudSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        PanelSwitch("Menús de Biomeria (pausa y opciones del juego)", settings.biomeriaMenus) {
            onChange(settings.copy(biomeriaMenus = it))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Controles táctiles", Modifier.weight(1f))
            Switch(settings.showTouch, { onChange(settings.copy(showTouch = it)) })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Contador de FPS", Modifier.weight(1f))
            Switch(settings.showFps, { onChange(settings.copy(showFps = it)) })
        }
        PanelSwitch("Mapa flotante con una sola pantalla", settings.showMinimap) {
            onChange(settings.copy(showMinimap = it))
        }
        PanelSwitch("Criaturas en el mapa (solo mundos propios)", settings.showEntities) {
            onChange(settings.copy(showEntities = it))
        }
        PanelSwitch("Coordenadas del jugador", settings.showCoordinates) { onChange(settings.copy(showCoordinates = it)) }
        Text("Logros (Fabric 1.21.4)", style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            com.biomeria.launcher.engine.java.AchievementStyle.entries.forEach { style ->
                FilterChip(settings.achievements == style, { onChange(settings.copy(achievements = style)) },
                    label = { Text(style.label) })
            }
        }
        PanelSwitch("Nivel de batería", settings.showBattery) { onChange(settings.copy(showBattery = it)) }
        PanelSwitch("Consejos de Biomeria con el mando", settings.biomeriaTips) { onChange(settings.copy(biomeriaTips = it)) }
        PanelSwitch("Consejos en la franja de abajo", settings.panelTips) { onChange(settings.copy(panelTips = it)) }
        PanelSwitch("Indicador del mando en la pantalla de abajo", settings.showPadChip) { onChange(settings.copy(showPadChip = it)) }
        Text("Tamaño de la interfaz de abajo", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            com.biomeria.launcher.engine.java.InterfaceSize.entries.forEach { size ->
                FilterChip(settings.interfaceSize == size, { onChange(settings.copy(interfaceSize = size)) }, label = { Text(size.label) })
            }
        }
        PanelSwitch("Tutorial de Minecraft (teclado, al volver a entrar)", settings.minecraftTutorial) {
            onChange(settings.copy(minecraftTutorial = it))
        }
        Text("Velocidad de la cámara", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            com.biomeria.launcher.engine.java.CameraSpeed.entries.forEach { speed ->
                FilterChip(settings.cameraSpeed == speed, { onChange(settings.copy(cameraSpeed = speed)) }, label = { Text(speed.label) })
            }
        }
        if (settings.dualScreen) {
            PanelSwitch("Indicadores en la pantalla inferior", settings.widgetsBelow) { onChange(settings.copy(widgetsBelow = it)) }
        }
        if (settings.showFps || settings.showCoordinates || settings.showBattery) {
            Text("Tamaño de indicadores", style = MaterialTheme.typography.bodySmall)
            Slider(settings.widgetScale, { onChange(settings.copy(widgetScale = it)) }, valueRange = .75f..1.5f, steps = 5)
            Text("Opacidad de indicadores", style = MaterialTheme.typography.bodySmall)
            Slider(settings.widgetOpacity, { onChange(settings.copy(widgetOpacity = it)) }, valueRange = .25f..1f, steps = 5)
        }
        Text("Límite de FPS", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            javaFpsLimits.forEach { fps ->
                FilterChip(settings.fpsLimit == fps, { onChange(settings.copy(fpsLimit = fps)) },
                    label = { Text(if (fps == 0) "Del juego" else fps.toString()) })
            }
        }
        PanelSwitch("Limitar a 15 FPS en segundo plano", settings.batterySaver) { onChange(settings.copy(batterySaver = it)) }
        Text("Opacidad de pausa · " + (settings.pauseOpacity * 100).toInt() + " %", style = MaterialTheme.typography.bodySmall)
        Slider(settings.pauseOpacity, { onChange(settings.copy(pauseOpacity = it)) }, valueRange = .15f..1f, steps = 16)
    }
}
