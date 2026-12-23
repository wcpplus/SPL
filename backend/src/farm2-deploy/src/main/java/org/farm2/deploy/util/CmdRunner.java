package org.farm2.deploy.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 外部命令执行器（mvn / npm）。
 * 输出实时透传到日志；失败时在控制台回放末尾若干行便于定位断点。
 */
public class CmdRunner {

    private static final Logger log = LoggerFactory.getLogger(CmdRunner.class);

    /** 失败时回放的最大行数 */
    private static final int TAIL_LINES = 60;

    private CmdRunner() {
    }

    /**
     * 在指定工作目录执行命令（Windows 下经 cmd /c 包装，mvn/npm 均为 .cmd 脚本）。
     *
     * @param tag            日志行前缀（如 [mvn]）
     * @param command        命令及参数
     * @param workDir        工作目录
     * @param timeoutSeconds 超时秒数
     * @return 退出码为 0 且未超时返回 true
     */
    public static boolean run(String tag, List<String> command, File workDir, long timeoutSeconds) {
        Deque<String> tail = new ArrayDeque<>(TAIL_LINES + 1);
        try {
            List<String> wrapped = new java.util.ArrayList<>(command.size() + 2);
            wrapped.add("cmd");
            wrapped.add("/c");
            wrapped.addAll(command);

            log.info("执行命令: {} (工作目录: {})", String.join(" ", command), workDir);
            ProcessBuilder pb = new ProcessBuilder(wrapped);
            pb.directory(workDir);
            pb.redirectErrorStream(true);
            Process process = pb.start();

            // Windows 控制台输出为系统默认编码（GBK），显式按默认字符集解码
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), Charset.defaultCharset()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    log.info("{} {}", tag, line);
                    if (tail.size() >= TAIL_LINES) {
                        tail.pollFirst();
                    }
                    tail.addLast(line);
                }
            }

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                log.error("命令执行超时（{}秒），已强制终止", timeoutSeconds);
                process.destroyForcibly();
                printTail(tag, tail);
                return false;
            }
            int exitCode = process.exitValue();
            if (exitCode != 0) {
                log.error("命令执行失败，退出码: {}", exitCode);
                printTail(tag, tail);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.error("命令执行异常: {}", e.getMessage(), e);
            printTail(tag, tail);
            return false;
        }
    }

    private static void printTail(String tag, Deque<String> tail) {
        if (tail.isEmpty()) {
            return;
        }
        System.err.println("---- " + tag + " 输出末尾 " + tail.size() + " 行 ----");
        for (String line : tail) {
            System.err.println(line);
        }
        System.err.println("----------------------------------------");
    }
}
