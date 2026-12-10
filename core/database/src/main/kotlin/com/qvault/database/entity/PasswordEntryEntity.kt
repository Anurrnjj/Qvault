package com.qvault.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Stored inside the SQLCipher-encrypted Room database.
 * Sensitive fields (`encryptedPassword`, `encryptedNotes`, `encryptedTotpSecret`) are
 * additionally authenticated with AES-256-GCM (`K_field`) bound to `id` via AAD.
 */
@Entity(
    tableName = "password_entries",
    indices = [
        Index(value = ["normalizedDomain"]),
        Index(value = ["androidPackageName"]),
        Index(value = ["title"]),
    ],
)
data class PasswordEntryEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val username: String,
    val encryptedPassword: ByteArray,
    val websiteUrl: String? = null,
    val normalizedDomain: String? = null,
    val androidPackageName: String? = null,
    val encryptedNotes: ByteArray? = null,
    val encryptedTotpSecret: ByteArray? = null,
    val category: String = "General",
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PasswordEntryEntity) return false
        return id == other.id &&
            title == other.title &&
            username == other.username &&
            encryptedPassword.contentEquals(other.encryptedPassword) &&
            websiteUrl == other.websiteUrl &&
            normalizedDomain == other.normalizedDomain &&
            androidPackageName == other.androidPackageName &&
            category == other.category &&
            isFavorite == other.isFavorite
    }

    override fun hashCode(): Int = id.hashCode()
}
