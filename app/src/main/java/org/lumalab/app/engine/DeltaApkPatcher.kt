package org.lumalab.app.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream

object DeltaApkPatcher {

    private const val MAGIC = "LPD1"
    private const val OP_EOF = 0
    private const val OP_COPY = 1
    private const val OP_INSERT = 2
    private const val IO_BUF_SIZE = 64 * 1024

    suspend fun applyPatch(
        oldApkFile: File,
        patchFile: File,
        outputApkFile: File,
        expectedOldSha256: String,
        expectedNewSha256: String,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        var raf: RandomAccessFile? = null
        var dis: DataInputStream? = null
        var bos: BufferedOutputStream? = null
        try {
            if (!oldApkFile.exists() || !oldApkFile.canRead()) {
                return@withContext Result.failure(IllegalStateException("Installed APK cannot be read"))
            }
            if (!patchFile.exists() || patchFile.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("Delta patch file is missing or empty"))
            }

            outputApkFile.parentFile?.mkdirs()
            if (outputApkFile.exists()) outputApkFile.delete()

            raf = RandomAccessFile(oldApkFile, "r")
            val oldFileLength = raf.length()
            dis = DataInputStream(
                BufferedInputStream(
                    GZIPInputStream(
                        BufferedInputStream(FileInputStream(patchFile), IO_BUF_SIZE)
                    ),
                    IO_BUF_SIZE
                )
            )

            val magicBytes = ByteArray(4)
            dis.readFully(magicBytes)
            val magicStr = String(magicBytes, Charsets.US_ASCII)
            if (magicStr != MAGIC) {
                return@withContext Result.failure(IllegalStateException("Invalid delta patch header ($magicStr)"))
            }

            val oldShaBytes = ByteArray(32)
            dis.readFully(oldShaBytes)
            val headerOldSha = oldShaBytes.toHexString()
            if (expectedOldSha256.isNotBlank() && !headerOldSha.equals(expectedOldSha256, ignoreCase = true)) {
                return@withContext Result.failure(IllegalStateException("Installed APK hash does not match patch source"))
            }

            val newShaBytes = ByteArray(32)
            dis.readFully(newShaBytes)
            val headerNewSha = newShaBytes.toHexString()
            if (expectedNewSha256.isNotBlank() && !headerNewSha.equals(expectedNewSha256, ignoreCase = true)) {
                return@withContext Result.failure(IllegalStateException("Target APK hash mismatch in patch header"))
            }

            val expectedNewSize = dis.readLong()
            if (expectedNewSize <= 0L) {
                return@withContext Result.failure(IllegalStateException("Invalid target APK size in patch header"))
            }

            bos = BufferedOutputStream(FileOutputStream(outputApkFile), IO_BUF_SIZE)
            val digest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(IO_BUF_SIZE)
            var writtenBytes = 0L
            var lastProgressMs = 0L

            while (true) {
                currentCoroutineContext().ensureActive()
                val op = try {
                    dis.readUnsignedByte()
                } catch (_: EOFException) {
                    return@withContext Result.failure(IllegalStateException("Truncated delta patch stream"))
                }

                when (op) {
                    OP_EOF -> break
                    OP_COPY -> {
                        val oldOffset = dis.readLong()
                        val lengthUnsigned = dis.readInt().toLong() and 0xFFFFFFFFL
                        if (oldOffset < 0L || oldOffset + lengthUnsigned > oldFileLength) {
                            return@withContext Result.failure(IllegalStateException("Out-of-bounds COPY operation in patch"))
                        }
                        raf.seek(oldOffset)
                        var rem = lengthUnsigned
                        while (rem > 0L) {
                            currentCoroutineContext().ensureActive()
                            val toRead = minOf(buf.size.toLong(), rem).toInt()
                            val read = raf.read(buf, 0, toRead)
                            if (read <= 0) {
                                return@withContext Result.failure(IllegalStateException("Unexpected EOF in installed APK"))
                            }
                            bos.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            writtenBytes += read
                            rem -= read
                            val now = System.currentTimeMillis()
                            if (now - lastProgressMs >= 50L) {
                                lastProgressMs = now
                                onProgress((writtenBytes.toFloat() / expectedNewSize.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                    OP_INSERT -> {
                        val lengthUnsigned = dis.readInt().toLong() and 0xFFFFFFFFL
                        var rem = lengthUnsigned
                        while (rem > 0L) {
                            currentCoroutineContext().ensureActive()
                            val toRead = minOf(buf.size.toLong(), rem).toInt()
                            val read = dis.read(buf, 0, toRead)
                            if (read <= 0) {
                                return@withContext Result.failure(IllegalStateException("Unexpected EOF during INSERT in patch"))
                            }
                            bos.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            writtenBytes += read
                            rem -= read
                            val now = System.currentTimeMillis()
                            if (now - lastProgressMs >= 50L) {
                                lastProgressMs = now
                                onProgress((writtenBytes.toFloat() / expectedNewSize.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                    else -> return@withContext Result.failure(IllegalStateException("Unsupported patch opcode: $op"))
                }
            }

            bos.flush()
            bos.close()
            bos = null

            if (outputApkFile.length() != expectedNewSize) {
                runCatching { outputApkFile.delete() }
                return@withContext Result.failure(
                    IllegalStateException("Patched APK size mismatch (${outputApkFile.length()} vs $expectedNewSize)")
                )
            }

            val actualNewSha = digest.digest().toHexString()
            val targetCheck = expectedNewSha256.ifBlank { headerNewSha }
            if (!actualNewSha.equals(targetCheck, ignoreCase = true)) {
                runCatching { outputApkFile.delete() }
                return@withContext Result.failure(
                    IllegalStateException("Patched APK SHA-256 verification failed")
                )
            }

            onProgress(1f)
            Result.success(outputApkFile)
        } catch (ce: CancellationException) {
            runCatching { outputApkFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { outputApkFile.delete() }
            Result.failure(t)
        } finally {
            runCatching { bos?.close() }
            runCatching { dis?.close() }
            runCatching { raf?.close() }
        }
    }

    private fun ByteArray.toHexString(): String =
        joinToString("") { "%02x".format(Locale.US, it) }
}
