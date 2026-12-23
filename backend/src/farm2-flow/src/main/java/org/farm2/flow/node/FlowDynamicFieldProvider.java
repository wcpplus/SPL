package org.farm2.flow.node;

import java.util.List;

/**
 * 动态字段提供者 SPI：业务模块（如 farm2-hr）声明本模块可供业务动作写入的字段 schema。
 *
 * <p>以 @Component 实现，由 {@link FlowDynamicFieldRegistry} 启动时自动收集；
 * farm2-flow 编译期不依赖业务模块。
 *
 * @author SPL
 */
public interface FlowDynamicFieldProvider {

    /** schema 标识（与 {@link FlowBizActionHandler#getDynamicSchema()} 对应，全局唯一） */
    String getSchemaKey();

    /**
     * 目标字段清单（配置 UI 映射下拉与发布校验口径）。
     * 一般读当前<b>已发布</b>表单定义；表单未发布返回空列表。
     */
    List<FlowDynamicField> getFields();
}
