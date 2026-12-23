package com.lucafilippi.panelpath.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PanelDatabaseTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var database: PanelDatabase? = null
    @After fun close() { database?.close() }

    @Test fun upgradeFrom271DefaultsPhysicalOwnershipToFalseWithoutChangingUserData() = runBlocking {
        val name = "physical-upgrade.db"
        context.deleteDatabase(name)
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val schema = assets.open("com.lucafilippi.panelpath.data.PanelDatabase/9.json")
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
            old.execSQL("INSERT INTO issues (id,source,title,series,number,status,addedAt,modifiedAt,rating,storyRating,artworkRating,coverRating,image) VALUES ('i','MANUAL','Book','Run','1','COMPLETED',1,2,4,3,2,5,'cover')")
            old.execSQL("INSERT INTO saved_series (id,metronId,title,savedAt,favorite) VALUES ('s',22,'Run',1,1)")
            old.execSQL("INSERT INTO reading_events (id,issueId,readDate,createdAt,reread,automatic,requestId) VALUES ('e','i','2025-01-02',3,0,0,'r')")
            old.execSQL("INSERT INTO sagas VALUES ('g','Saga','Description','cover',1,2)")
            old.execSQL("INSERT INTO saga_entries VALUES ('a','g','ISSUE',NULL,'i',0)")
            old.execSQL("INSERT INTO backup_preferences (`key`, libraryTab,libraryFilter,librarySort) VALUES (0,2,'ALL','PROGRESS')")
            old.execSQL("INSERT INTO reading_goals (id,name,period,target,enabled,createdDate) VALUES ('goal','Daily','DAILY',3,1,'2025-01-01')")
            old.execSQL("INSERT INTO library_folders VALUES ('f','Home','home',1,2)")
            old.execSQL("INSERT INTO folder_members VALUES ('f','MARVEL','ISSUE','i')")
            old.version = 9
        }
        val db = PanelDatabase.open(context, name)
        try {
            val snapshot = BackupRepository(db, "test").snapshot()
            assertEquals(listOf(4, 3, 2, 5), RatingCategory.entries.map(snapshot.issues.single()::score))
            assertEquals("cover", snapshot.issues.single().image)
            assertEquals("i", snapshot.entries.single().issueId)
            assertEquals("i", snapshot.events.single().issueId)
            assertEquals(3, snapshot.goals.single().target)
            assertTrue(snapshot.series.single().favorite)
            assertFalse(snapshot.preferences.foldersView)
            assertEquals("PROGRESS", snapshot.preferences.librarySort)
            assertFalse(snapshot.issues.single().isInPhysicalCollection)
            assertFalse(snapshot.issues.single().collectionOnly)
            assertEquals("Home", db.folders().folders().single().name)
            assertEquals("i", db.folders().members().single().target.itemId)
            db.issues().togglePhysicalCollection("i")
            assertTrue(db.issues().byId("i")!!.isInPhysicalCollection)
        } finally { db.close() }
        context.deleteDatabase(name)
        Unit
    }

    @Test fun upgradeFrom260AddsFoldersAndPreservesExistingRecords() = runBlocking {
        val name = "folder-upgrade.db"
        context.deleteDatabase(name)
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val schema = assets.open("com.lucafilippi.panelpath.data.PanelDatabase/8.json")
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
            old.execSQL("INSERT INTO issues (id,source,title,series,number,status,addedAt,modifiedAt,rating,storyRating,artworkRating,coverRating,image) VALUES ('i','MANUAL','Book','Run','1','COMPLETED',1,2,4,3,2,5,'cover')")
            old.execSQL("INSERT INTO saved_series (id,metronId,title,savedAt,favorite) VALUES ('s',22,'Run',1,1)")
            old.execSQL("INSERT INTO reading_events (id,issueId,readDate,createdAt,reread,automatic,requestId) VALUES ('e','i','2025-01-02',3,0,0,'r')")
            old.execSQL("INSERT INTO sagas VALUES ('g','Saga','Description','cover',1,2)")
            old.execSQL("INSERT INTO saga_entries VALUES ('a','g','ISSUE',NULL,'i',0)")
            old.execSQL("INSERT INTO backup_preferences (`key`, libraryTab,libraryFilter,librarySort) VALUES (0,2,'ALL','PROGRESS')")
            old.execSQL("INSERT INTO reading_goals (id,name,period,target,enabled,createdDate) VALUES ('goal','Daily','DAILY',3,1,'2025-01-01')")
            old.version = 8
        }
        val db = PanelDatabase.open(context, name)
        try {
            val snapshot = BackupRepository(db, "test").snapshot()
            assertEquals(listOf(4, 3, 2, 5), RatingCategory.entries.map(snapshot.issues.single()::score))
            assertEquals("cover", snapshot.issues.single().image)
            assertEquals("i", snapshot.entries.single().issueId)
            assertEquals("i", snapshot.events.single().issueId)
            assertEquals(3, snapshot.goals.single().target)
            assertTrue(snapshot.series.single().favorite)
            assertFalse(snapshot.preferences.foldersView)
            assertEquals("PROGRESS", snapshot.preferences.librarySort)
            assertTrue(db.folders().folders().isEmpty())
            assertTrue(db.folders().members().isEmpty())
        } finally { db.close() }
        context.deleteDatabase(name)
        Unit
    }

    @Test fun upgradeFrom250PreservesHistoryAndAllowsIndependentCoverEdits() = runBlocking {
        val name = "ratings-upgrade.db"
        context.deleteDatabase(name)
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val schema = assets.open("com.lucafilippi.panelpath.data.PanelDatabase/7.json")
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
            old.execSQL("INSERT INTO issues (id,source,title,series,number,status,addedAt,modifiedAt,rating,image,coverVariant) VALUES ('kept','MANUAL','Book','Run','1','COMPLETED',1,2,4,'saved','A')")
            old.execSQL("INSERT INTO reading_events (id,issueId,readDate,createdAt,reread,automatic,requestId) VALUES ('e','kept','2025-01-02',3,0,0,'r')")
            old.version = 7
        }
        val db = PanelDatabase.open(context, name)
        try {
            val repo = LibraryRepository(db.issues(), db)
            val original = requireNotNull(repo.get("kept"))
            assertEquals(listOf(4, null, null, null), RatingCategory.entries.map(original::score))
            val history = db.readings().forIssue(original.id)
            assertEquals("2025-01-02", history.single().readDate)
            repo.setRating(original, 5, RatingCategory.COVER)
            repo.setRating(original, 2, RatingCategory.INTERIOR)
            repo.setRating(original, 0, RatingCategory.STORY)
            assertEquals(listOf(4, 0, 2, 5), RatingCategory.entries.map(requireNotNull(repo.get("kept"))::score))
            repo.setRating(original, null, RatingCategory.COVER)
            val result = requireNotNull(repo.get("kept"))
            assertEquals(listOf(4, 0, 2, null), RatingCategory.entries.map(result::score))
            assertEquals("A", result.coverVariant)
            assertEquals("saved", result.image)
            assertEquals(ReadingStatus.COMPLETED, result.status)
            assertEquals(history, db.readings().forIssue(original.id))
            val fresh = SavedIssue(title = "Unread")
            repo.add(fresh)
            repo.setRating(fresh, 5, RatingCategory.COVER)
            assertEquals(listOf(null, null, null, 5), RatingCategory.entries.map(requireNotNull(repo.get(fresh.id))::score))
            assertTrue(db.readings().forIssue(fresh.id).isEmpty())
        } finally { db.close() }
        context.deleteDatabase(name)
        Unit
    }

    @Test fun migrationFromPublicBetaKeepsProfileRelationsAndReadingData() = runBlocking {
        val name = "migration-public-beta.db"
        context.deleteDatabase(name)
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val schema = assets.open("com.lucafilippi.panelpath.data.PanelDatabase/5.json")
            .bufferedReader().use { JsonParser.parseReader(it).asJsonObject.getAsJsonObject("database") }
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            schema.getAsJsonArray("entities").forEach { value ->
                val entity = value.asJsonObject
                val table = entity.get("tableName").asString
                val create = entity.get("createSql").asString.replace("\${TABLE_NAME}", table)
                old.execSQL(create)
                entity.getAsJsonArray("indices").forEach {
                    old.execSQL(it.asJsonObject.get("createSql").asString.replace("\${TABLE_NAME}", table))
                }
            }
            old.execSQL("INSERT INTO issues (id,source,metronId,title,series,number,status,addedAt,modifiedAt,metronSeriesId,rating) VALUES ('kept','METRON',42,'Issue','Series','1','COMPLETED',1,2,9,5)")
            old.execSQL("INSERT INTO saved_series (id,metronId,title,savedAt,favorite) VALUES ('series',9,'Series',1,1)")
            old.execSQL("INSERT INTO backup_preferences (`key`,libraryTab,libraryFilter,librarySort,profileId,profileName,profileCreated) VALUES (0,2,'ALL','TITLE_ASC','profile','Reader',1)")
            old.version = 5
        }
        val migrated = Room.databaseBuilder(context, PanelDatabase::class.java, name)
            .addMigrations(CATALOG_MIGRATION_5_6, HABIT_MIGRATION_6_7, RATINGS_MIGRATION_7_8, FOLDER_MIGRATION_8_9, PanelDatabase.MIGRATION_9_10).build()
        database = migrated
        val issue = requireNotNull(migrated.issues().byId("kept"))
        assertEquals(CatalogLinks(metron = 42), issue.catalogLinks())
        assertEquals(5, issue.rating)
        assertEquals(ReadingStatus.COMPLETED, issue.status)
        val legacySeries = requireNotNull(migrated.sagas().seriesById("series"))
        assertTrue(legacySeries.favorite)
        assertNull(legacySeries.source)
        assertEquals("METRON", BackupRepository(migrated, "1.0.1-beta").snapshot().series.single().source)
        assertEquals("Reader", migrated.backup().preferences()?.profileName)
        migrated.close()
        database = null
        context.deleteDatabase(name)
        Unit
    }

    @Test fun migrationV2ToV3PreservesIssueAndSeriesAndAddsDefaults() {
        val name = "migration-v2-v3.db"
        context.deleteDatabase(name)
        val old = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        old.execSQL("CREATE TABLE IF NOT EXISTS `issues` (`id` TEXT NOT NULL, `source` TEXT NOT NULL, `metronId` INTEGER, `title` TEXT NOT NULL, `series` TEXT NOT NULL, `number` TEXT NOT NULL, `year` INTEGER, `image` TEXT, `description` TEXT, `publisher` TEXT, `status` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, `completedAt` INTEGER, `modifiedAt` INTEGER NOT NULL, `inLibrary` INTEGER NOT NULL DEFAULT 1, `rating` INTEGER, `ratingUpdatedAt` INTEGER, `metronSeriesId` INTEGER, PRIMARY KEY(`id`))")
        old.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_issues_metronId` ON `issues` (`metronId`)")
        old.execSQL("CREATE TABLE IF NOT EXISTS `saved_series` (`id` TEXT NOT NULL, `metronId` INTEGER NOT NULL, `title` TEXT NOT NULL, `publisher` TEXT, `year` INTEGER, `image` TEXT, `description` TEXT, `issueCount` INTEGER, `savedAt` INTEGER NOT NULL, `inLibrary` INTEGER NOT NULL DEFAULT 1, PRIMARY KEY(`id`))")
        old.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_series_metronId` ON `saved_series` (`metronId`)")
        old.execSQL("CREATE TABLE IF NOT EXISTS `sagas` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `cover` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        old.execSQL("CREATE TABLE IF NOT EXISTS `saga_entries` (`id` TEXT NOT NULL, `sagaId` TEXT NOT NULL, `type` TEXT NOT NULL, `seriesId` TEXT, `issueId` TEXT, `position` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`sagaId`) REFERENCES `sagas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`seriesId`) REFERENCES `saved_series`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION , FOREIGN KEY(`issueId`) REFERENCES `issues`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )")
        old.execSQL("CREATE INDEX IF NOT EXISTS `index_saga_entries_sagaId` ON `saga_entries` (`sagaId`)")
        old.execSQL("CREATE INDEX IF NOT EXISTS `index_saga_entries_seriesId` ON `saga_entries` (`seriesId`)")
        old.execSQL("CREATE INDEX IF NOT EXISTS `index_saga_entries_issueId` ON `saga_entries` (`issueId`)")
        old.execSQL("CREATE TABLE IF NOT EXISTS `saga_tracked_issues` (`id` TEXT NOT NULL, `entryId` TEXT NOT NULL, `issueId` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`entryId`) REFERENCES `saga_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`issueId`) REFERENCES `issues`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )")
        old.execSQL("CREATE INDEX IF NOT EXISTS `index_saga_tracked_issues_entryId` ON `saga_tracked_issues` (`entryId`)")
        old.execSQL("CREATE INDEX IF NOT EXISTS `index_saga_tracked_issues_issueId` ON `saga_tracked_issues` (`issueId`)")
        old.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_saga_tracked_issues_entryId_issueId` ON `saga_tracked_issues` (`entryId`, `issueId`)")
        old.execSQL("INSERT INTO issues VALUES ('kept','MANUAL',NULL,'Kept','','',NULL,NULL,NULL,NULL,'COMPLETED',1,2,3,1,4,4,NULL)")
        old.execSQL("INSERT INTO saved_series VALUES ('series',5,'Series',NULL,NULL,NULL,NULL,1,1,1)")
        old.version = 2; old.close()
        database = Room.databaseBuilder(context, PanelDatabase::class.java, name).addMigrations(PanelDatabase.MIGRATION_2_3, READING_MIGRATION_3_4, BACKUP_MIGRATION_4_5, CATALOG_MIGRATION_5_6, HABIT_MIGRATION_6_7, RATINGS_MIGRATION_7_8, FOLDER_MIGRATION_8_9, PanelDatabase.MIGRATION_9_10).build()
        val issue = runBlocking { database!!.issues().byId("kept")!! }
        assertTrue(issue.queued.not()); assertEquals(-1, issue.queuePosition)
        assertEquals(ReadingStatus.COMPLETED, issue.status); assertEquals(4, issue.rating)
        runBlocking { assertFalse(database!!.sagas().seriesById("series")!!.favorite) }
        database!!.close(); database = null; context.deleteDatabase(name)
    }

    @Test fun migrationPreservesV1ReadingHistory() = runBlocking {
        val name = "migration-test.db"
        context.deleteDatabase(name)
        val old = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        old.execSQL("CREATE TABLE IF NOT EXISTS issues (id TEXT NOT NULL PRIMARY KEY, source TEXT NOT NULL, metronId INTEGER, title TEXT NOT NULL, series TEXT NOT NULL, number TEXT NOT NULL, year INTEGER, image TEXT, description TEXT, publisher TEXT, status TEXT NOT NULL, addedAt INTEGER NOT NULL, completedAt INTEGER, modifiedAt INTEGER NOT NULL)")
        old.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_issues_metronId ON issues (metronId)")
        old.execSQL("INSERT INTO issues (id,source,metronId,title,series,number,year,image,description,publisher,status,addedAt,completedAt,modifiedAt) VALUES ('old','METRON',42,'Civil War #1','Civil War','1',2006,NULL,NULL,'Marvel','COMPLETED',100,200,300)")
        old.version = 1
        old.close()
        database = Room.databaseBuilder(context, PanelDatabase::class.java, name)
            .addMigrations(PanelDatabase.MIGRATION_1_2, PanelDatabase.MIGRATION_2_3, READING_MIGRATION_3_4, BACKUP_MIGRATION_4_5, CATALOG_MIGRATION_5_6, HABIT_MIGRATION_6_7, RATINGS_MIGRATION_7_8, FOLDER_MIGRATION_8_9, PanelDatabase.MIGRATION_9_10).build()
        val issue = database!!.issues().byId("old")
        assertNotNull(issue)
        assertEquals(ReadingStatus.COMPLETED, issue!!.status)
        assertEquals(200L, issue.completedAt)
        assertTrue(issue.inLibrary)
        assertNull(issue.rating)
        assertNull(issue.metronSeriesId)
        assertEquals(42, issue.metronId)
        database!!.close(); database = null
        context.deleteDatabase(name)
        Unit
    }

    @Test fun sagaSeriesAndRatingsShareCanonicalIssue() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(context, PanelDatabase::class.java).build()
        val db = database!!
        val sagas = SagaRepository(db)
        val library = LibraryRepository(db.issues(), db)
        val dto = CatalogSeries(id = 8, series = "Civil War", yearBegan = 2006, publisher = CatalogPublisher(1, "Marvel"), issueCount = 2)
        val series = sagas.saveSeries(dto)
        assertEquals(series.id, sagas.saveSeries(dto).id)
        val first = CatalogIssue(id = 101, series = CatalogIssueSeries(8, "Civil War"), number = "1", issue = "Civil War #1")
        val second = CatalogIssue(id = 102, series = CatalogIssueSeries(8, "Civil War"), number = "2", issue = "Civil War #2")
        val sagaA = sagas.createSaga("Saga MCU", "Personal order")
        val sagaB = sagas.createSaga("Marvel Essentials", "")
        sagas.addSeries(sagaA.id, dto, listOf(first, second))
        val canonical = db.issues().byMetronId(101)!!
        assertFalse(sagas.addIssue(sagaA.id, canonical))
        assertTrue(sagas.addIssue(sagaB.id, canonical))
        library.setStatus(canonical, ReadingStatus.COMPLETED)
        library.setRating(canonical, 0)
        val updated = db.issues().byMetronId(101)!!
        assertEquals(0, updated.rating)
        assertEquals(ReadingStatus.COMPLETED, updated.status)
        val entries = db.sagas().observeEntries().first()
        val tracked = db.sagas().observeTracked().first()
        val issues = db.issues().observeAll().first()
        assertEquals(50, sagaProgress(entries.filter { it.sagaId == sagaA.id }, tracked, issues).percent)
        assertEquals(100, sagaProgress(entries.filter { it.sagaId == sagaB.id }, tracked, issues).percent)
        sagas.removeSeries(series)
        assertFalse(db.sagas().seriesById(series.id)!!.inLibrary)
        assertEquals(0, db.issues().byMetronId(101)!!.rating)
        library.setRating(updated, null)
        assertNull(db.issues().byMetronId(101)!!.rating)
        sagas.deleteSaga(sagaA)
        assertNotNull(db.issues().byMetronId(101))
    }

    @Test fun sagaRenameAndEntryOrderPersist() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(context, PanelDatabase::class.java).build()
        val db = database!!; val repo = SagaRepository(db)
        val saga = repo.createSaga("Original", "")
        repo.renameSaga(saga, "Renamed", "Description")
        assertEquals("Renamed", db.sagas().sagaById(saga.id)?.name)
        val a = SavedIssue(title = "A"); val b = SavedIssue(title = "B")
        db.issues().insert(a); db.issues().insert(b)
        assertTrue(repo.addIssue(saga.id, a))
        assertTrue(repo.addIssue(saga.id, b))
        val second = db.sagas().entriesFor(saga.id)[1]
        repo.moveEntry(second, -1)
        assertEquals(b.id, db.sagas().entriesFor(saga.id).first().issueId)
    }
}
