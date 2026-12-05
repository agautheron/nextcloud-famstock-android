package io.github.agautheron.famstock.data

import io.github.agautheron.famstock.core.ApiException
import io.github.agautheron.famstock.core.AuthException
import io.github.agautheron.famstock.core.SyncEngine
import io.github.agautheron.famstock.core.asSyncApi
import io.github.agautheron.famstock.core.pendingPhotoPaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Running : SyncStatus
    data class Failed(val reason: Reason, val detail: String? = null) : SyncStatus

    enum class Reason { OFFLINE, AUTH, ACCESS, SERVER }
}

/** Runs syncs one at a time per account and publishes their status. */
class SyncManager(private val graph: AppGraph) {
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val _status = MutableStateFlow<Map<String, SyncStatus>>(emptyMap())
    val status: StateFlow<Map<String, SyncStatus>> = _status.asStateFlow()

    private fun set(accountId: String, status: SyncStatus) = _status.update { it + (accountId to status) }

    /** Syncs an account; returns false if it could not reach the end. */
    suspend fun sync(account: Account): Boolean = withContext(Dispatchers.IO) {
        locks.getOrPut(account.id) { Mutex() }.withLock {
            set(account.id, SyncStatus.Running)
            val result = try {
                val store = graph.store(account.id)
                SyncEngine(graph.api(account).asSyncApi(), store, graph.photoCache(account.id)).sync()
                cleanPendingPhotos(account.id)
                SyncStatus.Idle
            } catch (e: CancellationException) {
                set(account.id, SyncStatus.Idle)
                throw e
            } catch (e: AuthException) {
                SyncStatus.Failed(SyncStatus.Reason.AUTH, e.message)
            } catch (e: ApiException) {
                SyncStatus.Failed(if (e.status == 403) SyncStatus.Reason.ACCESS else SyncStatus.Reason.SERVER, e.message)
            } catch (e: IOException) {
                SyncStatus.Failed(SyncStatus.Reason.OFFLINE, e.message)
            } catch (e: Exception) {
                SyncStatus.Failed(SyncStatus.Reason.SERVER, e.message)
            }
            set(account.id, result)
            // overdue loans are known offline too
            runCatching { LoanReminders.update(graph.context, account, graph) }
            result == SyncStatus.Idle
        }
    }

    /** Pictures picked in an editor that was then cancelled. */
    private fun cleanPendingPhotos(accountId: String) {
        val keep = graph.store(accountId).current.pendingPhotoPaths()
        val hourAgo = System.currentTimeMillis() - 3_600_000
        graph.pendingPhotoDir(accountId).listFiles()?.forEach {
            if (it.path !in keep && it.lastModified() < hourAgo) it.delete()
        }
    }
}
