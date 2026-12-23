package org.farm2.flow.engine;

import org.farm2.base.parameter.FarmParameterInter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * AI 节点同步超时解析（M4.4 B.4）：节点级覆盖（NodeParas.nodeTimeout）→
 * farm 参数 {@code ai.node.timeout}（秒）→ 默认值。
 *
 * <p>非法/非正值逐级告警降级，不抛错。
 *
 * @author SPL
 */
@Component
public class AiNodeTimeoutResolver {
    private static final Logger log = LoggerFactory.getLogger(AiNodeTimeoutResolver.class);

    /** farm 参数 key（farm2config.xml 登记） */
    public static final String PARAM_KEY = "ai.node.timeout";

    /** 默认超时（秒）：参数缺失/非法时使用 */
    public static final long DEFAULT_TIMEOUT_SECONDS = 60L;

    private final FarmParameterInter farmParameter;

    @Autowired
    public AiNodeTimeoutResolver(@Autowired(required = false) FarmParameterInter farmParameter) {
        this.farmParameter = farmParameter;
    }

    /**
     * AI 节点整体超时秒数（正数）。
     *
     * @param nodeOverride 节点级覆盖（NodeParas.nodeTimeout）；空白=不覆盖
     */
    public long timeoutSeconds(String nodeOverride) {
        if (nodeOverride != null && !nodeOverride.isBlank()) {
            Long value = parsePositive(nodeOverride.trim());
            if (value != null) {
                return value;
            }
            log.warn("AI 节点超时配置非法，改查全局参数: {}", nodeOverride);
        }
        if (farmParameter == null) {
            return DEFAULT_TIMEOUT_SECONDS;
        }
        String raw = farmParameter.getStringParameter(PARAM_KEY);
        if (raw != null && !raw.isBlank()) {
            Long value = parsePositive(raw.trim());
            if (value != null) {
                return value;
            }
            log.warn("AI 节点超时参数非法，使用默认值 {}秒: {}", DEFAULT_TIMEOUT_SECONDS, raw);
        }
        return DEFAULT_TIMEOUT_SECONDS;
    }

    /** 解析为正整数秒；非法/非正返回 null */
    private static Long parsePositive(String raw) {
        try {
            long value = Long.parseLong(raw);
            return value > 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
