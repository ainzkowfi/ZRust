package com.example.shizuku;

interface IZRustService {
    void destroy();
    String getEngineInfo();
    String listDirectory(String path, String indexOutPath, boolean fuseBypass, boolean showHidden);
    String listArchive(String archivePath, String subPath, String indexOutPath, boolean fuseBypass);
    boolean extractArchive(String archivePath, String destDir, boolean fuseBypass);
    boolean createArchive(String outputPath, in String[] sourcePaths, String format, int compressionLevel, boolean fuseBypass);
    boolean testArchive(String archivePath, boolean fuseBypass);
    boolean copyOrMove(in String[] sourcePaths, String destDir, boolean isMove, boolean fuseBypass);
    boolean deletePaths(in String[] paths, boolean fuseBypass);
    boolean createDirectory(String path, boolean fuseBypass);
    boolean renamePath(String oldPath, String newPath, boolean fuseBypass);
    String installPackages(in String[] apkPaths, boolean fuseBypass);
    boolean writeTextFile(String path, String content, boolean fuseBypass);
    String computeChecksums(String path, boolean fuseBypass);
    int batchRename(in String[] oldPaths, in String[] newPaths, boolean fuseBypass);
    String analyzeStorage(String rootPath, String outPath, boolean fuseBypass);
    String ftpConnectAndList(String host, int port, String user, String pass, String remotePath, boolean passiveMode, String indexOutPath);
    boolean ftpDownload(String host, int port, String user, String pass, String remoteFilePath, String localDestPath, boolean passiveMode, boolean fuseBypass);
    boolean ftpUpload(String host, int port, String user, String pass, String localFilePath, String remoteDestPath, boolean passiveMode, boolean fuseBypass);
    boolean ftpDelete(String host, int port, String user, String pass, String remotePath, boolean isDirectory, boolean passiveMode);
    boolean ftpRename(String host, int port, String user, String pass, String oldRemotePath, String newRemotePath, boolean passiveMode);
    boolean ftpMkdir(String host, int port, String user, String pass, String remotePath, boolean passiveMode);
    String ftpConnect(String sessionId, String host, int port, String user, String pass, boolean passiveMode);
    boolean ftpDisconnect(String sessionId);
    boolean ftpKeepAlive(String sessionId);
    boolean extractArchiveEntryToFile(String archivePath, String entryPath, String destDir, boolean fuseBypass);
    long[] getProgress();
    void cancelOperation();
}
