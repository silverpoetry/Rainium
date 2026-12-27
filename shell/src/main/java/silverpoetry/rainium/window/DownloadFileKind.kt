package silverpoetry.rainium.window

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector

/** Presentation only. Opening a file still requires verifying the actual provider row and MIME type. */
internal class DownloadFileKind(val icon: ImageVector, val label: String)

internal fun downloadFileKind(name: String): DownloadFileKind = with(Icons.Outlined) {
    when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "png", "gif", "webp", "heic", "avif", "jpeg" -> DownloadFileKind(Image, "图片")
        "mp4", "webm", "mkv", "avi", "mov" -> DownloadFileKind(Movie, "视频")
        "mp3", "wav", "aac", "flac", "m4a" -> DownloadFileKind(MusicNote, "音频")
        "crx" -> DownloadFileKind(Extension, "浏览器扩展")
        "pdf" -> DownloadFileKind(PictureAsPdf, "PDF 文档")
        "zip", "rar", "7z", "gz" -> DownloadFileKind(FolderZip, "压缩包")
        "apk" -> DownloadFileKind(Android, "应用安装包")
        "txt", "md" -> DownloadFileKind(Description, "文本文件")
        else -> DownloadFileKind(Description, "文件")
    }
}
