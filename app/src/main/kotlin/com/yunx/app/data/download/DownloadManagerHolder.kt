/*
 * YunX (云析) - A network drive share-link parser and high-speed downloader for Android.
 * Copyright (C) 2026 CYQawa
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.yunx.app.data.download

import android.content.Context
import com.yunx.app.data.db.AppDatabase
import com.yunx.app.data.network.HttpClients
import com.yunx.app.data.prefs.SettingsRepository

/**
 * 应用级 [DownloadManager] 单例持有者。
 *
 * 除了主界面，控制中心快捷磁贴和悬浮解析窗也要发起下载。如果各处各建一个实例：
 * - 两个实例同时压 Room（同一个 taskId 在两处写进度，后写者覆盖前者，进度条来回跳）；
 * - 各自一份并发信号量与限速令牌桶，设置里的「同时下载任务数」「全局限速」直接失效；
 * - 前台服务与 WakeLock 的引用计数互相踩踏，通知可能被提前撤掉。
 *
 * 所以统一从这里取，保证全进程只有一套调度池。
 */
object DownloadManagerHolder {

    @Volatile
    private var instance: DownloadManager? = null

    /** 取全局实例；首次调用会按当前设置创建（此后设置通过 provider 动态生效，无需重建）。 */
    fun get(context: Context): DownloadManager =
        instance ?: synchronized(this) {
            instance ?: create(context.applicationContext).also { instance = it }
        }

    private fun create(app: Context): DownloadManager {
        val db = AppDatabase.get(app)
        val settings = SettingsRepository(app)
        return DownloadManager(
            context = app,
            dao = db.downloadTaskDao(),
            downloader = ChunkDownloader({ HttpClients.downloadClient() }),
            threadProvider = { platform -> settings.downloadThreadsFor(platform) },
            saveDirProvider = { settings.downloadDirUri },
            concurrencyProvider = { settings.maxConcurrentDownloads },
            speedLimitProvider = { settings.downloadSpeedLimit },
            retryCountProvider = { settings.downloadRetryCount },
            wifiOnlyProvider = { settings.wifiOnlyDownload },
            keepWhenLockedProvider = { settings.keepDownloadWhenLocked },
            showSpeedProvider = { settings.notificationShowSpeed },
            // 线程数实测回流：任务完成后把「平台 + 本次线程数 + 峰值吞吐」记进设置，
            // 由 ThreadTuner 推出该平台的饱和线程数，下次 downloadThreadsFor 直接用
            threadLearner = { platform, threads, peak ->
                settings.recordThreadSample(platform, threads, peak)
            }
        )
    }
}
