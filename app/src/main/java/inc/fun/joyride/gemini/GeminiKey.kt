package inc.`fun`.joyride.gemini

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Guarda la clave de Gemini cifrada con una llave del AndroidKeyStore. Nunca sale del teléfono. */
internal object GeminiKey {
    private const val ALIAS = "joyride_gemini_api_key"
    private const val PREFS = "gemini"

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Guarda una o varias claves (si una se queda sin cuota, se usa la siguiente). */
    fun save(ctx: Context, keys: List<String>) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        val data = cipher.iv + cipher.doFinal(keys.joinToString("\n").toByteArray())
        prefs(ctx).edit().putString("key", Base64.encodeToString(data, Base64.NO_WRAP))
            .remove("model").remove("model_lite").remove("auth").remove("key_index").apply()
    }

    fun loadAll(ctx: Context): List<String> = load(ctx)?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    private fun load(ctx: Context): String? = try {
        val data = Base64.decode(prefs(ctx).getString("key", null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, data.copyOf(12)))
        String(cipher.doFinal(data, 12, data.size - 12))
    } catch (e: Exception) {
        null
    }

    fun has(ctx: Context) = prefs(ctx).contains("key")

    fun clear(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        try { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) } catch (_: Exception) {}
    }

    fun model(ctx: Context): String? = prefs(ctx).getString("model", null)
    fun saveModel(ctx: Context, model: String) = prefs(ctx).edit().putString("model", model).apply()
    fun liteModel(ctx: Context): String? = prefs(ctx).getString("model_lite", null)
    fun saveLiteModel(ctx: Context, model: String) = prefs(ctx).edit().putString("model_lite", model).apply()
    fun keyIndex(ctx: Context): Int = prefs(ctx).getInt("key_index", 0)
    fun saveKeyIndex(ctx: Context, i: Int) = prefs(ctx).edit().putInt("key_index", i).apply()
    fun auth(ctx: Context): String? = prefs(ctx).getString("auth", null)
    fun saveAuth(ctx: Context, auth: String) = prefs(ctx).edit().putString("auth", auth).apply()
}
