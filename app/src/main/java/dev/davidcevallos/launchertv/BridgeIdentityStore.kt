package dev.davidcevallos.launchertv

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.davidcevallos.tvremote.core.SoftwareIdentity
import dev.davidcevallos.tvremote.core.TlsIdentity
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Identidad TLS RSA-2048 del puente local (loopback) hacia Android TV Remote Service.
 * En Android 6+ (API 23+) la llave privada se cifra con AES-256-GCM en AndroidKeyStore.
 */
object BridgeIdentityStore {

    private const val FILE_NAME = "bridge_identity.bin"
    private const val KEY_ALIAS = "david_launcher_bridge_wrap"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun loadOrCreate(context: Context): TlsIdentity {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (file.isFile) {
            runCatching {
                val raw = decrypt(file.readBytes())
                return SoftwareIdentity.decode(raw)
            }
        }
        val fresh = SoftwareIdentity.generate("DavidLauncherWebBridge")
        runCatching { file.writeBytes(encrypt(fresh.encode())) }
        return fresh
    }

    fun reset(context: Context) {
        runCatching { File(context.applicationContext.filesDir, FILE_NAME).delete() }
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return plain
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain)
        return byteArrayOf(iv.size.toByte()) + iv + ct
    }

    private fun decrypt(stored: ByteArray): ByteArray {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return stored
        val ivLen = stored[0].toInt() and 0xFF
        val iv = stored.copyOfRange(1, 1 + ivLen)
        val ct = stored.copyOfRange(1 + ivLen, stored.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ct)
    }

    private fun wrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }
}
