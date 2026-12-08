package com.example.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.example.BuildConfig
import com.example.model.ShizukuStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

/**
 * Manages Rikka Shizuku lifecycle, permission prompts, and UserService AIDL binding.
 */
class ShizukuManager(private val context: Context) {

    companion object {
        private const val REQUEST_CODE_SHIZUKU = 9104
    }

    private val _status = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile
    private var remoteService: IZRustService? = null

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ZRustUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("zrust_priv")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            remoteService = IZRustService.Stub.asInterface(service)
            _status.value = ShizukuStatus.ACTIVE_PRIVILEGED
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteService = null
            refreshStatus()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
        if (hasPermission()) {
            bindServiceSafe()
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        remoteService = null
        refreshStatus()
    }

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    bindServiceSafe()
                }
                refreshStatus()
            }
        }

    fun start() {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
            refreshStatus()
            if (hasPermission()) {
                bindServiceSafe()
            }
        } catch (_: Throwable) {
            _status.value = ShizukuStatus.NOT_INSTALLED
        }
    }

    fun stop() {
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionListener)
            Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
        } catch (_: Throwable) {
        }
        remoteService = null
    }

    fun requestPermissionOrReconnect() {
        refreshStatus()
        try {
            if (!Shizuku.pingBinder()) return
            if (hasPermission()) {
                bindServiceSafe()
            } else if (!Shizuku.isPreV11()) {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            }
        } catch (_: Throwable) {
            refreshStatus()
        }
    }

    fun getService(): IZRustService? = remoteService

    fun refreshStatus() {
        val installed = isShizukuInstalled()
        val alive = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }

        _status.value = when {
            remoteService != null && alive -> ShizukuStatus.ACTIVE_PRIVILEGED
            alive && hasPermission() -> ShizukuStatus.ACTIVE_PRIVILEGED
            alive -> ShizukuStatus.PERMISSION_REQUIRED
            installed -> ShizukuStatus.NOT_RUNNING
            else -> ShizukuStatus.NOT_INSTALLED
        }
    }

    private fun hasPermission(): Boolean {
        return try {
            Shizuku.pingBinder() &&
                !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    private fun bindServiceSafe() {
        try {
            if (remoteService == null && Shizuku.pingBinder()) {
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
            }
        } catch (_: Throwable) {
        }
    }

    private fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
