package com.docscan.app.data

import android.content.Context
import android.net.Uri
import com.docscan.app.image.PageStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPasswordException : Exception("Wrong password or damaged backup file")

/**
 * Encrypted backup of every document, page photo, text and signature.
 * File layout: "DSBK1" | salt (16) | iv (16) | AES-256-CTR(zip) | HMAC-SHA256 (32) over everything before it.
 * Keys come from the password with PBKDF2-HMAC-SHA256 (200,000 rounds). Nothing leaves the phone
 * unless the user picks a place for the file.
 */
class Backup(private val context: Context, private val dao: DocDao, private val store: PageStore) {
    private val magic = "DSBK1".toByteArray()

    private fun keys(password: String, salt: ByteArray): Pair<SecretKeySpec, SecretKeySpec> {
        val spec = PBEKeySpec(password.toCharArray(), salt, 200_000, 512)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes.copyOfRange(0, 32), "AES") to SecretKeySpec(bytes.copyOfRange(32, 64), "HmacSHA256")
    }

    suspend fun export(password: String, target: Uri): Int {
        val docs = dao.allDocuments()
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val (encKey, macKey) = keys(password, salt)
        val mac = Mac.getInstance("HmacSHA256").apply { init(macKey) }
        val raw = context.contentResolver.openOutputStream(target, "w") ?: error("Cannot write the backup file")
        raw.use { fileOut ->
            val header = magic + salt + iv
            fileOut.write(header); mac.update(header)
            val macOut = object : FilterOutputStream(fileOut) {
                override fun write(b: Int) { out.write(b); mac.update(b.toByte()) }
                override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); mac.update(b, off, len) }
                override fun close() { flush() } // keep the file open for the MAC
            }
            val cipher = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, encKey, IvParameterSpec(iv)) }
            ZipOutputStream(CipherOutputStream(macOut, cipher)).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest(docs).toString().toByteArray())
                zip.closeEntry()
                for (doc in docs) for (p in doc.pages) {
                    // The kept curved photos (and their corners) go too, so Undo of Uncurl survives a restore.
                    val kept = store.folder(p.id).listFiles { f -> f.name.startsWith("source_curved") }?.toList().orEmpty()
                    for (f in listOf(store.source(p.id), store.rendered(p.id), store.thumb(p.id)) + kept) {
                        if (!f.exists()) continue
                        zip.putNextEntry(ZipEntry("pages/${p.id}/${f.name}"))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                for (sig in store.signatureIds()) {
                    zip.putNextEntry(ZipEntry("signatures/$sig.png"))
                    store.signature(sig).inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            fileOut.write(mac.doFinal())
        }
        return docs.size
    }

    private fun manifest(docs: List<DocumentWithPages>) = JSONObject().put("version", 1).put("documents", JSONArray().apply {
        for (d in docs) put(JSONObject()
            .put("title", d.document.title).put("createdAt", d.document.createdAt)
            .put("updatedAt", d.document.updatedAt).put("tags", d.document.tags).put("folder", d.document.folder)
            .put("pages", JSONArray().apply {
                for (p in d.orderedPages) put(JSONObject()
                    .put("id", p.id).put("position", p.position).put("filter", p.filter).put("rotation", p.rotation)
                    .put("ocrText", p.ocrText).put("ocrJson", p.ocrJson ?: JSONObject.NULL)
                    .put("quad", p.quad ?: JSONObject.NULL).put("markup", p.markup ?: JSONObject.NULL)
                    .put("brightness", p.brightness).put("contrast", p.contrast)
                    .put("cleanup", p.cleanup ?: JSONObject.NULL)
                    .put("soft", p.soft))
            }))
    })

    /** Adds the documents in the backup to the library (existing documents are kept). Returns how many. */
    suspend fun restore(password: String, source: Uri): Int {
        val tmp = File(context.cacheDir, "restore.bin")
        val work = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            (context.contentResolver.openInputStream(source) ?: error("Cannot read the file")).use { input ->
                tmp.outputStream().use { input.copyTo(it) }
            }
            val total = tmp.length()
            val headerLen = magic.size + 32
            if (total < headerLen + 32) throw WrongPasswordException()
            val header = ByteArray(headerLen)
            FileInputStream(tmp).use { it.readFully(header) }
            if (!header.copyOfRange(0, magic.size).contentEquals(magic)) throw WrongPasswordException()
            val salt = header.copyOfRange(magic.size, magic.size + 16)
            val iv = header.copyOfRange(magic.size + 16, magic.size + 32)
            val (encKey, macKey) = keys(password, salt)
            val bodyLen = total - 32

            // 1. Check the MAC before using anything.
            val mac = Mac.getInstance("HmacSHA256").apply { init(macKey) }
            val expected = ByteArray(32)
            FileInputStream(tmp).use { input ->
                val buf = ByteArray(64 * 1024)
                var left = bodyLen
                while (left > 0) {
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) break
                    mac.update(buf, 0, n); left -= n
                }
                input.readFully(expected)
            }
            if (!MessageDigest.isEqual(mac.doFinal(), expected)) throw WrongPasswordException()

            // 2. Decrypt and unzip.
            val cipher = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.DECRYPT_MODE, encKey, IvParameterSpec(iv)) }
            FileInputStream(tmp).use { input ->
                input.skipFully(headerLen.toLong())
                ZipInputStream(CipherInputStream(LimitedInput(input, bodyLen - headerLen), cipher)).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        val out = File(work, e.name)
                        if (!out.canonicalPath.startsWith(work.canonicalPath + File.separator)) continue
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it) }
                    }
                }
            }

            // 3. Add to the library with fresh ids.
            val manifest = JSONObject(File(work, "manifest.json").readText())
            File(work, "signatures").listFiles()?.forEach { f ->
                val target = store.signature(f.nameWithoutExtension)
                if (!target.exists()) f.copyTo(target)
            }
            val docs = manifest.getJSONArray("documents")
            for (i in 0 until docs.length()) {
                val d = docs.getJSONObject(i)
                val docId = dao.insertDocument(DocumentEntity(
                    title = d.getString("title"), createdAt = d.getLong("createdAt"),
                    updatedAt = d.getLong("updatedAt"), tags = d.optString("tags"), folder = d.optString("folder"),
                ))
                val pages = d.getJSONArray("pages")
                val list = (0 until pages.length()).map { k ->
                    val p = pages.getJSONObject(k)
                    val oldId = p.getString("id")
                    val newId = UUID.randomUUID().toString()
                    File(work, "pages/$oldId").listFiles()?.forEach { f -> f.copyTo(File(store.folder(newId), f.name), overwrite = true) }
                    PageEntity(
                        id = newId, documentId = docId, position = p.getInt("position"),
                        filter = p.getString("filter"), rotation = p.getInt("rotation"),
                        ocrText = p.optString("ocrText"),
                        ocrJson = p.optStringOrNull("ocrJson"), quad = p.optStringOrNull("quad"), markup = p.optStringOrNull("markup"),
                        brightness = p.optInt("brightness"), contrast = p.optInt("contrast"),
                        cleanup = p.optStringOrNull("cleanup"),
                        soft = p.optBoolean("soft"),
                    )
                }
                dao.insertPages(list)
            }
            return docs.length()
        } finally {
            tmp.delete()
            work.deleteRecursively()
        }
    }

    private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else optString(key)

    private fun InputStream.readFully(b: ByteArray) {
        var off = 0
        while (off < b.size) {
            val n = read(b, off, b.size - off)
            if (n < 0) throw WrongPasswordException()
            off += n
        }
    }

    private fun InputStream.skipFully(n: Long) {
        var left = n
        while (left > 0) {
            val s = skip(left)
            if (s <= 0) { if (read() < 0) return; left-- } else left -= s
        }
    }

    private class LimitedInput(private val inner: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int = if (left <= 0) -1 else inner.read().also { if (it >= 0) left-- }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = inner.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
    }

}
