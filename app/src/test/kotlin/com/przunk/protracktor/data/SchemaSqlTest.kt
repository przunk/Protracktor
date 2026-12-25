// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.data

import java.sql.Connection
import java.sql.DriverManager
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Runs the schema against a real SQLite engine.
 *
 * Compilation proves nothing about SQL. There is no emulator here, so this is where the statements
 * that will one day meet somebody's phone get executed before they do.
 */
class SchemaSqlTest {

    @Test
    fun `every schema version has a matching exported snapshot`() {
        for (version in 1..SchemaSql.VERSION) {
            memoryDatabase().use { db ->
                db.run(VERSION_1_SCHEMA + SchemaSql.migrationsBetween(1, version))
                val sql = db.createStatement().use { statement ->
                    statement.executeQuery(
                        "SELECT sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' " +
                            "ORDER BY CASE type WHEN 'table' THEN 0 ELSE 1 END, name"
                    ).use { rows -> buildList { while (rows.next()) add(rows.getString(1) + ";") } }
                }.joinToString("\n\n", postfix = "\n")
                val snapshot = File("schemas/$version.sql")
                if (System.getProperty("protracktor.exportSchemas") == "true") {
                    snapshot.parentFile.mkdirs()
                    snapshot.writeText(sql)
                }
                assertTrue("Missing schema snapshot: $snapshot", snapshot.isFile)
                assertEquals("Schema $version differs", snapshot.readText(), sql)
            }
        }
    }

    private fun memoryDatabase(): Connection =
        DriverManager.getConnection("jdbc:sqlite::memory:").also { connection ->
            connection.createStatement().use { it.execute("PRAGMA foreign_keys = ON") }
        }

    private fun Connection.run(statements: List<String>) =
        createStatement().use { statement -> statements.forEach(statement::execute) }

    private fun Connection.tableNames(): Set<String> =
        createStatement().use { statement ->
            statement.executeQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'"
            ).use { rows ->
                buildSet { while (rows.next()) add(rows.getString(1)) }
            }
        }

    /** Every table a fresh install has. Named once, because two tests check against it. */
    private fun freshTableNames(): Set<String> = setOf(
        "playlists", "tracks", "playlist_tracks", "granted_folders", "player_state",
        "catalogues", "catalogue_tracks", "song_lengths", "play_history", "library_index",
        "track_metadata", "modland_favourites", "songdb_lengths", "learned_lengths", "saved_places", "file_titles",
    )

    @Test
    fun `the create statements execute`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            assertEquals(freshTableNames(), connection.tableNames())
        }
    }

    /**
     * `docs/STATUS.md` C41: adding a track to another playlist took it out of the one it was in.
     *
     * **SQLite's REPLACE is a DELETE and an INSERT**, and `playlist_tracks.track_id` references
     * `tracks(id)` `ON DELETE CASCADE` with foreign keys on. So re-writing the `tracks` row for a
     * track already in a playlist deleted every `playlist_tracks` row that pointed at it -- and the
     * write that followed put it back in one playlist only. A copy became a move.
     */
    @Test
    fun `writing a track again leaves it in the playlists it is already in`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.run(
                listOf(
                    "INSERT INTO playlists (id, name, position) VALUES (1, 'source', 0)",
                    "INSERT INTO playlists (id, name, position) VALUES (2, 'target', 1)",
                    "INSERT INTO tracks (id, title, subtitle) VALUES ('x', 'Tune', 'where')",
                    "INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (1, 'x', 0)",
                )
            )

            // What `LibraryStore.replaceTracks` does for the target: the track's own row, then its
            // place in that playlist.
            connection.run(
                listOf(
                    "INSERT OR IGNORE INTO tracks (id, title, subtitle) VALUES ('x', 'Tune', 'where')",
                    "UPDATE tracks SET title = 'Tune', subtitle = 'where' WHERE id = 'x'",
                    "INSERT OR REPLACE INTO playlist_tracks (playlist_id, track_id, position) VALUES (2, 'x', 0)",
                )
            )

            assertEquals(setOf(1L, 2L), connection.playlistsHolding("x"))
        }
    }

    /** The same write the old way, to show what the rule above is protecting against. */
    @Test
    fun `replacing the track row instead would empty the other playlists`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.run(
                listOf(
                    "INSERT INTO playlists (id, name, position) VALUES (1, 'source', 0)",
                    "INSERT INTO playlists (id, name, position) VALUES (2, 'target', 1)",
                    "INSERT INTO tracks (id, title, subtitle) VALUES ('x', 'Tune', 'where')",
                    "INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (1, 'x', 0)",
                    "INSERT OR REPLACE INTO tracks (id, title, subtitle) VALUES ('x', 'Tune', 'where')",
                    "INSERT OR REPLACE INTO playlist_tracks (playlist_id, track_id, position) VALUES (2, 'x', 0)",
                )
            )
            assertEquals(setOf(2L), connection.playlistsHolding("x"))
        }
    }

    private fun Connection.playlistsHolding(trackId: String): Set<Long> =
        prepareStatement("SELECT playlist_id FROM playlist_tracks WHERE track_id = ?").use { statement ->
            statement.setString(1, trackId)
            statement.executeQuery().use { rows ->
                buildSet { while (rows.next()) add(rows.getLong(1)) }
            }
        }

    @Test
    fun `player_state holds exactly one row and refuses a second`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)

            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT COUNT(*) FROM player_state").use { rows ->
                    rows.next()
                    assertEquals(1, rows.getInt(1))
                }
            }

            // The CHECK is the point: settings that come as a set must not be able to exist twice,
            // half-written.
            val refused = runCatching {
                connection.run(listOf("INSERT INTO player_state (id) VALUES (1)"))
            }.isFailure
            assertTrue("player_state accepted a second row", refused)
        }
    }

    @Test
    fun `removing a playlist removes its membership rows but not the tracks`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.run(
                listOf(
                    "INSERT INTO playlists (id, name, position) VALUES (1, 'Lotus 3', 0)",
                    "INSERT INTO tracks (id, title) VALUES ('uri://a', 'A')",
                    "INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (1, 'uri://a', 0)",
                    "DELETE FROM playlists WHERE id = 1",
                )
            )

            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT COUNT(*) FROM playlist_tracks").use { rows ->
                    rows.next()
                    assertEquals("cascade should have removed the membership row", 0, rows.getInt(1))
                }
                statement.executeQuery("SELECT COUNT(*) FROM tracks").use { rows ->
                    rows.next()
                    assertEquals("the track itself belongs to the library, not the playlist", 1, rows.getInt(1))
                }
            }
        }
    }

    @Test
    fun `a track cannot be in one playlist twice`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.run(
                listOf(
                    "INSERT INTO playlists (id, name, position) VALUES (1, 'Lotus 3', 0)",
                    "INSERT INTO tracks (id, title) VALUES ('uri://a', 'A')",
                    "INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (1, 'uri://a', 0)",
                )
            )
            val refused = runCatching {
                connection.run(
                    listOf("INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (1, 'uri://a', 1)")
                )
            }.isFailure
            assertTrue("the same track was accepted twice in one playlist", refused)
        }
    }

    @Test
    fun `the same track can belong to multiple playlists`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.run(
                listOf(
                    "INSERT INTO playlists (id, name, position) VALUES (1, 'Main', 0)",
                    "INSERT INTO playlists (id, name, position) VALUES (2, 'Favorites', 1)",
                    "INSERT INTO tracks (id, title) VALUES ('modland://tune.mod', 'Cool Tune')",
                    "INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (1, 'modland://tune.mod', 0)",
                    "INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (2, 'modland://tune.mod', 0)",
                )
            )

            connection.createStatement().use { statement ->
                statement.executeQuery(
                    "SELECT COUNT(*) FROM playlist_tracks WHERE track_id = 'modland://tune.mod'"
                ).use { rows ->
                    rows.next()
                    assertEquals(2, rows.getInt(1))
                }
            }
        }
    }

    @Test
    fun `a version 1 database migrated to the current version matches a fresh install`() {
        // The step that gets forgotten is updating CREATE after adding a migration, and the symptom
        // is a schema that differs between an upgraded phone and a fresh one -- found weeks later,
        // far from its cause.
        memoryDatabase().use { fresh ->
            fresh.run(SchemaSql.CREATE)

            memoryDatabase().use { upgraded ->
                upgraded.run(VERSION_1_SCHEMA)
                upgraded.run(SchemaSql.migrationsBetween(1, SchemaSql.VERSION))
                assertEquals(schemaOf(fresh), schemaOf(upgraded))
            }
        }
    }

    @Test
    fun `migrating from version 1 keeps the data that was already there`() {
        // The only thing that cannot be fixed afterwards. A migration meets a phone holding
        // somebody's playlist exactly once.
        memoryDatabase().use { connection ->
            connection.run(VERSION_1_SCHEMA)
            connection.run(
                listOf(
                    "INSERT INTO playlists (id, name, position) VALUES (1, 'Lotus 3', 0)",
                    "INSERT INTO tracks (id, title, subtitle) VALUES ('uri://a', 'Magnetic Fields', 'lotus')",
                    "INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (1, 'uri://a', 0)",
                    "UPDATE player_state SET current_track_id = 'uri://a', shuffle = 1, repeat_mode = 'ONE'",
                )
            )

            connection.run(SchemaSql.migrationsBetween(1, SchemaSql.VERSION))

            connection.createStatement().use { statement ->
                statement.executeQuery(
                    "SELECT t.title, t.subtitle FROM playlist_tracks pt JOIN tracks t ON t.id = pt.track_id"
                ).use { rows ->
                    assertTrue("the playlist did not survive the migration", rows.next())
                    assertEquals("Magnetic Fields", rows.getString(1))
                    assertEquals("lotus", rows.getString(2))
                }
                statement.executeQuery("SELECT current_track_id, shuffle, repeat_mode FROM player_state").use { rows ->
                    rows.next()
                    assertEquals("uri://a", rows.getString(1))
                    assertEquals(1, rows.getInt(2))
                    assertEquals("ONE", rows.getString(3))
                }
            }
        }
    }

    @Test
    fun `an index already stored learns how big its archive is without being fetched again`() {
        // Version 16, and the point of backfilling it by counting rather than by re-downloading:
        // version 15 had just made "how many rows" and "how many play" different numbers, and an
        // index stored the day before would otherwise have said its archive held nothing.
        memoryDatabase().use { connection ->
            connection.run(VERSION_1_SCHEMA + SchemaSql.migrationsBetween(1, 15))
            connection.run(
                listOf(
                    "INSERT INTO catalogues (id, display_name, track_count) VALUES ('modland', 'Modland', 2)",
                    "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size, playable) " +
                        "VALUES ('modland', 'a', 'Protracker', '4-Mat', 'a.mod', 1, 1)",
                    "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size, playable) " +
                        "VALUES ('modland', 'b', 'Protracker', '4-Mat', 'b.mod', 1, 1)",
                    "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size, playable) " +
                        "VALUES ('modland', 'c', 'Pictures', 'me', 'c.jpg', 1, 0)",
                )
            )

            connection.run(SchemaSql.migrationsBetween(15, SchemaSql.VERSION))

            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT track_count, archive_count FROM catalogues").use { rows ->
                    rows.next()
                    assertEquals("what this build opens is untouched", 2, rows.getInt(1))
                    assertEquals("and what the archive holds is counted, not guessed", 3, rows.getInt(2))
                }
            }
        }
    }

    @Test
    fun `songdb's lengths arrive in their own table and touch nothing else`() {
        // Version 17 (A52). A phone at 16 holds playlists, SID lengths and songdb's metadata; all of
        // it must be exactly where it was, and the new table must take the widest key songdb can
        // publish -- 48 bits, which a text key would have stored as twelve characters.
        memoryDatabase().use { connection ->
            connection.run(VERSION_1_SCHEMA + SchemaSql.migrationsBetween(1, 16))
            connection.run(
                listOf(
                    "INSERT INTO playlists (name, position) VALUES ('Mine', 0)",
                    "INSERT INTO song_lengths (md5, seconds) VALUES ('0123456789abcdef0123456789abcdef', '120 30')",
                    "INSERT INTO track_metadata (md5, author, publisher, album, year) " +
                        "VALUES ('00000b104a70', 'Devastator', 'Shrimps Design', 'Crunched Chips #5', '1995')",
                )
            )

            connection.run(SchemaSql.migrationsBetween(16, SchemaSql.VERSION))
            connection.run(
                listOf(
                    "INSERT INTO songdb_lengths (key, first_subsong, subsongs) " +
                        "VALUES (${0xffffffffffffL}, 1, '308000,p')",
                )
            )

            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT name FROM playlists").use { rows ->
                    rows.next(); assertEquals("Mine", rows.getString(1))
                }
                statement.executeQuery("SELECT seconds FROM song_lengths").use { rows ->
                    rows.next(); assertEquals("120 30", rows.getString(1))
                }
                statement.executeQuery("SELECT author FROM track_metadata").use { rows ->
                    rows.next(); assertEquals("Devastator", rows.getString(1))
                }
                statement.executeQuery(
                    "SELECT subsongs FROM songdb_lengths WHERE key = ${0xffffffffffffL}"
                ).use { rows ->
                    assertTrue("the widest 48-bit key is found by itself", rows.next())
                    assertEquals("308000,p", rows.getString(1))
                }
                statement.executeQuery("SELECT COUNT(*) FROM learned_lengths").use { rows ->
                    rows.next(); assertEquals("learnt lengths start empty", 0, rows.getInt(1))
                }
            }
        }
    }

    @Test
    fun `titles stored with a replacement character are handed back to be read again`() {
        // Version 18 (A47). Before it, a title in CP437 or ISO-8859-1 was stored with U+FFFD where
        // its letters were, and nothing would ever read it again: a playlist row reads a title only
        // while it still equals the file name, and a library row only when its folder is stale.
        // Only the damaged rows go back; a clean title, and a title a user may have typed, stay.
        val damaged = "\uFFFDkes lekh\uFFFDrna (za)"
        memoryDatabase().use { connection ->
            connection.run(VERSION_1_SCHEMA + SchemaSql.migrationsBetween(1, 17))
            connection.prepareStatement(
                "INSERT INTO tracks (id, title, subtitle, file_name, author) VALUES (?, ?, '', ?, ?)"
            ).use { insert ->
                listOf(
                    arrayOf("damaged", damaged, "akes lekhorna.mod", "Zalza"),
                    arrayOf("author-only", "Space Debris", "space_debris.mod", "J\uFFFDrg"),
                    arrayOf("clean", "Åkes lekhörna", "other.mod", "Zalza"),
                ).forEach { row ->
                    row.forEachIndexed { i, value -> insert.setString(i + 1, value) }
                    insert.executeUpdate()
                }
            }
            connection.prepareStatement(
                "INSERT INTO play_history (track_id, title, file_name, author, played_at) VALUES (?, ?, ?, ?, 1)"
            ).use { insert ->
                insert.setString(1, "damaged"); insert.setString(2, damaged)
                insert.setString(3, "akes lekhorna.mod"); insert.setString(4, "Zalza")
                insert.executeUpdate()
            }
            connection.prepareStatement(
                "INSERT INTO library_index (uri, folder_uri, file_name, title, author, indexed_at, backends) " +
                    "VALUES (?, 'tree', ?, ?, '', 1, 'openmpt:0.8.9')"
            ).use { insert ->
                listOf(arrayOf("a", "akes lekhorna.mod", damaged), arrayOf("b", "fine.mod", "Fine")).forEach { row ->
                    row.forEachIndexed { i, value -> insert.setString(i + 1, value) }
                    insert.executeUpdate()
                }
            }

            connection.run(SchemaSql.migrationsBetween(17, SchemaSql.VERSION))

            connection.createStatement().use { statement ->
                fun one(sql: String): List<String> = statement.executeQuery(sql).use { rows ->
                    rows.next(); (1..rows.metaData.columnCount).map { rows.getString(it) }
                }
                assertEquals(
                    "a damaged title goes back to the file name, so it is read again",
                    listOf("akes lekhorna.mod", ""),
                    one("SELECT title, author FROM tracks WHERE id = 'damaged'"),
                )
                assertEquals(
                    "a damaged author sends the row back too",
                    listOf("space_debris.mod", ""),
                    one("SELECT title, author FROM tracks WHERE id = 'author-only'"),
                )
                assertEquals(
                    "a clean row is left exactly as it was",
                    listOf("Åkes lekhörna", "Zalza"),
                    one("SELECT title, author FROM tracks WHERE id = 'clean'"),
                )
                assertEquals(
                    listOf("akes lekhorna.mod", ""),
                    one("SELECT title, author FROM play_history WHERE track_id = 'damaged'"),
                )
                assertEquals(
                    "a damaged library row is marked stale, so its folder offers a rescan",
                    listOf(""),
                    one("SELECT backends FROM library_index WHERE uri = 'a'"),
                )
                assertEquals(listOf("openmpt:0.8.9"), one("SELECT backends FROM library_index WHERE uri = 'b'"))
            }
        }
    }

    /** Runs [SchemaSql.backfillFolded] through JDBC, the way the phone runs it through Android. */
    private fun Connection.backfillFolded() = SchemaSql.backfillFolded(
        rows = { sql ->
            createStatement().use { statement ->
                statement.executeQuery(sql).use { row ->
                    val texts = row.metaData.columnCount - 1
                    buildList {
                        while (row.next()) add(row.getLong(1) to Array(texts) { row.getString(it + 2).orEmpty() })
                    }
                }
            }
        },
        write = { sql, folded, rowid ->
            prepareStatement(sql).use { it.setString(1, folded); it.setLong(2, rowid); it.executeUpdate() }
        },
    )

    /** The titles a search over [table] returns, by the same SQL the stores build. */
    private fun Connection.titlesFound(query: String, table: String, vararg columns: String): Set<String> {
        val (clause, args) = SearchTerms.sqlFor(query, *columns, sparse = "folded")
        return prepareStatement("SELECT title FROM $table WHERE $clause").use { statement ->
            args.forEachIndexed { i, arg -> statement.setString(i + 1, arg) }
            statement.executeQuery().use { rows -> buildSet { while (rows.next()) add(rows.getString(1)) } }
        }
    }

    @Test
    fun `a search finds accented rows through their folded copy and plain rows as before`() {
        // A53, the SQL half the shared cases cannot reach: rows written the way the stores write
        // them, found by the query the stores build. An ASCII row stores no folded copy at all.
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.prepareStatement(
                "INSERT INTO library_index (uri, folder_uri, file_name, title, author, indexed_at, folded) " +
                    "VALUES (?, 'tree', ?, ?, ?, 1, ?)"
            ).use { insert ->
                listOf(
                    Triple("a.mod", "Åkes lekhörna (za)", "Zalza"),
                    Triple("b.mod", "Suite", "Michał Kowalski"),
                    Triple("c.mod", "michal", ""),
                    Triple("d.mod", "michel", ""),
                ).forEachIndexed { i, (file, title, author) ->
                    insert.setString(1, "uri-$i"); insert.setString(2, file)
                    insert.setString(3, title); insert.setString(4, author)
                    insert.setString(5, SearchTerms.foldedOrNull(title, file, author))
                    insert.executeUpdate()
                }
            }
            val columns = arrayOf("title", "file_name", "author")
            assertEquals(setOf("Åkes lekhörna (za)"), connection.titlesFound("akes lekhorna", "library_index", *columns))
            assertEquals(setOf("Suite", "michal"), connection.titlesFound("michal", "library_index", *columns))
            assertEquals(setOf("Suite", "michal"), connection.titlesFound("MICHAŁ", "library_index", *columns))
            assertEquals(setOf("Suite"), connection.titlesFound("michał suite", "library_index", *columns))
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT COUNT(*) FROM library_index WHERE folded IS NULL").use { rows ->
                    rows.next(); assertEquals("the two plain rows store no copy", 2, rows.getInt(1))
                }
            }
        }
    }

    @Test
    fun `rows stored before version 19 get their folded copy, and only those that need one`() {
        memoryDatabase().use { connection ->
            connection.run(VERSION_1_SCHEMA + SchemaSql.migrationsBetween(1, 18))
            connection.run(
                listOf(
                    "INSERT INTO catalogues (id, display_name) VALUES ('modland', 'Modland')",
                    "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size) " +
                        "VALUES ('modland', 'Fasttracker 2/Floppi/teron tyhmä biisi.xm', 'Fasttracker 2', 'Floppi', 'teron tyhmä biisi.xm', 1)",
                    "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size) " +
                        "VALUES ('modland', 'Protracker/Zalza/akes lekhorna.mod', 'Protracker', 'Zalza', 'akes lekhorna.mod', 1)",
                    "INSERT INTO library_index (uri, folder_uri, file_name, title, author, indexed_at) " +
                        "VALUES ('u', 'tree', 'akes lekhorna.mod', 'Åkes lekhörna (za)', '', 1)",
                )
            )

            connection.run(SchemaSql.migrationsBetween(18, SchemaSql.VERSION))
            connection.backfillFolded()

            connection.createStatement().use { statement ->
                fun folded(sql: String): String? = statement.executeQuery(sql).use { rows -> rows.next(); rows.getString(1) }
                assertEquals("teron tyhma biisi.xm\nfloppi", folded("SELECT folded FROM catalogue_tracks WHERE author = 'Floppi'"))
                assertEquals(null, folded("SELECT folded FROM catalogue_tracks WHERE author = 'Zalza'"))
                assertEquals("akes lekhorna (za)\nakes lekhorna.mod\n", folded("SELECT folded FROM library_index"))
            }
            assertEquals(
                setOf("teron tyhmä biisi.xm"),
                connection.titlesFound("tyhma", "catalogue_tracks", "title", "author"),
            )
        }
    }

    @Test
    fun `a version 19 index keeps its rows through version 20 and gets their platforms on re-decision`() {
        // C89: the column arrives empty and is filled by the re-decision the fingerprint triggers.
        memoryDatabase().use { connection ->
            connection.run(VERSION_1_SCHEMA + SchemaSql.migrationsBetween(1, 19))
            connection.run(
                listOf(
                    "INSERT INTO catalogues (id, display_name) VALUES ('asma', 'ASMA')",
                    "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size, ext, pre, playable) " +
                        "VALUES ('asma', 'asma/Composers/przunk/Bonio.sap', 'Composers', 'przunk', 'Bonio.sap', 7, 'sap', 'bonio', 1)",
                )
            )
            connection.run(SchemaSql.migrationsBetween(19, SchemaSql.VERSION))
            fun row(): List<String> = connection.createStatement().use { statement ->
                statement.executeQuery("SELECT title, size, playable, platform FROM catalogue_tracks").use { rows ->
                    rows.next(); (1..4).map { rows.getString(it) }
                }
            }
            assertEquals("the row survives, waiting for its platform", listOf("Bonio.sap", "7", "1", ""), row())
            val (sql, arguments) = platformUpdate()
            connection.prepareStatement(sql).use { statement ->
                arguments.forEachIndexed { i, value -> statement.setString(i + 1, value) }
                statement.execute()
            }
            assertEquals(listOf("Bonio.sap", "7", "1", "atari-8bit"), row())
        }
    }

    @Test
    fun `the browse indexes cover only what is offered`() {
        // `docs/ROADMAP_FORMATS.md` step 0: the table holds the whole archive and every screen asks
        // for the playable part, so indexing the rest is 16 MB of b-tree nothing reads -- measured
        // at Modland's size, 129.0 MB against 112.8. Checked as SQL rather than as a comment,
        // because a partial index reverted to a full one is invisible until somebody measures.
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            val indexes = connection.createStatement().use { statement ->
                statement.executeQuery(
                    "SELECT name, sql FROM sqlite_master WHERE type = 'index' AND sql IS NOT NULL"
                ).use { rows ->
                    buildMap { while (rows.next()) put(rows.getString(1), rows.getString(2)) }
                }
            }
            for (name in listOf("idx_catalogue_browse", "idx_catalogue_title")) {
                val sql = indexes[name]
                assertTrue("$name is missing", sql != null)
                assertTrue("$name is not partial: $sql", sql!!.contains("WHERE playable = 1"))
            }
        }
    }

    @Test
    fun `an index written before version 15 keeps every row it has`() {
        // `docs/ROADMAP_FORMATS.md` step 0. The migration's `DEFAULT 1` on `playable` is
        // load-bearing: an index written earlier holds **only** rows the format list of the day
        // accepted, so every row in it is playable — and defaulting to 0 would empty Browse for
        // anybody who did not re-index that minute.
        memoryDatabase().use { connection ->
            connection.run(VERSION_1_SCHEMA + SchemaSql.migrationsBetween(1, 14))
            connection.run(
                listOf(
                    "INSERT INTO catalogues (id, display_name) VALUES ('modland', 'Modland')",
                    "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size) " +
                        "VALUES ('modland', 'p', 'Protracker', '4-Mat', 'tune.mod', 1)",
                )
            )

            connection.run(SchemaSql.migrationsBetween(14, SchemaSql.VERSION))

            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT playable FROM catalogue_tracks").use { rows ->
                    rows.next()
                    assertEquals("an old row stays visible", 1, rows.getInt(1))
                }
                // And says what it is: part of the archive, not all of it, so a format added later
                // still needs the index fetching again — which no local recompute can supply.
                statement.executeQuery("SELECT complete FROM catalogues").use { rows ->
                    rows.next()
                    assertEquals(0, rows.getInt(1))
                }
            }
        }
    }

    @Test
    fun `an upgraded phone reads the fallback length as never set`() {
        // `docs/STATUS.md` C56. The column's default is 0 and 0 means "never chosen",
        // which `FallbackLength.fromStored` turns into the default rather than into a tune that
        // ends instantly. Getting this wrong ends every unlisted tune the moment it starts, which
        // is a worse fault than the one being fixed.
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.migrationsBetween(1, 13).let { VERSION_1_SCHEMA + it })
            connection.run(listOf("UPDATE player_state SET shuffle = 1"))

            connection.run(SchemaSql.migrationsBetween(13, SchemaSql.VERSION))

            connection.createStatement().use { statement ->
                statement.executeQuery(
                    "SELECT shuffle, fallback_length_seconds FROM player_state"
                ).use { rows ->
                    rows.next()
                    assertEquals("the setting beside it did not survive", 1, rows.getInt(1))
                    assertEquals("an upgraded phone must read 0, meaning never set", 0, rows.getInt(2))
                }
            }
        }
    }

    @Test
    fun `a chosen fallback length survives being written and read`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.run(listOf("UPDATE player_state SET fallback_length_seconds = 420"))
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT fallback_length_seconds FROM player_state").use { rows ->
                    rows.next()
                    assertEquals(420, rows.getInt(1))
                }
            }
        }
    }

    @Test
    fun `removing a catalogue takes its tracks with it`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.run(
                listOf(
                    "INSERT INTO catalogues (id, display_name) VALUES ('modland', 'Modland')",
                    "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size) " +
                        "VALUES ('modland', 'Protracker/4-Mat/x.mod', 'Protracker', '4-Mat', 'x.mod', 100)",
                    "DELETE FROM catalogues WHERE id = 'modland'",
                )
            )
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT COUNT(*) FROM catalogue_tracks").use { rows ->
                    rows.next()
                    assertEquals(0, rows.getInt(1))
                }
            }
        }
    }

    @Test
    fun `song lengths are keyed by md5 and a second write for one tune replaces the first`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.run(
                listOf(
                    "INSERT INTO song_lengths (md5, seconds) VALUES ('6d01', '235.594 61.288')",
                    // HVSC publishes corrections, so the same tune arriving again has to win rather
                    // than collide.
                    "INSERT OR REPLACE INTO song_lengths (md5, seconds) VALUES ('6d01', '240')",
                )
            )
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT COUNT(*), MIN(seconds) FROM song_lengths").use { rows ->
                    assertTrue(rows.next())
                    assertEquals(1, rows.getInt(1))
                    assertEquals("240", rows.getString(2))
                }
            }
        }
    }

    @Test
    fun `a random sample returns the number asked for, and no track twice`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.run(
                listOf("INSERT INTO catalogues (id, display_name) VALUES ('m', 'Modland')") +
                    (1..20).map {
                        "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size) " +
                            "VALUES ('m', 'p$it', 'MOD', 'a', 't$it', 1)"
                    }
            )
            // The query Random reads ahead with. One statement for three picks, and the reason it
            // is one statement rather than three is that it cannot then hand back a duplicate --
            // which would put the same tune twice in a row into a queue meant to surprise you.
            connection.createStatement().use { statement ->
                statement.executeQuery(
                    "SELECT path FROM catalogue_tracks ORDER BY RANDOM() LIMIT 3"
                ).use { rows ->
                    val paths = buildList { while (rows.next()) add(rows.getString(1)) }
                    assertEquals(3, paths.size)
                    assertEquals(3, paths.toSet().size)
                }
            }
        }
    }


    @Test
    fun `the favourites clause draws only from tunes that are both listed and indexed`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.run(
                listOf("INSERT INTO catalogues (id, display_name) VALUES ('modland', 'Modland')") +
                    // Three indexed tunes, two of them favourites.
                    (1..3).map {
                        "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size) " +
                            "VALUES ('modland', 'p$it', 'Protracker', 'a', 't$it', 1)"
                    } +
                    // A favourite Modland has moved since the list was compiled. A hundred of the
                    // real 991 are in this state, and the join is what silently drops them -- if it
                    // did not, the dice would hand out a download that 404s.
                    listOf(
                        "INSERT INTO modland_favourites (path) VALUES ('p1')",
                        "INSERT INTO modland_favourites (path) VALUES ('p2')",
                        "INSERT INTO modland_favourites (path) VALUES ('gone')",
                    )
            )
            connection.createStatement().use { statement ->
                statement.executeQuery(
                    "SELECT path FROM catalogue_tracks WHERE catalogue_id = 'modland' " +
                        "AND path IN (SELECT path FROM modland_favourites) ORDER BY path"
                ).use { rows ->
                    assertEquals(
                        listOf("p1", "p2"),
                        buildList { while (rows.next()) add(rows.getString(1)) },
                    )
                }
            }
        }
    }

    private fun Connection.record(id: String, title: String, at: Long) =
        prepareStatement(SchemaSql.PLAY_HISTORY_RECORD).use { statement ->
            statement.setString(1, id)
            statement.setString(2, title)
            statement.setString(3, "")
            statement.setString(4, "")
            statement.setString(5, "")
            statement.setLong(6, 0)
            statement.setLong(7, at)
            statement.setString(8, id)
            statement.executeUpdate()
        }

    private fun Connection.historyRows(): List<Triple<String, String, Int>> =
        createStatement().use { statement ->
            statement.executeQuery(
                "SELECT track_id, title, play_count FROM play_history ORDER BY played_at DESC"
            ).use { rows ->
                buildList {
                    while (rows.next()) {
                        add(Triple(rows.getString(1), rows.getString(2), rows.getInt(3)))
                    }
                }
            }
        }

    private fun Connection.recordLength(id: String, at: Long, lengthMs: Long?, subsongs: Int?) =
        prepareStatement(SchemaSql.PLAY_HISTORY_RECORD).use { statement ->
            listOf(id, id, "", "", "").forEachIndexed { i, value -> statement.setString(i + 1, value) }
            statement.setLong(6, 0)
            statement.setLong(7, at)
            statement.setString(8, id)
            lengthMs?.let { statement.setLong(9, it) }
            subsongs?.let { statement.setInt(10, it) }
            statement.executeUpdate()
        }

    private fun Connection.lengthOf(id: String): Pair<Long, Int> = createStatement().use { statement ->
        statement.executeQuery("SELECT duration_ms, subsongs FROM play_history WHERE track_id = '$id'").use { row ->
            check(row.next()); row.getLong(1) to row.getInt(2)
        }
    }

    /** B77: a tune's length and count of tunes, kept from 23 on, the rows and their data unharmed. */
    @Test
    fun `version 25 gives tunes a length and a count, and every row survives`() {
        memoryDatabase().use { connection ->
            connection.run(VERSION_1_SCHEMA + SchemaSql.migrationsBetween(1, 23))
            connection.run(listOf(
                "INSERT INTO playlists (id, name, position) VALUES (1, 'Keep', 0)",
                "INSERT INTO tracks (id, title, subtitle, size, file_name, author) VALUES ('t', 'Title', 'Modland', 7, 't.mod', 'A')",
                "INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (1, 't', 0)",
                "INSERT INTO play_history (track_id, title, played_at, play_count, listened) VALUES ('t', 'Title', 5, 3, 1)",
            ))
            connection.run(SchemaSql.migrationsBetween(23, 25))
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT t.title, t.author, t.size, t.duration_ms, t.subsongs, h.play_count, h.listened, " +
                    "h.duration_ms, h.subsongs FROM tracks t JOIN play_history h ON h.track_id = t.id " +
                    "JOIN playlist_tracks pt ON pt.track_id = t.id").use { row ->
                    assertTrue(row.next())
                    assertEquals(listOf("Title", "A", "7", "0", "0", "3", "1", "0", "0"), (1..9).map { row.getString(it) })
                }
            }
        }
    }

    /** B85: a table of its own for what files say of themselves; everything there was stays. */
    @Test
    fun `version 26 adds the titles read from files, and every row survives`() {
        memoryDatabase().use { connection ->
            connection.run(VERSION_1_SCHEMA + SchemaSql.migrationsBetween(1, 25))
            connection.run(listOf(
                "INSERT INTO playlists (id, name, position) VALUES (1, 'Keep', 0)",
                "INSERT INTO tracks (id, title, subtitle, size, file_name, author, duration_ms, subsongs) VALUES ('t', 'Title', 'Modland', 7, 't.mod', 'A', 61000, 2)",
                "INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (1, 't', 0)",
                "INSERT INTO play_history (track_id, title, played_at, play_count, listened) VALUES ('t', 'Title', 5, 3, 1)",
            ))
            connection.run(SchemaSql.migrationsBetween(25, 26))
            connection.run(listOf("INSERT INTO file_titles (track_id, title, author, duration_ms, subsongs, decoders) VALUES ('t', 'From file', '', 0, 1, 9)"))
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT t.title, t.author, t.duration_ms, t.subsongs, h.play_count, f.title FROM tracks t " +
                    "JOIN play_history h ON h.track_id = t.id JOIN playlist_tracks pt ON pt.track_id = t.id JOIN file_titles f ON f.track_id = t.id").use { row ->
                    assertTrue(row.next())
                    assertEquals(listOf("Title", "A", "61000", "2", "3", "From file"), (1..6).map { row.getString(it) })
                }
            }
            assertEquals(freshTableNames(), connection.tableNames())
        }
    }

    /** B77: 24 is B51's, and empty here, so a phone that ran B51's own 24 reaches 25 as well. */
    @Test
    fun `version 24 changes nothing, so either 24 leads to 25`() {
        assertTrue(SchemaSql.migrationsBetween(23, 24).isEmpty())
        assertEquals(4, SchemaSql.migrationsBetween(24, 25).size)
    }

    /** B77: a play that learnt no length keeps the one an earlier play learnt; a new one replaces it. */
    @Test
    fun `a play that learnt no length keeps the last one`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.recordLength("a", 1, 222_000, 3)
            assertEquals(222_000L to 3, connection.lengthOf("a"))
            connection.recordLength("a", 2, null, null)
            assertEquals(222_000L to 3, connection.lengthOf("a"))
            connection.recordLength("a", 3, 0, 0)
            assertEquals(222_000L to 3, connection.lengthOf("a"))
            connection.recordLength("a", 4, 180_000, 1)
            assertEquals(180_000L to 1, connection.lengthOf("a"))
            assertEquals(4, connection.historyRows().single().third)
        }
    }

    @Test
    fun `playing the same track again counts it instead of adding a row`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.record("a", "First name", 1_000)
            connection.record("b", "Other", 2_000)
            // The same track again, with the better title the app learned by opening it.
            connection.record("a", "Its real name", 3_000)

            val rows = connection.historyRows()
            assertEquals(2, rows.size)
            // Most recent first, so the replayed one has come back to the top.
            assertEquals("a", rows[0].first)
            assertEquals("Its real name", rows[0].second)
            assertEquals(2, rows[0].third)
            assertEquals(1, rows[1].third)
        }
    }

    @Test
    fun `history keeps every tune played, past the 500 it used to stop at`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            (1..650).forEach { connection.record("t$it", "t$it", it.toLong()) }

            val rows = connection.historyRows()
            assertEquals(650, rows.size)
            assertEquals("t650", rows.first().first)
            assertEquals("t1", rows.last().first)
        }
    }

    @Test
    fun `a page of history is its hundred, newest first, and the count is all of it`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            (1..250).forEach { connection.record("t$it", "t$it", it.toLong()) }

            val page = connection.prepareStatement(SchemaSql.PLAY_HISTORY_PAGE).use { statement ->
                statement.setInt(1, 100)
                statement.setInt(2, 100)
                statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
            }
            assertEquals((150 downTo 51).map { "t$it" }, page)
            val count = connection.createStatement().use { statement ->
                statement.executeQuery(SchemaSql.PLAY_HISTORY_COUNT).use { rows -> rows.next(); rows.getInt(1) }
            }
            assertEquals(250, count)
        }
    }

    @Test
    fun `a page of history is read along the index, not by sorting the whole table`() {
        // The point of reading a page (2026-09-26): its cost must not grow with History. A sort
        // of the table would read all of it for every page.
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            val plan = connection.createStatement().use { statement ->
                statement.executeQuery("EXPLAIN QUERY PLAN " + SchemaSql.PLAY_HISTORY_PAGE.replace("?", "1")).use { rows ->
                    buildString { while (rows.next()) append(rows.getString("detail")).append('\n') }
                }
            }
            assertTrue(plan, plan.contains("idx_play_history_recent"))
            assertTrue(plan, !plan.contains("TEMP B-TREE"))
        }
    }

    @Test
    fun `version 21 counts the platforms from an index, and keeps every row it migrates`() {
        memoryDatabase().use { connection ->
            connection.run(VERSION_1_SCHEMA + SchemaSql.migrationsBetween(1, 20))
            connection.run(listOf(
                "INSERT INTO catalogues (id, display_name, track_count) VALUES ('modland', 'Modland', 3)",
                "INSERT INTO catalogue_tracks (catalogue_id, path, format, author, title, size, platform) " +
                    "VALUES ('modland', 'a', 'Protracker', 'x', 'a', 1, 'amiga'), " +
                    "('modland', 'b', 'Protracker', 'x', 'b', 1, 'amiga'), " +
                    "('modland', 'c', 'SID', 'y', 'c', 1, 'c64')",
            ))
            connection.run(SchemaSql.migrationsBetween(20, SchemaSql.VERSION))

            val counts = connection.createStatement().use { statement ->
                statement.executeQuery(SchemaSql.PLATFORM_COUNTS).use { rows ->
                    buildMap { while (rows.next()) put(rows.getString(1), rows.getInt(2)) }
                }
            }
            assertEquals(mapOf("amiga" to 2, "c64" to 1), counts)
            val plan = connection.createStatement().use { statement ->
                statement.executeQuery("EXPLAIN QUERY PLAN " + SchemaSql.PLATFORM_COUNTS).use { rows ->
                    buildString { while (rows.next()) append(rows.getString("detail")).append('\n') }
                }
            }
            // The whole reason for the version: read along the index, nothing sorted.
            assertTrue(plan, plan.contains("COVERING INDEX idx_catalogue_platform"))
            assertTrue(plan, !plan.contains("TEMP B-TREE"))
        }
    }

    private fun Connection.indexRow(uri: String, folder: String, backends: String) =
        run(listOf(
            "INSERT INTO library_index (uri, folder_uri, path, file_name, indexed_at, backends) " +
                "VALUES ('$uri', '$folder', 'p', 'f', 1, '$backends')"
        ))

    @Test
    fun `rescanning one folder does not touch another`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.indexRow("a1", "folderA", "set1")
            connection.indexRow("a2", "folderA", "set1")
            connection.indexRow("b1", "folderB", "set1")

            // What replaceFolder does: clear this folder, then insert. A global delete here would
            // silently cost the user every other folder they had scanned.
            connection.run(listOf("DELETE FROM library_index WHERE folder_uri = 'folderA'"))
            connection.indexRow("a9", "folderA", "set2")

            connection.createStatement().use { statement ->
                statement.executeQuery(
                    "SELECT folder_uri, COUNT(*) FROM library_index GROUP BY folder_uri ORDER BY folder_uri"
                ).use { rows ->
                    assertTrue(rows.next())
                    assertEquals("folderA", rows.getString(1)); assertEquals(1, rows.getInt(2))
                    assertTrue(rows.next())
                    assertEquals("folderB", rows.getString(1)); assertEquals(1, rows.getInt(2))
                }
            }
        }
    }

    @Test
    fun `an index built by other decoders is reported stale`() {
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            connection.indexRow("a1", "folderA", "sc68:2.2.1")
            connection.indexRow("a2", "folderA", "sc68:2.2.1")

            val stale = { backends: String ->
                connection.createStatement().use { statement ->
                    statement.executeQuery(
                        "SELECT 1 FROM library_index WHERE folder_uri = 'folderA' " +
                            "AND backends <> '$backends' LIMIT 1"
                    ).use { it.next() }
                }
            }
            // Replacing sc68 2.2.1 with 3.0.0b took .sndh from 14/30 to 30/30 -- every "nothing can
            // play this" the old set wrote down became wrong, and the index has to notice.
            assertTrue(stale("sc68:3.0.0b"))
            assertFalse(stale("sc68:2.2.1"))
        }
    }

    @Test
    fun `migrating to the library index keeps what was already indexed and played`() {
        memoryDatabase().use { connection ->
            // Everything up to the version before the index existed.
            connection.run(VERSION_1_SCHEMA)
            connection.run(SchemaSql.migrationsBetween(1, 7))
            connection.run(listOf(
                "INSERT INTO playlists (name, position) VALUES ('Mine', 0)",
                "INSERT INTO tracks (id, title) VALUES ('u1', 'A tune')",
                "INSERT INTO play_history (track_id, title, played_at) VALUES ('u1', 'A tune', 5)",
            ))

            connection.run(SchemaSql.migrationsBetween(7, SchemaSql.VERSION))

            connection.createStatement().use { statement ->
                statement.executeQuery(
                    "SELECT (SELECT COUNT(*) FROM playlists), (SELECT COUNT(*) FROM tracks), " +
                        "(SELECT COUNT(*) FROM play_history), (SELECT COUNT(*) FROM library_index)"
                ).use { rows ->
                    assertTrue(rows.next())
                    assertEquals(1, rows.getInt(1))
                    assertEquals(1, rows.getInt(2))
                    assertEquals(1, rows.getInt(3))
                    // New and empty, which is what a non-destructive migration looks like: the
                    // index is built by scanning, not invented from what was there.
                    assertEquals(0, rows.getInt(4))
                }
            }
        }
    }

    @Test
    fun `a migration run twice fails, which is why there is one database helper`() {
        // Not a wish, a constraint. The statements are plain CREATE TABLE, so running a migration
        // twice throws -- and `SQLiteOpenHelper` synchronises within an instance, not between
        // instances. Five stores each holding their own helper would be five things that could
        // independently decide to migrate, and two of them racing during an upgrade crashes the
        // launch that upgrades.
        //
        // If somebody makes these idempotent and this test starts failing, the right response is
        // not to delete it: it is to ask whether ProtracktorDatabase still needs to be a singleton,
        // and to answer that question deliberately. `docs/review.md` R3.
        //
        // **The newest migration that changes the shape**, not simply the newest. Version 18 is
        // data only -- three UPDATEs, harmless twice by nature -- and would pass the question by
        // not being about it.
        val structural = SchemaSql.MIGRATIONS.entries
            .filter { (_, statements) -> statements.any { "CREATE TABLE" in it || "ALTER TABLE" in it } }
            .maxBy { it.key }
        memoryDatabase().use { connection ->
            connection.run(SchemaSql.CREATE)
            val again = runCatching { connection.run(structural.value) }
            assertTrue(
                "migration ${structural.key} replayed without error; see the comment above",
                again.isFailure,
            )
        }
    }

    @Test
    fun `a missing migration step is an error rather than a silent skip`() {
        val thrown = runCatching { SchemaSql.migrationsBetween(SchemaSql.VERSION, SchemaSql.VERSION + 5) }
        assertTrue("upgrading past the last known version should refuse", thrown.isFailure)
    }

    /**
     * Version 1, frozen.
     *
     * Copied deliberately rather than reached for through SchemaSql: the point of a migration test
     * is to build the shape a real phone is actually holding, and that shape does not change when
     * the current schema does.
     */
    private val VERSION_1_SCHEMA = listOf(
        "CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, position INTEGER NOT NULL)",
        "CREATE TABLE tracks (id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, subtitle TEXT NOT NULL DEFAULT '')",
        "CREATE TABLE playlist_tracks (playlist_id INTEGER NOT NULL REFERENCES playlists(id) ON DELETE CASCADE, " +
            "track_id TEXT NOT NULL REFERENCES tracks(id) ON DELETE CASCADE, position INTEGER NOT NULL, " +
            "PRIMARY KEY (playlist_id, track_id))",
        "CREATE INDEX idx_playlist_tracks_order ON playlist_tracks(playlist_id, position)",
        "CREATE TABLE granted_folders (uri TEXT PRIMARY KEY NOT NULL, display_name TEXT NOT NULL)",
        "CREATE TABLE player_state (id INTEGER PRIMARY KEY CHECK (id = 0), active_playlist_id INTEGER, " +
            "current_track_id TEXT, shuffle INTEGER NOT NULL DEFAULT 0, repeat_mode TEXT NOT NULL DEFAULT 'OFF')",
        "INSERT INTO player_state (id) VALUES (0)",
    )

    /**
     * The schema as structure, not as text.
     *
     * `sqlite_master` stores the statement exactly as it was written, so the same table declared on
     * one line and across six compares unequal. Collapsing whitespace is what makes this a test of
     * the schema rather than of how the two were typed.
     */
    private fun normalise(sql: String): String = sql
        .replace(Regex("\\s+"), " ")
        .replace(Regex("\\s*([(),])\\s*"), "$1")
        .trim()

    private fun schemaOf(connection: Connection): List<String> =
        connection.createStatement().use { statement ->
            statement.executeQuery(
                "SELECT sql FROM sqlite_master WHERE sql IS NOT NULL ORDER BY name"
            ).use { rows ->
                buildList {
                    while (rows.next()) add(normalise(rows.getString(1)))
                }
            }
        }
}
