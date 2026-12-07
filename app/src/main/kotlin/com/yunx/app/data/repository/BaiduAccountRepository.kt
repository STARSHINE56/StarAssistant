package com.yunx.app.data.repository

import com.yunx.app.data.db.BaiduAccountDao
import com.yunx.app.data.db.BaiduAccountEntity
import com.yunx.app.data.db.resolveAccountSlot
import com.yunx.app.data.download.DownloadPlatform
import com.yunx.app.data.network.BaiduApi
import com.yunx.app.data.network.BaiduConstants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 百度账号数据仓库：Room 持久化 + 网络验证（gettemplatevariable 拿昵称）。
 */
class BaiduAccountRepository(
    private val dao: BaiduAccountDao,
    private val api: BaiduApi
) {

    /**
     * 当前可用账号：跳过旧版本落库的缺 STOKEN 半成品 Cookie，按主账号优先回退到下一个有效账号。
     */
    fun observeAccount(): Flow<BaiduAccountEntity?> =
        dao.observeAccounts().map { accounts ->
            accounts.firstOrNull { BaiduConstants.isValidCookie(it.cookie) }
        }

    suspend fun getAccount(): BaiduAccountEntity? =
        dao.getAccounts().firstOrNull { BaiduConstants.isValidCookie(it.cookie) }

    /**
     * 该平台全部账号的 Cookie（主账号在前）：多账号下载（实验性 C1）轮换取链用。
     * 百度没有会话刷新接口，直接取各行已存的 Cookie。
     */
    suspend fun allCredentials(): List<String> =
        dao.getAccounts()
            .map { BaiduConstants.sanitizeCookie(it.cookie) }
            .filter { BaiduConstants.isValidCookie(it) }

    /**
     * 校验 Cookie 有效性（需含 BDUSS）；有效则拉取昵称并落库，返回 true；无效返回 false。
     * @param newAccount true = 网盘页「添加账号」进来的，落成新的一行；false = 覆盖当前主账号那一行
     */
    suspend fun saveBaiduAccount(cookie: String, newAccount: Boolean = false): Boolean {
        val cleaned = BaiduConstants.sanitizeCookie(cookie)
        if (!BaiduConstants.isValidCookie(cleaned)) return false
        val nickname = api.fetchNickname(cleaned) ?: "百度用户"
        val slot = resolveAccountSlot(DownloadPlatform.BAIDU, dao.getAccount(), newAccount)
        dao.upsert(
            BaiduAccountEntity(
                id = slot.id,
                cookie = cleaned,
                nickname = nickname,
                isPrimary = slot.isPrimary,
                remark = slot.remark
            )
        )
        return true
    }
}
