package theeclecticdomain.lvarchiveplayer.data.user

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UserDataDaoInstrumentedTest {
    private lateinit var db: UserDataDatabase
    private lateinit var dao: UserDataDao

    @Before
    fun createDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, UserDataDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.dao()
    }

    @After
    fun closeDatabase() {
        db.close()
    }

    @Test
    fun itemStateRoundTripsFavoriteHiddenAndFinishedFlags() = runBlocking {
        assertFalse(dao.hasItemState(UserDataStore.KIND_FAVORITE, "lv_1"))

        dao.upsertItemState(UserItemStateEntity(UserDataStore.KIND_FAVORITE, "lv_1", 10L))
        dao.upsertItemState(UserItemStateEntity(UserDataStore.KIND_HIDDEN, "lv_2", 20L))
        dao.upsertItemState(UserItemStateEntity(UserDataStore.KIND_FINISHED, "lv_3", 30L))

        assertTrue(dao.hasItemState(UserDataStore.KIND_FAVORITE, "lv_1"))
        assertEquals(listOf("lv_1"), dao.itemStateIds(UserDataStore.KIND_FAVORITE))
        assertEquals(listOf("lv_2"), dao.itemStateIds(UserDataStore.KIND_HIDDEN))
        assertEquals(listOf("lv_3"), dao.itemStateIds(UserDataStore.KIND_FINISHED))

        dao.deleteItemState(UserDataStore.KIND_FAVORITE, "lv_1")
        assertFalse(dao.hasItemState(UserDataStore.KIND_FAVORITE, "lv_1"))
    }

    @Test
    fun audioProgressUpsertKeepsLatestResumeData() = runBlocking {
        dao.upsertAudioProgress(
            AudioProgressEntity(
                workId = "lv_42",
                mediaIndex = 1,
                positionMs = 12_345L,
                listenedPercent = 7,
                lastPlayedMs = 100L,
                lastOpenedMs = 50L,
            )
        )
        dao.upsertAudioProgress(
            AudioProgressEntity(
                workId = "lv_42",
                mediaIndex = 2,
                positionMs = 67_890L,
                listenedPercent = 55,
                lastPlayedMs = 200L,
                lastOpenedMs = 150L,
            )
        )

        val saved = dao.audioProgress("lv_42")
        assertEquals(2, saved?.mediaIndex)
        assertEquals(67_890L, saved?.positionMs)
        assertEquals(55, saved?.listenedPercent)
        assertEquals(listOf("lv_42"), dao.recentAudioIds(limit = 10))
    }

    @Test
    fun recentSearchOldKeysCanBePrunedAfterLimit() = runBlocking {
        dao.upsertRecentSearch(RecentSearchEntity("a", "Alice", 100L))
        dao.upsertRecentSearch(RecentSearchEntity("b", "Black Beauty", 200L))
        dao.upsertRecentSearch(RecentSearchEntity("c", "Call of the Wild", 300L))

        assertEquals(listOf("Call of the Wild", "Black Beauty"), dao.recentSearchQueries(limit = 2))
        assertEquals(listOf("a"), dao.oldRecentSearchKeys(keep = 2))

        dao.deleteRecentSearches(listOf("a"))
        assertEquals(listOf("c", "b"), dao.allRecentSearches().map { it.normalizedQuery })
    }

    @Test
    fun collectionsPreserveInsertionOrderWithinCollection() = runBlocking {
        dao.upsertCollectionItem(CollectionItemEntity("Adventure", "lv_1", 100L))
        dao.upsertCollectionItem(CollectionItemEntity("Adventure", "pg_2", 200L))
        dao.upsertCollectionItem(CollectionItemEntity("Reference", "pg_3", 300L))

        assertEquals(listOf("Adventure", "Reference"), dao.collectionNames())
        assertTrue(dao.hasCollectionItem("Adventure", "lv_1"))
        assertEquals(listOf("lv_1", "pg_2"), dao.collectionIds("Adventure"))

        dao.deleteCollectionItem("Adventure", "lv_1")
        assertFalse(dao.hasCollectionItem("Adventure", "lv_1"))
        assertEquals(listOf("pg_2"), dao.collectionIds("Adventure"))
    }
}
