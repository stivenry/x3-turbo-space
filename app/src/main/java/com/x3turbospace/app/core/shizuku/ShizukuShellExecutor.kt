package com.x3turbospace.app.core.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import com.x3turbospace.app.BuildConfig
import com.x3turbospace.app.IShellUserService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val executedWithShizuku: Boolean
) {
    val isSuccess: Boolean get() = executedWithShizuku && exitCode == 0
}

class ShizukuShellExecutor(context: Context) {

    private val appContext = context.applicationContext
    private val bindMutex = Mutex()

    @Volatile
    private var shellService: IShellUserService? = null

    @Volatile
    private var pendingConnection: CompletableDeferred<IShellUserService?>? = null

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, ShellUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val stub = service?.let { IShellUserService.Stub.asInterface(it) }
            shellService = stub
            pendingConnection?.complete(stub)
            pendingConnection = null
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shellService = null
            pendingConnection?.complete(null)
            pendingConnection = null
        }
    }

    fun isShizukuReady(): Boolean {
        ShizukuStateManager.refreshState()
        return ShizukuStateManager.state.value.isReady
    }

    private suspend fun ensureService(): IShellUserService? {
        if (!isShizukuReady()) return null

        val current = shellService
        if (current != null && current.asBinder().pingBinder()) {
            return current
        }

        return bindMutex.withLock {
            val recheck = shellService
            if (recheck != null && recheck.asBinder().pingBinder()) {
                return@withLock recheck
            }

            val deferred = CompletableDeferred<IShellUserService?>()
            pendingConnection = deferred

            withContext(Dispatchers.Main) {
                runCatching {
                    Shizuku.bindUserService(userServiceArgs, serviceConnection)
                }.onFailure {
                    pendingConnection = null
                    deferred.complete(null)
                }
            }

            withTimeoutOrNull(3000L) {
                deferred.await()
            }
        }
    }

    suspend fun execute(command: String): ShellResult = withContext(Dispatchers.IO) {
        val service = ensureService()
        if (service == null) {
            return@withContext ShellResult(
                exitCode = -1,
                stdout = "",
                stderr = "Shizuku no está conectado o sin permiso",
                executedWithShizuku = false
            )
        }

        runCatching {
            val bundle = service.execShell(command)
            ShellResult(
                exitCode = bundle.getInt(ShellUserService.KEY_EXIT_CODE, -1),
                stdout = bundle.getString(ShellUserService.KEY_STDOUT).orEmpty(),
                stderr = bundle.getString(ShellUserService.KEY_STDERR).orEmpty(),
                executedWithShizuku = true
            )
        }.getOrElse { error ->
            shellService = null
            ShellResult(
                exitCode = -2,
                stdout = "",
                stderr = error.message ?: "Error IPC con UserService",
                executedWithShizuku = false
            )
        }
    }

    suspend fun readThermalZones(): String = withContext(Dispatchers.IO) {
        val service = ensureService() ?: return@withContext ""
        runCatching { service.readThermalZones() }.getOrElse {
            shellService = null
            ""
        }
    }

    suspend fun readSurfaceFlingerLatency(layerHint: String): String = withContext(Dispatchers.IO) {
        val service = ensureService() ?: return@withContext ""
        runCatching { service.readSurfaceFlingerLatency(layerHint) }.getOrElse {
            shellService = null
            ""
        }
    }

    fun release() {
        runCatching {
            Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
        }
        shellService = null
    }
}
