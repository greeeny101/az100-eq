package dev.az100eq

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File

/** Getting presets out of the app as .toml files (same format as the Mac tool's eq/ folder). */
object Export {
    const val MIME = "application/toml"
    private const val AUTHORITY = "dev.az100eq.files"

    /** Share sheet for one preset file (Quick Share, email, Drive, …). */
    fun shareIntent(ctx: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(ctx, AUTHORITY, file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain") // most apps don't know application/toml; the file name keeps .toml
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "AZ100 EQ preset: ${file.name}")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Share ${file.name}")
    }

    private const val MAX_IMPORT = 64 * 1024

    /**
     * The .toml in an incoming share (ACTION_SEND: a file, or the TOML as text) or "open with" (ACTION_VIEW).
     * Null if the intent isn't one of those. Result: (file name, text).
     */
    fun readIncoming(ctx: Context, intent: Intent): Result<Pair<String, String>>? {
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_SEND -> intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            Intent.ACTION_VIEW -> intent.data
            else -> return null
        }
        return runCatching {
            if (uri == null) {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: error("nothing to import")
                return@runCatching (intent.getStringExtra(Intent.EXTRA_SUBJECT)?.substringAfterLast(' ') ?: "shared") to text
            }
            val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "shared"
            val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readNBytes(MAX_IMPORT + 1) }
            if (bytes.size > MAX_IMPORT) error("$name is too big for a preset")
            name to bytes.decodeToString()
        }
    }

    /** Write [text] to a document the user picked (Save as…). */
    fun writeDocument(ctx: Context, uri: Uri, text: String) {
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
    }

    /**
     * Write every file to the folder the user picked, replacing files of the same name.
     * Returns how many were written.
     */
    fun exportAll(ctx: Context, tree: Uri, files: List<File>): Int {
        val cr = ctx.contentResolver
        val dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir))
        val existing = HashMap<String, Uri>()
        cr.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null)?.use { c ->
            while (c.moveToNext()) existing[c.getString(1)] = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
        }
        var n = 0
        for (f in files) {
            val target = existing[f.name] ?: DocumentsContract.createDocument(cr, dir, MIME, f.name) ?: continue
            cr.openOutputStream(target, "wt")!!.use { out -> f.inputStream().use { it.copyTo(out) } }
            n++
        }
        return n
    }
}
