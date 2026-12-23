package org.farm2.perf.service;

import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.dto.PerfGroupAddDto;
import org.farm2.perf.dto.PerfGroupEditDto;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;

/**
 * 项目内分组（F2 设计器组树）
 *
 * @author farm2-perf
 */
public interface PerfGroupServiceInter {

    /** 项目内组树扁平行（大写列 DataResult；F3 起概要补单元数/指标数） */
    DataResult getTreeData(String projectId);

    /** 项目内全部有效组实体（/design 骨架数据源） */
    List<PerfGroup> listByProject(String projectId);

    /** 新建组（结构校验：父必须同项目聚合组、评价组必为叶；落同父末位、构造 TREECODE） */
    PerfGroup addGroup(PerfGroupAddDto dto);

    /** 面板编辑（白名单 name/weight/maxscore/initscore；根组 WEIGHT 恒 NULL） */
    void editGroup(String id, PerfGroupEditDto dto);

    /** 删除组（根组不可删；有子组/〔F3 起〕单元/挂接拒绝，物理删除） */
    void deleteGroup(String id);

    /**
     * 移动组（ids=被移动组，id=目标父组；同项目作用域、目标必须聚合组、防移入自身子孙、
     * 根组不可移、不许挂 NONE；落目标层末位，子孙 TREECODE 重建）
     */
    void moveGroup(List<String> sourceIds, String targetId);

    /** /design 骨架：project 实体 + groups 扁平实体（units/gitems F3/F4 起填充） */
    Map<String, Object> getDesign(String projectId);

    /**
     * 设计期组公式试编译（2026-11-27 公式编辑器推广）：按组查库装配 PerfFormulaUtils.Ctx
     * （与保存闸 buildFormulaCtx 同源），只静态编译不执行、不写库。
     *
     * @param groupId 上下文锚点组（CHILD=本组下级汇总；ITEM=本组/本单元所属组的票内汇总）
     * @param expr    公式原文
     * @param scope   "CHILD" 或 "ITEM"
     * @return null=校验通过；非空=中文错误消息（公式错误不抛异常，供端点恒回 200）
     */
    String checkGroupExpr(String groupId, String expr, String scope);
}
