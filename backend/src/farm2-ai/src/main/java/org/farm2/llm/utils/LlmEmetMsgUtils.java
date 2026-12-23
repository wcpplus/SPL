package org.farm2.llm.utils;

/**
 * 为了前台展示消息对消息进行转义
 */
public class LlmEmetMsgUtils {

    public static String formatMsg(String msg) {
        if (msg != null) {
            msg = msg.replace(" ", "[KG|KG]");
            msg = msg.replace("\n", "[HH|HH]");
        }
        return msg;
    }
}
