package com.docscan.app.data

import com.docscan.app.image.Quad
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The scan being made, noted next to its photos after every change. When Android ends the app in the middle,
 * the pages are offered back on the next start. The two sides of an ID card and the shots of a long page are
 * only in memory until they are joined, so those are not in it.
 * [docId]: the open document the pages were for, or null. [modes]: the scan modes used. [mode]: the one in use.
 */
class KeptScan(val docId: Long?, val modes: List<String>, val pages: List<NewPage>, val mode: String? = null) {
    companion object {
        private const val NOTE = "scan.json"

        /** Notes the scan; one without pages removes the note. */
        @Synchronized fun write(dir: File, scan: KeptScan) {
            if (scan.pages.isEmpty()) { clear(dir); return }
            val json = JSONObject().put("doc", scan.docId ?: JSONObject.NULL).put("modes", JSONArray(scan.modes)).put("mode", scan.mode ?: JSONObject.NULL)
                .put("pages", JSONArray().apply {
                    for (p in scan.pages) put(
                        JSONObject().put("photo", p.photo.name).put("quad", p.quad?.toJson() ?: JSONObject.NULL)
                            .put("rotation", p.rotation).put("soft", p.soft).put("look", p.look?.name ?: JSONObject.NULL)
                            .put("placed", p.placed),
                    )
                })
            // Written beside it and swapped in, so a note cut off halfway never replaces a good one.
            val next = File(dir, "$NOTE.new")
            next.writeText(json.toString())
            if (!next.renameTo(File(dir, NOTE))) next.delete()
        }

        @Synchronized fun clear(dir: File) { File(dir, NOTE).delete() }

        /** The noted scan with the pages whose photo is still there; null when there is none. */
        @Synchronized fun read(dir: File): KeptScan? = runCatching {
            val file = File(dir, NOTE)
            if (!file.exists()) return null
            val json = JSONObject(file.readText())
            val modes = json.getJSONArray("modes").let { a -> List(a.length()) { a.getString(it) } }
            val list = json.getJSONArray("pages")
            val pages = (0 until list.length()).mapNotNull { i ->
                val p = list.getJSONObject(i)
                val photo = File(dir, File(p.getString("photo")).name)
                if (!photo.isFile || photo.length() == 0L) return@mapNotNull null
                NewPage(
                    photo, if (p.isNull("quad")) null else Quad.fromJson(p.getString("quad")),
                    rotation = p.getInt("rotation"), soft = p.getBoolean("soft"),
                    look = ScanFilter.entries.find { it.name == p.optString("look") }, placed = p.getBoolean("placed"),
                )
            }
            val mode = if (json.isNull("mode")) null else json.getString("mode")
            if (pages.isEmpty()) null else KeptScan(if (json.isNull("doc")) null else json.getLong("doc"), modes, pages, mode)
        }.getOrNull()

        /** Deletes every photo in [dir] older than [before] that no noted scan needs. */
        fun sweep(dir: File, before: Long) {
            val needed = read(dir)?.pages.orEmpty().map { it.photo.name }.toSet() + NOTE
            dir.listFiles()?.forEach { if (it.name !in needed && it.lastModified() < before) it.delete() }
        }
    }
}
