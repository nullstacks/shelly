package com.shelly.app.data

import okhttp3.OkHttpClient

/** One connection pool and dispatcher for the whole app instead of one per ViewModel/request. */
internal val sharedHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder().retryOnConnectionFailure(true).build()
}
