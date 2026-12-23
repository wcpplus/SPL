package org.farm2.service.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * P8-2：事件对象/动作类型枚举码中文转义。
 * 翻译方法只读全局枚举，不依赖 WebEventService 的注入组件，直接 new 即可。
 */
class WebEventServiceTitleTest {

    private final WebEventService service = new WebEventService();

    @Test
    void objectType_translatesIncludingNewStageEventsAndDeprecatedOnes() {
        assertEquals("绩效周期", service.getObjectTypeTitle("PERF_CYCLE"));
        assertEquals("用户", service.getObjectTypeTitle("USER"));
        //@Deprecated 历史枚举仍带 title，需能翻译，不能因退役返回原码
        assertEquals("其他", service.getObjectTypeTitle("OTHER"));
    }

    @Test
    void actionType_translatesP82StageActions() {
        assertEquals("进入确认", service.getActionTypeTitle("CONFIRM_ENTER"));
        assertEquals("进入执行", service.getActionTypeTitle("EXECUTION_ENTER"));
        assertEquals("进入评价", service.getActionTypeTitle("EVAL_ENTER"));
        assertEquals("进入校准", service.getActionTypeTitle("CALIBRATION_ENTER"));
        assertEquals("进入公示", service.getActionTypeTitle("PUBLICITY_ENTER"));
        assertEquals("周期发布", service.getActionTypeTitle("CYCLE_PUBLISH"));
        assertEquals("开窗", service.getActionTypeTitle("WINDOW_OPEN"));
    }

    @Test
    void unknownCode_fallsBackToRawCode_andNullStaysNull() {
        //查不到的码回退原值，保证列表不出现空白/异常
        assertEquals("SOME_FUTURE_ACTION", service.getActionTypeTitle("SOME_FUTURE_ACTION"));
        assertEquals("FUTURE_OBJECT", service.getObjectTypeTitle("FUTURE_OBJECT"));
        assertNull(service.getActionTypeTitle(null));
        assertNull(service.getObjectTypeTitle(null));
    }
}
