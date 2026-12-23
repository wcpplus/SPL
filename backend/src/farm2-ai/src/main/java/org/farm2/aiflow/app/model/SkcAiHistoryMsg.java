package org.farm2.aiflow.app.model;

import lombok.Getter;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.tools.base.FarmStringUtils;

/**
 * 封装一个历史消息
 */
@Getter
public class SkcAiHistoryMsg {
    private final String userMsg;
    private final String sysBackMsg;

    public SkcAiHistoryMsg(AiMsgDto node) {
        userMsg = FarmStringUtils.subString(node.getUserMsg(), 150);
        sysBackMsg = FarmStringUtils.subString(node.getBackMsg(), 150);
    }

}
