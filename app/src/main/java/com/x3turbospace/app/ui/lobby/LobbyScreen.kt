package com.x3turbospace.app.ui.lobby

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.x3turbospace.app.core.game.GameAppItem
import com.x3turbospace.app.core.game.GameDetector
import com.x3turbospace.app.core.optimizer.*
import com.x3turbospace.app.core.shizuku.ShizukuShellExecutor
import com.x3turbospace.app.core.shizuku.ShizukuStateManager
import com.x3turbospace.app.core.telemetry.TelemetryRepository
import com.x3turbospace.app.service.GameOverlayService
import com.x3turbospace.app.ui.components.ShizukuStatusCard
import com.x3turbospace.app.ui.components.TelemetryHeaderCard
import com.x3turbospace.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LobbyScreen(
    shellExecutor: ShizukuShellExecutor,
    optimizer: DeviceOptimizer,
    telemetryRepository: TelemetryRepository,
    gameDetector: GameDetector
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shizukuState by ShizukuStateManager.state.collectAsState()

    var gamesList by remember { mutableStateOf<List<GameAppItem>>(emptyList()) }
    var selectedGame by remember { mutableStateOf<GameAppItem?>(null) }
    var selectedProfile by remember { mutableStateOf(PerformanceProfile.DIABLO) }
    var selectedHz by remember { mutableStateOf(RefreshRateOption.HZ_120) }

    var telemetry by remember { mutableStateOf(com.x3turbospace.app.core.telemetry.HardwareTelemetry()) }
    var actionReports by remember { mutableStateOf<List<OptimizationActionReport>>(emptyList()) }

    var showPicker by remember { mutableStateOf(false) }
    var pickerApps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    fun reloadGames() {
        scope.launch {
            gamesList = gameDetector.getInstalledGamesList()
            if (selectedGame == null || gamesList.none { it.packageName == selectedGame?.packageName }) {
                selectedGame = gamesList.firstOrNull()
            }
        }
    }

    LaunchedEffect(Unit) { reloadGames() }

    // La telemetría solo corre mientras la pantalla está visible (antes seguía midiendo en
    // segundo plano mientras jugabas, duplicando la carga del servicio flotante).
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                telemetry = telemetryRepository.sampleTelemetry(selectedGame?.packageName)
                delay(1200L)
            }
        }
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = { TextButton(onClick = { showPicker = false }) { Text("Cerrar") } },
            title = { Text("Añadir juego") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    items(pickerApps) { (pkg, label) ->
                        Text(
                            text = label,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    gameDetector.addManualGame(pkg)
                                    showPicker = false
                                    reloadGames()
                                }
                                .padding(vertical = 10.dp)
                        )
                    }
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TurboBlack)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(text = "X3 TURBO SPACE", color = TurboRed, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(text = "POCO X3 NFC (surya) • SD732G", color = TurboTextSecondary, fontSize = 11.sp)
            }
            IconButton(onClick = { reloadGames() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refrescar", tint = TurboCyan)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        ShizukuStatusCard(
            shizukuState = shizukuState,
            onRequestPermission = { ShizukuStateManager.requestPermission() }
        )

        Spacer(modifier = Modifier.height(12.dp))
        TelemetryHeaderCard(telemetry = telemetry)

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MIS JUEGOS (${gamesList.size})",
                color = TurboTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = {
                scope.launch {
                    pickerApps = gameDetector.getAllInstalledAppsForPicker()
                    showPicker = true
                }
            }) {
                Icon(Icons.Default.Add, contentDescription = "Añadir juego", tint = TurboCyan)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (gamesList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .background(TurboSurface, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("No se detectaron juegos. Toca + para añadir uno.", color = TurboTextSecondary, fontSize = 12.sp)
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(gamesList) { game ->
                    val isSelected = selectedGame?.packageName == game.packageName
                    GameCarouselCard(
                        game = game,
                        isSelected = isSelected,
                        onSelect = { selectedGame = game }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        selectedGame?.let { game ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, TurboRed.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                colors = CardDefaults.cardColors(containerColor = TurboSurfaceElevated),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "CONFIGURACIÓN: ${game.appName}",
                        color = TurboRed,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PerformanceProfile.entries.forEach { profile ->
                            val sel = selectedProfile == profile
                            Button(
                                onClick = {
                                    selectedProfile = profile
                                    selectedHz = when (profile) {
                                        PerformanceProfile.ECO -> RefreshRateOption.HZ_60
                                        PerformanceProfile.BALANCED -> RefreshRateOption.HZ_90
                                        PerformanceProfile.DIABLO -> RefreshRateOption.HZ_120
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (sel) TurboRed else TurboSurface
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = profile.shortLabel,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) TurboBlack else TurboTextPrimary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Pantalla: ${selectedHz.label}",
                        color = TurboTextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = {
                            scope.launch {
                                actionReports = optimizer.applyGameOptimization(
                                    gamePackage = game.packageName,
                                    profile = selectedProfile,
                                    refreshRate = selectedHz
                                )
                                if (startOverlayService(context, game.packageName)) {
                                    launchGameApp(context, game.packageName)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TurboRed),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = TurboBlack)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "OPTIMIZAR Y LANZAR JUEGO",
                            color = TurboBlack,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                actionReports = optimizer.restoreSystemState()
                                context.stopService(Intent(context, GameOverlayService::class.java))
                                Toast.makeText(context, "Ajustes originales restaurados", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(40.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "RESTAURAR AJUSTES ORIGINALES",
                            color = TurboCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (actionReports.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        actionReports.forEach { r ->
                            Text(
                                text = "${if (r.applied) "✔" else "✖"} ${r.actionName}: ${r.detail}",
                                color = if (r.applied) TurboGreen else TurboAmber,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
