package com.tingshu.app.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.tingshu.app.App
import kotlinx.coroutines.flow.Flow

/** 书架书籍 */
@Entity(tableName = "shelf_books")
data class ShelfBook(
    @PrimaryKey val url: String,
    val title: String,
    val author: String = "",
    val cover: String = "",
    val desc: String = "",
    val sourceName: String = "",
    val addedTime: Long = System.currentTimeMillis(),
)

/** 播放历史 */
@Entity(tableName = "history")
data class History(
    @PrimaryKey val url: String,
    val title: String,
    val bookUrl: String,
    val episodeTitle: String,
    val episodeUrl: String,
    val cover: String = "",
    val position: Long = 0,
    val duration: Long = 0,
    val updatedTime: Long = System.currentTimeMillis(),
)

@Dao
interface ShelfDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addBook(book: ShelfBook)

    @Query("DELETE FROM shelf_books WHERE url = :url")
    suspend fun removeBook(url: String)

    @Query("SELECT * FROM shelf_books ORDER BY addedTime DESC")
    fun observeShelf(): Flow<List<ShelfBook>>

    @Query("SELECT * FROM shelf_books WHERE url = :url")
    suspend fun getBook(url: String): ShelfBook?

    @Query("SELECT COUNT(*) FROM shelf_books WHERE url = :url")
    suspend fun isOnShelf(url: String): Int
}

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addHistory(item: History)

    @Query("SELECT * FROM history ORDER BY updatedTime DESC LIMIT 200")
    fun observeHistory(): Flow<List<History>>

    @Query("SELECT * FROM history WHERE url = :url")
    suspend fun getHistory(url: String): History?

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Database(
    entities = [ShelfBook::class, History::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun shelfDao(): ShelfDao
    abstract fun historyDao(): HistoryDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: androidx.room.Room.databaseBuilder(
                    App.instance,
                    AppDatabase::class.java,
                    "tingshu.db"
                ).build().also { instance = it }
            }
        }
    }
}
