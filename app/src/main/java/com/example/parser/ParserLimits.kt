package com.example.parser

import java.io.InputStream
import java.io.OutputStream

/**
 * Shared resource limits and fail-fast bounded stream helpers for book and comic parsers
 * (EPUB, CBZ, TXT, PDF). All byte counts are measured from actual decompressed/read bytes
 * rather than untrusted archive headers.
 */
object ParserLimits {
  const val MAX_TOTAL_ZIP_ENTRIES = 10_000
  const val MAX_TOTAL_IN_MEMORY_BYTES = 32L * 1024L * 1024L // 32 MB total heap budget for in-memory parser buffers
  const val MAX_SINGLE_TEXT_ENTRY_BYTES = 16 * 1024 * 1024 // 16 MB per XML/XHTML document
  const val MAX_IN_MEMORY_IMAGE_BYTES = 8 * 1024 * 1024 // 8 MB per in-memory image when imageOutputDir == null
  const val MAX_SINGLE_IMAGE_BYTES = 50L * 1024L * 1024L // 50 MB per extracted image entry
  const val MAX_TOTAL_EXTRACTED_BYTES = 2L * 1024L * 1024L * 1024L // 2 GB total decompressed archive guard
  const val MAX_TXT_BYTES = 32 * 1024 * 1024 // 32 MB max TXT file size in memory
  const val MAX_PDF_BYTES = 512L * 1024L * 1024L // 512 MB max PDF copy size on disk
  const val MAX_PDF_PAGES = 5_000 // Max PDF pages before allocating chapter list
  const val DEFAULT_BUFFER_SIZE = 32 * 1024

  /**
   * Reads an entire [InputStream] into a [ByteArray] up to [maxBytes].
   * Throws [IllegalArgumentException] immediately if the stream exceeds [maxBytes] instead of
   * silently truncating. Accumulates data in fixed-size chunks to avoid ByteArrayOutputStream
   * buffer-doubling spikes under constrained heaps.
   */
  fun readStreamBoundedOrThrow(
    inputStream: InputStream,
    maxBytes: Int,
    limitErrorMessage: String,
    buffer: ByteArray = ByteArray(DEFAULT_BUFFER_SIZE),
    onBytesRead: ((Int) -> Unit)? = null
  ): ByteArray {
    require(maxBytes >= 0) { "maxBytes must be non-negative" }
    val chunks = ArrayList<ByteArray>()
    var total = 0
    while (true) {
      val read = inputStream.read(buffer)
      if (read <= 0) break
      if (read > maxBytes - total) {
        throw IllegalArgumentException(limitErrorMessage)
      }
      onBytesRead?.invoke(read)
      chunks.add(buffer.copyOf(read))
      total += read
    }
    if (total == 0) return ByteArray(0)
    if (chunks.size == 1) return chunks[0]
    val result = ByteArray(total)
    var offset = 0
    for (chunk in chunks) {
      System.arraycopy(chunk, 0, result, offset, chunk.size)
      offset += chunk.size
    }
    return result
  }

  /**
   * Copies bytes from [inputStream] to [outputStream] up to [maxBytes] (including [initialBytes]).
   * Throws [IllegalArgumentException] immediately if [maxBytes] is exceeded or if [onBytesRead]
   * rejects an aggregate budget violation.
   */
  fun copyStreamBoundedOrThrow(
    inputStream: InputStream,
    outputStream: OutputStream,
    maxBytes: Long,
    limitErrorMessage: String,
    buffer: ByteArray = ByteArray(DEFAULT_BUFFER_SIZE),
    initialBytes: Long = 0L,
    onBytesRead: ((Int) -> Unit)? = null
  ): Long {
    require(maxBytes >= 0L) { "maxBytes must be non-negative" }
    var total = initialBytes
    if (total > maxBytes) {
      throw IllegalArgumentException(limitErrorMessage)
    }
    while (true) {
      val read = inputStream.read(buffer)
      if (read <= 0) break
      total += read
      if (total > maxBytes) {
        throw IllegalArgumentException(limitErrorMessage)
      }
      onBytesRead?.invoke(read)
      outputStream.write(buffer, 0, read)
    }
    return total
  }

  /**
   * Drains an ignored or skipped stream while counting actual bytes read up to [maxBytes].
   * Throws [IllegalArgumentException] if the drained bytes exceed [maxBytes] or [onBytesRead]
   * rejects an aggregate budget violation.
   */
  fun drainStreamBoundedOrThrow(
    inputStream: InputStream,
    maxBytes: Long,
    limitErrorMessage: String,
    buffer: ByteArray = ByteArray(DEFAULT_BUFFER_SIZE),
    onBytesRead: ((Int) -> Unit)? = null
  ): Long {
    require(maxBytes >= 0L) { "maxBytes must be non-negative" }
    var total = 0L
    while (true) {
      val read = inputStream.read(buffer)
      if (read <= 0) break
      total += read
      if (total > maxBytes) {
        throw IllegalArgumentException(limitErrorMessage)
      }
      onBytesRead?.invoke(read)
    }
    return total
  }
}
