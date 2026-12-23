package org.farm2.form.service;

import org.farm2.form.domain.FormCategory;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;

/**
 * 表单分类（树形）维护
 *
 * @author SPL
 */
public interface FormCategoryServiceInter {

    /** 树懒加载数据源：PARENTID 空时返回根行（含"全部"根节点），否则返回子节点行 */
    DataResult getTreeData(DataQuery query);

    FormCategory insert(FormCategory entity);

    FormCategory update(FormCategory entity);

    /** 物理删除；有有效子节点或被表单定义引用则拒绝 */
    void delete(String id);

    /** 子分类列表（按 SORTCODE） */
    List<FormCategory> getChildren(String parentid);

    /** 每分类直属表单定义数（树 countField 用：key=分类ID；与点节点列表过滤口径一致，不做后代累计） */
    Map<String, Integer> getDefineCounts();
}
