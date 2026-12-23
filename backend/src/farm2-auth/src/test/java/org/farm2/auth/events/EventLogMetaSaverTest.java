package org.farm2.auth.events;

import org.farm2.auth.domain.EventLog;
import org.farm2.auth.service.EventLogMetaServiceInter;
import org.farm2.base.event.F2EAction;
import org.farm2.base.event.F2EObject;
import org.farm2.base.event.F2EParam;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.enums.F2EParamT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * P8-1 回归锁：事件携带的接收人名单是路由数据，EventLogMetaSaver 落库的 params JSON
 * 不得包含名单；纯名单事件（无描述无参数）不产生元数据行。
 * 把"名单不落审计库"从口头纪律锁成自动化断言。
 */
@ExtendWith(MockitoExtension.class)
class EventLogMetaSaverTest {

    @Mock
    private EventLogMetaServiceInter eventLogMetaServiceImpl;

    @InjectMocks
    private EventLogMetaSaver saver;

    private EventLog savedLog() {
        EventLog row = new EventLog();
        row.setId("log-1");
        row.setCtime("20261202120000");
        return row;
    }

    private F2EObject obj() {
        return new F2EObject(F2EObjectT.USER, "obj-1");
    }

    @Test
    void 落库paramsJson_只含业务参数_不含接收人名单() {
        F2Event event = new F2Event(
                obj(),
                new F2EAction(F2EActionT.UPDATE),
                "主题", "正文",
                List.of(new F2EParam("days", F2EParamT.INT, "3")),
                null,
                List.of("u1", "u2"));

        saver.saveIfPresent(savedLog(), event);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(eventLogMetaServiceImpl).saveMeta(eq("log-1"), eq("20261202120000"), eq("正文"),
                jsonCaptor.capture());
        String json = jsonCaptor.getValue();
        assertTrue(json.contains("days"), "正常业务参数仍须落库");
        assertFalse(json.contains("u1"), "接收人名单不得进入落库 JSON");
        assertFalse(json.contains("u2"), "接收人名单不得进入落库 JSON");
    }

    @Test
    void 纯名单事件_无描述无参数_不写元数据行() {
        F2Event event = new F2Event(
                obj(),
                new F2EAction(F2EActionT.UPDATE),
                "主题", null, null, null,
                List.of("u1"));

        saver.saveIfPresent(savedLog(), event);

        verify(eventLogMetaServiceImpl, never()).saveMeta(any(), any(), any(), any());
    }
}
