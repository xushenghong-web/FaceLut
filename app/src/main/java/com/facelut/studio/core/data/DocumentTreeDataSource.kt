// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.Size
import java.io.OutputStream

/** 系统文件管理器选中的目录里的一张图片。 */
data class TreeImage(
    val documentId: String,
    val name: String,
    val uri: Uri,
    val mimeType: String,
)

/**
 * SAF 目录数据源：把用户授权 treeUri 下的文件映射给上层，避免 Repository 直接碰 ContentResolver。
 * 缩略图用系统 loadThumbnail（API 29+），低版本返回 null 让 UI 降级到占位图。
 */
class DocumentTreeDataSource(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver

    fun displayName(treeUri: Uri): String {
        val documentId = DocumentsContract.getTreeDocumentId(treeUri)
        val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        resolver.query(documentUri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0)
                if (!name.isNullOrBlank()) return name
            }
        }
        return documentId.substringAfterLast(':').ifBlank { documentId }
    }

    fun listImages(treeUri: Uri): List<TreeImage> {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val images = mutableListOf<TreeImage>()
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val mime = cursor.getString(2)
                val documentId = cursor.getString(0)
                if (mime == null || documentId == null || !mime.startsWith(IMAGE_MIME_PREFIX)) {
                    continue
                }
                val name = cursor.getString(1) ?: documentId
                val imageUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
                images += TreeImage(documentId, name, imageUri, mime)
            }
        }
        return images.sortedBy { it.name }
    }

    fun thumbnail(uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return resolver.loadThumbnail(uri, Size(THUMBNAIL_SIZE, THUMBNAIL_SIZE), null)
    }

    /** FR-001: display name of a Photo Picker document uri (for import dedup). */
    fun displayNameFor(uri: Uri): String = resolver.query(
        uri,
        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
        null, null, null,
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }.orEmpty().ifBlank { uri.lastPathSegment.orEmpty().ifBlank { uri.toString() } }

    /** FR-001: best-effort mime type of a Photo Picker document uri. */
    fun mimeTypeFor(uri: Uri): String = resolver.getType(uri).orEmpty()

    /** FR-009: creates a document inside the user-granted output tree. */
    fun createDocument(treeUri: Uri, displayName: String, mimeType: String): Uri {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
        return requireNotNull(DocumentsContract.createDocument(resolver, parent, mimeType, displayName)) {
            "cannot create output document: $displayName"
        }
    }

    /** FR-009: opens the SAF document for writing; caller must close it. */
    fun openOutput(uri: Uri): OutputStream = requireNotNull(resolver.openOutputStream(uri, WRITE_MODE)) {
        "cannot open output stream: $uri"
    }

    /** FR-017: names already present in the output tree, used to skip exported images. */
    fun existingNames(treeUri: Uri): Set<String> = listImages(treeUri).map { it.name }.toSet()

    companion object {
        private const val IMAGE_MIME_PREFIX = "image/"
        private const val THUMBNAIL_SIZE = 256
        private const val WRITE_MODE = "w"
    }
}
