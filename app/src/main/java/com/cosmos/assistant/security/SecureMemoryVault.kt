package com.cosmos.assistant.security

import android.content.Context
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.flow.first
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.security.SecureRandom

private val Context.secureStore by preferencesDataStore(name = "cosmos_vault")

class SecureMemoryVault(private val context: Context) {

    private val dbKeyPref = stringPreferencesKey("encrypted_db_passphrase")

    init {
        System.loadLibrary("sqlcipher")
        AeadConfig.register()
    }

    private fun getAead(): Aead {
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(context, "cosmos_tink_keyset", "cosmos_tink_prefs")
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri("android-keystore://cosmos_master_key")
            .build()
            .keysetHandle
        return keysetHandle.getPrimitive(Aead::class.java)
    }

    private suspend fun getOrCreatePassphrase(): ByteArray {
        val aead = getAead()
        val stored = context.secureStore.data.first()[dbKeyPref]

        if (stored != null) {
            val cipherBytes = Base64.decode(stored, Base64.NO_WRAP)
            return aead.decrypt(cipherBytes, null)
        }

        val rawPassphrase = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val encrypted = aead.encrypt(rawPassphrase, null)
        val encoded = Base64.encodeToString(encrypted, Base64.NO_WRAP)

        context.secureStore.edit { it[dbKeyPref] = encoded }
        return rawPassphrase
    }

    suspend fun openEncryptedDb(): SQLiteDatabase {
        val dbFile = context.getDatabasePath("cosmos_memory_vault.db")
        val passphrase = getOrCreatePassphrase()
        return SQLiteDatabase.openOrCreateDatabase(
            dbFile.absolutePath,
            passphrase,
            null,
            null,
            null
        ).also {
            passphrase.fill(0)
        }
    }
}
