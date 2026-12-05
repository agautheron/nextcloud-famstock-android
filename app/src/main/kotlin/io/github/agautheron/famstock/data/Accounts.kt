package io.github.agautheron.famstock.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.github.agautheron.famstock.core.Credentials
import io.github.agautheron.famstock.core.FamStockJson
import io.github.agautheron.famstock.core.normalizeServerUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class Account(
    val id: String,
    val server: String,
    val loginName: String,
    val displayName: String,
    /** App password, encrypted with a key that never leaves the Android Keystore. */
    val encryptedPassword: String,
) {
    val host: String get() = server.substringAfter("://")
}

@Serializable
data class AccountList(
    val accounts: List<Account> = emptyList(),
    val currentId: String? = null,
) {
    val current: Account? get() = accounts.firstOrNull { it.id == currentId } ?: accounts.firstOrNull()
}

class AccountRepository(private val file: File) {
    private val lock = Any()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AccountList> = _state.asStateFlow()

    private fun load(): AccountList = runCatching {
        if (file.exists()) FamStockJson.decodeFromString(AccountList.serializer(), file.readText()) else AccountList()
    }.getOrElse { AccountList() }

    private fun update(transform: (AccountList) -> AccountList) = synchronized(lock) {
        val next = transform(_state.value)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(FamStockJson.encodeToString(AccountList.serializer(), next))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        _state.value = next
    }

    /** Adds the account, or refreshes it if the same user on the same server logs in again. */
    fun add(credentials: Credentials, displayName: String): Account {
        val server = normalizeServerUrl(credentials.server)
        val existing = _state.value.accounts.firstOrNull { it.server == server && it.loginName == credentials.loginName }
        val account = Account(
            id = existing?.id ?: UUID.randomUUID().toString(),
            server = server,
            loginName = credentials.loginName,
            displayName = displayName,
            encryptedPassword = CredentialCipher.encrypt(credentials.appPassword),
        )
        update { list -> list.copy(accounts = list.accounts.filter { it.id != account.id } + account, currentId = account.id) }
        return account
    }

    fun select(id: String) = update { it.copy(currentId = id) }

    fun remove(id: String) = update { list ->
        val rest = list.accounts.filter { it.id != id }
        list.copy(accounts = rest, currentId = if (list.currentId == id) rest.firstOrNull()?.id else list.currentId)
    }

    fun password(account: Account): String = CredentialCipher.decrypt(account.encryptedPassword)
}

/** AES-GCM with a non-exportable Android Keystore key. */
object CredentialCipher {
    private const val ALIAS = "famstock_app_passwords"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return b64(cipher.iv) + ":" + b64(data)
    }

    fun decrypt(encoded: String): String {
        val (iv, data) = encoded.split(":", limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(data), Charsets.UTF_8)
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
