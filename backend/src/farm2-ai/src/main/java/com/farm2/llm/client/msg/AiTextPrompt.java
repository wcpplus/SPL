package com.farm2.llm.client.msg;

import lombok.Data;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.enums.LlmCommandModelEnum;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

@Data
public class AiTextPrompt {
    private String msg;
    private List<AiMsgDto> hisMsgs;
    private String sysTip;
    private LlmCommandModelEnum commandModel;
    private InputStream fileInputStream;

    /**
     * @param msg    消息
     * @param systip
     */
    public AiTextPrompt(String msg, String systip, LlmCommandModelEnum commandModel) {
        this.msg = msg;
        this.hisMsgs = new ArrayList<>();
        this.sysTip = systip;
        this.commandModel = commandModel;
    }

    /**
     * @param msg     消息
     * @param hisMsgs 历史消息
     * @param systip
     */
    public AiTextPrompt(String msg, List<AiMsgDto> hisMsgs, String systip, LlmCommandModelEnum commandModel) {
        this.msg = msg;
        this.hisMsgs = hisMsgs;
        if (this.hisMsgs == null) {
            this.hisMsgs = new ArrayList<>();
        }
        this.sysTip = systip;
        this.commandModel = commandModel;
    }
}
