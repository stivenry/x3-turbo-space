package com.x3turbospace.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.x3turbospace.app.core.game.GameDetector
import com.x3turbospace.app.core.optimizer.DeviceOptimizer
import com.x3turbospace.app.core.shizuku.ShizukuShellExecutor
import com.x3turbospace.app.core.shizuku.ShizukuStateManager
import com.x3turbospace.app.core.telemetry.TelemetryRepository
import com.x3turbospace.app.ui.lobby.LobbyScreen
import com.x3turbospace.app.ui.theme.TurboBlack
import com.x3turbospace.app.ui.theme.X3TurboSpaceTheme

class MainActivity : ComponentActivity() {

    private lateinit var shellExecutor: ShizukuShellExecutor
    private lateinit var optimizer: DeviceOptimizer
    private lateinit var telemetryRepository: TelemetryRepository
    private lateinit var gameDetector: GameDetector

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shellExecutor = ShizukuShellExecutor(this)
        optimizer = DeviceOptimizer(this, shellExecutor)
        telemetryRepository = TelemetryRepository(this, shellExecutor)
        gameDetector = GameDetector(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            X3TurboSpaceTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = TurboBlack
                ) {
                    LobbyScreen(
                        shellExecutor = shellExecutor,
                        optimizer = optimizer,
                        telemetryRepository = telemetryRepository,
                        gameDetector = gameDetector
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuStateManager.refreshState()
    }

    override fun onDestroy() {
        super.onDestroy()
        shellExecutor.release()
    }
}
