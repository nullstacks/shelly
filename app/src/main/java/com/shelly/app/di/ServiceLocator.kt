package com.shelly.app.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.shelly.app.data.AiStore
import com.shelly.app.data.DeviceShellRepository
import com.shelly.app.data.ShellRepository
import com.shelly.app.ui.components.HostTrustPrompts

object ServiceLocator {
    lateinit var repo: ShellRepository
        private set
    internal lateinit var aiStore: AiStore
        private set
    val hostTrust = HostTrustPrompts()

    @Synchronized
    fun initialize(context: Context) {
        if (!::repo.isInitialized) reload(context)
        com.shelly.app.data.NetworkRecovery.install(context.applicationContext, ::releaseIdleConnections)
    }

    @Synchronized internal fun releaseIdleConnections() {
        if (::repo.isInitialized) (repo as? DeviceShellRepository)?.invalidateConnections()
    }

    @Synchronized
    internal fun reload(context: Context) {
        releaseIdleConnections()
        repo = DeviceShellRepository(context.applicationContext).also { aiStore = it.aiStore }
    }
}

@Suppress("UNCHECKED_CAST")
inline fun <reified T : ViewModel> vmFactory(crossinline build: () -> T) = object : ViewModelProvider.Factory {
    override fun <V : ViewModel> create(modelClass: Class<V>): V = build() as V
}

