package org.farm2.flow.engine;

import org.farm2.base.parameter.FarmParameterInter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * AiNodeTimeoutResolver 测试：节点覆盖 → farm 参数 → 默认；各级非法降级。
 */
class AiNodeTimeoutResolverTest {

    @Test
    void nodeOverrideWins() {
        FarmParameterInter param = mock(FarmParameterInter.class);
        assertEquals(30L, new AiNodeTimeoutResolver(param).timeoutSeconds("30"));
        verifyNoInteractions(param);
    }

    @Test
    void invalidNodeOverrideFallsBackToFarmParameter() {
        FarmParameterInter param = mock(FarmParameterInter.class);
        when(param.getStringParameter(AiNodeTimeoutResolver.PARAM_KEY)).thenReturn("45");
        assertEquals(45L, new AiNodeTimeoutResolver(param).timeoutSeconds("bad"));
        assertEquals(45L, new AiNodeTimeoutResolver(param).timeoutSeconds("0"));
    }

    @Test
    void blankNodeOverrideFallsBackToFarmParameter() {
        FarmParameterInter param = mock(FarmParameterInter.class);
        when(param.getStringParameter(AiNodeTimeoutResolver.PARAM_KEY)).thenReturn("45");
        assertEquals(45L, new AiNodeTimeoutResolver(param).timeoutSeconds(null));
        assertEquals(45L, new AiNodeTimeoutResolver(param).timeoutSeconds(" "));
    }

    @Test
    void invalidFarmParameterFallsBackToDefault() {
        FarmParameterInter param = mock(FarmParameterInter.class);
        when(param.getStringParameter(AiNodeTimeoutResolver.PARAM_KEY))
                .thenReturn("abc");
        assertEquals(AiNodeTimeoutResolver.DEFAULT_TIMEOUT_SECONDS,
                new AiNodeTimeoutResolver(param).timeoutSeconds(null));
    }

    @Test
    void parameterBeanAbsentFallsBackToDefault() {
        assertEquals(AiNodeTimeoutResolver.DEFAULT_TIMEOUT_SECONDS,
                new AiNodeTimeoutResolver(null).timeoutSeconds(null));
    }
}
