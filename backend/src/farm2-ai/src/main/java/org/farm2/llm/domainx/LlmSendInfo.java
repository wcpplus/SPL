package org.farm2.llm.domainx;


import lombok.Data;

@Data
public class LlmSendInfo {
    private int chatSize = 0;

    public LlmSendInfo(int chatSize) {
        this.chatSize = chatSize;
    }
}
