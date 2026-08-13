package com.tingshu.app.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    val sourceCode: String = "",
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
    val sourceCode: String = "",
    val sourceName: String = "",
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
    /**
     * 播放进度可能由定时器、暂停和切集并发提交；只允许较新的快照覆盖，避免旧协程晚完成后进度倒退。
     */
    @Query(
        """
        INSERT INTO history (
            url, title, bookUrl, episodeTitle, episodeUrl, cover,
            sourceCode, sourceName, position, duration, updatedTime
        ) VALUES (
            :url, :title, :bookUrl, :episodeTitle, :episodeUrl, :cover,
            :sourceCode, :sourceName, :position, :duration, :updatedTime
        )
        ON CONFLICT(url) DO UPDATE SET
            title = excluded.title,
            bookUrl = excluded.bookUrl,
            episodeTitle = excluded.episodeTitle,
            episodeUrl = excluded.episodeUrl,
            cover = excluded.cover,
            sourceCode = excluded.sourceCode,
            sourceName = excluded.sourceName,
            position = excluded.position,
            duration = excluded.duration,
            updatedTime = excluded.updatedTime
        WHERE excluded.updatedTime >= history.updatedTime
        """
    )
    suspend fun saveProgress(
        url: String,
        title: String,
        bookUrl: String,
        episodeTitle: String,
        episodeUrl: String,
        cover: String,
        sourceCode: String,
        sourceName: String,
        position: Long,
        duration: Long,
        updatedTime: Long,
    )

    @Query("SELECT * FROM history ORDER BY updatedTime DESC LIMIT 200")
    fun observeHistory(): Flow<List<History>>

    @Query("SELECT * FROM history WHERE url = :url")
    suspend fun getHistory(url: String): History?

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Database(
    entities = [ShelfBook::class, History::class],
    version = 3,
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
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 旧书架只记录书源名称，补充稳定 code 后才能在书源改名时继续找回详情规则。
                db.execSQL("ALTER TABLE shelf_books ADD COLUMN sourceCode TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 播放历史需要书源标识才能重新解析章节，空默认值保留旧历史且避免破坏升级。
                db.execSQL("ALTER TABLE history ADD COLUMN sourceCode TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE history ADD COLUMN sourceName TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
