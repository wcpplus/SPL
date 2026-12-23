package org.farm2.flow.node;

import java.util.List;

/**
 * 业务动作插件 SPI（M4.3）。
 *
 * <p>一个 actionKey 对应一个实现；各业务模块（如 farm2-hr）以 @Component 实现本接口，
 * 由 {@link FlowBizActionRegistry} 在启动时自动收集。farm2-flow 编译期不依赖任何业务模块。
 *
 * @author SPL
 */
public interface FlowBizActionHandler {

    /** 动作标识（节点 PARAS.actionKey；全容器唯一，重复注册启动即失败） */
    String getActionKey();

    /** 动作名称（节点配置选择器显示，如「调岗」） */
    String getTitle();

    /** 所属分组（选择器左栏分类；默认归入「通用」组） */
    default String getGroup() {
        return "通用";
    }

    /** 动作说明（选中动作后展示） */
    String getDescription();

    /** 参数声明（前端 paramMap 配置与引擎必填校验的统一口径） */
    List<FlowBizActionParam> getParams();

    /**
     * 动态字段 schema：非空（如 HR_EMP_PROFILE）=节点支持按 dynamicMappings 动态映射写入，
     * schema 字段清单由对应 {@link FlowDynamicFieldProvider} 提供。默认 null=无动态映射。
     */
    default String getDynamicSchema() {
        return null;
    }

    /**
     * 输出（返回值）声明：成功执行后会回写的流程上下文变量。默认无（动作按需覆写）。
     * 供配置 UI 展示下游可引用变量，并作为试运行"模拟业务动作"的输出预填口径。
     */
    default List<FlowBizActionOutput> getOutputs() {
        return List.of();
    }

    /**
     * 执行动作。
     *
     * @param ctx 引擎装配的执行上下文（实例/操作人/参数）
     * @return 执行结果（message 写留痕，contextUpdates 回写流程上下文）
     * @throws Exception 动作失败（引擎写 sys.lastError 并走失败分支；无失败边则实例置异常态）
     */
    FlowBizActionResult execute(FlowBizActionContext ctx) throws Exception;
}
