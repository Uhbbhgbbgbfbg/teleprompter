package com.teleprompter.pro.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ScriptDao {

    @Query(
        "SELECT id, title, substr(body, 1, 160) AS preview, wordCount, folderId, updatedAt " +
            "FROM scripts " +
            "WHERE (:folderId IS NULL OR folderId = :folderId) " +
            "AND (title LIKE '%' || :q || '%' OR body LIKE '%' || :q || '%') " +
            "ORDER BY updatedAt DESC"
    )
    abstract fun observe(folderId: Long?, q: String): Flow<List<ScriptItem>>

    @Query("SELECT * FROM scripts WHERE id = :id")
    abstract suspend fun get(id: Long): Script?

    @Upsert
    abstract suspend fun upsert(s: Script): Long

    @Query("DELETE FROM scripts WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE")
    abstract fun folders(): Flow<List<ScriptFolder>>

    @Insert
    abstract suspend fun insertFolder(f: ScriptFolder): Long

    @Query("DELETE FROM folders WHERE id = :id")
    abstract suspend fun deleteFolderRow(id: Long)

    @Query("UPDATE scripts SET folderId = NULL WHERE folderId = :id")
    abstract suspend fun detachScripts(id: Long)

    @Transaction
    open suspend fun removeFolder(id: Long) {
        detachScripts(id)
        deleteFolderRow(id)
    }

    /** Kaydeder; yeni kayıtta üretilen id'yi, güncellemede mevcut id'yi döndürür. */
    open suspend fun save(id: Long, title: String, body: String, folderId: Long?): Long {
        val t = title.trim().ifEmpty { "Adsız metin" }
        val words = countWords(body)
        val rid = upsert(
            Script(
                id = id, title = t, body = body, wordCount = words,
                folderId = folderId, updatedAt = System.currentTimeMillis()
            )
        )
        return if (id == 0L) rid else id
    }

    companion object {
        fun countWords(text: String): Int {
            var n = 0
            var inWord = false
            for (c in text) {
                if (c.isWhitespace()) inWord = false
                else if (!inWord) { inWord = true; n++ }
            }
            return n
        }
    }
}

@Database(entities = [Script::class, ScriptFolder::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): ScriptDao

    companion object {
        fun create(ctx: Context): AppDb =
            Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "teleprompter.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
