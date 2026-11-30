package com.x3turbospace.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x3turbospace.app.core.shizuku.ShizukuState
import com.x3turbospace.app.core.telemetry.HardwareTelemetry
import com.x3turbospace.app.ui.theme.TurboAmber
import com.x3turbospace.app.ui.theme.TurboCyan
import com.x3turbospace.app.ui.theme.TurboGreen
import com.x3turbospace.app.ui.theme.TurboRed
import com.x3turbospace.app.ui.theme.TurboSurfaceElevated
import com.x3turbospace.app.ui.theme.TurboTextPrimary
import com.x3turbospace.app.ui.theme.TurboTextSecondary

@Composable
fun ShizukuStatusCard(
    shizukuState: ShizukuState,
    onRequestPermission: () -> Unit
) {
    val borderColor = when {
        shizukuState.isReady -> TurboGreen
        shizukuState.serverUid >= 0 -> TurboAmber
        else -> TurboRed
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor.copy(alpha = 0.6f), RoundedCornerShape(14.dp)),
        colors = CardDefaults.cardColors(containerColor = TurboSurfaceElevated),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (shizukuState.isReady) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = borderColor
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ESTADO DE SHIZUKU (UID 2000)",
                    color = TurboTextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = shizukuState.privilegeLabel,
                    color = TurboTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (!shizukuState.isReady) {
                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColors(containerColor = TurboRed),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(text = "Conectar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun TelemetryHeaderCard(telemetry: HardwareTelemetry) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, TurboCyan.copy(alpha = 0.3f), RoundedCornerShape(14.dp)),
        colors = CardDefaults.cardColors(containerColor = TurboSurfaceElevated),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "TELEMETRÍA POCO X3 NFC (surya / SD732G)",
                color = TurboCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryMetricItem("PANTALLA", "${telemetry.currentRefreshRate} Hz", TurboCyan)
                TelemetryMetricItem("KRYO 470", "${if (telemetry.cpuTempEstimated) "~" else ""}${telemetry.cpuTempC}°C", TurboAmber)
                TelemetryMetricItem("BATERÍA", "${telemetry.batteryTempC}°C", TurboRed)
                TelemetryMetricItem("PING", if (telemetry.pingMs > 0) "${telemetry.pingMs} ms" else "--", TurboGreen)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "RAM Ocupada: ${telemetry.usedRamMb} MB / ${telemetry.totalRamMb} MB (${telemetry.ramUsagePercent}%) | FpsSource: ${telemetry.fpsSource}",
                color = TurboTextSecondary,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun TelemetryMetricItem(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(text = label, color = TurboTextSecondary, fontSize = 9.sp)
    }
}
