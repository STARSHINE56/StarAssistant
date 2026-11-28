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

/**
 * 实时下载统计（UI 用它展示速度 / 剩余时间 / 线程数 / 多源条数）。
 *
 * 单独成文件是为了能被纯 JVM 单测直接覆盖：进度回调每秒更新好几次，
 * 「更新速度时把多源标注冲掉」这种错误藏在里面很难靠肉眼发现。
 */
data class DownloadStats(
    val speed: Long = 0L,         // 字节/秒
    val remainMillis: Long = -1L, // 剩余时间（毫秒），未知为 -1
    val chunkCount: Int = 1,      // 分片（线程）数
    val mergePercent: Int = -1,
    val phase: String = "",
    /** 多源分片时参与下载的直链条数（含主源）；1 表示单源，界面不额外标注 */
    val sourceCount: Int = 1,
    /** 各源当前健康状态（如「#0 正常 #1 冷却12s」），仅多源时有值 */
    val sourceNote: String = ""
) {
    /**
     * 进度回调里的高频更新：只改速度 / 剩余时间 / 并发数。
     * 必须用 copy 派生，不能新建对象 —— 否则多源的 [sourceCount]/[sourceNote] 会在第一次速度更新时丢掉。
     */
    fun withProgress(speed: Long, remainMillis: Long, chunkCount: Int): DownloadStats =
        copy(speed = speed, remainMillis = remainMillis, chunkCount = chunkCount)
}
