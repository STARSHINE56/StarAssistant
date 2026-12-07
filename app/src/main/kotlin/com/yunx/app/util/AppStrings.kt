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

package com.yunx.app.util

import android.content.Context
import androidx.annotation.StringRes

/**
 * 「不是 Composable、却要取多语言文案」的全局入口。
 *
 * 适用场景：ViewModel / 下载引擎 / 通知 / 数据层错误消息 —— 这些地方拿不到 Compose 的
 * `stringResource`，也不能直接 `context.getString`（那会跟用户选的应用内语言脱节）。
 *
 * ★ 星辰助手原本没有「应用内语言」这一层（界面文案硬编码中文），所以这里不带
 *   `LocaleController.wrap`：直接取系统语言的资源。若将来接入应用内语言切换，
 *   在 [get] 里加一层包装即可，调用方无需改动。
 *
 * ★ 未装配时（例如 JVM 单元测试）返回空串，绝不抛异常，避免把测试拖垮。
 */
object AppStrings {

    @Volatile
    private var ctx: Context? = null

    fun install(context: Context) {
        ctx = context.applicationContext
    }

    /** 取字符串；未装配或取不到时返回空串。 */
    fun get(@StringRes resId: Int, vararg args: Any): String {
        val base = ctx ?: return ""
        return runCatching {
            if (args.isEmpty()) base.getString(resId) else base.getString(resId, *args)
        }.getOrDefault("")
    }
}
