package org.farm2.flow.service;

import org.farm2.flow.domain.FlowCategory;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;

/**
 * 流程分类（树形）维护
 *
 * @author SPL
 */
public interface FlowCategoryServiceInter {

    /** 树懒加载数据源：PARENTID 空时返回根行（含"全部"根节点），否则返回子节点行 */
    DataResult getTreeData(DataQuery query);

    FlowCategory insert(FlowCategory entity);

    FlowCategory update(FlowCategory entity);

    /** 物理删除；有有效子节点或被流程定义引用则拒绝 */
    void delete(String id);

    /** 移动分类到目标父分类（targetId=NONE 表示顶级）；禁止移入自身子孙；子孙 TREECODE 逐层重建 */
    void moveTreeNode(List<String> ids, String id);

    /** 分类排序：把分类插入到同级指定位置（sort 从 1 开始），同级重排 SORTCODE 连续编号 */
    void doSort(String id, String parentId, Integer sort);

    /** 子分类列表（按 SORTCODE） */
    List<FlowCategory> getChildren(String parentid);

    /** 全量有效分类（发起中心一次性拉取，构建累计计数与子树筛选） */
    List<FlowCategory> getAll();

    /** 祖先链（含自身；按 TREECODE 32 位定长拆 ID 链）：树选择器编辑回显展开用，蓝本 LocalOrg.getOrgPath */
    List<FlowCategory> getPath(String id);

    /** 每分类直属流程定义数（树 countField 用：key=分类ID；与点节点列表过滤口径一致，不做后代累计） */
    Map<String, Integer> getDefineCounts();
}
