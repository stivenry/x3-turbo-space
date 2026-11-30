package com.x3turbospace.app.core.shizuku

import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    CONNECTED
}

data class ShizukuState(
    val status: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val serverUid: Int = -1,
    val apiVersion: Int = -1,
    val isPreV11: Boolean = false
) {
    val isReady: Boolean get() = status == ShizukuStatus.CONNECTED
    val privilegeLabel: String
        get() = when {
            status != ShizukuStatus.CONNECTED -> "Sin Shizuku (Modo API Estándar)"
            serverUid == 0 -> "Root vía Sui (UID 0)"
            serverUid == 2000 -> "ADB Shell (UID 2000)"
            else -> "Shizuku Activo (UID $serverUid)"
        }
}

object ShizukuStateManager {

    private const val REQUEST_CODE_SHIZUKU = 7320

    private val _state = MutableStateFlow(ShizukuState())
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    @Volatile
    private var initialized = false

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _state.value = ShizukuState(status = ShizukuStatus.NOT_RUNNING)
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                refreshState(explicitGrant = grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }

    fun init() {
        if (initialized) return
        initialized = true
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        refreshState()
    }

    fun refreshState(explicitGrant: Boolean? = null) {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            _state.value = ShizukuState(status = ShizukuStatus.NOT_RUNNING)
            return
        }

        val preV11 = runCatching { Shizuku.isPreV11() }.getOrDefault(false)
        val granted = explicitGrant ?: runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (!granted) {
            _state.value = ShizukuState(
                status = ShizukuStatus.PERMISSION_REQUIRED,
                isPreV11 = preV11
            )
            return
        }

        val uid = runCatching { Shizuku.getUid() }.getOrDefault(-1)
        val version = runCatching { Shizuku.getVersion() }.getOrDefault(-1)

        _state.value = ShizukuState(
            status = ShizukuStatus.CONNECTED,
            serverUid = uid,
            apiVersion = version,
            isPreV11 = preV11
        )
    }

    fun requestPermission() {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            refreshState()
            return
        }
        val alreadyGranted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (alreadyGranted) {
            refreshState(explicitGrant = true)
            return
        }
        runCatching {
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
        }
    }
}
