package io.github.agautheron.famstock.data

import android.content.Context
import android.os.Build
import io.github.agautheron.famstock.BuildConfig
import io.github.agautheron.famstock.core.FamStockApi
import io.github.agautheron.famstock.core.OfflineStore
import io.github.agautheron.famstock.core.PhotoCache
import io.github.agautheron.famstock.core.ServerLogin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Application-wide objects (manual dependency injection). */
class AppGraph(val context: Context) {
    /** Outlives screens: a sync started from the UI is never cut in the middle. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Also names the app password in the user's Nextcloud security settings. */
    val userAgent: String = "Nextcloud Stock Android/${BuildConfig.VERSION_NAME} (${Build.MANUFACTURER} ${Build.MODEL})"
        .filter { it in ' '..'~' }

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
        }
        .build()

    val accounts = AccountRepository(File(context.filesDir, "accounts.json"))
    val sync = SyncManager(this)

    private val stores = ConcurrentHashMap<String, OfflineStore>()

    fun accountDir(accountId: String) = File(context.filesDir, "accounts/$accountId")
    fun store(accountId: String): OfflineStore = stores.getOrPut(accountId) { OfflineStore(File(accountDir(accountId), "store.json")) }
    fun photoCache(accountId: String) = PhotoCache(File(accountDir(accountId), "thumbs"))
    fun pendingPhotoDir(accountId: String) = File(accountDir(accountId), "pending")

    fun api(account: Account) = FamStockApi(ServerLogin(account.server, account.loginName, accounts.password(account)), http)

    fun deleteAccountData(accountId: String) {
        stores.remove(accountId)
        accountDir(accountId).deleteRecursively()
    }
}
