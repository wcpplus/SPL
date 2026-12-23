package org.farm2.flow.engine;

import org.farm2.base.parameter.FarmParameterInter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * AiToleranceResolver 测试：节点覆盖 → farm 参数 → 默认；非法值逐级降级。
 */
class AiToleranceResolverTest {

    @Test
    void nodeOverrideWins() {
        FarmParameterInter param = mock(FarmParameterInter.class);
        assertEquals("lenient", new AiToleranceResolver(param).resolve("LENIENT"));
        verifyNoInteractions(param);
    }

    @Test
    void fallsBackToFarmParameter() {
        FarmParameterInter param = mock(FarmParameterInter.class);
        when(param.getStringParameter(AiToleranceResolver.PARAM_KEY)).thenReturn("strict");
        assertEquals("strict", new AiToleranceResolver(param).resolve(null));
        //节点覆盖非法 → 降级到 farm 参数
        assertEquals("strict", new AiToleranceResolver(param).resolve("bad"));
    }

    @Test
    void fallsBackToDefault() {
        FarmParameterInter param = mock(FarmParameterInter.class);
        when(param.getStringParameter(AiToleranceResolver.PARAM_KEY)).thenReturn("also-bad");
        assertEquals(AiToleranceLevel.STANDARD,
                new AiToleranceResolver(param).resolve(null));
        //farm 参数缺席
        assertEquals(AiToleranceLevel.STANDARD,
                new AiToleranceResolver(null).resolve(null));
    }
}
