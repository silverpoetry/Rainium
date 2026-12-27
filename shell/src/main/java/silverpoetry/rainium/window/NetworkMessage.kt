package silverpoetry.rainium.window

import silverpoetry.rainium.browser.NetworkProblem

/** Keep the native error/interstitial visible. The same diagnosis also appears in site information. */
internal val NetworkProblem.description: String
    get() = when (this) {
        NetworkProblem.NO_INTERNET -> "设备未联网，请检查 Wi-Fi 或移动网络。"
        NetworkProblem.NAME -> "找不到网站地址，请核对域名。"
        NetworkProblem.REFUSED -> "连接被拒绝，请检查端口和网站服务。"
        NetworkProblem.UNREACHABLE -> "无法到达这个地址，请检查网络或 VPN。"
        NetworkProblem.TIMEOUT -> "连接超时，网站没有及时响应。"
        NetworkProblem.DISCONNECTED -> "网络已切换或连接中断。"
        NetworkProblem.PROXY -> "代理连接失败，请检查代理设置。"
        NetworkProblem.ACCESS -> "访问被拒绝，请检查网络权限和访问限制。"
        NetworkProblem.HTTP_POLICY -> "系统不允许此网页使用 HTTP。"
        NetworkProblem.TLS -> "无法与网站建立安全连接。"
        NetworkProblem.CERTIFICATE -> "网站证书未通过安全检查。"
        NetworkProblem.CERT_AUTHORITY -> "无法验证网站证书的签发方。"
        NetworkProblem.CERT_NAME -> "证书与当前网站地址不匹配。"
        NetworkProblem.CERT_DATE -> "证书不在有效期内，请核对设备日期。"
        NetworkProblem.REDIRECTS -> "网站重定向次数过多。"
        NetworkProblem.EMPTY_RESPONSE -> "网站未返回数据。"
        NetworkProblem.OTHER -> "无法打开此网页。"
    }
