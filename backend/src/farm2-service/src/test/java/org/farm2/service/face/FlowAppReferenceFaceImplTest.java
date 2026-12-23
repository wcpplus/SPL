package org.farm2.service.face;

import org.farm2.aiflow.app.face.FlowAppReferenceFace;
import org.farm2.flow.service.FlowAppReferenceScanner;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowAppReferenceFaceImpl：委托 flow 扫描器并把中立记录转为 face 类型。
 */
class FlowAppReferenceFaceImplTest {

    @Test
    void delegatesAndConverts() {
        FlowAppReferenceScanner scanner = mock(FlowAppReferenceScanner.class);
        when(scanner.scan("APPKEY")).thenReturn(List.of(
                new FlowAppReferenceScanner.FlowAppReference(
                        "审批流程", "AI 评审", "已发布")));

        List<FlowAppReferenceFace.Reference> out =
                new FlowAppReferenceFaceImpl(scanner).findReferences("APPKEY");

        verify(scanner).scan("APPKEY");
        assertEquals(1, out.size());
        FlowAppReferenceFace.Reference r = out.get(0);
        assertEquals("审批流程", r.getDefineName());
        assertEquals("AI 评审", r.nodeName());
        assertEquals("已发布", r.getVersionState());
    }
}
