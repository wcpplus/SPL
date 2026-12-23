package org.farm2.perf.service;

import org.farm2.perf.domain.PerfPtype;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 考核项目分类（树形）
 *
 * @author farm2-perf
 */
public interface PerfPtypeServiceInter {

    /** 条件查询（分页，DataResult 大写列 Map 行） */
    DataResult searchPerfPtype(DataQuery query);

    /** 树懒加载数据（无 PARENTID 规则=虚拟根；含 PROJECTCOUNT 项目数徽标） */
    DataResult getTreeData(DataQuery query);

    /** 全量有效分类（列表行 CATEGORYNAME 回填用，量级数百不分页） */
    List<PerfPtype> getAllEnabled();

    /** 祖先链含自身（TREECODE 32 位切分；树选择器编辑回显展开用，蓝本 flowcategory/path） */
    List<PerfPtype> getPath(String id);

    /** 新建分类（自动构造 TREECODE；sortcode ≥1 指定位次，否则追加同级末尾） */
    PerfPtype insertPerfPtype(PerfPtype entity);

    /** 修改分类（白名单 name/note/sortcode；parentid 由移动接口维护） */
    void editPerfPtype(PerfPtype entity);

    /** 删除分类（有子分类或其下存在项目时拒绝，物理删除） */
    void delPerfPtype(String id);

    /** 分类详情 */
    PerfPtype getPerfPtypeById(String id);

    /** [tree] 移动节点（ids=被移动节点，id=目标父节点 NONE=顶级；禁止移入自身子孙，子孙 TREECODE 重建） */
    void moveTreeNode(List<String> sourceIds, String targetId);

    /** [tree] 单节点精确排序（插入同级第 sort 位，其余连续重排） */
    void doSort(String id, String parentId, Integer sort);

    /** [tree] 按 ids 顺序重排 SORTCODE */
    void autoSort(List<String> ids);
}
