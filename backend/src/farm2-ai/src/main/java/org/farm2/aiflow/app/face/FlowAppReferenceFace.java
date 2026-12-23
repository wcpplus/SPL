package org.farm2.aiflow.app.face;

import java.util.List;

/**
 * 工作流对 AI 应用的引用查询 SPI（M4.4 B.8）。
 *
 * <p>接口定义在 farm2-ai、实现在 farm2-service（查 farm2-flow 的节点参数），
 * 使 farm2-ai 对 farm2-flow 保持编译期零依赖（farm2-flow→farm2-ai 单向依赖，
 * 反向引用必须倒置）。AI 应用删除前由 aiflow app 服务据此拦截悬空删除。
 *
 * @author SPL
 */
public interface FlowAppReferenceFace {

    /**
     * 查询引用指定智能应用的流程节点。
     *
     * @param appKey 智能应用 key（aiflow_app.KEYID）
     * @return 引用节点描述（含流程/节点名；空=无引用，可删除）
     */
    List<Reference> findReferences(String appKey);

    /** 引用节点描述 */
    class Reference {
        private final String defineName;
        private final String nodeName;
        private final String versionState;

        public Reference(String defineName, String nodeName, String versionState) {
            this.defineName = defineName;
            this.nodeName = nodeName;
            this.versionState = versionState;
        }

        public String getDefineName() {
            return defineName;
        }

        public String nodeName() {
            return nodeName;
        }

        /** 版本状态：草稿/发布（提示引用是否已上线） */
        public String getVersionState() {
            return versionState;
        }
    }
}
