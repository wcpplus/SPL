package org.farm2.service.face;

import org.farm2.aiflow.app.face.FlowAppReferenceFace;
import org.farm2.flow.service.FlowAppReferenceScanner;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * FlowAppReferenceFace 实现（M4.4 B.8）：委托 farm2-flow 的引用扫描器，
 * 并把 flow 中立记录转换为 farm2-ai 的 face 类型。
 *
 * <p>为什么需要转换：farm2-ai 与 farm2-flow 互不依赖，只有 farm2-service
 * 同时可见两者，故 face 定义在 ai、扫描在 flow、适配在 service。
 *
 * @author SPL
 */
@Service
public class FlowAppReferenceFaceImpl implements FlowAppReferenceFace {

    private final FlowAppReferenceScanner scanner;

    public FlowAppReferenceFaceImpl(FlowAppReferenceScanner scanner) {
        this.scanner = scanner;
    }

    @Override
    public List<Reference> findReferences(String appKey) {
        List<Reference> references = new ArrayList<>();
        for (FlowAppReferenceScanner.FlowAppReference r : scanner.scan(appKey)) {
            references.add(new Reference(
                    r.defineName(), r.nodeName(), r.versionState()));
        }
        return references;
    }
}
