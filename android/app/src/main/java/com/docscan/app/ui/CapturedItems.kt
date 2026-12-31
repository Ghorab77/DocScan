package com.docscan.app.ui

/** Where a captured shot is held: finished pages, sides of ID cards, shots of a long page. */
internal enum class Held { PAGES, ID, LONG }

/** One thing to look at again: [count] entries of its list from [from] (a book spread is two pages). */
internal data class CapturedItem(val kind: Held, val from: Int, val count: Int = 1)

/** A shot taken again goes back to where the old one was: entry [at] of its list. */
internal data class Slot(val kind: Held, val at: Int)

/**
 * The captured shots in the order they are saved: pages, ID cards, the long page. Pages next to each
 * other made from one photo ([photos], one entry a page) are one shot.
 */
internal fun capturedItems(photos: List<Any>, idShots: Int, longShots: Int): List<CapturedItem> {
    val items = ArrayList<CapturedItem>()
    var from = 0
    while (from < photos.size) {
        var end = from + 1
        while (end < photos.size && photos[end] == photos[from]) end++
        items += CapturedItem(Held.PAGES, from, end - from)
        from = end
    }
    for (i in 0 until idShots) items += CapturedItem(Held.ID, i)
    for (i in 0 until longShots) items += CapturedItem(Held.LONG, i)
    return items
}

/** [list] with [added] in the place [slot] keeps for it, else at the end. */
internal fun <T> inPlace(list: List<T>, added: List<T>, slot: Slot?, kind: Held): List<T> {
    val at = if (slot?.kind == kind) slot.at.coerceAtMost(list.size) else list.size
    return list.subList(0, at) + added + list.subList(at, list.size)
}
