package com.lucafilippi.panelpath.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class UniverseStorageTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun migrationPreservesBeta100And101AndRunsOnlyOnce() = runBlocking {
        withTimeout(30_000) {
            for (version in 5..6) withStorage("migration-$version") { storage, legacyName ->
                seedLegacy(legacyName, version)
                storage.initialize()
                val backup = storage.backup()
                val marvel = backup.universes.getValue(Universe.MARVEL)
                val dc = backup.universes.getValue(Universe.DC)
                assertEquals("Reader", backup.preferences.profileName)
                assertEquals(listOf("marvel"), marvel.issues.map { it.id })
                assertEquals(4, marvel.issues.single().rating)
                assertEquals(listOf("goal"), marvel.goals.map { it.id })
                assertEquals(listOf("dc"), dc.issues.map { it.id })
                assertEquals("dc", dc.events.single().issueId)
                assertEquals("series", dc.entries.single().seriesId)
                assertEquals("dc", dc.tracked.single().issueId)
                assertTrue(dc.goals.isEmpty())
                storage.database(Universe.DC).issues().insert(SavedIssue(id = "new", title = "After migration"))
                storage.initialize()
                assertNotNull(storage.database(Universe.DC).issues().byId("new"))
                assertTrue(context.getDatabasePath(legacyName).exists())
            }
        }
    }

    @Test fun completeMergeAndDcOnlyRestoreKeepLibrariesAndGoalsSeparate() = runBlocking {
        withTimeout(30_000) {
            withStorage("backup") { storage, _ ->
                storage.initialize()
                val marvel = storage.database(Universe.MARVEL)
                val dc = storage.database(Universe.DC)
                marvel.issues().insert(SavedIssue(id = "same", title = "Marvel book", publisher = "Marvel"))
                dc.issues().insert(SavedIssue(id = "same", title = "DC book", publisher = "DC"))
                marvel.readings().saveGoal(ReadingGoal(id = "same", name = "Marvel goal", period = "MONTHLY", target = 100))
                dc.readings().saveGoal(ReadingGoal(id = "same", name = "DC goal", period = "MONTHLY", target = 50))

                val full = storage.backup()
                storage.import(full, replace = false) { error("Merge does not require a safety copy") }
                storage.import(full, replace = true) { safety ->
                    assertEquals(Universe.entries.toSet(), safety.universes.keys)
                }
                val dcOnly = storage.backup(Universe.DC)
                val replacement = dcOnly.copy(universes = dcOnly.universes.mapValues { (_, rows) ->
                    rows.copy(issues = emptyList(), goals = emptyList())
                })
                storage.import(replacement, replace = true) { safety ->
                    assertEquals(dcOnly.universes.getValue(Universe.DC).issues, safety.universes.getValue(Universe.DC).issues)
                    assertEquals(setOf(Universe.DC), safety.universes.keys)
                }
                assertEquals("Marvel book", marvel.issues().byId("same")?.title)
                assertEquals(100, marvel.backup().goals().single().target)
                assertNull(dc.issues().byId("same"))
                assertTrue(dc.backup().goals().isEmpty())

                val conflicted = full.copy(universes = full.universes.mapValues { (universe, rows) ->
                    if (universe == Universe.MARVEL) rows.copy(issues = listOf(rows.issues.single()
                        .copy(metronId = 76, source = SourceType.METRON))) else rows
                }, preferences = full.preferences)
                val ordered = conflicted.copy(universes = linkedMapOf(
                    Universe.DC to conflicted.universes.getValue(Universe.DC),
                    Universe.MARVEL to conflicted.universes.getValue(Universe.MARVEL)
                ))
                try {
                    storage.import(ordered, replace = false) { error("Merge does not require a safety copy") }
                    fail("Expected a conflicting backup to fail")
                } catch (_: IllegalArgumentException) {
                    assertNull(dc.issues().byId("same"))
                    assertTrue(dc.backup().goals().isEmpty())
                }
            }
        }
    }

    private suspend fun withStorage(suffix: String, operation: suspend (UniverseStorage, String) -> Unit) {
        val legacyName = "test-universe-$suffix.db"
        context.deleteDatabase(legacyName)
        val state = File(context.cacheDir, "test-universe-$suffix").apply { mkdirs() }
        state.listFiles()?.forEach { it.delete() }
        val databases = Universe.entries.associateWith {
            Room.inMemoryDatabaseBuilder(context, PanelDatabase::class.java).build()
        }
        try {
            operation(UniverseStorage(context, "2.0.0-beta", databases::getValue, legacyName, state), legacyName)
        } finally {
            databases.values.forEach { it.close() }
            context.deleteDatabase(legacyName)
            state.listFiles()?.forEach { it.delete() }
            state.delete()
        }
    }

    private fun seedLegacy(name: String, version: Int) {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val schema = assets.open("com.lucafilippi.panelpath.data.PanelDatabase/$version.json")
            .bufferedReader().use { JsonParser.parseReader(it).asJsonObject.getAsJsonObject("database") }
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            schema.getAsJsonArray("entities").forEach { value ->
                val entity = value.asJsonObject
                val table = entity.get("tableName").asString
                old.execSQL(entity.get("createSql").asString.replace("\${TABLE_NAME}", table))
                entity.getAsJsonArray("indices").forEach {
                    old.execSQL(it.asJsonObject.get("createSql").asString.replace("\${TABLE_NAME}", table))
                }
            }
            old.execSQL("INSERT INTO issues (id,source,title,series,number,status,addedAt,modifiedAt,rating) VALUES ('marvel','MANUAL','Marvel book','','1','READING',1,2,4)")
            old.execSQL("INSERT INTO issues (id,source,title,series,number,publisher,status,addedAt,modifiedAt) VALUES ('dc','MANUAL','DC book','DC series','1','DC Comics','COMPLETED',1,2)")
            old.execSQL("INSERT INTO saved_series (id,metronId,title,publisher,savedAt) VALUES ('series',9,'DC series','DC Comics',1)")
            old.execSQL("INSERT INTO sagas (id,name,description,createdAt,updatedAt) VALUES ('saga','DC saga','',1,1)")
            old.execSQL("INSERT INTO saga_entries (id,sagaId,type,seriesId,position) VALUES ('entry','saga','SERIES','series',0)")
            old.execSQL("INSERT INTO saga_tracked_issues (id,entryId,issueId,position) VALUES ('membership','entry','dc',0)")
            old.execSQL("INSERT INTO reading_events (id,issueId,createdAt,reread,automatic,requestId) VALUES ('event','dc',2,0,0,'request')")
            old.execSQL("INSERT INTO reading_goals (id,name,period,target,enabled,createdDate) VALUES ('goal','Legacy goal','MONTHLY',100,1,'2026-01-01')")
            old.execSQL("INSERT INTO backup_preferences (`key`,libraryTab,libraryFilter,librarySort,profileId,profileName,profileCreated) VALUES (0,2,'ALL','TITLE_ASC','profile','Reader',1)")
            old.version = version
        }
    }
}
