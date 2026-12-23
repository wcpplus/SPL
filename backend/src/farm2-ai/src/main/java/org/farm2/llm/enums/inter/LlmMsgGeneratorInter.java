package org.farm2.llm.enums.inter;

import org.farm2.llm.enums.LlmCommandModelEnum;

public interface LlmMsgGeneratorInter {
    public String getMsg(LlmCommandModelEnum appKey, LlmMsgParams paras, int tokenNum);
}
