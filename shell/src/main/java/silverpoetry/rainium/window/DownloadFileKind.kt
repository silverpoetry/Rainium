package silverpoetry.rainium.window

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector

import silverpoetry.rainium.downloads.PreviewType

internal class DownloadFileKind(val icon: ImageVector, val label: String, val preview: PreviewType? = null)

internal fun downloadFileKind(name: String): DownloadFileKind = with(Icons.Outlined) {
    when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "png", "gif", "webp", "heic", "avif", "jpeg", "heif", "bmp" -> DownloadFileKind(Image, "图片", PreviewType.PHOTO)
        "mp4", "webm", "mkv", "avi", "mov", "m4v", "3gp" -> DownloadFileKind(Movie, "视频", PreviewType.VIDEO)
        "mp3", "wav", "aac", "flac", "m4a", "ogg", "opus" -> DownloadFileKind(MusicNote, "音频", PreviewType.AUDIO)
        "crx" -> DownloadFileKind(Extension, "浏览器扩展")
        "pdf" -> DownloadFileKind(PictureAsPdf, "PDF 文档")
        "zip", "rar", "7z", "gz", "tar", "xz" -> DownloadFileKind(FolderZip, "压缩包")
        "apk" -> DownloadFileKind(Android, "应用安装包", PreviewType.PACKAGE)
        "txt", "md" -> DownloadFileKind(Description, "文本文件")
        else -> DownloadFileKind(Description, "文件")
    }
}
