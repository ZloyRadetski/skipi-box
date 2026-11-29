// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import features.resources.ResourceFileDownloadCancelledException
import features.subscription.SubscriptionRedirectDecision
import features.subscription.decideSubscriptionRedirect
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI

/** A platform connection used by the shared resource-file transfer algorithm. */
interface ResourceFileDownloadConnection {
    val responseCode: Int
    val location: String?
    val contentLength: Long
    val inputStream: InputStream

    fun disconnect()
}

/** Opens one response connection for the current URL hop of an attempt. */
fun interface ResourceFileDownloadConnectionOpener {
    fun open(uri: URI): ResourceFileDownloadConnection
}

/** Creates the opener for a retry attempt. */
fun interface ResourceFileDownloadAttemptFactory {
    fun beginAttempt(): ResourceFileDownloadConnectionOpener
}

/**
 * Executes resource-file HTTP transfers while leaving connection creation,
 * cancellation state, and atomic publication to the platform host.
 */
class ResourceFileDownloadTransfer(
    private val attempts: ResourceFileDownloadAttemptFactory,
    private val publishAtomically: ((OutputStream) -> Unit) -> Unit,
    private val isCancelled: () -> Boolean,
    private val throwIfCancelled: () -> Unit,
    private val waitBeforeRetry: (Long) -> Unit = { delayMillis -> Thread.sleep(delayMillis) },
) {
    fun download(
        url: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ) {
        var lastError: Throwable? = null
        repeat(MaxAttempts) { attempt ->
            try {
                downloadWithRedirects(url, onProgress)
                return
            } catch (error: Throwable) {
                if (isCancelled()) {
                    throw ResourceFileDownloadCancelledException()
                }
                if (error is IOException && attempt < MaxAttempts - 1) {
                    lastError = error
                    waitBeforeRetry(RetryBackoffMillis * (1L shl attempt))
                } else {
                    throw error
                }
            }
        }
        throw lastError ?: error("Download failed")
    }

    private fun downloadWithRedirects(
        url: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ) {
        // A new opener captures platform attempt state (for example, one VPN
        // network snapshot) once per retry and reuses it for every redirect.
        val opener = attempts.beginAttempt()
        var currentUrl = url
        repeat(MaxRedirects) {
            val uri = URI.create(currentUrl)
            if (!uri.scheme.equals("http", ignoreCase = true) && !uri.scheme.equals("https", ignoreCase = true)) {
                error("Only HTTP and HTTPS links can be downloaded") // not an IOException: retrying cannot change it
            }
            val connection = opener.open(uri)
            try {
                val responseCode = connection.responseCode
                throwIfCancelled()
                if (responseCode in FollowedRedirectCodes) {
                    val location = connection.location ?: throw IOException("Redirect location missing")
                    val nextUrl = try {
                        URI(currentUrl).resolve(location).toString()
                    } catch (error: IllegalArgumentException) {
                        throw IOException("Redirect location is invalid", error)
                    }
                    when (val decision = decideSubscriptionRedirect(currentUrl, nextUrl)) {
                        is SubscriptionRedirectDecision.Reject -> error("Redirect refused: ${decision.reason}") // not an IOException: retrying cannot change the answer
                        else -> Unit
                    }
                    currentUrl = nextUrl
                    return@repeat
                }
                if (responseCode !in 200..299) {
                    error("HTTP $responseCode")
                }

                val totalBytes = connection.contentLength
                if (totalBytes > MaxResourceFileBytes) error(TooLargeMessage)
                connection.inputStream.use { input ->
                    publishAtomically { output ->
                        input.copyToWithProgress(output, totalBytes, throwIfCancelled, onProgress)
                    }
                }
                return
            } finally {
                connection.disconnect()
            }
        }
        error("Too many redirects")
    }
}

private val FollowedRedirectCodes = setOf(301, 302, 303, 307, 308)

private fun InputStream.copyToWithProgress(
    output: OutputStream,
    totalBytes: Long,
    throwIfCancelled: () -> Unit,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var downloadedBytes = 0L
    var reportedBytes = 0L
    onProgress(downloadedBytes, totalBytes)
    while (true) {
        throwIfCancelled()
        val bytesRead = read(buffer)
        if (bytesRead < 0) break
        throwIfCancelled()
        if (downloadedBytes + bytesRead > MaxResourceFileBytes) error(TooLargeMessage)
        output.write(buffer, 0, bytesRead)
        downloadedBytes += bytesRead
        if (isProgressStep(downloadedBytes - reportedBytes, totalBytes)) {
            reportedBytes = downloadedBytes
            onProgress(downloadedBytes, totalBytes)
        }
    }
    if (downloadedBytes != reportedBytes) {
        onProgress(downloadedBytes, totalBytes)
        throwIfCancelled()
    }
    // A connection that ended early reads as a normal end of the stream: a short file must not replace a good one.
    // An IOException, so the attempt is retried like any other broken transfer.
    if (totalBytes >= 0 && downloadedBytes != totalBytes) {
        throw IOException("Download ended after $downloadedBytes of $totalBytes bytes")
    }
}

/** A 1 % step when the length is known, else every 128 KiB; the last bytes are always reported. */
private fun isProgressStep(unreportedBytes: Long, totalBytes: Long): Boolean =
    if (totalBytes > 0L) unreportedBytes * 100 >= totalBytes else unreportedBytes >= ProgressStepBytes

private const val MaxResourceFileBytes = 128L * 1024L * 1024L
private const val TooLargeMessage = "The file is larger than 128 MiB"
private const val ProgressStepBytes = 128L * 1024L
private const val MaxRedirects = 5
private const val MaxAttempts = 3
private const val RetryBackoffMillis = 1_000L
