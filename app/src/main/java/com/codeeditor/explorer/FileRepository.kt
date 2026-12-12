package com.codeeditor.explorer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.IOException

class FileTooLargeException(val sizeBytes: Long, val limitBytes: Long) :
    IOException("File is too large to open (limit ${limitBytes / 1024 / 1024} MB)")

class BinaryFileException : IOException("This looks like a binary file and cannot be edited as text")

class LoadedText(val text: String, val crlf: Boolean)

data class FileNode(
    val uri: Uri,
    val parentUri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val depth: Int = 0,
    val expanded: Boolean = false
)

/** All file access goes through the Storage Access Framework (content URIs). */
class FileRepository(private val context: Context) {
    private val resolver get() = context.contentResolver

    fun takePermission(uri: Uri) {
        try {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
                // Not every provider supports persistable grants; access lasts for this session only.
            }
        }
    }

    fun displayName(uri: Uri): String {
        try {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val n = c.getString(0)
                        if (!n.isNullOrEmpty()) return n
                    }
                }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "untitled"
    }

    fun readText(uri: Uri, maxBytes: Long = MAX_FILE_BYTES): LoadedText {
        val input = resolver.openInputStream(uri) ?: throw IOException("Cannot open file")
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val r = stream.read(buf)
                if (r < 0) break
                total += r
                if (total > maxBytes) throw FileTooLargeException(total, maxBytes)
                out.write(buf, 0, r)
            }
            val bytes = out.toByteArray()
            val probe = minOf(bytes.size, 8192)
            for (i in 0 until probe) if (bytes[i] == 0.toByte()) throw BinaryFileException()
            var text = String(bytes, Charsets.UTF_8)
            if (text.startsWith("\uFEFF")) text = text.substring(1)
            val crlf = text.contains("\r\n")
            if (text.indexOf('\r') >= 0) text = text.replace("\r\n", "\n").replace('\r', '\n')
            LoadedText(text, crlf)
        }
    }

    fun writeText(uri: Uri, text: String) {
        val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open file for writing")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    fun rootDocUri(treeUri: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))

    fun listChildren(treeUri: Uri, parentDocUri: Uri): List<FileNode> {
        val parentId = DocumentsContract.getDocumentId(parentDocUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val result = ArrayList<FileNode>()
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val mime = c.getString(2)
                result.add(
                    FileNode(
                        uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id),
                        parentUri = parentDocUri,
                        name = name,
                        isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    )
                )
            }
        }
        return result.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    }

    fun createFile(parentDocUri: Uri, name: String): Uri =
        DocumentsContract.createDocument(resolver, parentDocUri, "application/octet-stream", name)
            ?: throw IOException("The storage provider refused to create \"$name\"")

    fun createFolder(parentDocUri: Uri, name: String): Uri =
        DocumentsContract.createDocument(resolver, parentDocUri, DocumentsContract.Document.MIME_TYPE_DIR, name)
            ?: throw IOException("The storage provider refused to create folder \"$name\"")

    fun rename(docUri: Uri, newName: String): Uri =
        DocumentsContract.renameDocument(resolver, docUri, newName)
            ?: throw IOException("The storage provider refused to rename")

    fun delete(docUri: Uri) {
        if (!DocumentsContract.deleteDocument(resolver, docUri)) throw IOException("Delete failed")
    }

    /** Copies [source] into the folder [parentDocUri]; returns the new document. */
    fun importInto(parentDocUri: Uri, source: Uri): Uri {
        val name = displayName(source)
        val dest = createFile(parentDocUri, name)
        val input = resolver.openInputStream(source) ?: throw IOException("Cannot read the selected file")
        val output = resolver.openOutputStream(dest, "wt") ?: throw IOException("Cannot write the copy")
        input.use { i -> output.use { o -> i.copyTo(o) } }
        return dest
    }

    companion object {
        const val MAX_FILE_BYTES = 2L * 1024 * 1024
    }
}
