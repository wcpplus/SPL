package org.farm2.llm.enums.inter;

import lombok.Data;

/**
 * 构造模型消息的参数封装
 */
@Data
public class LlmMsgParam {
    private LlmMsgParaEnum type;//参数类型
    private String val;//参数值

    public LlmMsgParam(LlmMsgParaEnum type, String val) {
        this.type = type;
        this.val = val;
    }
}
