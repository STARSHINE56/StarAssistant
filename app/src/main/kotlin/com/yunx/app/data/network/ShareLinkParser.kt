package com.yunx.app.data.network

/**
 * 网盘平台。
 *
 * [displayName] 是给界面用的人类可读名（解析页的识别提示、关于页/引导页的平台列表都用它）——
 * 与 `VideoPlatform.displayName` 同一套做法，**别再在 UI 层各写一份 `when`**（旧代码里
 * `ResolveScreen.platformLabel` 就是这样，容易和这里说的不一样）。
 */
enum class SharePlatform(val displayName: String) {
    QUARK("夸克网盘"),
    UC("UC 网盘"),
    XUNLEI("迅雷网盘"),
    BAIDU("百度网盘"),
    C139("139 网盘"),
    PAN123("123云盘"),
    PAN115("115网盘"),
    GUANGYA("光鸭云盘"),
    ILANZOU("蓝奏云优享版"),
    LANZOU("蓝奏云"),
    GITHUB("GitHub")
}

/**
 * 解析结果：share_id + 提取码 + 平台。
 */
data class ParsedShare(
    val shareId: String,
    val pwd: String?,
    val platform: SharePlatform
)

/**
 * 从分享链接或整段分享文案中提取 share_id 与提取码。
 *
 * 设计要点（改之前先读这三条）：
 * 1. **逐条 URL 尝试**：一条分享文案里常同时出现群链接、二维码页、多个网盘，
 *    只取第一条 URL 会在「夸克在第二行」时直接判失败，所以遍历全部链接；
 * 2. **先解码再匹配**：链接可能被整体 URL 编码（`https%3A%2F%2F...`），不解码一条都匹配不上；
 * 3. **域名族写宽、路径写窄**：域名容忍镜像/子域/新域名族，路径与 ID 字符集保持严格，
 *    避免把普通网页误判成分享页。
 */
object ShareLinkParser {

    private val urlRegex = Regex("""https?://[^\s]+""")

    // ---------- 各平台分享 ID ----------

    // 夸克：pan.quark.cn/s/<id>；不带 pan 子域的 quark.cn/s/<id> 同样有效（部分短链/分享页）
    private val quarkShareIdRegex =
        Regex("""(?:^|[/.])(?:pan\.)?quark\.cn/s/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
    // UC：drive.uc.cn/s/<id>；fast.uc.cn 是 UC 的短链域名，路径同为 /s/<id>
    private val ucShareIdRegex =
        Regex("""(?:^|[/.])(?:drive|fast)\.uc\.cn/s/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
    // 迅雷：pan.xunlei.com/s/<id>（id 以 VN 开头，允许 - 和 _，提取码在 ?pwd= 或 #pwd=）
    private val xunleiShareIdRegex =
        Regex("""pan\.xunlei\.com/s/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    // 百度：pan.baidu.com/s/1xxxxx 与 yun.baidu.com/s/1xxxxx；
    // 老式初始化链接 pan.baidu.com/share/init?surl=xxxxx（surl 不含开头的 1）
    private val baiduShareIdRegex =
        Regex("""(?:pan|yun)\.baidu\.com/s/(1[A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val baiduInitRegex =
        Regex("""(?:pan|yun)\.baidu\.com/share/init\?surl=([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    // 139（和彩云）：yun.139.com/shareweb/#/w/i/<linkID>，以及去掉 shareweb 前缀的 /w/i/<linkID>
    private val c139ShareIdRegex =
        Regex("""yun\.139\.com/shareweb/.*?/w/i/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val c139ShortRegex =
        Regex("""yun\.139\.com/w/i/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    // 123 云盘分享链接（抓包 + alist 实践综合）：
    // - https://www.123pan.com/s/<ShareKey> / https://www.123865.com/s/<ShareKey>
    // - https://www.123684.com/s/<ShareKey> / https://www.123912.com/s/<ShareKey>（镜像域名）
    // - https://www.123pan.cn/s/<ShareKey>
    // - https://<UID>.share.123pan.cn/123pan/<ShareKey>
    // - https://www.123pan.cn/api/srr?sk=<ShareKey>&st=s
    // ShareKey 形态：含一个中划线、两端为字母数字，如 2785Vv-T4Ded；老式带 .html 后缀同样能匹配
    private val pan123ShareIdRegex =
        Regex("""123(?:pan|865|684|912)\.(?:com|cn)/s/([A-Za-z0-9]+-[A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
    private val pan123ShareSubRegex =
        Regex("""share\.123pan\.cn/123pan/([A-Za-z0-9-]+)""", RegexOption.IGNORE_CASE)
    private val pan123SrrRegex =
        Regex("""api/srr\?sk=([A-Za-z0-9-]+)""", RegexOption.IGNORE_CASE)
    // 115 网盘分享链接：
    // - https://115.com/s/<share_code> / https://115cdn.com/s/<share_code> / https://115rc.com/s/<share_code>
    // - share_code 为 11 位 sw 开头；提取码在 ?password=xxxx 或文案「访问码：xxxx」
    // - 口令形式 https://115.com/sws8lxs36jf-n307/（code-提取码）
    private val pan115ShareIdRegex =
        Regex("""115(?:cdn|rc)?\.com/s/(sw[A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
    private val pan115CommandRegex =
        Regex("""115(?:cdn|rc)?\.com/(sw[A-Za-z0-9]{8,})-([A-Za-z0-9]{4,8})""", RegexOption.IGNORE_CASE)
    // 光鸭云盘：https://www.guangyapan.com/s/{shareId}
    private val guangyaShareIdRegex =
        Regex("""guangyapan\.com/s/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    // 蓝奏云优享版：域名 ilanzou.com，分享路径 /s/<id>；单独识别，避免与蓝奏云混淆
    private val ilanzouShareIdRegex =
        Regex("""(?:^|[/.])ilanzou\.(?:com|net|org|cn)/s/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    // 蓝奏云：域名族 lanzou*、lan[zs]o[ux]、lanzn，后缀 com/net/org/cn；shareId 为路径末段
    // 前置边界 (?:^|[/.]) 用于带子域的域名（如 wwx.lanzoui.com），否则 www.ilanzou.com 里的
    // "lanzou.com" 会被误判；必须与 LanzouConstants.HOST_REGEX 的域名族保持一致
    private val lanzouShareIdRegex =
        Regex(
            """(?:^|[/.])(?:lanzou[a-z0-9-]*|lan[zs]o[ux]|lanzn)\.(?:com|net|org|cn)/([A-Za-z0-9]+)""",
            RegexOption.IGNORE_CASE
        )

    // ---------- 提取码 ----------

    // URL 里的提取码：?pwd= / &password= / #pwd=（迅雷等平台把码放在 fragment 里）
    private val pwdInUrlRegex =
        Regex(
            """[?&#](?:pwd|password|passwd|pass|passcode|accesscode|code)=([A-Za-z0-9]{3,12})""",
            RegexOption.IGNORE_CASE
        )
    // 115 访问码：?password=xxxx（长度不固定，单独一条，避免被上面的 3-12 截断）
    private val pwdIn115UrlRegex = Regex("""[?&]password=([A-Za-z0-9]+)""")
    // 蓝奏云提取码参数：?pwd= / ?pass= / ?passcode= / ?password=
    private val pwdInLanzouUrlRegex =
        Regex("""[?&](?:pwd|pass|passcode|password)=([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
    // 文案里的提取码：「提取码：xxxx」「访问码 xxx」「密码：xxxx」「口令：xxxx」（冒号可省、可全角）
    private val pwdInTextRegex =
        Regex("""(?:提取码|访问码|提取碼|密\s*码|口令)\s*[:：]?\s*([A-Za-z0-9]{3,8})""")

    /**
     * 分享文案里的链接常被整体 URL 编码（`https%3A%2F%2Fpan.quark.cn%2Fs%2Fxxx`），
     * 公众号 / QQ / 短消息转发里很常见，不解码一条都匹配不到。
     * 只在出现 `%` 时解码一次，并先把 `+` 换成 `%2B`——否则 URLDecoder 会把 ShareKey 里的 `+` 当空格。
     */
    private fun decodeOnce(text: String): String =
        if (!text.contains('%')) text
        else runCatching {
            java.net.URLDecoder.decode(text.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(text)

    /** 提取码优先级：URL 参数（含 fragment） > 文案 */
    private fun pwdFrom(url: String, text: String): String? =
        pwdInUrlRegex.find(url)?.groupValues?.getOrNull(1)
            ?: pwdInTextRegex.find(text)?.groupValues?.getOrNull(1)

    fun parse(raw: String): ParsedShare? {
        val text = decodeOnce(raw.trim())
        // 逐条 URL 尝试：文案里可能先贴群链接/二维码页，再贴真正的分享链接
        for (match in urlRegex.findAll(text)) {
            val url = match.value.trimEnd(
                '。', '，', ',', '；', ';', ')', ']', '}', '"', '\'', '！', '!', '、'
            )
            matchUrl(url, text)?.let { return it }
        }
        return null
    }

    /** 对单条 URL 依次尝试各平台（顺序即优先级，先具体后宽泛） */
    private fun matchUrl(url: String, text: String): ParsedShare? {
        // 夸克
        quarkShareIdRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            return ParsedShare(sid, pwdFrom(url, text), SharePlatform.QUARK)
        }
        // UC
        ucShareIdRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            return ParsedShare(sid, pwdFrom(url, text), SharePlatform.UC)
        }
        // 迅雷
        xunleiShareIdRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            return ParsedShare(sid, pwdFrom(url, text), SharePlatform.XUNLEI)
        }
        // 百度：老式 init?surl= 先判（surl 不含开头的 1）
        baiduInitRegex.find(url)?.groupValues?.getOrNull(1)?.let { surl ->
            return ParsedShare(surl, pwdFrom(url, text), SharePlatform.BAIDU)
        }
        baiduShareIdRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            // 百度 surl 不包含开头的 "1"（verify/list 接口用 1 后面的部分）
            return ParsedShare(sid.removePrefix("1"), pwdFrom(url, text), SharePlatform.BAIDU)
        }
        // 139：shareweb 长形态先判，再判短形态
        c139ShareIdRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            return ParsedShare(sid, pwdFrom(url, text), SharePlatform.C139)
        }
        c139ShortRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            return ParsedShare(sid, pwdFrom(url, text), SharePlatform.C139)
        }
        // 123 云盘（3 种形态，按优先级匹配）
        pan123ShareIdRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            return ParsedShare(sid, pwdFrom(url, text), SharePlatform.PAN123)
        }
        pan123ShareSubRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            return ParsedShare(sid, pwdFrom(url, text), SharePlatform.PAN123)
        }
        pan123SrrRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            return ParsedShare(sid, pwdFrom(url, text), SharePlatform.PAN123)
        }
        // 115：提取码可能只在文案的「访问码：xxxx」里（链接不带 password 不代表不需要码）
        pan115ShareIdRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            val pwd = pwdIn115UrlRegex.find(url)?.groupValues?.getOrNull(1)
                ?: pwdInTextRegex.find(text)?.groupValues?.getOrNull(1)
            return ParsedShare(sid, pwd, SharePlatform.PAN115)
        }
        // 115 口令形式：https://115.com/sws8lxs36jf-n307/
        pan115CommandRegex.find(url)?.let { match ->
            return ParsedShare(
                shareId = match.groupValues[1],
                pwd = match.groupValues[2],
                platform = SharePlatform.PAN115
            )
        }
        // 光鸭云盘
        guangyaShareIdRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            return ParsedShare(sid, pwdFrom(url, text), SharePlatform.GUANGYA)
        }
        // 蓝奏云优享版（先于蓝奏云判断，避免混淆）
        ilanzouShareIdRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            val pwd = pwdInLanzouUrlRegex.find(url)?.groupValues?.getOrNull(1)
                ?: pwdInTextRegex.find(text)?.groupValues?.getOrNull(1)
            return ParsedShare(sid, pwd, SharePlatform.ILANZOU)
        }
        // 蓝奏云
        lanzouShareIdRegex.find(url)?.groupValues?.getOrNull(1)?.let { sid ->
            val pwd = pwdInLanzouUrlRegex.find(url)?.groupValues?.getOrNull(1)
                ?: pwdInTextRegex.find(text)?.groupValues?.getOrNull(1)
            return ParsedShare(sid, pwd, SharePlatform.LANZOU)
        }
        return null
    }
}
