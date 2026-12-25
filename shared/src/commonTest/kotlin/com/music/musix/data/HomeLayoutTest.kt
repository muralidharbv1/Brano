package com.music.musix.data

import com.music.musix.data.model.HomeShelf
import com.music.musix.data.model.ShelfItem
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeLayoutTest {
    private fun shelves(vararg titles: String) = titles.map { HomeShelf(it, emptyList()) }
    private fun List<HomeShelf>.titles() = map { it.title }

    @Test fun untouchedFeedKeepsItsOrder() =
        assertEquals(listOf("A", "B", "C"), shelves("A", "B", "C").arrangedForHome(emptyList(), emptySet()).titles())

    @Test fun savedOrderFirstHiddenDroppedNewOnesAfter() = assertEquals(
        listOf("C", "A", "D", "E"),
        shelves("A", "B", "C", "D", "E").arrangedForHome(listOf("C", "A", "B"), setOf("B")).titles(),
    )

    @Test fun rowsSharingOneKeyStayTogether() {
        val feed = shelves("A") + listOf(
            HomeShelf("Made For You", emptyList(), sectionKey = "shared:key"),
            HomeShelf("Daily mixes", emptyList(), sectionKey = "shared:key"),
        ) + shelves("B")
        assertEquals(
            listOf("B", "Made For You", "Daily mixes", "A"),
            feed.arrangedForHome(listOf("B", "shared:key", "A"), emptySet()).titles(),
        )
        assertEquals(listOf("A", "B"), feed.arrangedForHome(emptyList(), setOf("shared:key")).titles())
    }

    @Test fun layaRowsAreListedEvenWhenHomeLacksThem() = assertEquals(
        listOf("A") + LAYA_SECTIONS + "B",
        shelves("A", "B").homeSectionKeys(emptyList()),
    )

    @Test fun mergeKeepsSectionsTheFeedIsNotOffering() =
        assertEquals(listOf("B", "A", "X"), mergedHomeOrder(listOf("B", "A"), listOf("A", "X", "B")))

    private fun item(id: String) = ShelfItem(title = id, subtitle = "", thumbnailUrl = null, videoId = null, browseId = id)

    @Test fun yourPlaylistsRowIsAddedAfterTheLeadShelf() {
        val feed = shelves("Lead", "Rest")
        val mine = listOf(item("p1"), item("p2"))
        val out = feed.withYourPlaylists(mine, "Your playlists")
        assertEquals(listOf("Lead", "Your playlists", "Rest"), out.titles())
        assertEquals(mine, out[1].items)
        assertEquals(YOUR_PLAYLISTS_SECTION, out[1].sectionKey)
    }

    @Test fun duplicateFeedPlaylistsAreDroppedForTheLibraryRow() {
        val dup = HomeShelf("Playlists", listOf(item("p1"), item("p2"), item("p3")))
        val feed = shelves("Lead") + dup + shelves("Rest")
        val out = feed.withYourPlaylists(listOf(item("p1"), item("p2"), item("pX")), "Your playlists")
        assertEquals(listOf("Lead", "Your playlists", "Rest"), out.titles())
    }

    @Test fun noLibraryPlaylistsLeavesTheFeedUntouched() =
        assertEquals(listOf("Lead", "Rest"), shelves("Lead", "Rest").withYourPlaylists(emptyList(), "Your playlists").titles())
}
