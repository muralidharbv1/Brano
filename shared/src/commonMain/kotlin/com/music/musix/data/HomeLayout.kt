package com.music.musix.data

import com.music.musix.data.model.HomeShelf
import com.music.musix.data.model.ShelfItem

/** Customize Home's keys for MusiX's own rows (see [HomeShelf.sectionKey]). */
const val YOUR_PLAYLISTS_SECTION = "MusiX:your_playlists"

/** MusiX's rows in their default order: always listed in Customize Home, whether or not Home has them right now. */
val LAYA_SECTIONS = listOf(YOUR_PLAYLISTS_SECTION)

/** What Customize Home calls this shelf: its [HomeShelf.sectionKey], else its title. */
val HomeShelf.homeKey: String get() = sectionKey ?: title

/**
 * Home's sections as Customize Home left them (Melo's Customize For You): the hidden ones dropped, the rest in the
 * saved [order]. A section the order has never seen (a new YouTube shelf, or one a continuation brought in) keeps
 * its place in the feed after the ordered ones — the sort is stable.
 */
fun List<HomeShelf>.arrangedForHome(order: List<String>, hidden: Set<String>): List<HomeShelf> {
    if (order.isEmpty() && hidden.isEmpty()) return this
    val rank = order.withIndex().associate { (index, key) -> key to index }
    return filterNot { it.homeKey in hidden }.sortedBy { rank[it.homeKey] ?: Int.MAX_VALUE }
}

/**
 * Every section Customize Home lists, in its order: what the feed offers right now, hidden ones too, plus MusiX's
 * own rows even when Home doesn't have them (no playlists yet) — they sit where the feed
 * puts them, after its lead shelf.
 */
fun List<HomeShelf>.homeSectionKeys(order: List<String>): List<String> {
    val feed = map { it.homeKey }.distinct()
    val listed = (feed.take(1) + LAYA_SECTIONS + feed.drop(1)).distinct()
    val rank = order.withIndex().associate { (index, key) -> key to index }
    return listed.sortedBy { rank[it] ?: Int.MAX_VALUE }
}

/**
 * The order to save after the sheet moved [shown] (what it lists now) into a new order. Sections it isn't listing
 * today keep their saved place after them, so they come back where they were left.
 */
fun mergedHomeOrder(shown: List<String>, saved: List<String>): List<String> =
    (shown + saved.filterNot { it in shown }).take(MAX_HOME_SECTIONS)

private const val MAX_HOME_SECTIONS = 200

/**
 * Home's "Your playlists" row: the account's playlists from the library feed,
 * added to a feed that carries no such row of its own. Any feed shelf whose
 * cards mostly match the library's is dropped in its place, so the row is
 * never drawn twice. Slotted after the lead shelf, as Customize Home lists
 * it. The title comes from the caller, in the app's language.
 */
fun List<HomeShelf>.withYourPlaylists(playlists: List<ShelfItem>, title: String): List<HomeShelf> {
    if (playlists.isEmpty()) return this
    val mine = playlists.distinctBy { it.browseId ?: it.title }
    val ids = mine.mapNotNullTo(HashSet()) { it.browseId }
    val cleaned = filter { shelf ->
        val items = shelf.items.filter { it.browseId != null }
        items.isEmpty() || ids.isEmpty() ||
            items.count { it.browseId in ids } < items.size / 2
    }
    val row = HomeShelf(title, mine, sourceBadges = true, sectionKey = YOUR_PLAYLISTS_SECTION)
    return cleaned.take(1) + row + cleaned.drop(1)
}
