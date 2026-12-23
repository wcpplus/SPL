package org.farm2.service.tools.exporter;

import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;

import java.util.List;
import java.util.Set;

/**
 * 种子导出项 SPI：每个导出项一个实现类并注册为 Spring Bean（编排服务按 getOrder 自动收集）。
 * 新增导出项 = 新增实现类，不动骨架。
 */
public interface SeedExporter {

    /** 导出项 key（前端勾选传参用，如 "dict"/"flow"） */
    String getKey();

    /** 导出项中文名（面板分组名/SQL 段注释） */
    String getTitle();

    /** SQL 段输出顺序（依赖序：字典→HR主数据→机构→用户→岗位→角色→知识→表单→流程→消息→智能应用） */
    int getOrder();

    /** meta 可选项（面板勾选清单） */
    List<SeedOption> options();

    /**
     * 按选中行 ID 收集导出行与外部引用声明。
     * 引用只做声明（SeedRef），满足性分析与级联由编排服务统一处理。
     */
    SeedCollectResult collect(Set<String> selectedIds);
}
