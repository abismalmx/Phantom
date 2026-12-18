package dev.phantom.app.privilege

import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import moe.shizuku.server.IRemoteProcess
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku

// Optional, fully decoupled privilege bridge. When Shizuku is missing or not
// authorized the app keeps working in Profile-Owner-Only mode; nothing here
// ever blocks the main flow.
object ShizukuPrivilegeBridge {
    enum class State { UNAVAILABLE, PERMISSION_NEEDED, READY, BOUND }

    const val REQUEST_CODE = 4201

    private val _state = MutableStateFlow(State.UNAVAILABLE)
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile
    private var directBound = false
    private var initialized = false

    @JvmStatic
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        Shizuku.addBinderReceivedListenerSticky { refresh(app) }
        Shizuku.addBinderDeadListener {
            directBound = false
            _state.value = State.UNAVAILABLE
        }
        Shizuku.addRequestPermissionResultListener { _, _ -> refresh(app) }
        refresh(app)
    }

    private fun refresh(context: Context) {
        if (!Shizuku.pingBinder()) {
            directBound = false
            _state.value = State.UNAVAILABLE
            return
        }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            directBound = false
            _state.value = State.PERMISSION_NEEDED
            return
        }
        if (!directBound) {
            _state.value = State.READY
            tryBindInternal()
        } else {
            _state.value = State.BOUND
        }
    }

    @JvmStatic
    fun recheck(context: Context): State {
        refresh(context.applicationContext)
        return _state.value
    }

    @JvmStatic
    fun requestPermission() {
        if (Shizuku.pingBinder()) {
            Shizuku.requestPermission(REQUEST_CODE)
        }
    }

    @JvmStatic
    fun bind(context: Context): Boolean {
        refresh(context.applicationContext)
        if (_state.value == State.BOUND) return true
        if (_state.value != State.READY) return false
        return tryBindInternal()
    }

    private fun tryBindInternal(): Boolean {
        return try {
            val binder = Shizuku.getBinder() ?: return false
            val svc = IShizukuService.Stub.asInterface(binder) ?: return false
            // Verify live shell IPC (avoids Shizuku ServiceStarter LoadedApk NPE on Android 14+)
            if (svc.uid < 0) return false
            directBound = true
            _state.value = State.BOUND
            true
        } catch (e: Exception) {
            directBound = false
            _state.value = State.READY
            false
        }
    }

    @JvmStatic
    fun unbind() {
        directBound = false
        if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            _state.value = State.READY
        } else {
            _state.value = State.UNAVAILABLE
        }
    }

    @JvmStatic
    fun isBound(): Boolean = _state.value == State.BOUND && Shizuku.pingBinder()

    private fun execShell(vararg command: String): String? {
        if (_state.value != State.BOUND) return null
        val binder = Shizuku.getBinder() ?: return null
        val svc = IShizukuService.Stub.asInterface(binder) ?: return null
        var proc: IRemoteProcess? = null
        return try {
            proc = svc.newProcess(command, null, null)
            val output = ParcelFileDescriptor.AutoCloseInputStream(proc.inputStream)
                .bufferedReader().use { it.readText() }
            val finished = proc.waitForTimeout(10_000L, "MILLISECONDS")
            if (!finished || proc.exitValue() != 0) null else output
        } catch (e: Exception) {
            null
        } finally {
            try {
                proc?.destroy()
            } catch (_: Exception) {
            }
        }
    }

    // Background execution + clipboard + location hardening for one app.
    suspend fun hardenAppOps(packageName: String, userId: Int): Boolean =
        withContext(Dispatchers.IO) {
            setAppOp(packageName, userId, "RUN_ANY_IN_BACKGROUND", 1) &&
                setAppOp(packageName, userId, "READ_CLIPBOARD", 1) &&
                setAppOp(packageName, userId, "COARSE_LOCATION", 1) &&
                setAppOp(packageName, userId, "FINE_LOCATION", 1)
        }

    suspend fun appOpMode(packageName: String, userId: Int, op: String): Int =
        getAppOp(packageName, userId, op)

    // Strict-mode AppOps access for the privacy shield: only operates while the
    // privileged service is BOUND, degrading to -1/false otherwise.
    suspend fun getAppOp(packageName: String, userId: Int, op: String): Int =
        withContext(Dispatchers.IO) {
            if (_state.value != State.BOUND) return@withContext -1
            val result = execShell("cmd", "appops", "get", "--user", userId.toString(), packageName, op)
                ?: return@withContext -1
            when {
                result.contains("allow") -> 0
                result.contains("ignore") -> 1
                result.contains("deny") -> 2
                result.contains("default") -> 3
                else -> -1
            }
        }

    suspend fun setAppOp(packageName: String, userId: Int, op: String, mode: Int): Boolean =
        withContext(Dispatchers.IO) {
            if (_state.value != State.BOUND) return@withContext false
            val modeName = when (mode) {
                0 -> "allow"
                1 -> "ignore"
                2 -> "deny"
                3 -> "default"
                else -> return@withContext false
            }
            execShell("cmd", "appops", "set", "--user", userId.toString(), packageName, op, modeName) != null
        }

    suspend fun setComponentEnabled(
        packageName: String,
        componentName: String,
        userId: Int,
        enabled: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        if (_state.value != State.BOUND) return@withContext false
        val component = "$packageName/$componentName"
        val verb = if (enabled) "enable" else "disable-user"
        execShell("cmd", "package", verb, "--user", userId.toString(), component) != null
    }

    suspend fun runningPackages(userId: Int): List<String> = withContext(Dispatchers.IO) {
        if (_state.value != State.BOUND) return@withContext emptyList()
        val out = execShell("ps", "-A", "-o", "USER,NAME") ?: return@withContext emptyList()
        val prefix = "u${userId}_"
        val packages = LinkedHashSet<String>()
        for (line in out.lineSequence()) {
            val trimmed = line.trim()
            if (!trimmed.startsWith(prefix)) continue
            val parts = trimmed.split(Regex("\\s+"))
            if (parts.size >= 2) {
                val proc = parts[1]
                val colon = proc.indexOf(':')
                packages.add(if (colon > 0) proc.substring(0, colon) else proc)
            }
        }
        packages.toList()
    }
}
