package org.farm2.llm.utils;

import lombok.extern.slf4j.Slf4j;
import org.farm2.tools.config.Farm2ConfigEnum;
import org.farm2.tools.config.Farm2ConfigUtils;

@Slf4j
public class LLmMsgPrinter {
    /** 是否打印 LLM 报文（farm2.conf.llm.msg.show），类加载时解析一次为布尔值 */
    private static final boolean SHOW_MSG = "true".equalsIgnoreCase(
            String.valueOf(new Farm2ConfigUtils(Farm2ConfigEnum.FARM2_PROPERTIES)
                    .getData("farm2.conf.llm.msg.show")).trim());

    public static void println(String msg) {
        if (SHOW_MSG) {
            log.info(msg);
        }
    }
}
