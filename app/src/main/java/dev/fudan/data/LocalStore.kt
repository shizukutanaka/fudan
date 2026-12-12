package dev.fudan.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.fudan.core.CryptoBox
import dev.fudan.core.DayRecord
import dev.fudan.core.RecordCodec
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The on-device cache of aggregated day records. Contents are sealed with
 * AES-GCM under a key that lives in the Android Keystore and never leaves
 * it. Writes are atomic (tmp file + rename), so a crash mid-write keeps the
 * previous cache. Any failure to load yields an empty cache, never a crash.
 */
class LocalStore(context: Context) {
    private val file = File(context.filesDir, "days.bin")
    private val tmp = File(context.filesDir, "days.bin.tmp")

    fun load(): List<DayRecord> {
        return try {
            if (!file.exists()) return emptyList()
            val plain = CryptoBox.open(key(), file.readBytes()) ?: return emptyList()
            RecordCodec.decode(plain.toString(Charsets.UTF_8)) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(records: List<DayRecord>) {
        try {
            val sealed = CryptoBox.seal(key(), RecordCodec.encode(records).toByteArray(Charsets.UTF_8))
            tmp.writeBytes(sealed)
            if (!tmp.renameTo(file)) {
                file.writeBytes(sealed)
                tmp.delete()
            }
        } catch (e: Exception) {
            // Caching is best-effort; the source can always be re-read.
        }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val ALIAS = "dev.fudan.dayskey"
    }
}
