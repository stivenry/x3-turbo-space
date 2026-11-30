package com.x3turbospace.app.ui.lobby

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.x3turbospace.app.service.GameOverlayService
import com.x3turbospace.app.ui.theme.TurboBlack
import com.x3turbospace.app.ui.theme.TurboCyan
import com.x3turbospace.app.ui.theme.TurboRed
import com.x3turbospace.app.ui.theme.TurboSurface
import com.x3turbospace.app.ui.theme.TurboSurfaceElevated
import com.x3turbospace.app.ui.theme.TurboTextPrimary
import com.x3turbospace.app.ui.theme.TurboTextSecondary

@Composable
internal fun GameCarouselCard(
    game: GameAppItem,
    isSelected: Boolean,
    onSelect: () -> Unit
) {
    val context = LocalContext.current
    val iconBitmap = remember(game.packageName) {
        runCatching { game.loadIcon(context).toBitmap(128, 128).asImageBitmap() }.getOrNull()
    }

    val borderColor = if (isSelected) TurboRed else TurboCyan.copy(alpha = 0.2f)
    Card(
        modifier = Modifier
            .width(105.dp)
            .height(115.dp)
            .border(if (isSelected) 2.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable { onSelect() },
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) TurboSurfaceElevated else TurboSurface
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = game.appName,
                    modifier = Modifier.size(42.dp).clip(CircleShape)
                )
            } else {
                Box(
                    modifier = Modifier.size(42.dp).background(TurboRed, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = game.appName.take(1), color = TurboBlack, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = game.appName,
                color = TurboTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = if (game.isAutoDetected) "Juego" else "App",
                color = TurboTextSecondary,
                fontSize = 9.sp
            )
        }
    }
}

internal fun startOverlayService(context: Context, gamePackage: String): Boolean {
    if (!Settings.canDrawOverlays(context)) {
        Toast.makeText(context, "Concede el permiso de 'Mostrar sobre otras apps'", Toast.LENGTH_LONG).show()
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
        return false
    }
    val intent = Intent(context, GameOverlayService::class.java).apply {
        action = GameOverlayService.ACTION_APPLY_OPTIMIZATION
        putExtra(GameOverlayService.EXTRA_GAME_PKG, gamePackage)
    }
    context.startForegroundService(intent)
    return true
}

internal fun launchGameApp(context: Context, packageName: String) {
    val pm = context.packageManager
    val intent = pm.getLaunchIntentForPackage(packageName)
    if (intent != null) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } else {
        Toast.makeText(context, "No se pudo iniciar el paquete $packageName", Toast.LENGTH_SHORT).show()
    }
}