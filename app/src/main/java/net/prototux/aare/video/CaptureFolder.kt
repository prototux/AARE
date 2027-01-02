package net.prototux.aare.video

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import net.prototux.aare.DiagLog
import net.prototux.aare.Settings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Where car screenshots and recordings end up: AARE's own folder (no permission needed), or a
 * folder the user picked with the system's folder picker (a document tree AARE keeps access to,
 * no storage permission). Captures are written to AARE's folder first, then moved; if the move
 * fails (the folder was deleted, access was taken back), the file stays where it is.
 */
object CaptureFolder {
    /** The picked folder, or null for AARE's own. */
    fun chosen(context: Context): Uri? = Settings(context).video.captureFolder?.let(Uri::parse)

    /**
     * Keeps access to [tree] across restarts and makes it the folder; null goes back to AARE's own.
     * False if the folder's app won't let AARE keep access: the folder in use doesn't change.
     */
    fun choose(context: Context, tree: Uri?): Boolean {
        val settings = Settings(context)
        val resolver = context.contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        if (tree != null) runCatching { resolver.takePersistableUriPermission(tree, flags) }.onFailure {
            DiagLog.add("car capture: can't keep access to the chosen folder (${it.javaClass.simpleName})")
            return false
        }
        // Let go of the old folder, so AARE doesn't hold on to folders it no longer uses.
        settings.video.captureFolder?.let { old -> if (old != tree?.toString()) runCatching { resolver.releasePersistableUriPermission(Uri.parse(old), flags) } }
        settings.video.captureFolder = tree?.toString()
        return true
    }

    /** A short name for [tree], such as "Movies/AARE" (the path in its storage). */
    fun label(tree: Uri): String =
        runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()?.let(::treeLabel) ?: tree.toString()

    /**
     * Moves [file] to the picked folder, if there is one; call off the main thread. Returns where
     * it is now, for the message on screen: "<folder>/<name>", or the name in AARE's folder. Not for
     * the connection log, nor are the errors' own texts, which name the folder: people post that log.
     */
    fun deliver(context: Context, file: File, mime: String): String {
        val tree = chosen(context) ?: return file.name
        return runCatching {
            if (!copyFits(DocumentsContract.getTreeDocumentId(tree), file.length(), file.usableSpace)) {
                DiagLog.add("car capture: no room on the phone to move ${file.name} to the chosen folder; it's in AARE's folder")
                return file.name
            }
            val resolver = context.contentResolver
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val doc = DocumentsContract.createDocument(resolver, parent, mime, file.name) ?: error("the folder refused a new file")
            try {
                (resolver.openOutputStream(doc) ?: error("the folder gave no way to write")).use { out -> file.inputStream().use { it.copyTo(out) } }
            } catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, doc) }
                throw e
            }
            file.delete()
            deliveredLabel(label(tree), file.name)
        }.getOrElse {
            DiagLog.add("car capture: couldn't save ${file.name} to the chosen folder (${it.javaClass.simpleName}); it's in AARE's folder")
            file.name
        }
    }
}

/** A folder's tree document id ("primary:Movies/AARE") as a short name: the path, or the storage for its root. */
internal fun treeLabel(treeDocumentId: String): String =
    treeDocumentId.substringAfter(':').ifEmpty { treeDocumentId.substringBefore(':') }

/**
 * Whether moving a file of [size] bytes leaves the phone some space: a move is a copy first, so on
 * the phone's own storage ("primary:", where AARE's folder is) the file takes its size twice for a
 * while. Other storage (a card, a cloud folder) doesn't count against [usable], the phone's free space.
 */
internal fun copyFits(treeDocumentId: String, size: Long, usable: Long): Boolean =
    !treeDocumentId.startsWith("primary:") || usable - size >= 100_000_000L

/** Display path for a saved capture: "<folder>/<file>" when delivered to a picked folder, else just the file name. */
internal fun deliveredLabel(folderLabel: String?, fileName: String): String =
    if (folderLabel.isNullOrBlank()) fileName else "$folderLabel/$fileName"

/** A capture's file name, "car-<date>-<time with ms>.<ext>": two in the same second don't collide. */
internal fun captureFileName(ext: String, at: Date = Date()): String =
    "car-" + SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(at) + ".$ext"
