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

import com.yunx.app.data.download.MagnetLink
import com.yunx.app.data.network.C139KoulingParser
import com.yunx.app.data.network.GitHubLinkParser
import com.yunx.app.data.network.GitHubLinkType
import com.yunx.app.data.network.ShareLinkParser
import com.yunx.app.data.network.XunleiKouling
import com.yunx.app.data.network.video.VideoLinkParser

/**
 * 磁贴点击交互后的目标路由。
 */
sealed interface TileTarget {
    /** 直链 / 磁力：直接落「下载」页并预填添加下载任务弹窗 */
    data class AddDownload(val url: String) : TileTarget

    /** 网盘 / 视频 / GitHub 仓库 / 口令：交给解析页开始解析 */
    data class Resolve(val text: String) : TileTarget

    /** 剪贴板无有效链接：落「下载」页并弹出空的添加任务弹窗让用户手动输入 */
    data object EmptyAdd : TileTarget
}

/**
 * 磁贴剪贴板意图路由。
 *
 * 单独成文件（不在 DownloadTileService.kt 里）：这段是纯字符串判定逻辑，抽出来后
 * 能放在 test/ 下按普通 JVM 单测覆盖，不需要搭 Robolectric 或真机。
 * 纯判断顺序即优先级：磁力 > GitHub 直链 > 网盘/视频/GitHub 仓库 > 其他 http 直链 > 口令。
 */
object TileIntentRouter {

    private val urlRegex = Regex("""https?://[^\s\u4e00-\u9fff]+""")

    /**
     * 磁力链接正则。
     *
     * 为什么不能只用 [MagnetLink.isMagnet]：那个方法要求整串以 `magnet:` 开头，
     * 而用户从网页/聊天软件复制出来的磁力常常带前缀（「【资源】」）或后缀（「复制打开」），
     * 直接判前缀会掉到 EmptyAdd，用户得自己再粘贴一次。所以这里先按前缀判，
     * 不中再在文本里搜一段 `magnet:?…`。
     */
    private val magnetRegex = Regex("""magnet:\?[^\s]+""", RegexOption.IGNORE_CASE)

    /** 中文输入法下链接末尾常粘上的标点（剥掉才能过各 parser 的域名正则） */
    private val trailingPunctuation =
        charArrayOf('。', '，', ',', '；', ';', ')', ']', '}', '"', '\'', '、', '！', '!', '？', '?', '…', '.')

    fun target(text: String?): TileTarget {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return TileTarget.EmptyAdd

        val magnet = if (MagnetLink.isMagnet(raw)) {
            raw
        } else {
            magnetRegex.find(raw)?.value?.trimEnd(*trailingPunctuation)
        }
        if (magnet != null) return TileTarget.AddDownload(magnet)

        // 剪贴板里常带中文说明与句末标点，先剥出最像 URL 的一段再判定
        val url = urlRegex.find(raw)?.value?.trimEnd(*trailingPunctuation)

        if (url != null) {
            val gh = GitHubLinkParser.parse(url)
            if (gh is GitHubLinkType.DirectFile) {
                return TileTarget.AddDownload(url)
            }
            if (gh != null) {
                return TileTarget.Resolve(raw)
            }
            if (ShareLinkParser.parse(url) != null || VideoLinkParser.looksLikeVideoLink(url)) {
                return TileTarget.Resolve(raw)
            }
            if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                return TileTarget.AddDownload(url)
            }
        }

        // 没有 http 链接时再试口令（139 分享口令 / 迅雷口令都是纯文本）
        if (C139KoulingParser.parse(raw) != null || XunleiKouling.looksLikeKouling(raw)) {
            return TileTarget.Resolve(raw)
        }

        return TileTarget.EmptyAdd
    }
}
