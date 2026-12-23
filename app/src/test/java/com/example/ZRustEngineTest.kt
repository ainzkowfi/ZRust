package com.example

import com.example.data.SettingsRepository
import com.example.engine.BatchRenameEngine
import com.example.engine.BinaryIndexCodec
import com.example.engine.CoreArchiveEngine
import com.example.engine.FtpClientEngine
import com.example.model.BatchRenameCaseMode
import com.example.model.BatchRenameConfig
import com.example.model.BatchRenameCounterMode
import com.example.model.BatchRenameExtMode
import com.example.model.FileChecksums
import com.example.model.FileNode
import com.example.model.FtpProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class ZRustEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `binary index roundtrip preserves entries via mapped read`() {
        val indexFile = tempFolder.newFile("zrust_index.bin")
        val entries = listOf(
            FileNode(
                name = "Android",
                path = "/storage/emulated/0/Android",
                isDirectory = true,
                isArchive = false,
                sizeBytes = 0L,
                compressedBytes = 0L,
                lastModifiedMs = 1700000000000L,
                permissionsMask = 0b111_101_101,
                childCount = 2
            ),
            FileNode(
                name = "backup.7z",
                path = "/storage/emulated/0/backup.7z",
                isDirectory = false,
                isArchive = true,
                sizeBytes = 10_485_760L,
                compressedBytes = 4_194_304L,
                lastModifiedMs = 1700000001000L,
                permissionsMask = 0b110_100_100,
                childCount = 0
            )
        )

        val bytesWritten = BinaryIndexCodec.writeIndex(indexFile, entries)
        assertTrue(bytesWritten > 12L)

        val decoded = BinaryIndexCodec.readIndexMapped(indexFile)
        assertEquals(2, decoded.size)
        assertEquals("Android", decoded[0].name)
        assertTrue(decoded[0].isDirectory)
        assertEquals(2, decoded[0].childCount)
        assertEquals("backup.7z", decoded[1].name)
        assertTrue(decoded[1].isArchive)
        assertEquals(10_485_760L, decoded[1].sizeBytes)
    }

    @Test
    fun `fuse bypass translates emulated storage and sdcard prefixes`() {
        assertEquals(
            "/data/media/0/Download/test.zip",
            CoreArchiveEngine.resolveFusePath("/storage/emulated/0/Download/test.zip", true)
        )
        assertEquals(
            "/data/media/0/Android/obb",
            CoreArchiveEngine.resolveFusePath("/sdcard/Android/obb", true)
        )
        assertEquals(
            "/storage/emulated/0/Download/test.zip",
            CoreArchiveEngine.resolveFusePath("/storage/emulated/0/Download/test.zip", false)
        )
    }

    @Test
    fun `zip and 7z creation listing testing and extraction succeed`() {
        val srcDir = tempFolder.newFolder("payload")
        val sampleFile = File(srcDir, "hello.txt")
        sampleFile.writeText("ZRust high-speed archiver test payload")

        val zipOut = File(tempFolder.root, "bundle.zip")
        val createdZip = CoreArchiveEngine.createArchive(
            outputPath = zipOut.absolutePath,
            sourcePaths = arrayOf(srcDir.absolutePath),
            format = "zip",
            compressionLevel = 6,
            fuseBypass = false
        )
        assertTrue(createdZip)
        assertTrue(CoreArchiveEngine.testArchive(zipOut.absolutePath, false))

        val indexOut = File(tempFolder.root, "arc_idx.bin")
        CoreArchiveEngine.listArchiveToBin(zipOut.absolutePath, "", indexOut.absolutePath, false)
        val listed = BinaryIndexCodec.readIndexMapped(indexOut)
        assertEquals(1, listed.size)
        assertEquals("payload", listed[0].name)

        val extractDir = tempFolder.newFolder("extracted_zip")
        assertTrue(CoreArchiveEngine.extractArchive(zipOut.absolutePath, extractDir.absolutePath, false))
        assertEquals(
            "ZRust high-speed archiver test payload",
            File(extractDir, "payload/hello.txt").readText()
        )

        val sevenZOut = File(tempFolder.root, "bundle.7z")
        assertTrue(
            CoreArchiveEngine.createArchive(
                outputPath = sevenZOut.absolutePath,
                sourcePaths = arrayOf(sampleFile.absolutePath),
                format = "7z",
                compressionLevel = 6,
                fuseBypass = false
            )
        )
        assertTrue(CoreArchiveEngine.testArchive(sevenZOut.absolutePath, false))
        assertFalse(CoreArchiveEngine.thermalThreadCap() !in 2..6)
    }

    @Test
    fun `file categories and installer package detection match spec`() {
        val xapk = FileNode("game.xapk", "/sdcard/game.xapk", false, true, 100L, 100L, 0L, 0, 0)
        val apkm = FileNode("bundle.apkm", "/sdcard/bundle.apkm", false, true, 100L, 100L, 0L, 0, 0)
        val apks = FileNode("splits.apks", "/sdcard/splits.apks", false, true, 100L, 100L, 0L, 0, 0)
        val rustSrc = FileNode("lib.rs", "/sdcard/lib.rs", false, false, 100L, 100L, 0L, 0, 0)
        val rscScript = FileNode("firewall.rsc", "/flash/firewall.rsc", false, false, 100L, 100L, 0L, 0, 0)
        val photo = FileNode("cover.png", "/sdcard/cover.png", false, false, 100L, 100L, 0L, 0, 0)
        val bin = FileNode("blob.dat", "/sdcard/blob.dat", false, false, 100L, 100L, 0L, 0, 0)

        assertTrue(xapk.isInstallerPackage)
        assertTrue(apkm.isInstallerPackage)
        assertTrue(apks.isInstallerPackage)
        assertEquals(com.example.model.FileCategory.INSTALLER, xapk.fileCategory)
        assertEquals(com.example.model.FileCategory.TEXT_CODE, rustSrc.fileCategory)
        assertTrue(rustSrc.isTextDocument)
        assertTrue(rscScript.isTextDocument)
        assertEquals("RSC", rscScript.extensionBadge)
        assertEquals(com.example.model.FileCategory.MEDIA, photo.fileCategory)
        assertEquals(com.example.model.FileCategory.UNKNOWN, bin.fileCategory)
        assertEquals("DAT", bin.extensionBadge)
    }

    @Test
    fun `checksum calculator computes exact CRC32 MD5 SHA1 SHA256 and compares hashes`() {
        val sample = tempFolder.newFile("vector.txt")
        sample.writeText("abc")

        val raw = CoreArchiveEngine.computeChecksums(sample.absolutePath, false)
        val parts = raw.split('|')
        assertEquals(4, parts.size)

        // Known standard test vectors for ASCII "abc"
        assertEquals("352441c2", parts[0])
        assertEquals("900150983cd24fb0d6963f7d28e17f72", parts[1])
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", parts[2])
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", parts[3])

        val checksums = FileChecksums(
            fileName = sample.name,
            filePath = sample.absolutePath,
            fileSize = sample.length(),
            crc32 = parts[0],
            md5 = parts[1],
            sha1 = parts[2],
            sha256 = parts[3]
        )
        assertEquals(listOf("SHA-256"), checksums.matchingAlgorithms("  BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD "))
        assertTrue(checksums.matchingAlgorithms("deadbeef").isEmpty())
    }

    @Test
    fun `batch rename engine transforms names with regex counter case ext and detects conflicts`() {
        val dir = tempFolder.newFolder("rename_work")
        val f1 = File(dir, "IMG_01.JPG").apply { writeText("a") }
        val f2 = File(dir, "IMG_02.JPG").apply { writeText("b") }
        val nodes = listOf(
            FileNode(f1.name, f1.absolutePath, false, false, 1L, 1L, 0L, 0, 0),
            FileNode(f2.name, f2.absolutePath, false, false, 1L, 1L, 0L, 0, 0)
        )

        val preview = BatchRenameEngine.buildPreview(
            selectedNodes = nodes,
            existingSiblingNames = setOf("IMG_01.JPG", "IMG_02.JPG"),
            config = BatchRenameConfig(
                findText = "IMG_\\d+",
                replaceText = "Photo",
                useRegex = true,
                prefix = "trip_",
                counterMode = BatchRenameCounterMode.THREE,
                startNumber = 5,
                caseMode = BatchRenameCaseMode.LOWER,
                extMode = BatchRenameExtMode.LOWER
            )
        )
        assertNull(preview.regexError)
        assertFalse(preview.hasConflicts)
        assertEquals(2, preview.changedCount)
        assertEquals("trip_photo_005.jpg", preview.items[0].newName)
        assertEquals("trip_photo_006.jpg", preview.items[1].newName)

        val count = CoreArchiveEngine.batchRename(
            oldPaths = preview.items.map { it.node.path }.toTypedArray(),
            newPaths = preview.items.map { it.targetPath }.toTypedArray(),
            fuseBypass = false
        )
        assertEquals(2, count)
        assertTrue(File(dir, "trip_photo_005.jpg").exists())
        assertTrue(File(dir, "trip_photo_006.jpg").exists())
    }

    @Test
    fun `storage analyzer scans folder tree and sorts largest to smallest via binary codec`() {
        val root = tempFolder.newFolder("storage_root")
        val heavy = File(root, "HeavyCache").apply { mkdirs() }
        val small = File(root, "SmallNotes").apply { mkdirs() }
        File(heavy, "blob1.bin").writeBytes(ByteArray(4096))
        File(heavy, "blob2.bin").writeBytes(ByteArray(2048))
        File(small, "note.txt").writeBytes(ByteArray(128))
        File(root, "root.cfg").writeBytes(ByteArray(64))

        val outBin = File(tempFolder.root, "zrust_analyze.bin")
        CoreArchiveEngine.analyzeStorageToBin(root.absolutePath, outBin.absolutePath, false)
        val entries = BinaryIndexCodec.readAnalysisMapped(outBin)

        assertEquals(3, entries.size)
        assertEquals("HeavyCache", entries[0].name)
        assertEquals(6144L, entries[0].sizeBytes)
        assertEquals(2L, entries[0].fileCount)

        assertEquals("SmallNotes", entries[1].name)
        assertEquals(128L, entries[1].sizeBytes)

        assertEquals("(Loose Files)", entries[2].name)
        assertEquals(64L, entries[2].sizeBytes)
    }

    @Test
    fun `ftp profile serialization roundtrip preserves pipes newlines and credentials`() {
        val profiles = listOf(
            FtpProfile(
                id = "id-1",
                label = "MikroTik|Core",
                host = "192.168.88.1",
                port = 2121,
                username = "admin",
                password = "p@ss|with\nnewline",
                initialPath = "/flash",
                passiveMode = true
            ),
            FtpProfile(
                id = "id-2",
                label = "Lab Router",
                host = "10.0.0.1",
                port = 21,
                username = "",
                password = "",
                initialPath = "/",
                passiveMode = false
            )
        )

        val encoded = SettingsRepository.encodeFtpProfiles(profiles)
        val decoded = SettingsRepository.decodeFtpProfiles(encoded)

        assertEquals(profiles, decoded)
    }

    @Test
    fun `ftp list and pasv parsers support RouterOS Unix and DOS formats`() {
        assertNull(FtpClientEngine.parseListLine("total 16", "/"))
        val dirNode = FtpClientEngine.parseListLine(
            "drwxr-xr-x    1 0        0               0 Dec 07 05:00 flash",
            "/"
        )
        assertNotNull(dirNode)
        assertTrue(dirNode!!.isDirectory)
        assertEquals("flash", dirNode.name)
        assertEquals("/flash", dirNode.path)

        val rscNode = FtpClientEngine.parseListLine(
            "-rw-r--r--    1 0        0            2048 Dec 07 05:01 mikrotik.rsc",
            "/flash"
        )
        assertNotNull(rscNode)
        assertFalse(rscNode!!.isDirectory)
        assertTrue(rscNode.isTextDocument)
        assertEquals("/flash/mikrotik.rsc", rscNode.path)
        assertEquals(2048L, rscNode.sizeBytes)

        val dosNode = FtpClientEngine.parseListLine("12-07-26  05:02AM       <DIR>          skins", "/")
        assertNotNull(dosNode)
        assertTrue(dosNode!!.isDirectory)
        assertEquals("skins", dosNode.name)

        val endpoint = FtpClientEngine.parsePasvReply(
            "227 Entering Passive Mode (192,168,88,1,78,32).",
            "192.168.88.1"
        )
        assertEquals("192.168.88.1" to 20000, endpoint)
    }

    @Test
    fun `ftp engine executes end to end list download upload rename and delete against loopback server`() {
        val remoteFiles = ConcurrentHashMap<String, ByteArray>()
        remoteFiles["/export.rsc"] = "/system identity set name=ZRustRouter\n".toByteArray(Charsets.UTF_8)

        val running = AtomicBoolean(true)
        val server = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val executor = Executors.newCachedThreadPool()

        val acceptFuture = executor.submit {
            while (running.get()) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                executor.submit {
                    client.use { sock ->
                        val br = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                        val bw = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
                        fun send(msg: String) {
                            bw.write("$msg\r\n")
                            bw.flush()
                        }
                        send("220 RouterOS FTP Ready")
                        var pasvServer: ServerSocket? = null
                        var renameSource: String? = null
                        while (true) {
                            val line = br.readLine() ?: break
                            val spaceIdx = line.indexOf(' ')
                            val cmd = (if (spaceIdx > 0) line.substring(0, spaceIdx) else line).uppercase()
                            val arg = if (spaceIdx > 0) line.substring(spaceIdx + 1).trim() else ""
                            when (cmd) {
                                "USER" -> send("331 Password required")
                                "PASS" -> send("230 User logged in")
                                "TYPE" -> send("200 Type set to $arg")
                                "CWD" -> send("250 Directory changed to $arg")
                                "MKD" -> send("257 \"$arg\" created")
                                "PASV" -> {
                                    pasvServer?.close()
                                    val ds = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
                                    pasvServer = ds
                                    val p1 = (ds.localPort ushr 8) and 0xFF
                                    val p2 = ds.localPort and 0xFF
                                    send("227 Entering Passive Mode (127,0,0,1,$p1,$p2)")
                                }
                                "SIZE" -> {
                                    val bytes = remoteFiles[arg]
                                    if (bytes != null) send("213 ${bytes.size}") else send("550 Not found")
                                }
                                "LIST" -> {
                                    send("150 Opening data connection")
                                    pasvServer?.accept()?.use { dsock ->
                                        val listing = remoteFiles.entries.joinToString("\r\n") { (p, bytes) ->
                                            val name = p.removePrefix("/")
                                            "-rw-r--r-- 1 admin admin ${bytes.size} Dec 07 05:00 $name"
                                        }
                                        dsock.getOutputStream().write((listing + "\r\n").toByteArray(Charsets.UTF_8))
                                    }
                                    pasvServer?.close()
                                    pasvServer = null
                                    send("226 Transfer complete")
                                }
                                "RETR" -> {
                                    val bytes = remoteFiles[arg]
                                    if (bytes == null) {
                                        send("550 Not found")
                                    } else {
                                        send("150 Opening binary stream")
                                        pasvServer?.accept()?.use { dsock ->
                                            dsock.getOutputStream().write(bytes)
                                        }
                                        pasvServer?.close()
                                        pasvServer = null
                                        send("226 Transfer complete")
                                    }
                                }
                                "STOR" -> {
                                    send("150 Ok to send data")
                                    val uploaded = pasvServer?.accept()?.use { dsock ->
                                        dsock.getInputStream().readBytes()
                                    }
                                    pasvServer?.close()
                                    pasvServer = null
                                    if (uploaded != null) {
                                        remoteFiles[arg] = uploaded
                                        send("226 Transfer complete")
                                    } else {
                                        send("451 Local error")
                                    }
                                }
                                "RNFR" -> {
                                    renameSource = arg
                                    send("350 Ready for RNTO")
                                }
                                "RNTO" -> {
                                    val src = renameSource
                                    val bytes = if (src != null) remoteFiles.remove(src) else null
                                    if (bytes != null) {
                                        remoteFiles[arg] = bytes
                                        send("250 Rename successful")
                                    } else {
                                        send("550 Rename failed")
                                    }
                                }
                                "DELE" -> {
                                    if (remoteFiles.remove(arg) != null) send("250 Deleted") else send("550 Missing")
                                }
                                "QUIT" -> {
                                    send("221 Goodbye")
                                    break
                                }
                                else -> send("502 Not implemented")
                            }
                        }
                        pasvServer?.close()
                    }
                }
            }
        }

        try {
            val port = server.localPort
            val indexOut = File(tempFolder.root, "ftp_list.bin")
            val listRes = FtpClientEngine.connectAndListToBin(
                host = "127.0.0.1",
                port = port,
                user = "admin",
                pass = "secret",
                remotePath = "/",
                passiveMode = true,
                indexOutPath = indexOut.absolutePath
            )
            assertEquals(indexOut.absolutePath, listRes)
            val listed = BinaryIndexCodec.readIndexMapped(indexOut)
            assertEquals(1, listed.size)
            assertEquals("export.rsc", listed[0].name)

            val localDownload = File(tempFolder.root, "downloaded.rsc")
            assertTrue(
                FtpClientEngine.downloadFile(
                    host = "127.0.0.1",
                    port = port,
                    user = "admin",
                    pass = "secret",
                    remoteFilePath = "/export.rsc",
                    localDestPath = localDownload.absolutePath,
                    passiveMode = true,
                    fuseBypass = false
                )
            )
            assertEquals("/system identity set name=ZRustRouter\n", localDownload.readText())

            localDownload.appendText("/ip address print\n")
            assertTrue(
                FtpClientEngine.uploadFile(
                    host = "127.0.0.1",
                    port = port,
                    user = "admin",
                    pass = "secret",
                    localFilePath = localDownload.absolutePath,
                    remoteDestPath = "/export.rsc",
                    passiveMode = true,
                    fuseBypass = false
                )
            )
            assertEquals(
                "/system identity set name=ZRustRouter\n/ip address print\n",
                String(remoteFiles["/export.rsc"]!!, Charsets.UTF_8)
            )

            assertTrue(
                FtpClientEngine.renameRemote("127.0.0.1", port, "admin", "secret", "/export.rsc", "/router_cfg.rsc")
            )
            assertTrue(remoteFiles.containsKey("/router_cfg.rsc"))
            assertFalse(remoteFiles.containsKey("/export.rsc"))

            assertTrue(
                FtpClientEngine.deleteRemote("127.0.0.1", port, "admin", "secret", "/router_cfg.rsc", false, true)
            )
            assertFalse(remoteFiles.containsKey("/router_cfg.rsc"))
        } finally {
            running.set(false)
            server.close()
            acceptFuture.cancel(true)
            executor.shutdownNow()
        }
    }

    @Test
    fun `panel state exposes tab names and hidden dotfiles are preserved`() {
        val localPanel = com.example.model.PanelState(panelIndex = 0, currentPath = "/storage/emulated/0/Download")
        assertEquals("Download", localPanel.tabFolderName)
        assertTrue(localPanel.canNavigateUp)

        val rootPanel = com.example.model.PanelState(panelIndex = 1, currentPath = "/")
        assertEquals("/", rootPanel.tabFolderName)
        assertFalse(rootPanel.canNavigateUp)

        val archivePanel = localPanel.copy(browsingArchivePath = "/sdcard/router.zip", archiveSubPath = "configs/v7")
        assertEquals("v7", archivePanel.tabFolderName)
        assertTrue(archivePanel.canNavigateUp)

        val profile = FtpProfile(id = "r1", label = "MikroTik", host = "192.168.88.1")
        val ftpLoginPanel = localPanel.copy(activeFtpProfile = profile, ftpNeedsLogin = true)
        assertEquals("MikroTik", ftpLoginPanel.tabFolderName)
        assertFalse(ftpLoginPanel.isFtpConnected)

        val ftpSubPanel = localPanel.copy(activeFtpProfile = profile, ftpCurrentPath = "/flash/skins", ftpNeedsLogin = false)
        assertEquals("skins", ftpSubPanel.tabFolderName)
        assertTrue(ftpSubPanel.isFtpConnected)

        val dir = tempFolder.newFolder("hidden_dir")
        File(dir, ".secret_cfg").writeText("hidden=1")
        File(dir, "visible.txt").writeText("ok")
        val idxFile = File(tempFolder.root, "hidden_idx.bin")
        CoreArchiveEngine.listDirectoryToBin(dir.absolutePath, idxFile.absolutePath, false, true)
        val listedNames = BinaryIndexCodec.readIndexMapped(idxFile).map { it.name }.toSet()
        assertTrue(listedNames.contains(".secret_cfg"))
        assertTrue(listedNames.contains("visible.txt"))

        val ftpHidden = FtpClientEngine.parseListLine("-rw-r--r-- 1 admin admin 12 Dec 07 05:00 .htaccess", "/")
        assertNotNull(ftpHidden)
        assertEquals(".htaccess", ftpHidden!!.name)

        assertEquals("/storage/emulated/0/Download", localPanel.tabDisplayPath)
        assertEquals("router.zip/configs/v7", archivePanel.tabDisplayPath)
        assertEquals("MikroTik:/flash/skins", ftpSubPanel.tabDisplayPath)

        val shortOut = com.example.ui.ellipsizePathWithDoubleDot("/sdcard", 20f) { it.length.toFloat() }
        assertEquals("/sdcard", shortOut)
        val longOut = com.example.ui.ellipsizePathWithDoubleDot(
            "/storage/emulated/0/Download/MikroTik",
            22f
        ) { it.length.toFloat() }
        assertTrue(longOut.contains(".."))
        assertTrue(longOut.length <= 22)
        assertTrue(longOut.endsWith("/MikroTik"))
    }

    @Test
    fun `app update manager compares semantic versions and selects release apk assets`() {
        assertEquals("ainzkowfi/ZRust", com.example.update.AppUpdateManager.DEFAULT_UPDATE_REPO)
        assertEquals("ainzkowfi/ZRust", com.example.update.AppUpdateManager.normalizeRepoSlug("https://github.com/ainzkowfi/ZRust.git"))
        assertEquals("ainzkowfi/ZRust", com.example.update.AppUpdateManager.normalizeRepoSlug(" ainzkowfi/ZRust/ "))
        assertNull(com.example.update.AppUpdateManager.normalizeRepoSlug("not-a-valid-repo"))

        assertEquals(0, com.example.update.AppUpdateManager.compareVersions("1", "v1.0.0"))
        assertTrue(com.example.update.AppUpdateManager.isRemoteNewer("1", "v1.0.1"))
        assertTrue(com.example.update.AppUpdateManager.isRemoteNewer("1.2.0", "v1.10.0"))
        assertTrue(com.example.update.AppUpdateManager.isRemoteNewer("1.0.0-alpha", "v1.0.0"))
        assertFalse(com.example.update.AppUpdateManager.isRemoteNewer("1.0.0", "v1.0.0-debug"))
        assertFalse(com.example.update.AppUpdateManager.isRemoteNewer("2.0", "v1.9.9"))

        val shaHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        assertEquals(shaHex, com.example.update.AppUpdateManager.extractSha256FromDigest("sha256:$shaHex"))
        assertNull(com.example.update.AppUpdateManager.extractSha256FromDigest("sha256:short"))

        val selected = com.example.update.AppUpdateManager.selectBestApkAsset(
            assets = listOf(
                com.example.update.AppUpdateManager.RawApkAsset(
                    name = "app-debug.apk",
                    downloadUrl = "https://github.com/ainzkowfi/ZRust/releases/download/v1.2.0/app-debug.apk",
                    sizeBytes = 1_000_000L,
                    sha256 = null
                ),
                com.example.update.AppUpdateManager.RawApkAsset(
                    name = "app-release.apk",
                    downloadUrl = "https://github.com/ainzkowfi/ZRust/releases/download/v1.2.0/app-release.apk",
                    sizeBytes = 9_500_000L,
                    sha256 = shaHex
                )
            ),
            includePreReleases = false,
            supportedAbis = listOf("arm64-v8a")
        )
        assertNotNull(selected)
        assertEquals("app-release.apk", selected!!.name)
        assertEquals(9_500_000L, selected.sizeBytes)
        assertEquals(shaHex, selected.sha256)

        val ftpsRes = FtpClientEngine.connectSession(
            sessionId = "ftps_test",
            host = "example.com",
            port = 21,
            user = "user",
            pass = "pass",
            passiveMode = true,
            useFtps = true
        )
        assertTrue(ftpsRes.startsWith("ERROR:"))
    }

    @Test
    fun `app update manager parses commit changelog and relative dates`() {
        val nowMs = 1_735_000_000_000L // 2024-12-24T00:26:40Z
        val twoHoursAgoIso = "2024-12-23T22:26:40Z"
        val twoDaysAgoIso = "2024-12-22T00:26:40Z"
        assertEquals("2h ago", com.example.update.AppUpdateManager.formatRelativeDate(twoHoursAgoIso, nowMs))
        assertEquals("2d ago", com.example.update.AppUpdateManager.formatRelativeDate(twoDaysAgoIso, nowMs))
        assertEquals("just now", com.example.update.AppUpdateManager.formatRelativeDate("2024-12-24T00:26:30Z", nowMs))

        val older = com.example.update.AppUpdateManager.parseCommitEntry(
            sha = "1111111abcdef",
            messageRaw = "Older commit title\n\nExtra body ignored",
            dateIso = twoDaysAgoIso,
            authorName = "Dev",
            nowMs = nowMs
        )
        val newer = com.example.update.AppUpdateManager.parseCommitEntry(
            sha = "abcdef1234567890",
            messageRaw = "feat: add floating update pill\n\nMore details",
            dateIso = twoHoursAgoIso,
            authorName = "Dev",
            nowMs = nowMs
        )
        assertNotNull(older)
        assertNotNull(newer)
        val parsed = com.example.update.AppUpdateManager.sortCommitsNewestFirst(listOf(older!!, newer!!))
        assertEquals(2, parsed.size)
        // Newest commit reversed to index 0
        assertEquals("feat: add floating update pill", parsed[0].title)
        assertEquals("abcdef1", parsed[0].shortSha)
        assertEquals("2h ago", parsed[0].relativeDate)
        assertEquals("Older commit title", parsed[1].title)
        assertEquals("1111111", parsed[1].shortSha)
        assertNull(com.example.update.AppUpdateManager.parseCommitEntry("abc1234", "   \n  ", twoHoursAgoIso))
    }
}
