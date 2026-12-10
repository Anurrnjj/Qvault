package com.qvault.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.qvault.crypto.SecretBytes
import com.qvault.database.dao.DocumentDao
import com.qvault.database.dao.PasswordDao
import com.qvault.database.entity.DocumentEntity
import com.qvault.database.entity.PasswordEntryEntity
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.net.URI

@Database(
    entities = [
        PasswordEntryEntity::class,
        DocumentEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class QVaultDatabase : RoomDatabase() {
    abstract fun passwordDao(): PasswordDao
    abstract fun documentDao(): DocumentDao

    companion object {
        const val DB_NAME = "qvault_encrypted.db"

        @Volatile
        private var nativeLoaded = false

        private fun ensureSqlCipherLoaded() {
            if (!nativeLoaded) {
                synchronized(this) {
                    if (!nativeLoaded) {
                        System.loadLibrary("sqlcipher")
                        nativeLoaded = true
                    }
                }
            }
        }

        /**
         * Opens the SQLCipher 4 encrypted Room database using the 256-bit `K_db` subkey.
         * The temporary raw passphrase copy passed to SQLCipher is cleared immediately after factory init.
         */
        fun open(context: Context, dbKey: SecretBytes): QVaultDatabase {
            ensureSqlCipherLoaded()
            val keyHexPassphrase = dbKey.useBytes { bytes ->
                // Convert 32-byte binary key into raw SQLCipher x'<hex>' key material
                bytes.joinToString("") { "%02x".format(it) }.toByteArray(Charsets.UTF_8)
            }
            val factory = SupportOpenHelperFactory(keyHexPassphrase)
            SecretBytes.zeroize(keyHexPassphrase)

            return Room.databaseBuilder(
                context.applicationContext,
                QVaultDatabase::class.java,
                DB_NAME,
            )
                .openHelperFactory(factory)
                .build()
        }
    }
}

/**
 * Normalizes URLs / browser domains to their registrable domain (eTLD+1 heuristic)
 * so autofill matches `accounts.google.com` <-> `google.com` while blocking phishing mismatches.
 */
object DomainNormalizer {
    private val multiPartTlds = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk",
        "co.in", "org.in", "net.in", "gov.in", "ac.in",
        "com.au", "net.au", "org.au", "com.br", "co.jp", "co.nz", "com.sg",
    )

    fun normalize(rawUrlOrDomain: String?): String? {
        if (rawUrlOrDomain.isNullOrBlank()) return null
        val trimmed = rawUrlOrDomain.trim().lowercase()
        val host = try {
            val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            URI(withScheme).host?.trimEnd('.') ?: return null
        } catch (_: Exception) {
            return null
        }
        val cleanHost = host.removePrefix("www.")
        val parts = cleanHost.split('.')
        if (parts.size <= 2) return cleanHost

        val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        return if (lastTwo in multiPartTlds && parts.size >= 3) {
            "${parts[parts.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }
}
