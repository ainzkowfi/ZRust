package com.example.engine

import com.example.model.ArchiveExtension
import com.example.model.FileNode
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Pure-Kotlin RFC 959 FTP client with persistent session pooling (RouterOS / MikroTik compatible).
 * Sessions are cached by explicit sessionId or composite (host, port, user, pass, passiveMode)
 * without ever holding the pool lock across socket I/O. Reconnects once transparently on broken
 * pipe, EOF, or idle server timeout.
 */
object FtpClientEngine {

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val BUFFER_BYTES = 128 * 1024
    private const val MAX_CACHED_SESSIONS = 4
    const val FTPS_UNSUPPORTED_ERROR =
        "FTPS (TLS) requires a TLS-enabled native Rust build (--features ftps)"

    private data class FtpReply(val code: Int, val message: String)

    private data class SessionKey(
        val host: String,
        val port: Int,
        val user: String,
        val pass: String,
        val passiveMode: Boolean
    )

    private class Session(
        val controlSocket: Socket,
        val reader: BufferedReader,
        val writer: BufferedWriter
    ) : AutoCloseable {

        fun sendCommand(cmd: String): FtpReply {
            writer.write("$cmd\r\n")
            writer.flush()
            return readReply()
        }

        fun readReply(): FtpReply {
            val firstLine = reader.readLine() ?: throw IOException("FTP connection closed by server")
            val code = firstLine.take(3).toIntOrNull()
                ?: throw IOException("Malformed FTP reply: $firstLine")
            val sb = StringBuilder(firstLine)
            if (firstLine.length >= 4 && firstLine[3] == '-') {
                val prefix = "$code "
                while (true) {
                    val next = reader.readLine() ?: break
                    sb.append('\n').append(next)
                    if (next.startsWith(prefix)) break
                }
            }
            return FtpReply(code, sb.toString())
        }

        override fun close() {
            runCatching { sendCommand("QUIT") }
            runCatching { controlSocket.close() }
        }
    }

    private val poolLock = Any()
    private val sessionPool = LinkedHashMap<SessionKey, Session>(MAX_CACHED_SESSIONS, 0.75f, true)
    private val sessionIdMap = HashMap<String, SessionKey>()

    private fun makeKey(host: String, port: Int, user: String, pass: String, passiveMode: Boolean): SessionKey =
        SessionKey(
            host = host.trim(),
            port = port.coerceIn(1, 65535),
            user = user,
            pass = pass,
            passiveMode = passiveMode
        )

    private fun takeSession(key: SessionKey): Session? {
        synchronized(poolLock) {
            return sessionPool.remove(key)
        }
    }

    private fun storeSession(key: SessionKey, session: Session) {
        val evicted: Session?
        synchronized(poolLock) {
            evicted = if (sessionPool.size >= MAX_CACHED_SESSIONS && !sessionPool.containsKey(key)) {
                val firstKey = sessionPool.keys.firstOrNull()
                if (firstKey != null) sessionPool.remove(firstKey) else null
            } else {
                null
            }
            sessionPool[key] = session
        }
        evicted?.close()
    }

    private fun connectAndLogin(key: SessionKey): Session {
        val socket = Socket()
        socket.connect(InetSocketAddress(key.host, key.port), CONNECT_TIMEOUT_MS)
        socket.soTimeout = READ_TIMEOUT_MS
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
        val session = Session(socket, reader, writer)

        val greeting = session.readReply()
        if (greeting.code !in 200..299) {
            session.close()
            throw IOException("FTP greeting rejected: ${greeting.message}")
        }

        val loginUser = key.user.ifBlank { "anonymous" }
        val userReply = session.sendCommand("USER $loginUser")
        if (userReply.code in 300..399) {
            val passReply = session.sendCommand("PASS ${key.pass}")
            if (passReply.code !in 200..299) {
                session.close()
                throw IOException("Login failed: ${passReply.message}")
            }
        } else if (userReply.code !in 200..299) {
            session.close()
            throw IOException("USER rejected: ${userReply.message}")
        }

        session.sendCommand("TYPE I")
        return session
    }

    private fun <T> withPooledSession(
        key: SessionKey,
        onReconnecting: (() -> Unit)? = null,
        op: (Session) -> T
    ): T {
        val cached = takeSession(key)
        val hadCached = cached != null
        val session = cached ?: connectAndLogin(key)
        return try {
            val result = op(session)
            if (!CoreArchiveEngine.cancelled.get()) {
                storeSession(key, session)
            } else {
                session.close()
            }
            result
        } catch (firstErr: Throwable) {
            session.close()
            if (!hadCached || CoreArchiveEngine.cancelled.get()) {
                throw firstErr
            }
            onReconnecting?.invoke()
            val fresh = connectAndLogin(key)
            try {
                val retryResult = op(fresh)
                if (!CoreArchiveEngine.cancelled.get()) {
                    storeSession(key, fresh)
                } else {
                    fresh.close()
                }
                retryResult
            } catch (retryErr: Throwable) {
                fresh.close()
                throw retryErr
            }
        }
    }

    fun connectSession(
        sessionId: String,
        host: String,
        port: Int,
        user: String,
        pass: String,
        passiveMode: Boolean,
        useFtps: Boolean = false
    ): String {
        if (useFtps) return "ERROR:$FTPS_UNSUPPORTED_ERROR"
        return try {
            if (sessionId.isNotEmpty()) {
                disconnectSession(sessionId)
            }
            val key = makeKey(host, port, user, pass, passiveMode)
            val session = connectAndLogin(key)
            storeSession(key, session)
            if (sessionId.isNotEmpty()) {
                synchronized(poolLock) {
                    sessionIdMap[sessionId] = key
                }
            }
            "OK"
        } catch (t: Throwable) {
            "ERROR:${t.message ?: "FTP connect failed"}"
        }
    }

    fun disconnectSession(sessionId: String): Boolean {
        val key = synchronized(poolLock) { sessionIdMap.remove(sessionId) } ?: return false
        val removed = takeSession(key) ?: return false
        removed.close()
        return true
    }

    fun disconnectAll() {
        val toClose: List<Session>
        synchronized(poolLock) {
            toClose = sessionPool.values.toList()
            sessionPool.clear()
            sessionIdMap.clear()
        }
        toClose.forEach { runCatching { it.close() } }
    }

    fun keepAlive(sessionId: String): Boolean {
        val key = synchronized(poolLock) { sessionIdMap[sessionId] } ?: return false
        return runCatching {
            withPooledSession(key) { session ->
                val reply = session.sendCommand("NOOP")
                if (reply.code !in 200..299) {
                    throw IOException("NOOP failed: ${reply.message}")
                }
                true
            }
        }.getOrDefault(false)
    }

    fun testConnection(
        host: String,
        port: Int,
        user: String,
        pass: String,
        initialPath: String,
        passiveMode: Boolean,
        useFtps: Boolean = false
    ): Result<String> {
        if (useFtps) return Result.failure(UnsupportedOperationException(FTPS_UNSUPPORTED_ERROR))
        return runCatching {
            val key = makeKey(host, port, user, pass, passiveMode)
            val session = connectAndLogin(key)
            session.use { s ->
                val target = initialPath.trim().ifEmpty { "/" }
                val cwd = s.sendCommand("CWD $target")
                if (cwd.code !in 200..299) {
                    throw IOException("Path $target unreachable: ${cwd.message}")
                }
                "Connected to $host:$port ($target)"
            }
        }
    }

    fun getRemoteFileSize(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remotePath: String,
        passiveMode: Boolean = true
    ): Long? {
        return runCatching {
            val key = makeKey(host, port, user, pass, passiveMode)
            withPooledSession(key) { session ->
                val reply = session.sendCommand("SIZE $remotePath")
                if (reply.code == 213) {
                    reply.message.removePrefix("213").trim().toLongOrNull()
                } else null
            }
        }.getOrNull()
    }

    private fun openDataChannel(
        session: Session,
        controlHost: String,
        passiveMode: Boolean,
        command: String
    ): Pair<Socket, ServerSocket?> {
        if (passiveMode) {
            val pasv = session.sendCommand("PASV")
            val endpoint = if (pasv.code == 227) parsePasvReply(pasv.message, controlHost) else null
            val target = if (endpoint != null) {
                endpoint
            } else {
                val epsv = session.sendCommand("EPSV")
                if (epsv.code != 229) {
                    throw IOException("PASV/EPSV failed: ${pasv.message}")
                }
                val p = parseEpsvPort(epsv.message)
                    ?: throw IOException("Invalid EPSV reply: ${epsv.message}")
                controlHost to p
            }

            val dataSocket = Socket()
            dataSocket.connect(InetSocketAddress(target.first, target.second), CONNECT_TIMEOUT_MS)
            dataSocket.soTimeout = READ_TIMEOUT_MS

            val cmdReply = session.sendCommand(command)
            if (cmdReply.code !in 100..199 && cmdReply.code !in 200..299) {
                dataSocket.close()
                throw IOException("FTP command '$command' failed: ${cmdReply.message}")
            }
            return dataSocket to null
        } else {
            val localIp = session.controlSocket.localAddress ?: InetAddress.getLoopbackAddress()
            val serverSocket = ServerSocket(0, 1, localIp)
            serverSocket.soTimeout = CONNECT_TIMEOUT_MS
            val localPort = serverSocket.localPort
            val ipBytes = localIp.address
            val portCmd = if (ipBytes.size == 4) {
                val h1 = ipBytes[0].toInt() and 0xFF
                val h2 = ipBytes[1].toInt() and 0xFF
                val h3 = ipBytes[2].toInt() and 0xFF
                val h4 = ipBytes[3].toInt() and 0xFF
                val p1 = (localPort ushr 8) and 0xFF
                val p2 = localPort and 0xFF
                "PORT $h1,$h2,$h3,$h4,$p1,$p2"
            } else {
                "EPRT |2|${localIp.hostAddress}|$localPort|"
            }
            val portReply = session.sendCommand(portCmd)
            if (portReply.code !in 200..299) {
                serverSocket.close()
                throw IOException("PORT failed: ${portReply.message}")
            }
            val cmdReply = session.sendCommand(command)
            if (cmdReply.code !in 100..199 && cmdReply.code !in 200..299) {
                serverSocket.close()
                throw IOException("FTP command '$command' failed: ${cmdReply.message}")
            }
            val dataSocket = serverSocket.accept()
            dataSocket.soTimeout = READ_TIMEOUT_MS
            return dataSocket to serverSocket
        }
    }

    fun connectAndListToBin(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remotePath: String,
        passiveMode: Boolean,
        indexOutPath: String,
        onReconnecting: (() -> Unit)? = null
    ): String {
        return try {
            val targetPath = remotePath.trim().ifEmpty { "/" }
            val key = makeKey(host, port, user, pass, passiveMode)
            val lines = withPooledSession(key, onReconnecting) { session ->
                val cwd = session.sendCommand("CWD $targetPath")
                if (cwd.code !in 200..299) {
                    throw IOException(cwd.message)
                }

                val (dataSocket, serverSocket) = openDataChannel(session, host.trim(), passiveMode, "LIST")
                val resultLines = ArrayList<String>()
                dataSocket.use { ds ->
                    BufferedReader(InputStreamReader(ds.getInputStream(), Charsets.UTF_8)).use { br ->
                        var line: String? = br.readLine()
                        while (line != null) {
                            resultLines.add(line)
                            line = br.readLine()
                        }
                    }
                }
                serverSocket?.close()
                runCatching { session.readReply() }
                resultLines
            }

            val nodes = lines.mapNotNull { parseListLine(it, targetPath) }
            BinaryIndexCodec.writeIndex(File(indexOutPath), nodes)
            indexOutPath
        } catch (t: Throwable) {
            "ERROR:${t.message ?: "FTP connection error"}"
        }
    }

    fun downloadFile(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remoteFilePath: String,
        localDestPath: String,
        passiveMode: Boolean,
        fuseBypass: Boolean
    ): Boolean {
        return try {
            val resolvedDest = File(CoreArchiveEngine.resolveFusePath(localDestPath, fuseBypass))
            resolvedDest.parentFile?.mkdirs()
            val key = makeKey(host, port, user, pass, passiveMode)

            withPooledSession(key) { session ->
                val sizeReply = session.sendCommand("SIZE $remoteFilePath")
                val totalSize = if (sizeReply.code == 213) {
                    sizeReply.message.removePrefix("213").trim().toLongOrNull() ?: 0L
                } else 0L

                CoreArchiveEngine.resetProgress(totalSize, 1L)
                val (dataSocket, serverSocket) = openDataChannel(
                    session,
                    host.trim(),
                    passiveMode,
                    "RETR $remoteFilePath"
                )
                val buf = ByteArray(BUFFER_BYTES)
                dataSocket.use { ds ->
                    BufferedInputStream(ds.getInputStream(), BUFFER_BYTES).use { inp ->
                        BufferedOutputStream(FileOutputStream(resolvedDest), BUFFER_BYTES).use { out ->
                            var read: Int
                            while (inp.read(buf).also { read = it } != -1) {
                                if (CoreArchiveEngine.cancelled.get()) {
                                    throw IOException("Cancelled")
                                }
                                out.write(buf, 0, read)
                                CoreArchiveEngine.bytesProcessed.addAndGet(read.toLong())
                            }
                            out.flush()
                        }
                    }
                }
                serverSocket?.close()
                val transferDone = session.readReply()
                val ok = transferDone.code in 200..299 && !CoreArchiveEngine.cancelled.get()
                if (ok) CoreArchiveEngine.filesProcessed.incrementAndGet()
                CoreArchiveEngine.finishProgress(ok)
                ok
            }
        } catch (_: Throwable) {
            CoreArchiveEngine.finishProgress(false)
            false
        }
    }

    fun uploadFile(
        host: String,
        port: Int,
        user: String,
        pass: String,
        localFilePath: String,
        remoteDestPath: String,
        passiveMode: Boolean,
        fuseBypass: Boolean
    ): Boolean {
        val localFile = File(CoreArchiveEngine.resolveFusePath(localFilePath, fuseBypass))
        if (!localFile.exists() || !localFile.isFile) {
            CoreArchiveEngine.finishProgress(false)
            return false
        }
        CoreArchiveEngine.resetProgress(localFile.length(), 1L)

        return try {
            val key = makeKey(host, port, user, pass, passiveMode)
            withPooledSession(key) { session ->
                val parentRemote = remoteDestPath.substringBeforeLast('/', "")
                if (parentRemote.isNotEmpty() && parentRemote != "/") {
                    session.sendCommand("MKD $parentRemote")
                }

                val (dataSocket, serverSocket) = openDataChannel(
                    session,
                    host.trim(),
                    passiveMode,
                    "STOR $remoteDestPath"
                )
                val buf = ByteArray(BUFFER_BYTES)
                dataSocket.use { ds ->
                    BufferedInputStream(FileInputStream(localFile), BUFFER_BYTES).use { inp ->
                        BufferedOutputStream(ds.getOutputStream(), BUFFER_BYTES).use { out ->
                            var read: Int
                            while (inp.read(buf).also { read = it } != -1) {
                                if (CoreArchiveEngine.cancelled.get()) {
                                    throw IOException("Cancelled")
                                }
                                out.write(buf, 0, read)
                                CoreArchiveEngine.bytesProcessed.addAndGet(read.toLong())
                            }
                            out.flush()
                        }
                    }
                }
                serverSocket?.close()
                val transferDone = session.readReply()
                val ok = transferDone.code in 200..299 && !CoreArchiveEngine.cancelled.get()
                if (ok) CoreArchiveEngine.filesProcessed.incrementAndGet()
                CoreArchiveEngine.finishProgress(ok)
                ok
            }
        } catch (_: Throwable) {
            CoreArchiveEngine.finishProgress(false)
            false
        }
    }

    fun deleteRemote(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remotePath: String,
        isDirectory: Boolean,
        passiveMode: Boolean
    ): Boolean {
        return try {
            val key = makeKey(host, port, user, pass, passiveMode)
            withPooledSession(key) { session ->
                if (isDirectory) {
                    val rmd = session.sendCommand("RMD $remotePath")
                    if (rmd.code in 200..299) return@withPooledSession true
                    deleteDirectoryRecursive(session, host.trim(), passiveMode, remotePath)
                } else {
                    val dele = session.sendCommand("DELE $remotePath")
                    dele.code in 200..299 || session.sendCommand("RMD $remotePath").code in 200..299
                }
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun deleteDirectoryRecursive(
        session: Session,
        host: String,
        passiveMode: Boolean,
        dirPath: String
    ): Boolean {
        val cwd = session.sendCommand("CWD $dirPath")
        if (cwd.code in 200..299) {
            val (dataSocket, serverSocket) = openDataChannel(session, host, passiveMode, "LIST")
            val lines = ArrayList<String>()
            dataSocket.use { ds ->
                BufferedReader(InputStreamReader(ds.getInputStream(), Charsets.UTF_8)).use { br ->
                    var line: String? = br.readLine()
                    while (line != null) {
                        lines.add(line)
                        line = br.readLine()
                    }
                }
            }
            serverSocket?.close()
            runCatching { session.readReply() }
            val children = lines.mapNotNull { parseListLine(it, dirPath) }
            for (child in children) {
                if (child.isDirectory) {
                    deleteDirectoryRecursive(session, host, passiveMode, child.path)
                } else {
                    session.sendCommand("DELE ${child.path}")
                }
            }
        }
        return session.sendCommand("RMD $dirPath").code in 200..299
    }

    fun renameRemote(
        host: String,
        port: Int,
        user: String,
        pass: String,
        oldRemotePath: String,
        newRemotePath: String,
        passiveMode: Boolean = true
    ): Boolean {
        return try {
            val key = makeKey(host, port, user, pass, passiveMode)
            withPooledSession(key) { session ->
                val rnfr = session.sendCommand("RNFR $oldRemotePath")
                if (rnfr.code !in 300..399) return@withPooledSession false
                val rnto = session.sendCommand("RNTO $newRemotePath")
                rnto.code in 200..299
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun mkdirRemote(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remotePath: String,
        passiveMode: Boolean = true
    ): Boolean {
        return try {
            val key = makeKey(host, port, user, pass, passiveMode)
            withPooledSession(key) { session ->
                val mkd = session.sendCommand("MKD $remotePath")
                mkd.code in 200..299
            }
        } catch (_: Throwable) {
            false
        }
    }

    internal fun parsePasvReply(reply: String, fallbackHost: String): Pair<String, Int>? {
        val match = Regex("\\((\\d+),(\\d+),(\\d+),(\\d+),(\\d+),(\\d+)\\)").find(reply) ?: return null
        val g = match.groupValues
        val ip = "${g[1]}.${g[2]}.${g[3]}.${g[4]}"
        val port = ((g[5].toIntOrNull() ?: 0) shl 8) + (g[6].toIntOrNull() ?: 0)
        if (port !in 1..65535) return null
        val targetIp = if (ip == "0.0.0.0") fallbackHost else ip
        return targetIp to port
    }

    internal fun parseEpsvPort(reply: String): Int? {
        val match = Regex("\\|\\|\\|(\\d+)\\|").find(reply) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it in 1..65535 }
    }

    internal fun parseListLine(rawLine: String, parentDir: String): FileNode? {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("total ", ignoreCase = true)) return null

        val first = trimmed[0]
        if (first == 'd' || first == '-' || first == 'l' || first == 'b' || first == 'c') {
            val matcher = Regex("^([dlbcps\\-rwxstST]{10})\\s+\\d+\\s+\\S+\\s+\\S+\\s+(\\d+)\\s+([A-Za-z]{3}\\s+\\d+\\s+[\\d:]+)\\s+(.+)$")
                .find(trimmed)
            val nameRaw: String
            val sizeBytes: Long
            if (matcher != null) {
                sizeBytes = matcher.groupValues[2].toLongOrNull() ?: 0L
                nameRaw = matcher.groupValues[4].trim()
            } else {
                val tokens = trimmed.split(Regex("\\s+"), limit = 9)
                if (tokens.size < 9) return null
                sizeBytes = tokens[4].toLongOrNull() ?: 0L
                nameRaw = tokens[8].trim()
            }

            if (nameRaw.isEmpty() || nameRaw == "." || nameRaw == "..") return null
            val cleanName = if (first == 'l') nameRaw.substringBefore(" -> ").trim() else nameRaw
            val isDir = first == 'd'
            val fullPath = joinRemotePath(parentDir, cleanName)
            val isArc = !isDir && FileNode.detectArchiveExtension(cleanName) != ArchiveExtension.NONE
            return FileNode(
                name = cleanName,
                path = fullPath,
                isDirectory = isDir,
                isArchive = isArc,
                sizeBytes = if (isDir) 0L else sizeBytes,
                compressedBytes = if (isDir) 0L else sizeBytes,
                lastModifiedMs = 0L,
                permissionsMask = if (isDir) 0b111_101_101 else 0b110_100_100,
                childCount = 0
            )
        }

        val dosMatch = Regex("^\\d{2}-\\d{2}-\\d{2,4}\\s+\\d{2}:\\d{2}(?:AM|PM)?\\s+(<DIR>|\\d+)\\s+(.+)$", RegexOption.IGNORE_CASE)
            .find(trimmed)
        if (dosMatch != null) {
            val sizeOrDir = dosMatch.groupValues[1]
            val isDir = sizeOrDir.equals("<DIR>", ignoreCase = true)
            val sizeBytes = if (isDir) 0L else sizeOrDir.toLongOrNull() ?: 0L
            val name = dosMatch.groupValues[2].trim()
            if (name.isEmpty() || name == "." || name == "..") return null
            val isArc = !isDir && FileNode.detectArchiveExtension(name) != ArchiveExtension.NONE
            return FileNode(
                name = name,
                path = joinRemotePath(parentDir, name),
                isDirectory = isDir,
                isArchive = isArc,
                sizeBytes = sizeBytes,
                compressedBytes = sizeBytes,
                lastModifiedMs = 0L,
                permissionsMask = if (isDir) 0b111_101_101 else 0b110_100_100,
                childCount = 0
            )
        }

        return null
    }

    fun joinRemotePath(base: String, name: String): String {
        val cleanBase = base.trimEnd('/')
        val cleanName = name.trimStart('/')
        return if (cleanBase.isEmpty()) "/$cleanName" else "$cleanBase/$cleanName"
    }

    fun parentRemotePath(path: String): String {
        val clean = path.trimEnd('/')
        if (clean.isEmpty() || clean == "/") return "/"
        val parent = clean.substringBeforeLast('/', "")
        return if (parent.isEmpty()) "/" else parent
    }
}
