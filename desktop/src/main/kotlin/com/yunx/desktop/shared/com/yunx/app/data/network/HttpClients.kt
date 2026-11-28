/*
 * Minimal stand-in for the app's HttpClients so that magnet/MagnetMetaResolver.kt
 * compiles on desktop. The app version carries an Android diagnostic interceptor,
 * which has no meaning here.
 */

package com.yunx.app.data.network

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object HttpClients {
    private val api: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(8, 1, TimeUnit.MINUTES))
            .build()
    }

    private val download: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(64, 1, TimeUnit.MINUTES))
            .build()
    }

    fun apiClient(): OkHttpClient = api

    fun downloadClient(): OkHttpClient = download
}
