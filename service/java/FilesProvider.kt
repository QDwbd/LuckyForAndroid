package lucky.service

import android.database.Cursor
import android.database.MatrixCursor
import android.os.Build
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import lucky.common.util.PatternFileName
import lucky.service.document.*
import kotlinx.coroutines.runBlocking
import java.io.FileNotFoundException
import android.provider.DocumentsContract.Document as D

class FilesProvider : DocumentsProvider() {
    companion object {
        private const val DEFAULT_ROOT_ID = "0"

        private val DEFAULT_DOCUMENT_COLUMNS = arrayOf(
            D.COLUMN_DOCUMENT_ID,
            D.COLUMN_DISPLAY_NAME,
            D.COLUMN_MIME_TYPE,
            D.COLUMN_LAST_MODIFIED,
            D.COLUMN_SIZE,
            D.COLUMN_FLAGS
        )
        private val DEFAULT_ROOT_COLUMNS = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_DOCUMENT_ID
        )

        private val FLAG_VIRTUAL: Int =
            if (Build.VERSION.SDK_INT >= 24) D.FLAG_VIRTUAL_DOCUMENT else 0
    }

    private val picker: Picker by lazy {
        Picker(context!!)
    }

    override fun openDocument(
        documentId: String?,
        mode: String?,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val m = ParcelFileDescriptor.parseMode(mode)

        return runBlocking {
            val path = Paths.resolve(documentId ?: "/")

            val document = picker.pick(path, mode?.requestWrite ?: true)

            require(document is FileDocument) {
                throw FileNotFoundException("invalid path $documentId")
            }

            ParcelFileDescriptor.open(document.file, m)
        }
    }

    override fun deleteDocument(documentId: String?) {
        val documentPath = documentId ?: "/"

        runBlocking {
            val path = Paths.resolve(documentPath)

            if (path.relative == null)
                throw IllegalArgumentException("invalid path $documentId")

            val document = picker.pick(path, true)

            require(document is FileDocument) {
                throw FileNotFoundException("invalid path $documentId")
            }

            if (document.file.exists() && !document.file.deleteRecursively())
                throw FileNotFoundException("unable to delete $documentId")
        }
    }

    override fun renameDocument(documentId: String?, displayName: String?): String {
        val name = displayName ?: ""

        if (!PatternFileName.matches(name))
            throw IllegalArgumentException("invalid name $displayName")

        return runBlocking {
            val path = Paths.resolve(documentId ?: "/")

            if (path.relative == null)
                throw IllegalArgumentException("unable to rename $documentId")

            val document = picker.pick(path, true)

            require(document is FileDocument) {
                throw IllegalArgumentException("unable to rename $document")
            }

            val parent = document.file.parentFile

            require(parent != null) {
                throw IllegalArgumentException("unable to rename $document")
            }

            val target = parent.resolve(name)

            if (target.exists() || !document.file.renameTo(target))
                throw FileNotFoundException("unable to rename $documentId")

            path.copy(relative = path.relative.dropLast(1) + name).toString()
        }
    }

    override fun queryChildDocuments(
        parentDocumentId: String?,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        return runBlocking {
            try {
                val doc = parentDocumentId ?: "/"
                val path = Paths.resolve(doc)
                val documents = picker.list(path)

                MatrixCursor(resolveDocumentProjection(projection)).apply {
                    val columns = resolveDocumentProjection(projection)

                    documents.forEach {
                        val row = newRow().applyDocument(it, columns)

                        if (D.COLUMN_DOCUMENT_ID in columns)
                            row.add(D.COLUMN_DOCUMENT_ID, "$doc/${it.id}")
                    }
                }
            } catch (e: Exception) {
                MatrixCursor(resolveDocumentProjection(projection))
            }
        }
    }

    override fun queryDocument(documentId: String?, projection: Array<out String>?): Cursor {
        return runBlocking {
            try {
                val doc = documentId ?: "/"
                val path = Paths.resolve(doc)
                val document = picker.pick(path, false)

                val columns = resolveDocumentProjection(projection)

                MatrixCursor(columns).apply {
                    val row = newRow().applyDocument(document, columns)

                    if (D.COLUMN_DOCUMENT_ID in columns)
                        row.add(D.COLUMN_DOCUMENT_ID, doc)
                }
            } catch (e: Exception) {
                MatrixCursor(resolveDocumentProjection(projection))
            }
        }
    }

    override fun onCreate(): Boolean {
        return true
    }

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val flags = Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_IS_CHILD

        val columns = projection ?: DEFAULT_ROOT_COLUMNS

        return MatrixCursor(columns).apply {
            newRow().apply {
                if (Root.COLUMN_ROOT_ID in columns) add(Root.COLUMN_ROOT_ID, DEFAULT_ROOT_ID)
                if (Root.COLUMN_FLAGS in columns) add(Root.COLUMN_FLAGS, flags)
                if (Root.COLUMN_ICON in columns) add(Root.COLUMN_ICON, R.drawable.ic_logo_service)
                if (Root.COLUMN_TITLE in columns)
                    add(Root.COLUMN_TITLE, context!!.getString(R.string.lucky_for_android))
                if (Root.COLUMN_SUMMARY in columns)
                    add(Root.COLUMN_SUMMARY, context!!.getString(R.string.profiles_and_providers))
                if (Root.COLUMN_DOCUMENT_ID in columns) add(Root.COLUMN_DOCUMENT_ID, "/")
                if (Root.COLUMN_MIME_TYPES in columns) add(Root.COLUMN_MIME_TYPES, D.MIME_TYPE_DIR)
            }
        }
    }

    override fun isChildDocument(parentDocumentId: String?, documentId: String?): Boolean {
        if (parentDocumentId == null || documentId == null)
            return false

        if (documentId == parentDocumentId)
            return false

        return if (parentDocumentId.endsWith("/"))
            documentId.startsWith(parentDocumentId)
        else
            documentId.startsWith("$parentDocumentId/")
    }

    private fun MatrixCursor.RowBuilder.applyDocument(
        document: Document,
        columns: Array<out String>
    ): MatrixCursor.RowBuilder {
        var flags = 0

        document.flags.forEach {
            flags = when (it) {
                Flag.Writable -> flags or D.FLAG_SUPPORTS_WRITE
                Flag.Deletable -> flags or D.FLAG_SUPPORTS_DELETE
                Flag.Virtual -> flags or FLAG_VIRTUAL
            }
        }

        if (D.COLUMN_DISPLAY_NAME in columns) add(D.COLUMN_DISPLAY_NAME, document.name)
        if (D.COLUMN_MIME_TYPE in columns) add(D.COLUMN_MIME_TYPE, document.mimeType)
        if (D.COLUMN_LAST_MODIFIED in columns) add(D.COLUMN_LAST_MODIFIED, document.updatedAt)
        if (D.COLUMN_SIZE in columns) add(D.COLUMN_SIZE, document.size)
        if (D.COLUMN_FLAGS in columns) add(D.COLUMN_FLAGS, flags)

        return this
    }

    private fun resolveDocumentProjection(projection: Array<out String>?): Array<out String> {
        return projection ?: DEFAULT_DOCUMENT_COLUMNS
    }

    private val String.requestWrite: Boolean
        get() {
            return contains("w", ignoreCase = true)
        }
}