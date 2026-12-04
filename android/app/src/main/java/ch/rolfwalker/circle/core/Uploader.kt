package ch.rolfwalker.circle.core

import ch.rolfwalker.circle.CircleApp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object Uploader {
    private val mutex = Mutex()

    /**
     * Sends everything in the queue. Returns false if the device has been blocked on the server.
     * Network problems keep the data for the next attempt.
     */
    suspend fun flush(app: CircleApp): Boolean = mutex.withLock {
        while (true) {
            val account = app.session.account.value ?: return@withLock false
            val (last, batch) = app.queue.peek()
            if (batch.isEmpty()) break
            try {
                app.session.pausedUntil = Format.millis(Api.send(account, batch))
            } catch (e: ApiException) {
                if (e.status == 401) {
                    app.session.clear()
                    app.queue.clear()
                    return@withLock false
                }
                // A batch the server rejects as invalid would block the queue forever.
                if (e.status != 400) break
            } catch (e: java.io.IOException) {
                break
            }
            app.queue.removeThrough(last)
            app.session.lastUpload = System.currentTimeMillis()
        }
        true
    }
}
