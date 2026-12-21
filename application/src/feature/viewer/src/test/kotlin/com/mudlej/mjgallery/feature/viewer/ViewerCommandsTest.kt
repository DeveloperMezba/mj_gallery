package com.mudlej.mjgallery.feature.viewer

import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.domain.media.MediaCollectionMembership
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.COPY
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.DELETE_FOREVER
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.DETAILS
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.EDIT
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.FAVORITE
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.HIDE
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.LOCK
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.MOVE
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.OPEN_IN_ALBUM
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.PIN
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.RESTORE
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.SHARE
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.TRASH
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.UNFAVORITE
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.UNHIDE
import com.mudlej.mjgallery.feature.viewer.ViewerCommand.WALLPAPER
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ViewerCommandsTest {
    private val album = AlbumId("external_primary", "Pictures/Trips/")

    @Test fun `every gallery collection offers the island, and the menu holds every action`() {
        listOf(MediaCollectionMembership.Timeline, MediaCollectionMembership.Album(album)).forEach { membership ->
            assertEquals(ViewerCommands(listOf(SHARE, DETAILS, TRASH), listOf(SHARE, DETAILS, COPY, MOVE, HIDE, TRASH)),
                viewerCommands(membership, details = true, transfers = true, playing = false))
            assertEquals(ViewerCommands(emptyList(), listOf(SHARE, DETAILS, COPY, MOVE, HIDE, TRASH)),
                viewerCommands(membership, details = true, transfers = true, playing = true))
        }
        assertEquals(ViewerCommands(listOf(SHARE, TRASH), listOf(SHARE, HIDE, TRASH)),
            viewerCommands(MediaCollectionMembership.Timeline, details = false, transfers = false, playing = false))
    }

    @Test fun `a gallery photo can be set as wallpaper from the menu, but not from Hidden, Trash or Locked`() {
        listOf(MediaCollectionMembership.Timeline, MediaCollectionMembership.Album(album)).forEach { membership ->
            assertEquals(ViewerCommands(listOf(SHARE, DETAILS, TRASH), listOf(SHARE, DETAILS, WALLPAPER, COPY, MOVE, HIDE, TRASH)),
                viewerCommands(membership, details = true, transfers = true, playing = false, wallpaper = true))
        }
        listOf(MediaCollectionMembership.Hidden(), MediaCollectionMembership.Trash(), MediaCollectionMembership.Locked).forEach { membership ->
            val commands = viewerCommands(membership, details = true, transfers = true, playing = false, wallpaper = true)
            assertEquals(false, WALLPAPER in commands.island + commands.menu)
        }
    }

    @Test fun `a gallery item can be locked from the menu, and a locked item offers no action at all`() {
        listOf(MediaCollectionMembership.Timeline, MediaCollectionMembership.Album(album)).forEach { membership ->
            assertEquals(ViewerCommands(listOf(SHARE, DETAILS, TRASH), listOf(SHARE, DETAILS, COPY, MOVE, HIDE, LOCK, TRASH)),
                viewerCommands(membership, details = true, transfers = true, playing = false, lock = true))
        }
        listOf(MediaCollectionMembership.Hidden(), MediaCollectionMembership.Trash()).forEach { membership ->
            val commands = viewerCommands(membership, details = true, transfers = true, playing = false, lock = true)
            assertEquals(false, LOCK in commands.island + commands.menu)
        }
        for (playing in listOf(false, true)) assertEquals(ViewerCommands(emptyList(), emptyList()),
            viewerCommands(MediaCollectionMembership.Locked, details = true, transfers = true, playing = playing, edit = true, lock = true))
    }

    @Test fun `an editable gallery item offers Edit between Share and Details, and it joins the menu while a video plays`() {
        listOf(MediaCollectionMembership.Timeline, MediaCollectionMembership.Album(album)).forEach { membership ->
            assertEquals(ViewerCommands(listOf(SHARE, EDIT, DETAILS, TRASH), listOf(SHARE, EDIT, DETAILS, COPY, MOVE, HIDE, TRASH)),
                viewerCommands(membership, details = true, transfers = true, playing = false, edit = true))
            assertEquals(ViewerCommands(emptyList(), listOf(SHARE, EDIT, DETAILS, COPY, MOVE, HIDE, TRASH)),
                viewerCommands(membership, details = true, transfers = true, playing = true, edit = true))
        }
        assertEquals(ViewerCommands(listOf(SHARE, EDIT, TRASH), listOf(SHARE, EDIT, HIDE, TRASH)),
            viewerCommands(MediaCollectionMembership.Timeline, details = false, transfers = false, playing = false, edit = true))
    }

    @Test fun `Trash and Hidden never offer Edit`() {
        listOf(MediaCollectionMembership.Trash(), MediaCollectionMembership.Hidden(), MediaCollectionMembership.Hidden(album))
            .forEach { membership ->
                listOf(false, true).forEach { playing ->
                    val commands = viewerCommands(membership, details = true, transfers = true, playing = playing, edit = true)
                    assertEquals(false, EDIT in commands.island + commands.menu)
                }
            }
    }

    @Test fun `Hidden never offers Copy, Move or Hide, and only individually hidden items unhide`() {
        assertEquals(ViewerCommands(listOf(SHARE, DETAILS, UNHIDE), listOf(SHARE, DETAILS, UNHIDE)),
            viewerCommands(MediaCollectionMembership.Hidden(), details = true, transfers = true, playing = false))
        assertEquals(ViewerCommands(emptyList(), listOf(SHARE, DETAILS, UNHIDE)),
            viewerCommands(MediaCollectionMembership.Hidden(), details = true, transfers = true, playing = true))
        assertEquals(ViewerCommands(listOf(SHARE, DETAILS), listOf(SHARE, DETAILS)),
            viewerCommands(MediaCollectionMembership.Hidden(album), details = true, transfers = true, playing = false))
        assertEquals(ViewerCommands(emptyList(), listOf(SHARE, DETAILS)),
            viewerCommands(MediaCollectionMembership.Hidden(album), details = true, transfers = true, playing = true))
    }

    @Test fun `Trash restores or deletes forever and never shares, hides or transfers`() {
        assertEquals(ViewerCommands(listOf(RESTORE, DETAILS, DELETE_FOREVER), listOf(RESTORE, DETAILS, DELETE_FOREVER)),
            viewerCommands(MediaCollectionMembership.Trash(), details = true, transfers = true, playing = false))
        assertEquals(ViewerCommands(emptyList(), listOf(RESTORE, DETAILS, DELETE_FOREVER)),
            viewerCommands(MediaCollectionMembership.Trash(), details = true, transfers = true, playing = true))
    }

    @Test fun `the pin label names the place the item is pinned in`() {
        fun place(membership: MediaCollectionMembership) =
            viewerCommands(membership, details = false, transfers = false, playing = false, pinned = false).pinPlace
        assertEquals(ViewerPinPlace.TIMELINE, place(MediaCollectionMembership.Timeline))
        assertEquals(ViewerPinPlace.ALBUM, place(MediaCollectionMembership.Album(album)))
        assertEquals(ViewerPinPlace.TIMELINE, place(MediaCollectionMembership.Pinned(PinScope.Timeline)))
        assertEquals(ViewerPinPlace.ALBUM, place(MediaCollectionMembership.Pinned(PinScope.Directory("external_primary", "DCIM/"))))
        assertEquals(null, viewerCommands(MediaCollectionMembership.Timeline, details = false, transfers = false,
            playing = false).pinPlace)
    }

    @Test fun `the heart sits between Details and Trash and shows whether the item is a favorite`() {
        val offered = listOf(MediaCollectionMembership.Timeline, MediaCollectionMembership.Album(album),
            MediaCollectionMembership.Folder(FolderId("external_primary", "DCIM/")), MediaCollectionMembership.Pinned(PinScope.Timeline),
            MediaCollectionMembership.Favorites)
        offered.forEach { membership ->
            assertEquals(ViewerCommands(listOf(SHARE, DETAILS, FAVORITE, TRASH), listOf(SHARE, DETAILS, FAVORITE, COPY, MOVE, HIDE, TRASH)),
                viewerCommands(membership, details = true, transfers = true, playing = false, favorite = false))
            assertEquals(ViewerCommands(listOf(SHARE, EDIT, DETAILS, UNFAVORITE, TRASH), listOf(SHARE, EDIT, DETAILS, UNFAVORITE, COPY, MOVE, HIDE, TRASH)),
                viewerCommands(membership, details = true, transfers = true, playing = false, edit = true, favorite = true))
            assertEquals(ViewerCommands(emptyList(), listOf(SHARE, DETAILS, UNFAVORITE, COPY, MOVE, HIDE, TRASH)),
                viewerCommands(membership, details = true, transfers = true, playing = true, favorite = true))
            assertEquals(ViewerCommands(listOf(SHARE, DETAILS, TRASH), listOf(SHARE, DETAILS, COPY, MOVE, HIDE, TRASH)),
                viewerCommands(membership, details = true, transfers = true, playing = false, favorite = null))
        }
    }

    @Test fun `Trash, Hidden, Locked and Search never offer the heart`() {
        val refused = listOf(MediaCollectionMembership.Trash(), MediaCollectionMembership.Hidden(), MediaCollectionMembership.Hidden(album),
            MediaCollectionMembership.Locked, MediaCollectionMembership.Search("cat"))
        refused.forEach { membership ->
            listOf(false, true).forEach { playing ->
                listOf(false, true).forEach { favorite ->
                    val commands = viewerCommands(membership, details = true, transfers = true, playing = playing, favorite = favorite)
                    assertEquals(false, FAVORITE in commands.island + commands.menu, "$membership")
                    assertEquals(false, UNFAVORITE in commands.island + commands.menu, "$membership")
                }
            }
        }
        assertEquals(ViewerCommands(listOf(SHARE, DETAILS, TRASH), listOf(SHARE, DETAILS, COPY, MOVE, HIDE, TRASH)),
            viewerCommands(MediaCollectionMembership.Search("cat"), details = true, transfers = true, playing = false, favorite = true))
    }

    @Test fun `the menu reads from looking at the item to removing it, in rows of related actions`() {
        val menu = viewerCommands(MediaCollectionMembership.Timeline, details = true, transfers = true, playing = true, edit = true,
            lock = true, pinned = false, favorite = false).menu
        assertEquals(listOf(SHARE, EDIT, DETAILS, FAVORITE, PIN, COPY, MOVE, HIDE, LOCK, TRASH), menu)
        assertEquals(listOf(listOf(SHARE, EDIT, FAVORITE), listOf(DETAILS, COPY, MOVE), listOf(PIN), listOf(HIDE), listOf(LOCK),
            listOf(TRASH)), menuRows(menu))
        assertEquals(listOf(listOf(SHARE, EDIT, FAVORITE), listOf(DETAILS, COPY, MOVE), listOf(OPEN_IN_ALBUM), listOf(PIN),
            listOf(WALLPAPER), listOf(HIDE), listOf(LOCK), listOf(TRASH)),
            menuRows(viewerCommands(MediaCollectionMembership.Timeline, details = true, transfers = true, playing = false, edit = true,
                lock = true, pinned = false, wallpaper = true, favorite = false, album = true).menu))
        assertEquals(listOf(listOf(SHARE, DETAILS), listOf(UNHIDE)),
            menuRows(viewerCommands(MediaCollectionMembership.Hidden(), details = true, transfers = true, playing = false).menu))
        assertEquals(listOf(listOf(RESTORE, DETAILS), listOf(DELETE_FOREVER)),
            menuRows(viewerCommands(MediaCollectionMembership.Trash(), details = true, transfers = true, playing = true).menu))
        assertEquals(listOf(listOf(SHARE, DETAILS), listOf(COPY, MOVE), listOf(PIN), listOf(WALLPAPER), listOf(HIDE), listOf(TRASH)),
            menuRows(viewerCommands(MediaCollectionMembership.Timeline, details = true, transfers = true, playing = false, pinned = false,
                wallpaper = true).menu))
    }

    @Test fun `Open in album sits under Copy and Move where the item is not already shown in its album`() {
        listOf(MediaCollectionMembership.Timeline, MediaCollectionMembership.Favorites, MediaCollectionMembership.Search("cat"),
            MediaCollectionMembership.Pinned(PinScope.Timeline)).forEach { membership ->
            val menu = viewerCommands(membership, details = true, transfers = true, playing = false, album = true).menu
            assertEquals(listOf(listOf(SHARE, DETAILS), listOf(COPY, MOVE), listOf(OPEN_IN_ALBUM), listOf(HIDE), listOf(TRASH)),
                menuRows(menu), "$membership")
        }
        listOf(MediaCollectionMembership.Album(album), MediaCollectionMembership.Folder(FolderId("external_primary", "Pictures/Trips/")),
            MediaCollectionMembership.Pinned(PinScope.Directory("external_primary", "Pictures/Trips/")), MediaCollectionMembership.Trash(),
            MediaCollectionMembership.Hidden(), MediaCollectionMembership.Locked).forEach { membership ->
            val commands = viewerCommands(membership, details = true, transfers = true, playing = false, album = true)
            assertEquals(false, OPEN_IN_ALBUM in commands.island + commands.menu, "$membership")
        }
        assertEquals(false, OPEN_IN_ALBUM in viewerCommands(MediaCollectionMembership.Timeline, details = true, transfers = true,
            playing = false).menu)
    }

    @Test fun `the menu is the same whether or not a video plays`() {
        listOf(MediaCollectionMembership.Timeline, MediaCollectionMembership.Album(album), MediaCollectionMembership.Trash(),
            MediaCollectionMembership.Hidden(), MediaCollectionMembership.Favorites).forEach { membership ->
            fun menu(playing: Boolean) = viewerCommands(membership, details = true, transfers = true, playing = playing, edit = true,
                lock = true, pinned = false, favorite = true).menu
            assertEquals(menu(false), menu(true), "$membership")
        }
    }
}
