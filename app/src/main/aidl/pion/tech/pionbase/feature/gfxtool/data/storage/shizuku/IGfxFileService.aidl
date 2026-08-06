package pion.tech.pionbase.feature.gfxtool.data.storage.shizuku;

interface IGfxFileService {
    boolean exists(String path) = 0;
    byte[] readFile(String path) = 1;
    boolean writeWithBackup(String path, in byte[] content) = 2;
    boolean restoreBackup(String path) = 3;
    boolean canReadAndReplace(String path) = 4;
    void destroy() = 16777114;
}
