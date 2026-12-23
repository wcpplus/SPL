package org.farm2.form.service;

import org.farm2.form.domain.FormDefine;
import org.farm2.form.face.FormRefInfo;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

/**
 * 表单定义维护（业务按 KEY 绑定引用）
 *
 * @author SPL
 */
public interface FormDefineServiceInter {

    DataResult search(DataQuery query);

    /** 新增；校验 KEY 格式（大写标识符）且全局唯一 */
    FormDefine insert(FormDefine entity);

    /** 修改；KEY 不允许变更（比对库中原值，不同则拒绝） */
    FormDefine update(FormDefine entity);

    /** 物理级联删除（字段/分组/版本/定义四表清，单事务）；幂等（已不存在直接放过）；
     * 锚点 KEY 或被任一业务（face 上报）引用则拒绝；停用/历史残留行均可删 */
    void delete(String id);

    /** 聚合各业务模块 face 上报的表单引用明细（无引用返回空表） */
    java.util.List<FormRefInfo> getRefs(String formkey);

    /** 按 KEY 前缀查有效定义（FLOW_<流程KEY>_ 清流程残留内联表单用） */
    java.util.List<FormDefine> findByKeyPrefix(String keyPrefix);

    /** 批量设置分类；categoryid=NONE 表示移到未分类，非 NONE 校验分类存在 */
    void batchSetCategory(java.util.List<String> ids, String categoryid);

    FormDefine getById(String id);

    /** 按绑定标识查有效定义（HR 等业务绑定入口） */
    FormDefine getByKey(String key);

    /** 锚点 KEY 注册清单（后端枚举）+ 占用状态（key/title/note/usedBy） */
    java.util.List<java.util.Map<String, String>> getAnchorKeys();
}
