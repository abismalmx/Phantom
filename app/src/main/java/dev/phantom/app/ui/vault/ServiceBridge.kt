package dev.phantom.app.ui.vault

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import dev.phantom.app.ShelterApplication
import dev.phantom.app.security.SecureStorageManager
import dev.phantom.app.services.IShelterService
import dev.phantom.app.services.IStartActivityProxy
import dev.phantom.app.services.KillerService
import dev.phantom.app.ui.DummyActivity
import dev.phantom.app.util.Utility
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Binds the main-profile and work-profile ShelterService instances,
// performing the authenticated key bootstrap exactly once per session.
class ServiceBridge(private val activity: ComponentActivity) {
    private val _main = MutableStateFlow<IShelterService?>(null)
    val main: StateFlow<IShelterService?> = _main.asStateFlow()

    private val _work = MutableStateFlow<IShelterService?>(null)
    val work: StateFlow<IShelterService?> = _work.asStateFlow()

    private val _failure = MutableStateFlow<String?>(null)
    val failure: StateFlow<String?> = _failure.asStateFlow()

    // A paused work profile kills its process: the cached binder dies but the
    // StateFlow keeps the dead proxy. Without death recipients the UI believes
    // it is connected and app lists/icons silently fail (gray placeholders).
    private val mainDeath = IBinder.DeathRecipient {
        _main.value = null
        _work.value = null
    }
    private val workDeath = IBinder.DeathRecipient {
        _work.value = null
        _main.value = null
    }

    fun isHealthy(): Boolean {
        val m = _main.value?.asBinder()
        val w = _work.value?.asBinder()
        return m != null && m.isBinderAlive && w != null && w.isBinderAlive
    }

    private val tryStartLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            bindWorkService()
        } else {
            _failure.value = "work_mode_disabled"
        }
    }

    private val bindWorkLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val extra = data.getBundleExtra("extra")
            val binder = extra?.getBinder("service")
            if (binder == null) {
                _failure.value = "work_profile_not_found"
                return@registerForActivityResult
            }
            val service = IShelterService.Stub.asInterface(binder)
            try {
                binder.linkToDeath(workDeath, 0)
                val key = service.authKey
                if (key == null) {
                    _failure.value = "work_profile_not_found"
                    return@registerForActivityResult
                }
                SecureStorageManager.setAuthKey(key)
            } catch (e: RemoteException) {
                _failure.value = "work_profile_not_found"
                return@registerForActivityResult
            } catch (e: SecurityException) {
                _failure.value = "work_profile_not_found"
                return@registerForActivityResult
            }
            _work.value = service
            registerProxies()
            startKiller()
        } else {
            _failure.value = "work_profile_not_found"
        }
    }

    fun start() {
        // A retry must not inherit a stale handshake failure or a dead binding.
        _failure.value = null
        _work.value = null
        (activity.application as ShelterApplication).bindShelterService(object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                try {
                    binder.linkToDeath(mainDeath, 0)
                } catch (e: RemoteException) {
                    _main.value = null
                    return
                }
                _main.value = IShelterService.Stub.asInterface(binder)
                tryStartWorkService()
            }

            override fun onServiceDisconnected(name: ComponentName) {
                _main.value = null
                _work.value = null
            }
        }, false)
    }

    private fun tryStartWorkService() {
        val intent = Intent(DummyActivity.TRY_START_SERVICE)
        intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        try {
            Utility.transferIntentToProfileUnsigned(activity, intent)
        } catch (e: IllegalStateException) {
            _failure.value = "work_profile_not_found"
            return
        }
        tryStartLauncher.launch(intent)
    }

    private fun bindWorkService() {
        val intent = Intent(DummyActivity.START_SERVICE)
        intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        try {
            Utility.transferIntentToProfileUnsigned(activity, intent)
        } catch (e: IllegalStateException) {
            _failure.value = "work_profile_not_found"
            return
        }
        bindWorkLauncher.launch(intent)
    }

    private fun registerProxies() {
        try {
            _main.value?.setStartActivityProxy(object : IStartActivityProxy.Stub() {
                override fun startActivity(intent: Intent) {
                    activity.startActivity(intent)
                }
            })
            _work.value?.setStartActivityProxy(object : IStartActivityProxy.Stub() {
                override fun startActivity(intent: Intent) {
                    val dummy = Intent(intent.action)
                    Utility.transferIntentToProfileUnsigned(activity, dummy)
                    intent.component = dummy.component
                    activity.startActivity(intent)
                }
            })
        } catch (e: RemoteException) {
            _failure.value = "work_profile_not_found"
        }
    }

    private fun startKiller() {
        val mainBinder = _main.value?.asBinder() ?: return
        val workBinder = _work.value?.asBinder() ?: return
        val intent = Intent(activity, KillerService::class.java)
        val bundle = android.os.Bundle()
        bundle.putBinder("main", mainBinder)
        bundle.putBinder("work", workBinder)
        intent.putExtra("extra", bundle)
        activity.startService(intent)
    }

    fun destroy() {
        activity.stopService(Intent(activity, KillerService::class.java))
        val m = _main.value
        val w = _work.value
        if (m != null && w != null) {
            Utility.killShelterServices(m, w)
        }
        (activity.application as ShelterApplication).unbindShelterService()
        _main.value = null
        _work.value = null
    }
}
