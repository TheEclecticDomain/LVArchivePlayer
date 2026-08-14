package theeclecticdomain.lvarchiveplayer.data.user

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Entity(tableName = "user_meta")
data class UserMetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(tableName = "user_item_state", primaryKeys = ["kind", "workId"])
data class UserItemStateEntity(
    val kind: String,
    val workId: String,
    val updatedAtMs: Long,
)

@Entity(tableName = "audio_progress")
data class AudioProgressEntity(
    @PrimaryKey val workId: String,
    val mediaIndex: Int,
    val positionMs: Long,
    val listenedPercent: Int?,
    val lastPlayedMs: Long,
    val lastOpenedMs: Long,
)

@Entity(tableName = "recent_search")
data class RecentSearchEntity(
    @PrimaryKey val normalizedQuery: String,
    val query: String,
    val updatedAtMs: Long,
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val positionMs: Long,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val chapterLabel: String?,
    val title: String?,
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val positionMs: Long,
    val title: String,
    val body: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(tableName = "queue_items")
data class QueueItemEntity(
    @PrimaryKey val itemId: String,
    val position: Int,
)

@Entity(tableName = "queue_meta")
data class QueueMetaEntity(
    @PrimaryKey val id: String = "default",
    val selectedIndex: Int,
)

@Entity(tableName = "collection_items", primaryKeys = ["name", "workId"])
data class CollectionItemEntity(
    val name: String,
    val workId: String,
    val addedAtMs: Long,
)

@Entity(tableName = "book_overrides")
data class BookOverrideEntity(
    @PrimaryKey val bookId: String,
    val speed: Float?,
    val pitch: Float?,
    val silenceSkip: Boolean?,
    val volumeBoostDb: Int?,
)

@Entity(tableName = "ebook_progress")
data class EbookProgressEntity(
    @PrimaryKey val bookId: String,
    val scroll: Int,
    val chapterIndex: Int?,
    val charOffsetInChapter: Int?,
    val percentInChapter: Float?,
    val lastReadAtMs: Long,
)

@Entity(tableName = "readium_progress")
data class ReadiumProgressEntity(
    @PrimaryKey val bookId: String,
    val progression: Float?,
    val locatorJson: String?,
    val updatedAtMs: Long,
)

@Entity(tableName = "tts_progress")
data class TtsProgressEntity(
    @PrimaryKey val bookId: String,
    val progress: Float,
    val updatedAtMs: Long,
)

@Entity(tableName = "local_items")
data class LocalItemEntity(
    @PrimaryKey val id: String,
    val title: String,
    val uri: String,
    val coverUri: String?,
    val ext: String,
    val addedAt: Long,
    val kind: String,
    val bookUri: String?,
)

@Entity(tableName = "local_item_uris", primaryKeys = ["itemId", "role", "position"])
data class LocalItemUriEntity(
    val itemId: String,
    val role: String,
    val position: Int,
    val uri: String,
)

@Dao
interface UserDataDao {
    @Query("SELECT value FROM user_meta WHERE `key` = :key LIMIT 1")
    suspend fun metaValue(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeta(entity: UserMetaEntity)

    @Query("DELETE FROM user_meta WHERE `key` = :key")
    suspend fun deleteMeta(key: String)

    @Query("SELECT substr(`key`, 18) FROM user_meta WHERE `key` LIKE 'collection_empty_%' ORDER BY 1 COLLATE NOCASE ASC")
    suspend fun emptyCollectionNames(): List<String>

    @Query("SELECT * FROM user_meta ORDER BY `key`")
    suspend fun allMeta(): List<UserMetaEntity>

    @Query("DELETE FROM user_meta")
    suspend fun clearMeta()

    @Query("SELECT EXISTS(SELECT 1 FROM user_item_state WHERE kind = :kind AND workId = :workId)")
    suspend fun hasItemState(kind: String, workId: String): Boolean

    @Query("SELECT workId FROM user_item_state WHERE kind = :kind ORDER BY updatedAtMs DESC")
    suspend fun itemStateIds(kind: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItemState(entity: UserItemStateEntity)

    @Query("DELETE FROM user_item_state WHERE kind = :kind AND workId = :workId")
    suspend fun deleteItemState(kind: String, workId: String)

    @Query("DELETE FROM user_item_state")
    suspend fun clearItemStates()

    @Query("SELECT * FROM user_item_state ORDER BY kind, updatedAtMs DESC")
    suspend fun allItemStates(): List<UserItemStateEntity>

    @Query("SELECT * FROM audio_progress WHERE workId = :workId LIMIT 1")
    suspend fun audioProgress(workId: String): AudioProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAudioProgress(entity: AudioProgressEntity)

    @Query("SELECT workId FROM audio_progress WHERE positionMs > 0 OR lastOpenedMs > 0 ORDER BY CASE WHEN lastOpenedMs > lastPlayedMs THEN lastOpenedMs ELSE lastPlayedMs END DESC LIMIT :limit")
    suspend fun recentAudioIds(limit: Int): List<String>

    @Query("DELETE FROM audio_progress")
    suspend fun clearAudioProgress()

    @Query("SELECT * FROM audio_progress ORDER BY workId")
    suspend fun allAudioProgress(): List<AudioProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecentSearch(entity: RecentSearchEntity)

    @Query("SELECT query FROM recent_search ORDER BY updatedAtMs DESC LIMIT :limit")
    suspend fun recentSearchQueries(limit: Int): List<String>

    @Query("SELECT normalizedQuery FROM recent_search ORDER BY updatedAtMs DESC LIMIT -1 OFFSET :keep")
    suspend fun oldRecentSearchKeys(keep: Int): List<String>

    @Query("DELETE FROM recent_search WHERE normalizedQuery IN (:keys)")
    suspend fun deleteRecentSearches(keys: List<String>)

    @Query("DELETE FROM recent_search")
    suspend fun clearRecentSearches()

    @Query("SELECT * FROM recent_search ORDER BY updatedAtMs DESC")
    suspend fun allRecentSearches(): List<RecentSearchEntity>

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY positionMs ASC")
    suspend fun bookmarksForBook(bookId: String): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks ORDER BY bookId, positionMs ASC")
    suspend fun allBookmarks(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId")
    suspend fun bookmarkEntitiesForBook(bookId: String): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(entity: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE bookId = :bookId AND id = :bookmarkId")
    suspend fun deleteBookmark(bookId: String, bookmarkId: String)

    @Query("DELETE FROM bookmarks")
    suspend fun clearBookmarks()

    @Query("SELECT * FROM notes WHERE bookId = :bookId ORDER BY positionMs ASC")
    suspend fun notesForBook(bookId: String): List<NoteEntity>

    @Query("SELECT * FROM notes ORDER BY updatedAtMs DESC")
    suspend fun allNotes(): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(entity: NoteEntity)

    @Query("DELETE FROM notes WHERE bookId = :bookId AND id = :noteId")
    suspend fun deleteNote(bookId: String, noteId: String)

    @Query("DELETE FROM notes")
    suspend fun clearNotes()

    @Query("SELECT itemId FROM queue_items ORDER BY position ASC")
    suspend fun queueIds(): List<String>

    @Query("SELECT * FROM queue_items ORDER BY position ASC")
    suspend fun allQueueItems(): List<QueueItemEntity>

    @Query("SELECT selectedIndex FROM queue_meta WHERE id = 'default' LIMIT 1")
    suspend fun queueIndex(): Int?

    @Query("DELETE FROM queue_items")
    suspend fun clearQueueItems()

    @Query("DELETE FROM queue_meta")
    suspend fun clearQueueMeta()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueueItems(items: List<QueueItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQueueMeta(meta: QueueMetaEntity)

    @Query("SELECT DISTINCT name FROM collection_items ORDER BY name COLLATE NOCASE ASC")
    suspend fun collectionNames(): List<String>

    @Query("SELECT workId FROM collection_items WHERE name = :name ORDER BY addedAtMs ASC")
    suspend fun collectionIds(name: String): List<String>

    @Query("SELECT * FROM collection_items WHERE name = :name ORDER BY addedAtMs ASC")
    suspend fun collectionItems(name: String): List<CollectionItemEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM collection_items WHERE name = :name AND workId = :workId)")
    suspend fun hasCollectionItem(name: String, workId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCollectionItem(item: CollectionItemEntity)

    @Query("DELETE FROM collection_items WHERE name = :name AND workId = :workId")
    suspend fun deleteCollectionItem(name: String, workId: String)

    @Query("DELETE FROM collection_items WHERE name = :name")
    suspend fun deleteCollection(name: String)

    @Query("DELETE FROM collection_items")
    suspend fun clearCollections()

    @Query("SELECT * FROM collection_items ORDER BY name, addedAtMs ASC")
    suspend fun allCollections(): List<CollectionItemEntity>

    @Query("SELECT * FROM book_overrides WHERE bookId = :bookId LIMIT 1")
    suspend fun bookOverride(bookId: String): BookOverrideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookOverride(entity: BookOverrideEntity)

    @Query("DELETE FROM book_overrides")
    suspend fun clearBookOverrides()

    @Query("SELECT * FROM book_overrides ORDER BY bookId")
    suspend fun allBookOverrides(): List<BookOverrideEntity>

    @Query("SELECT * FROM ebook_progress WHERE bookId = :bookId LIMIT 1")
    suspend fun ebookProgress(bookId: String): EbookProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEbookProgress(entity: EbookProgressEntity)

    @Query("SELECT bookId FROM ebook_progress ORDER BY lastReadAtMs DESC LIMIT :limit")
    suspend fun recentEbookIds(limit: Int): List<String>

    @Query("DELETE FROM ebook_progress")
    suspend fun clearEbookProgress()

    @Query("SELECT * FROM ebook_progress ORDER BY bookId")
    suspend fun allEbookProgress(): List<EbookProgressEntity>

    @Query("SELECT * FROM readium_progress WHERE bookId = :bookId LIMIT 1")
    suspend fun readiumProgress(bookId: String): ReadiumProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadiumProgress(entity: ReadiumProgressEntity)

    @Query("UPDATE readium_progress SET locatorJson = NULL, updatedAtMs = :updatedAtMs WHERE bookId = :bookId")
    suspend fun clearReadiumLocator(bookId: String, updatedAtMs: Long)

    @Query("UPDATE readium_progress SET progression = NULL, updatedAtMs = :updatedAtMs WHERE bookId = :bookId")
    suspend fun clearReadiumProgression(bookId: String, updatedAtMs: Long)

    @Query("DELETE FROM readium_progress")
    suspend fun clearReadiumProgress()

    @Query("SELECT * FROM readium_progress ORDER BY bookId")
    suspend fun allReadiumProgress(): List<ReadiumProgressEntity>

    @Query("SELECT * FROM tts_progress WHERE bookId = :bookId LIMIT 1")
    suspend fun ttsProgress(bookId: String): TtsProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTtsProgress(entity: TtsProgressEntity)

    @Query("DELETE FROM tts_progress")
    suspend fun clearTtsProgress()

    @Query("SELECT * FROM tts_progress ORDER BY bookId")
    suspend fun allTtsProgress(): List<TtsProgressEntity>

    @Query("SELECT * FROM local_items ORDER BY addedAt DESC")
    suspend fun localItems(): List<LocalItemEntity>

    @Query("SELECT * FROM local_item_uris ORDER BY itemId, role, position")
    suspend fun localUris(): List<LocalItemUriEntity>

    @Query("SELECT * FROM local_item_uris WHERE itemId = :itemId AND role = :role ORDER BY position ASC")
    suspend fun localUrisForRole(itemId: String, role: String): List<LocalItemUriEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalItems(items: List<LocalItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalUris(items: List<LocalItemUriEntity>)

    @Query("DELETE FROM local_items")
    suspend fun clearLocalItems()

    @Query("DELETE FROM local_item_uris")
    suspend fun clearLocalUris()

    @Query("DELETE FROM local_items WHERE id = :id")
    suspend fun deleteLocalItem(id: String)

    @Query("DELETE FROM local_item_uris WHERE itemId = :id")
    suspend fun deleteLocalUris(id: String)
}

@Database(
    entities = [
        UserMetaEntity::class,
        UserItemStateEntity::class,
        AudioProgressEntity::class,
        RecentSearchEntity::class,
        BookmarkEntity::class,
        NoteEntity::class,
        QueueItemEntity::class,
        QueueMetaEntity::class,
        CollectionItemEntity::class,
        BookOverrideEntity::class,
        EbookProgressEntity::class,
        ReadiumProgressEntity::class,
        TtsProgressEntity::class,
        LocalItemEntity::class,
        LocalItemUriEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class UserDataDatabase : RoomDatabase() {
    abstract fun dao(): UserDataDao

    companion object {
        @Volatile private var INSTANCE: UserDataDatabase? = null

        fun get(context: Context): UserDataDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    UserDataDatabase::class.java,
                    "user_data.db",
                )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
