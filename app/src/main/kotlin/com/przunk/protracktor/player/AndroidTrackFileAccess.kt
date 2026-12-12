// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import com.przunk.protracktor.engine.NativeEngine
import com.przunk.protracktor.net.Lha
import com.przunk.protracktor.net.RemoteFiles
import com.przunk.protracktor.net.allowReadFailure
import com.przunk.protracktor.net.readWithin

/** Blocking document/LHA operations stay on the caller's chosen IO, scan or archive dispatcher. */
internal class AndroidTrackFileAccess(
    private val resolver: ContentResolver,
    private val remoteFiles: RemoteFiles,
) : TrackFiles.Access {
    override suspend fun fetch(url: String) = remoteFiles.fetch(url)
    override suspend fun fetchBounded(url: String, maxBytes: Int) = remoteFiles.fetchBounded(url, maxBytes)
    override fun cachedBytes(url: String, maxBytes: Int) = remoteFiles.cachedBytes(url, maxBytes)
    override fun ampModuleId(path: String) = remoteFiles.ampModuleIds.idFor(path)
    override fun ampVblank(path: String) = remoteFiles.ampVblank.has(path)

    override suspend fun readArchive(catalogueId: String, entry: String) =
        remoteFiles.readFromArchive(catalogueId, entry)
    override suspend fun readArchiveBounded(catalogueId: String, entry: String, maxBytes: Int) =
        remoteFiles.readFromArchive(catalogueId, entry, maxBytes)

    override fun readDocument(id: String): ByteArray? = runCatching {
        resolver.openInputStream(Uri.parse(id))?.use { it.readBytes() }
    }.getOrNull()

    override fun readDocumentCompanions(id: String): List<Pair<String, ByteArray>> =
        siblingDocuments(Uri.parse(id)).mapNotNull { (name, uri) ->
            runCatching {
                resolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()?.let { name to it }
        }

    override fun usfLibraryNames(bytes: ByteArray) = NativeEngine.usfLibraryNames(bytes)

    override fun readDocumentSibling(id: String, name: String, maxBytes: Int): ByteArray? = allowReadFailure {
        val uri = Uri.parse(id)
        val documentId = DocumentsContract.getDocumentId(uri)
        val externalStorage = uri.authority == "com.android.externalstorage.documents"
        val storageDirectory = documentId.substringBeforeLast('/', documentId.substringBefore(':') + ":")
        if (!DocumentsContract.isTreeUri(uri)) {
            if (!externalStorage) return null
            // A multi-select picker grants the files individually. Use only a granted sibling.
            val siblingId = storageDirectory + (if (storageDirectory.endsWith(':')) "" else "/") + name
            val sibling = resolver.persistedUriPermissions.firstOrNull {
                it.isReadPermission && it.uri.authority == uri.authority &&
                    runCatching { DocumentsContract.getDocumentId(it.uri) }.getOrNull()
                        .equals(siblingId, ignoreCase = true)
            }?.uri ?: return null
            return readDocumentBounded(sibling, maxBytes)
        }
        val treeId = DocumentsContract.getTreeDocumentId(uri)
        val tree = DocumentsContract.buildTreeDocumentUri(uri.authority, treeId)
        val parentId = if (externalStorage) {
            storageDirectory
        } else {
            val path = DocumentsContract.findDocumentPath(resolver, uri)?.path ?: return null
            path.getOrNull(path.lastIndex - 1) ?: return null
        }
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { cursor ->
            var foldedMatch: String? = null
            while (cursor.moveToNext()) {
                val displayName = cursor.getString(1)
                val sibling = cursor.getString(0)
                if (displayName == name) {
                    foldedMatch = sibling
                    break
                }
                if (displayName.equals(name, ignoreCase = true)) foldedMatch = sibling
            }
            foldedMatch?.let { readDocumentBounded(DocumentsContract.buildDocumentUriUsingTree(tree, it), maxBytes) }
        }
    }

    private fun readDocumentBounded(uri: Uri, maxBytes: Int): ByteArray? =
        resolver.openInputStream(uri)?.use { it.readWithin(maxBytes) }

    fun readLocalWithin(id: String, maxBytes: Int): ByteArray? = allowReadFailure {
        readDocumentBounded(Uri.parse(id), maxBytes)
    }

    override fun decodeFileName(name: String): String = Uri.decode(name)

    override fun extractLha(archive: ByteArray, member: String): ByteArray? = Lha.extract(archive, member)

    override fun reportMissingMember(archiveUrl: String, member: String) {
        android.util.Log.w("Protracktor", "UnExoticA: $member is not in ${archiveUrl}")
    }

    /**
     * The companions of a document in a granted folder, as (name, uri).
     *
     * **Best effort, and it says so.** The external-storage provider gives documents ids that are
     * paths — `primary:Music/TFMX/mdat.unicorn` — so the sibling is the same id with the last
     * segment renamed. Other providers give opaque ids with nothing to rename, and there this finds
     * nothing: the tune opens alone and UADE refuses it, rather than this walking a whole folder
     * tree on every play to look.
     */
    private fun siblingDocuments(uri: Uri): List<Pair<String, Uri>> = runCatching {
        val documentId = DocumentsContract.getDocumentId(uri)
        val treeId = DocumentsContract.getTreeDocumentId(uri)
        val tree = DocumentsContract.buildTreeDocumentUri(uri.authority, treeId)
        Companions.siblingPaths(documentId).map { siblingId ->
            siblingId.substringAfterLast('/').substringAfterLast(':') to
                DocumentsContract.buildDocumentUriUsingTree(tree, siblingId)
        }
    }.getOrDefault(emptyList())
}
