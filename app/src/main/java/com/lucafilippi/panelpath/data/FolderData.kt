package com.lucafilippi.panelpath.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(tableName = "library_folders", indices = [Index("normalizedName", unique = true)])
data class LibraryFolder(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val normalizedName: String = folderNameKey(name),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

enum class FolderKind { SERIES, ISSUE }
data class FolderTarget(val universe: Universe, val kind: FolderKind, val itemId: String) {
    val key get() = "$universe:$kind:$itemId"
}

// A comic's local primary key is only unique within its universe and table.
// SQLite cannot enforce foreign keys between the two Room files. The repository
// checks ownership on write and removes links when ownership ends.
@Entity(tableName = "folder_members",
    primaryKeys = ["folderId", "universe", "kind", "itemId"],
    foreignKeys = [ForeignKey(entity = LibraryFolder::class, parentColumns = ["id"],
        childColumns = ["folderId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["universe", "kind", "itemId"])])
data class FolderMember(val folderId: String, @Embedded val target: FolderTarget)

data class OwnedId(val id: String, val metronId: Int?)
data class CompletedCount(val seriesId: Int, val total: Int)

@Dao interface FolderDao {
    @Query("SELECT * FROM library_folders ORDER BY id") fun observeFolders(): Flow<List<LibraryFolder>>
    @Query("SELECT * FROM folder_members ORDER BY folderId, universe, kind, itemId") fun observeMembers(): Flow<List<FolderMember>>
    @Query("SELECT * FROM library_folders ORDER BY id") suspend fun folders(): List<LibraryFolder>
    @Query("SELECT * FROM folder_members ORDER BY folderId, universe, kind, itemId") suspend fun members(): List<FolderMember>
    @Insert suspend fun create(folder: LibraryFolder)
    @Update suspend fun update(folder: LibraryFolder)
    @Query("DELETE FROM library_folders WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM library_folders") suspend fun clear()
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(rows: List<FolderMember>)
    @Delete suspend fun remove(rows: List<FolderMember>)
    @Query("DELETE FROM folder_members WHERE universe = :universe") suspend fun clearScope(universe: Universe)
    @Query("DELETE FROM folder_members WHERE universe = :universe AND kind = :kind AND itemId = :id")
    suspend fun unlink(universe: Universe, kind: FolderKind, id: String)
    @Query("UPDATE library_folders SET updatedAt = :now WHERE id = :id") suspend fun touch(id: String, now: Long)

    @Query("SELECT id, metronId FROM saved_series WHERE inLibrary = 1") suspend fun seriesIds(): List<OwnedId>
    @Query("SELECT id, metronId FROM issues WHERE inLibrary = 1") suspend fun issueIds(): List<OwnedId>
    @Query("SELECT * FROM saved_series WHERE inLibrary = 1 ORDER BY savedAt DESC, id") fun series(): Flow<List<SavedSeries>>
    @Query("SELECT * FROM issues WHERE inLibrary = 1 ORDER BY addedAt DESC, id") fun issues(): Flow<List<SavedIssue>>
    @Query("SELECT metronSeriesId AS seriesId, COUNT(*) AS total FROM issues WHERE metronSeriesId IS NOT NULL AND status = 'COMPLETED' GROUP BY metronSeriesId")
    fun completed(): Flow<List<CompletedCount>>
}

val FOLDER_MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE backup_preferences ADD COLUMN foldersView INTEGER NOT NULL DEFAULT 0")
        db.execSQL("""CREATE TABLE library_folders (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL,
            normalizedName TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)""")
        db.execSQL("CREATE UNIQUE INDEX index_library_folders_normalizedName ON library_folders(normalizedName)")
        db.execSQL("""CREATE TABLE folder_members (folderId TEXT NOT NULL, universe TEXT NOT NULL,
            kind TEXT NOT NULL, itemId TEXT NOT NULL, PRIMARY KEY(folderId, universe, kind, itemId),
            FOREIGN KEY(folderId) REFERENCES library_folders(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_folder_members_universe_kind_itemId ON folder_members(universe, kind, itemId)")
    }
}
