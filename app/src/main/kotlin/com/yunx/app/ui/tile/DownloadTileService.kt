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

package com.yunx.app.ui.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService

/**
 * 控制中心快捷下载磁贴。
 *
 * 点击后唤起悬浮窗（FloatResolveActivity）并收起控制中心面板；
 * 悬浮窗独立运行，不进入 App 完整主界面，在悬浮窗内完成剪贴板识别、解析、详情查看及后台下载。
 *
 * 剪贴板文案的路由判定在 TileIntentRouter（纯 JVM 逻辑，有单测覆盖）。
 */
class DownloadTileService : TileService() {

    override fun onClick() {
        val intent = Intent().apply {
            setClassName(this@DownloadTileService, "com.yunx.app.ui.resolve.FloatResolveActivity")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // Android 14+ 必须走 PendingIntent 版本；旧系统保留 Intent 版本
        val launched = runCatching { launchAndCollapse(intent) }.isSuccess
        if (!launched) {
            runCatching { startActivity(intent) }
        }
    }

    @Suppress("DEPRECATION")
    private fun launchAndCollapse(intent: Intent): Boolean {
        return if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
            true
        } else {
            startActivityAndCollapse(intent)
            true
        }
    }
}
