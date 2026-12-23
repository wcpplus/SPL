package org.farm2.llm.domainx;

import lombok.Data;
import org.farm2.llm.enums.LlmFuncKeyEnum;

/**
 * 封装模型指令类型
 */
@Data
public class LlmAppKey {
    private String key;
    private String title;
    private LlmFuncKeyEnum funckey;

    public LlmAppKey(String key, String title, LlmFuncKeyEnum funckey) {
        this.key = key;
        this.title = title;
        this.funckey = funckey;
    }
}
