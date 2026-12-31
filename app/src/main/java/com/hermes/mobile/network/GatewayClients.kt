package com.hermes.mobile.network

import android.content.Context
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Single factory for every gateway-facing OkHttp client (auth + pinning).
 * GitHub/update traffic stays on its own unpinned client. */
object GatewayClients {
    fun build(
        context: Context,
        auth: Interceptor? = null,
        connectSeconds: Long = 30,
        readSeconds: Long = 300,
        writeSeconds: Long = 30,
        callSeconds: Long = 360,
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(connectSeconds, TimeUnit.SECONDS)
            .readTimeout(readSeconds, TimeUnit.SECONDS)
            .writeTimeout(writeSeconds, TimeUnit.SECONDS)
            .callTimeout(callSeconds, TimeUnit.SECONDS)
        if (auth != null) builder.addInterceptor(auth)
        builder.addInterceptor(PinInterceptor(context))
        return builder.build()
    }
}
