package org.farm2.flow.service;

import org.farm2.flow.domain.FlowDefine;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 流程定义维护（业务按 FLOWKEY 发起）
 *
 * @author SPL
 */
public interface FlowDefineServiceInter {

    DataResult search(DataQuery query);

    /** 新增；校验 FLOWKEY 格式（大写标识符）且全局唯一 */
    FlowDefine insert(FlowDefine entity);

    /** 修改；FLOWKEY 不允许变更（比对库中原值，不同则拒绝） */
    FlowDefine update(FlowDefine entity);

    /** 删除；存在版本行（含草稿/历史）则拒绝 */
    void delete(String id);

    /**
     * 复制定义为新流程（底本=草稿优先、无草稿取当前发布）：定义属性继承（图标/业务类型/
     * 发起范围/标题模板/介绍开关；分类默认继承，categoryid 非空时归入指定分类并校验存在），
     * 内容复制为新定义的唯一草稿版本，节点绑定的内联表单一并复制并重映射；
     * 不含历史版本与流程实例。副本未发布，须用户自行发布。
     */
    FlowDefine copyDefine(String sourceId, String newName, String newFlowkey, String categoryid);

    /** 批量设置分类；categoryid=NONE 表示移到未分类，非 NONE 校验分类存在 */
    void batchSetCategory(List<String> ids, String categoryid);

    /** 批量启用/停用；state 仅允许 "1"启用、"0"停用，任一 id 不存在则整体回滚。停用不影响在途实例 */
    void batchSetState(List<String> ids, String state);

    FlowDefine getById(String id);

    /** 按流程标识查有效定义（业务发起入口） */
    FlowDefine getByKey(String flowkey);
}
