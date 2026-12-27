package silverpoetry.rainium.platform

import silverpoetry.rainium.browser.DownloadIssue

val DownloadIssue.downloadLabel get() = when (this) {
    DownloadIssue.STORAGE_FULL -> "存储空间不足"
    DownloadIssue.PERMISSION -> "无法写入下载位置"
    DownloadIssue.NAME -> "已存在同名文件"
    DownloadIssue.LONG_NAME -> "文件名过长"
    DownloadIssue.WRITE -> "文件写入失败"
    DownloadIssue.TRANSIENT -> "文件暂时无法写入"
    DownloadIssue.SAME_FILE -> "来源与目标相同"
    DownloadIssue.REQUEST -> "下载请求无效"
    DownloadIssue.CANCELED -> "下载已取消"
    DownloadIssue.PROCESS_STOPPED -> "浏览器退出，下载中断"
    DownloadIssue.TOO_LARGE -> "文件过大"
    DownloadIssue.SECURITY -> "安全检查未通过"
    DownloadIssue.CONTENT -> "文件不完整"
    DownloadIssue.NETWORK -> "网络连接中断"
    DownloadIssue.TIMEOUT -> "连接超时"
    DownloadIssue.RESUME_FAILED -> "暂时无法继续下载"
    DownloadIssue.NO_RANGE -> "无法续传，请重新下载"
    DownloadIssue.ACCOUNT -> "网站要求登录或拒绝访问"
    DownloadIssue.CERTIFICATE -> "网站证书异常"
    DownloadIssue.SERVER -> "服务器无法提供文件"
    DownloadIssue.REDIRECT -> "重定向失败"
    DownloadIssue.INTERRUPTED -> "下载中断"
    DownloadIssue.WAITING_WIFI -> "等待 Wi-Fi"
    DownloadIssue.RETRYING -> "等待系统重试"
}
