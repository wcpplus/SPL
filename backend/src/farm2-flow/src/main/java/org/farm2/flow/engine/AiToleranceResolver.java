package org.farm2.flow.engine;

import org.farm2.base.parameter.FarmParameterInter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * AI 节点 JSON 容错档解析（B.3）：节点级覆盖（NodeParas.tolerance）→
 * farm 参数 {@code ai.json.tolerance} → {@link AiToleranceLevel#DEFAULT}。
 *
 * @author SPL
 */
@Component
public class AiToleranceResolver {
    private static final Logger log = LoggerFactory.getLogger(AiToleranceResolver.class);

    /** farm 参数 key（farm2config.xml 登记） */
    public static final String PARAM_KEY = "ai.json.tolerance";

    private final FarmParameterInter farmParameter;

    @Autowired
    public AiToleranceResolver(@Autowired(required = false) FarmParameterInter farmParameter) {
        this.farmParameter = farmParameter;
    }

    /** 解析有效容错档；节点覆盖/farm 参数非法时告警并逐级降级，不抛错 */
    public String resolve(String nodeOverride) {
        String nodeLevel = AiToleranceLevel.parse(nodeOverride);
        if (nodeLevel != null) {
            return nodeLevel;
        }
        if (nodeOverride != null && !nodeOverride.isBlank()) {
            log.warn("AI 节点容错档配置非法，改查全局参数: {}", nodeOverride);
        }
        if (farmParameter != null) {
            String globalLevel = AiToleranceLevel.parse(farmParameter.getStringParameter(PARAM_KEY));
            if (globalLevel != null) {
                return globalLevel;
            }
        }
        return AiToleranceLevel.DEFAULT;
    }
}
