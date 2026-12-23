package org.farm2.deploy.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.function.Predicate;

/**
 * 命令行交互问答。输入流可注入，便于单测模拟用户输入。
 */
public class PromptService {

    private final BufferedReader reader;

    public PromptService(InputStream in) {
        // Windows 控制台输入为系统默认编码（GBK），显式按默认字符集解码
        this.reader = new BufferedReader(new InputStreamReader(in, Charset.defaultCharset()));
    }

    /**
     * 问一个文本项：回车采纳默认值（无默认值时必填重问），校验不过按提示重问。
     *
     * @param label     提示语
     * @param def       默认值（可空）
     * @param validator 校验器（可空），返回 false 时打印 errorHint 重问
     * @param errorHint 校验失败提示
     */
    public String ask(String label, String def, Predicate<String> validator, String errorHint) {
        while (true) {
            if (def != null && !def.isEmpty()) {
                System.out.print(label + " [" + def + "]: ");
            } else {
                System.out.print(label + ": ");
            }
            String line = readLine();
            String value = line.isEmpty() ? (def == null ? "" : def.trim()) : line;
            if (value.isEmpty()) {
                System.out.println("  ⚠️ 必填项，请输入");
                continue;
            }
            if (validator != null && !validator.test(value)) {
                System.out.println("  ⚠️ " + errorHint);
                continue;
            }
            return value;
        }
    }

    /** 问一个是非项：回车采纳默认值。 */
    public boolean askBool(String label, boolean def) {
        String hint = def ? "Y/n" : "y/N";
        while (true) {
            System.out.print(label + " [" + hint + "]: ");
            String line = readLine().toLowerCase();
            if (line.isEmpty()) {
                return def;
            }
            if (line.equals("y") || line.equals("yes")) {
                return true;
            }
            if (line.equals("n") || line.equals("no")) {
                return false;
            }
            System.out.println("  ⚠️ 请输入 y 或 n");
        }
    }

    private String readLine() {
        try {
            String line = reader.readLine();
            return line == null ? "" : line.trim();
        } catch (IOException e) {
            return "";
        }
    }
}
