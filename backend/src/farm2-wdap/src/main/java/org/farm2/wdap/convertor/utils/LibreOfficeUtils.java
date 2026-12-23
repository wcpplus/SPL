package org.farm2.wdap.convertor.utils;

import java.io.File;
import java.io.IOException;

public class LibreOfficeUtils {

    public static boolean isAble(String path) {
        if (path == null || path.trim().isEmpty()) {
            return false;
        }

        // 如果传入的是 soffice.exe，尝试替换为 soffice.bin（仅 Windows）
        String actualPath = path;
        if (System.getProperty("os.name").toLowerCase().contains("windows")) {
            if (path.toLowerCase().endsWith("soffice.exe")) {
                String binPath = path.substring(0, path.length() - 4) + ".bin";
                File binFile = new File(binPath);
                if (binFile.exists() && binFile.canExecute()) {
                    actualPath = binPath;
                }
                // 如果 .bin 不存在，仍用 .exe，但成功率低
            }
        }

        File file = new File(actualPath);
        if (!file.exists() || !file.canExecute()) {
            return false;
        }

        ProcessBuilder pb = new ProcessBuilder(actualPath, "--version");
        pb.redirectErrorStream(true);

        try {
            Process process = pb.start();
            boolean finished = process.waitFor(5000, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }

    public static void main(String[] args) {
        // Windows 示例路径
        String path = "C:\\Program Files\\LibreOffice\\program\\soffice.exe";
        System.out.println("LibreOffice 可用: " + isAble(path));
    }
}
