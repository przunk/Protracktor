// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The transport icons, defined here rather than pulled from `material-icons-extended`.
 *
 * That artifact carries some two thousand icons to supply the six the dock needs. Defining them is
 * a few lines of path data and it keeps a heavyweight dependency out of a project that has more
 * demanding uses for its size budget.
 *
 * Repeat and repeat-one are deliberately *different shapes*, not one shape in two colours: state
 * that only a colour distinguishes is state some users cannot read (AGENTS.md §8).
 */
private fun icon(name: String, pathData: String, hollow: Boolean = false): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            // Non-zero winding by default, which is what most single-shape icons want. `hollow`
            // switches to even-odd, where any enclosed subpath is a hole whichever way round it was
            // drawn. Needed when an icon has holes and its subpaths wind the same way as its
            // outline -- under non-zero those fill in, and the icon becomes a solid blob.
            pathFillType = if (hollow) PathFillType.EvenOdd else PathFillType.NonZero,
            fill = SolidColor(Color.Black),
        )
    }.build()

object PlayerIcons {
    val Person: ImageVector by lazy { icon("Person", "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21v-3c0-3 3.6-5 8-5s8 2 8 5v3z") }
    val Calendar: ImageVector by lazy { icon("Calendar", "M6 2h2v3h8V2h2v3h3v17H3V5h3zM5 10v10h14V10zM7 12h3v3H7zM12 12h3v3h-3z") }
    val Label: ImageVector by lazy { icon("Label", "M2 3h9l11 11-8 8L2 10zM7 5a2 2 0 1 0 0 4 2 2 0 0 0 0-4z") }
    // Material's volume_mute, volume_up and graphic_eq, for how loud each track plays (B74).
    val VolumeAsDecoded: ImageVector by lazy { icon("VolumeAsDecoded", "M7 9v6h4l5 5V4l-5 5H7z") }
    val VolumeMaximised: ImageVector by lazy { icon("VolumeMaximised", "M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 3.23v2.06c2.89.86 5 3.54 5 6.71s-2.11 5.85-5 6.71v2.06c4.01-.91 7-4.49 7-8.77s-2.99-7.86-7-8.77z") }
    val VolumeEven: ImageVector by lazy { icon("VolumeEven", "M7 18h2V6H7v12zm4 4h2V2h-2v20zm-8-8h2v-4H3v4zm12 4h2V6h-2v12zm4-8v4h2v-4h-2z") }
    val Check: ImageVector by lazy { icon("Check", "M9 16.2 4.8 12l-1.4 1.4L9 19 21 7l-1.4-1.4L9 16.2z") }
    val Answer: ImageVector by lazy {
        icon("Answer", "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm0 2a8 8 0 1 1 0 16 8 8 0 0 1 0-16z", hollow = true)
    }
    val Alarm: ImageVector by lazy {
        icon("Alarm", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zm0 2a6 6 0 1 1 0 12 6 6 0 0 1 0-12zm-1 1h2v5l3 2-1 1.6-4-2.6V7zM5 1 1 5l1.4 1.4 4-4L5 1zm14 0-1.4 1.4 4 4L23 5l-4-4zM5 19l-2 3h2.4l1.2-2L5 19zm14 0-1.6 1 1.2 2H21l-2-3z")
    }

    val FloatingControls: ImageVector by lazy {
        icon("FloatingControls", "M3 3H21V21H3ZM5 5V19H19V5ZM10 10H17V17H10Z", hollow = true)
    }
    val StereoOriginal: ImageVector by lazy {
        icon("StereoOriginal", "M3 5H8V19H3Z M16 5H21V19H16Z")
    }
    val StereoNarrow: ImageVector by lazy {
        icon("StereoNarrow", "M6 5H11V19H6Z M13 5H18V19H13Z")
    }
    val StereoMono: ImageVector by lazy {
        icon("StereoMono", "M8 5H16V19H8Z")
    }
    val Play: ImageVector by lazy {
        icon("Play", "M8 5v14l11-7z")
    }
    val More: ImageVector by lazy {
        icon(
            "More",
            "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 " +
                "2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z",
        )
    }
    val DragHandle: ImageVector by lazy {
        icon("DragHandle", "M20 9H4v2h16V9zM4 15h16v-2H4v2z")
    }
    val Settings: ImageVector by lazy {
        icon(
            "Settings",
            "M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58c.18-.14.23-.41.12-.61" +
                "l-1.92-3.32c-.12-.22-.37-.29-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54" +
                "c-.04-.24-.24-.41-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62" +
                ".94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3" +
                "-.09.63-.09.94s.02.64.07.94l-2.03 1.58c-.18.14-.23.41-.12.61l1.92 3.32c.12.22.37.29" +
                ".59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17" +
                ".47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12" +
                "-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6" +
                " 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z",
        )
    }
    val Info: ImageVector by lazy {
        icon(
            "Info",
            "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-6h2v6zm0" +
                "-8h-2V7h2v2z",
        )
    }
    val Copy: ImageVector by lazy {
        icon("Copy", "M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z")
    }

    val Warning: ImageVector by lazy {
        icon("Warning", "M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z")
    }
    val Undo: ImageVector by lazy {
        icon(
            "Undo",
            "M12.5 8c-2.65 0-5.05.99-6.9 2.6L2 7v9h9l-3.62-3.62c1.39-1.16 3.16-1.88 5.12-1.88 " +
                "3.54 0 6.55 2.31 7.6 5.5l2.37-.78C21.08 11.03 17.15 8 12.5 8z",
        )
    }
    val Locate: ImageVector by lazy {
        icon(
            "Locate",
            "M12 8c-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4-1.79-4-4-4zm8.94 3A8.994 8.994 0 0 0 " +
                "13 3.06V1h-2v2.06A8.994 8.994 0 0 0 3.06 11H1v2h2.06A8.994 8.994 0 0 0 11 " +
                "20.94V23h2v-2.06A8.994 8.994 0 0 0 20.94 13H23v-2h-2.06zM12 19c-3.87 " +
                "0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z",
        )
    }
    val Add: ImageVector by lazy {
        icon("Add", "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    }
    val Back: ImageVector by lazy {
        icon("Back", "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z")
    }
    /** A digression: the way you were going, and the turn taken off it. Drawn for this, not borrowed. */
    val Detour: ImageVector by lazy {
        icon("Detour", "M3 5h7a5 5 0 0 1 5 5v6h3l-4.5 5.5L9 16h3v-6a2 2 0 0 0-2-2H3V5z")
    }

    val Folder: ImageVector by lazy {
        icon("Folder", "M10 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z")
    }
    /**
     * A calendar, for the history of what was played.
     *
     * A clock would be the conventional choice for "recent"; a calendar suits what the list
     * actually shows, since entries carry the day they were played (`docs/WISHLIST.md` B15).
     *
     * Even-odd again, so the page is a hole and the header a band. The two tabs stop exactly at the
     * body's top edge rather than overlapping it, because an overlap under even-odd cancels.
     */
    val History: ImageVector by lazy {
        icon(
            "History",
            "M5,4 L19,4 A2,2 0 0,1 21,6 L21,19 A2,2 0 0,1 19,21 L5,21 " +
                "A2,2 0 0,1 3,19 L3,6 A2,2 0 0,1 5,4 Z " +
                "M5.5,9.5 L18.5,9.5 L18.5,18.5 L5.5,18.5 Z " +
                "M7,2 L9,2 L9,4 L7,4 Z M15,2 L17,2 L17,4 L15,4 Z " +
                "M8,12 L11,12 L11,15 L8,15 Z",
            hollow = true,
        )
    }

    /**
     * A CX40 — the Atari 2600 stick — for the "by platform" filter.
     *
     * Drawn as three subpaths with **even-odd** fill so the fire button is a hole rather than a
     * shape of its own. That is also why the ball and the shaft are one outline instead of a circle
     * overlapping a rectangle: under even-odd an overlap cancels, and a circle drawn over a
     * rectangle leaves a notch bitten out of the stick where the two meet. Rasterise the path and
     * look at it before changing it.
     */
    val Joystick: ImageVector by lazy {
        icon(
            "Joystick",
            "M5,16 L19,16 A2,2 0 0,1 21,18 L21,20 A2,2 0 0,1 19,22 L5,22 " +
                "A2,2 0 0,1 3,20 L3,18 A2,2 0 0,1 5,16 Z " +
                "M10.6,16 L10.6,8.75 A3,3 0 1,1 13.4,8.75 L13.4,16 Z " +
                "M5.2,19 A1.8,1.8 0 1,1 8.8,19 A1.8,1.8 0 1,1 5.2,19 Z",
            hollow = true,
        )
    }

    val Cloud: ImageVector by lazy {
        icon(
            "Cloud",
            "M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 " +
                "14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96z",
        )
    }
    /**
     * A die, and it has to read as one at 24dp.
     *
     * Not Material's `casino` glyph: its pips wind the same way as its outline, so under non-zero
     * winding they fill in and the icon becomes a solid rounded square with no pips at all.
     *
     * Drawn as an outline plus five pips and rendered even-odd, so the frame is a frame and the
     * pips are holes in the face rather than part of it.
     */
    val Dice: ImageVector by lazy {
        icon(
            "Dice",
            // Outer rounded square, then the face cut out of it, then the five pips.
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z" +
                "M5 5v14h14V5H5z" +
                "M7.2 8.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0z" +
                "M14.2 8.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0z" +
                "M10.7 12a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0z" +
                "M7.2 15.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0z" +
                "M14.2 15.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0z",
            hollow = true,
        )
    }
    val Search: ImageVector by lazy {
        icon(
            "Search",
            "M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 " +
                "9.5 5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 " +
                "0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z",
        )
    }
    /** A dashed frame around a square: select every row (B59). */
    val SelectAll: ImageVector by lazy {
        icon(
            "SelectAll",
            "M3 5h2V3c-1.1 0-2 .9-2 2zm0 8h2v-2H3v2zm4 8h2v-2H7v2zM3 9h2V7H3v2zm10-6h-2v2h2V3zm6 0v2h2" +
                "c0-1.1-.9-2-2-2zM5 21v-2H3c0 1.1.9 2 2 2zm-2-4h2v-2H3v2zM9 3H7v2h2V3zm2 18h2v-2h-2v2z" +
                "m8-8h2v-2h-2v2zm0 8c1.1 0 2-.9 2-2h-2v2zm0-12h2V7h-2v2zm0 8h2v-2h-2v2zm-4 4h2v-2h-2v2z" +
                "m0-16h2V3h-2v2zM7 17h10V7H7v10zm2-8h6v6H9V9z",
        )
    }

    val Share: ImageVector by lazy {
        icon(
            "Share",
            "M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7c.05-.23.09-.46.09-.7s-.04-.47-.09-.7l7.05-4.11" +
                "c.54.5 1.25.81 2.04.81 1.66 0 3-1.34 3-3s-1.34-3-3-3-3 1.34-3 3c0 .24.04.47.09.7L8.04 " +
                "9.81C7.5 9.31 6.79 9 6 9c-1.66 0-3 1.34-3 3s1.34 3 3 3c.79 0 1.5-.31 2.04-.81l7.12 " +
                "4.16c-.05.21-.08.43-.08.65 0 1.61 1.31 2.92 2.92 2.92s2.92-1.31 2.92-2.92-1.31-2.92-2.92-2.92z",
        )
    }
    /** Towards the newer page of History. */
    val ChevronLeft: ImageVector by lazy { icon("ChevronLeft", "M15.41 7.41 14 6l-6 6 6 6 1.41-1.41L10.83 12z") }
    /** Towards the older page of History. */
    val ChevronRight: ImageVector by lazy { icon("ChevronRight", "M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z") }
    /** Stacked drives: the database, for "preparing the database" (A60). */
    val Database: ImageVector by lazy {
        icon(
            "Database",
            "M2 20h20v-4H2v4zm2-3h2v2H4v-2zM2 4v4h20V4H2zm4 3H4V5h2v2zm-4 7h20v-4H2v4zm2-3h2v2H4v-2z",
        )
    }
    /** A clock face: the database's badge while it is being prepared -- this takes a moment (A60). */
    val Clock: ImageVector by lazy {
        icon(
            "Clock",
            "M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20" +
                "c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8zm.5-13H11v6l5.25 3.15.75-1.23-4.5-2.67z",
        )
    }
    /** A file with a note on it: the tune sent as sound rather than as itself (A62). */
    val AudioFile: ImageVector by lazy {
        icon(
            "AudioFile",
            "M14 2H6c-1.1 0-1.99.9-1.99 2L4 20c0 1.1.89 2 1.99 2H18c1.1 0 2-.9 2-2V8l-6-6zm2 11h-3v3.75" +
                "c0 1.24-1.01 2.25-2.25 2.25S8.5 17.99 8.5 16.75s1.01-2.25 2.25-2.25c.46 0 .89.14 1.25.38" +
                "V11h4v2zm-3-4V3.5L18.5 9H13z",
        )
    }
    /**
     * A QR code, for "there is nobody to send to yet — point me at a screen".
     *
     * The rule for that button: **the icon says which of the two things pressing it will do.**
     * Unpaired it opens a camera, so it is a code; paired it sends, so it is a link.
     */
    val QrCode: ImageVector by lazy {
        icon(
            "QrCode",
            "M3 11h8V3H3v8zm2-6h4v4H5V5zm-2 16h8v-8H3v8zm2-6h4v4H5v-4zM13 3v8h8V3h-8zm6 6h-4V5h4v4z" +
                "M19 19h2v2h-2v-2zm-6-6h2v2h-2v-2zm2 2h2v2h-2v-2zm-2 2h2v2h-2v-2zm2 2h2v2h-2v-2z" +
                "M17 15h2v2h-2v-2zm0-4h2v2h-2v-2zm2 2h2v2h-2v-2z",
        )
    }

    /** A window with an arrow into it: "open this in the browser", for Share with Protracktor. */
    /** An envelope: email feedback. */
    val Mail: ImageVector by lazy {
        icon(
            "Mail",
            "M20 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2z" +
                "m0 14H4V8l8 5 8-5v10zm-8-7L4 6h16l-8 5z",
        )
    }

    /** Two speech bubbles: the testers' group. */
    val Forum: ImageVector by lazy {
        icon(
            "Forum",
            "M21 6h-2v9H6v2c0 .55.45 1 1 1h11l4 4V7c0-.55-.45-1-1-1z" +
                "m-4 6V3c0-.55-.45-1-1-1H3c-.55 0-1 .45-1 1v14l4-4h10c.55 0 1-.45 1-1z",
        )
    }

    val Web: ImageVector by lazy {
        icon(
            "Web",
            "M19 4H5c-1.11 0-2 .9-2 2v12c0 1.1.89 2 2 2h4v-2H5V8h14v10h-4v2h4c1.1 0 2-.9 2-2V6c0-1.1-.89-2-2-2z" +
                "m-7 6l-4 4h3v6h2v-6h3l-4-4z",
        )
    }

    /** For sharing a **link**. Deliberately a different shape from [Share], which sends the file. */
    val Link: ImageVector by lazy {
        icon(
            "Link",
            "M3.9 12c0-1.71 1.39-3.1 3.1-3.1h4V7H7c-2.76 0-5 2.24-5 5s2.24 5 5 5h4v-1.9H7c-1.71 " +
                "0-3.1-1.39-3.1-3.1zM8 13h8v-2H8v2zm9-6h-4v1.9h4c1.71 0 3.1 1.39 3.1 3.1s-1.39 " +
                "3.1-3.1 3.1h-4V17h4c2.76 0 5-2.24 5-5s-2.24-5-5-5z",
        )
    }
    /** A cross, for "close this without doing anything": the scanner's Cancel. */
    val Close: ImageVector by lazy {
        icon(
            "Close",
            "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 " +
                "19 17.59 13.41 12z",
        )
    }
    /**
     * A phone with a tick: this tune is on this phone and plays without the network (A55, D5).
     * Not the catalogue's tick in a disc, which says a whole download is here -- the owner asked for
     * the phone, 2026-09-23, because a row's file and a catalogue's index are different things.
     */
    val OnPhone: ImageVector by lazy {
        icon(
            "OnPhone",
            "M19 1H9c-1.1 0-2 .9-2 2v3h2V4h10v16H9v-2H7v3c0 1.1.9 2 2 2h10c1.1 0 2-.9 2-2V3c0-1.1-.9-2-2-2z" +
                "M7.01 13.47l-2.55-2.55-1.27 1.27L7 16l7.19-7.19-1.27-1.27z",
        )
    }
    /** The playlist itself. Used by the way out of Browse, which is not the same as "back". */
    val Playlist: ImageVector by lazy {
        icon(
            "Playlist",
            "M3 9h10v2H3V9zm0-4h10v2H3V5zm0 8h6v2H3v-2zm11-1v6l5-3-5-3z",
        )
    }
    val PlaylistAdd: ImageVector by lazy {
        icon(
            "PlaylistAdd",
            "M14 10H2v2h12v-2zm0-4H2v2h12V6zm4 8v-4h-2v4h-4v2h4v4h2v-4h4v-2h-4zM2 16h8v-2H2v2z",
        )
    }
    val QueueAdd: ImageVector by lazy {
        icon("QueueAdd", "M3 5H15V7H3ZM3 9H15V11H3ZM3 13H11V15H3ZM17 11H19V15H23V17H19V21H17V17H13V15H17Z")
    }
    /** Several tunes inside one file. A stack of layers rather than a list, which "playlist" is. */
    val Subsongs: ImageVector by lazy {
        icon(
            "Subsongs",
            "M12 2L2 8l10 6 10-6-10-6zm0 13.5L4.2 10.7 2 12l10 6 10-6-2.2-1.3L12 15.5z",
        )
    }
    /** The chevron that says the row above the transport opens something. */
    val Expand: ImageVector by lazy {
        icon("Expand", "M12 8l-6 6 1.4 1.4L12 10.8l4.6 4.6L18 14z")
    }
    /**
     * Out of here. The mirror of [Download], and deliberately not [Share].
     *
     * Share is "hand this to somebody"; export is "get this out of the app", and the arrow says
     * which way things are going without anybody reading the label.
     */
    val Export: ImageVector by lazy {
        icon("Export", "M5 20h14v-2H5v2zM12 4l-7 7h4v6h6v-6h4l-7-7z")
    }
    val Download: ImageVector by lazy {
        icon("Download", "M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z")
    }
    /**
     * A tick in a disc: this set is on the phone. The state of a downloadable row, read by shape as
     * well as by the words under it and the colour it is drawn in.
     *
     * Material's `check_circle`, with its second subpath written from an absolute point: the
     * original starts it with `m-2 15` after a `z`, whose meaning depends on where the renderer
     * leaves the current point, and `scripts/check-icons.mjs` refuses exactly that (C66).
     */
    val Downloaded: ImageVector by lazy {
        icon(
            "Downloaded",
            "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zM10 17l-5-5 " +
                "1.41-1.41L10 14.17l7.59-7.59L19 8l-9 9z",
        )
    }
    /**
     * A cloud with a tick: available, and nothing to download -- a catalogue searched live, whose
     * state is good from the start but is about the network rather than an index on the phone
     * (decided 2026-09-21). Material's `cloud_done`; its tick is already an absolute subpath.
     */
    val CloudDone: ImageVector by lazy {
        icon(
            "CloudDone",
            "M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 " +
                "14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96zM10 17l-3.5-3.5 " +
                "1.41-1.41L10 14.17 15.18 9l1.41 1.41L10 17z",
        )
    }
    /**
     * A page with lines on it: the open-source licences. Material's `description`, its three later
     * subpaths rewritten from absolute points -- the original moves relative to the point a `z`
     * leaves, which `scripts/check-icons.mjs` refuses (C66).
     */
    val Document: ImageVector by lazy {
        icon(
            "Document",
            "M14 2H6c-1.1 0-1.99.9-1.99 2L4 20c0 1.1.89 2 1.99 2H18c1.1 0 2-.9 2-2V8l-6-6z" +
                "M16 18H8v-2h8v2zM16 14H8v-2h8v2zM13 9V3.5L18.5 9H13z",
        )
    }
    /** A shield: the privacy policy. Material's `shield`. */
    val Shield: ImageVector by lazy {
        icon("Shield", "M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4z")
    }
    /** Round arrow: fetch again what is already here, to bring it up to date. */
    val Refresh: ImageVector by lazy {
        icon(
            "Refresh",
            "M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 " +
                "6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 " +
                "0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z",
        )
    }
    val DropDown: ImageVector by lazy {
        icon("DropDown", "M7 10l5 5 5-5z")
    }
    val Bookmark: ImageVector by lazy {
        icon("Bookmark", "M5 3H19V22L12 18L5 22ZM7 5V18.55L12 15.69L17 18.55V5Z", hollow = true)
    }
    val BookmarkFilled: ImageVector by lazy {
        icon("BookmarkFilled", "M5 3H19V22L12 18L5 22Z")
    }
    val Save: ImageVector by lazy {
        icon(
            "Save",
            "M17 3H5c-1.11 0-2 .9-2 2v14c0 1.1.89 2 2 2h14c1.1 0 2-.9 2-2V7l-4-4zm-5 16c-1.66 " +
                "0-3-1.34-3-3s1.34-3 3-3 3 1.34 3 3-1.34 3-3 3zm3-10H5V5h10v4z",
        )
    }
    val Discard: ImageVector by lazy {
        icon(
            "Discard",
            "M12 5V1L7 6l5 5V7c3.31 0 6 2.69 6 6s-2.69 6-6 6-6-2.69-6-6H4c0 4.42 3.58 8 8 " +
                "8s8-3.58 8-8-3.58-8-8-8z",
        )
    }
    val Rename: ImageVector by lazy {
        icon(
            "Rename",
            "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34a.9959.9959 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z",
        )
    }
    val Remove: ImageVector by lazy {
        icon(
            "Remove",
            "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 " +
                "19 19 17.59 13.41 12z",
        )
    }
    /**
     * A square, for "stop waiting for this".
     *
     * Shown on the play button **while a track is being fetched**, because that is what pressing it
     * then does. Without it the button says "play" for up to ten seconds on a slow connection and
     * a second press restarts the same download, which is the opposite of what anybody means by it.
     */
    val Stop: ImageVector by lazy { icon("Stop", "M6 6h12v12H6z") }

    // Three bars narrowing downwards -- the shape everything else in the world uses for a
    // filter, which is the whole argument for drawing it rather than inventing one.
    val Filter: ImageVector by lazy {
        icon("Filter", "M3 6h18v2H3zM6 11h12v2H6zM10 16h4v2h-4z")
    }

    val Pause: ImageVector by lazy {
        icon("Pause", "M6 19h4V5H6v14zm8-14v14h4V5h-4z")
    }
    val SkipNext: ImageVector by lazy {
        icon("SkipNext", "M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z")
    }
    val SkipPrevious: ImageVector by lazy {
        icon("SkipPrevious", "M6 6h2v12H6zM9.5 12l8.5 6V6z")
    }
    val Shuffle: ImageVector by lazy {
        icon(
            "Shuffle",
            "M10.59 9.17L5.41 4 4 5.41l5.17 5.17 1.42-1.41zM14.5 4l2.04 2.04L4 18.59 5.41 20 " +
                "17.96 7.46 20 9.5V4h-5.5zm.33 9.41l-1.41 1.41 3.13 3.13L14.5 20H20v-5.5l-2.04 " +
                "2.04-3.13-3.13z",
        )
    }
    val Repeat: ImageVector by lazy {
        icon("Repeat", "M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4z")
    }

    /** A loop with a numeral in it. Distinguishable from [Repeat] with the colour removed. */
    val RepeatOne: ImageVector by lazy {
        icon(
            "RepeatOne",
            "M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4zm-4-2V9h-1l-2 " +
                "1v1h1.5v4H13z",
        )
    }
}
