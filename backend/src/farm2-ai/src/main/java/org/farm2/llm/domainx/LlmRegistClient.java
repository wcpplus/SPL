package org.farm2.llm.domainx;

import com.farm2.llm.client.inter.Farm2ClientInter;
import lombok.Data;
import org.farm2.llm.enums.LlmFuncKeyEnum;

import java.util.Map;

/**
 * 封装注册的客户端实现类
 */
@Data
public class LlmRegistClient {
    private String title;
    private String note;
    private String funcKey;
    private String className;
    /**
     * 该实现需要配置的参数及默认值（key不存在表示前端隐藏该参数；为null时前端按原逻辑展示）
     */
    private Map<String, Farm2ClientInter.ParamConf> needParams;
}
