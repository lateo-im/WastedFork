package me.lucky.wasted.remote.domain

import kotlinx.coroutines.sync.Mutex

/**
 * Process-wide lock shared by command reconciliation (`RemoteSyncCoordinator`) and command
 * execution (`RemoteCommandProcessor`). Keeping both paths mutually exclusive prevents a
 * reconcile from expiring a pending command while the processor is writing its attempt marker,
 * and prevents concurrent engines from racing on the same journal row.
 */
internal object RemoteJournalLock {
    val mutex = Mutex()
}
