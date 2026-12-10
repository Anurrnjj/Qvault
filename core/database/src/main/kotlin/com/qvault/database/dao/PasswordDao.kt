package com.qvault.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.qvault.database.entity.PasswordEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PasswordDao {
    @Query("SELECT * FROM password_entries ORDER BY isFavorite DESC, updatedAt DESC")
    fun observeAll(): Flow<List<PasswordEntryEntity>>

    @Query("SELECT * FROM password_entries ORDER BY isFavorite DESC, updatedAt DESC")
    suspend fun getAll(): List<PasswordEntryEntity>

    @Query("SELECT * FROM password_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PasswordEntryEntity?

    @Query(
        """
        SELECT * FROM password_entries
        WHERE title LIKE '%' || :query || '%'
           OR username LIKE '%' || :query || '%'
           OR websiteUrl LIKE '%' || :query || '%'
           OR category LIKE '%' || :query || '%'
        ORDER BY isFavorite DESC, updatedAt DESC
        """,
    )
    fun search(query: String): Flow<List<PasswordEntryEntity>>

    @Query(
        """
        SELECT * FROM password_entries
        WHERE (:domain IS NOT NULL AND normalizedDomain = :domain)
           OR (:packageName IS NOT NULL AND androidPackageName = :packageName)
        ORDER BY lastUsedAt DESC, updatedAt DESC
        """,
    )
    suspend fun findForAutofill(domain: String?, packageName: String?): List<PasswordEntryEntity>

    @Query(
        """
        SELECT * FROM password_entries
        WHERE username = :username
          AND ((:domain IS NOT NULL AND normalizedDomain = :domain)
            OR (:packageName IS NOT NULL AND androidPackageName = :packageName))
        LIMIT 1
        """,
    )
    suspend fun findExistingCredential(username: String, domain: String?, packageName: String?): PasswordEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: PasswordEntryEntity)

    @Update
    suspend fun update(entry: PasswordEntryEntity)

    @Query("UPDATE password_entries SET lastUsedAt = :timestamp WHERE id = :id")
    suspend fun markUsed(id: String, timestamp: Long = System.currentTimeMillis())

    @Delete
    suspend fun delete(entry: PasswordEntryEntity)

    @Query("DELETE FROM password_entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM password_entries")
    suspend fun count(): Int
}
