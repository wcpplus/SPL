package org.farm2.llm.utils;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;

/**
 * 封装测试日志（用于用户模型获取日志记录）
 */
@Slf4j
public class TestLog {
    List<String> logs = new ArrayList<>();

    /**
     * 记录日志
     *
     * @param testLogs
     * @param s
     */
    public static void log(TestLog testLogs, String s) {
        if (testLogs != null) {
            testLogs.logs.add(s);
        } else {
            log.info(s);
        }
    }

    public List<String> getLogs() {
        return logs;
    }
}
