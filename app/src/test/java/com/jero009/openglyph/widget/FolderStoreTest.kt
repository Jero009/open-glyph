package com.jero009.openglyph.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP-B11 folder shortcut store: pure JSON round-trip on the PresetsStore pattern
 * (tolerant reader, 12-shortcut cap). Per-widget storage keyed by widget id.
 */
class FolderStoreTest {

    private fun s(pkg: String) = FolderShortcut(pkg, pkg)

    @Test fun roundTrip() {
        val list = listOf(s("a.mail"), s("b.maps"), s("c.notes"))
        assertEquals(list, FolderStore.decode(FolderStore.encode(list)))
    }

    @Test fun emptyListRoundTrips() {
        assertEquals(emptyList<FolderShortcut>(), FolderStore.decode(FolderStore.encode(emptyList())))
    }

    @Test fun capAtTwelve() {
        val many = (1..20).map { s("pkg$it") }
        assertEquals(12, FolderStore.encode(many).let(FolderStore::decode).size)
        assertEquals("pkg12", FolderStore.decode(FolderStore.encode(many)).last().pkg)
    }

    @Test fun malformedJson_readsEmpty() {
        assertEquals(emptyList<FolderShortcut>(), FolderStore.decode("not json at all"))
        assertEquals(emptyList<FolderShortcut>(), FolderStore.decode(""))
        assertEquals(emptyList<FolderShortcut>(), FolderStore.decode("[{\"p\":"))
    }

    @Test fun hostileEntries_areDroppedNotFatal() {
        val json = "[{\"p\":\"ok.pkg\",\"l\":\"OK\"},{\"l\":\"no package\"},\"junk\",null,{\"p\":\"b.pkg\",\"l\":\"B\"}]"
        val got = FolderStore.decode(json)
        assertEquals(2, got.size)
        assertEquals("ok.pkg", got[0].pkg)
        assertEquals("B", got[1].label)
    }

    @Test fun addAndRemove_arePureAndCapped() {
        val base = (1..12).map { s("pkg$it") }
        assertEquals(base, FolderStore.withAdd(base, s("new.pkg")))          // at cap: no change
        val short = base.take(5)
        assertEquals(6, FolderStore.withAdd(short, s("new.pkg")).size)
        assertEquals("new.pkg", FolderStore.withAdd(short, s("new.pkg")).last().pkg)
        val removed = FolderStore.without(short, 1)
        assertEquals(4, removed.size)
        assertEquals("pkg1", removed[0].pkg)
        assertEquals("pkg3", removed[1].pkg)
    }
}
