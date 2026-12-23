package org.farm2.flow.service;

import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowNode;
import org.farm2.flow.dto.FlowInlineFormDto;
import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.form.domain.FormDefine;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程内联表单（节点 1:1 专属表单：节点即表单，打开即可设计）。
 * KEY 锚点 = FLOW_<流程KEY>_<节点ID>；静默入分类路径 流程/<流程名>/<节点名>；
 * 保存草稿/试运行时由 ensureNodeForms 自动确保绑定，发布流程时级联发布（允许空表单=纯按钮节点）。
 *
 * @author SPL
 */
public interface FlowInlineFormServiceInter {

    /**
     * 新建内联表单；同节点（KEY 冲突）幂等返回已存在定义。
     */
    FormDefine createInlineForm(FlowInlineFormDto req);

    /**
     * 批量确保：每个 START/USER_FORM 节点都 1:1 绑定专属表单——缺表单则创建，
     * 并把 formDefineId/formKey/formName 回写进节点 PARAS；已绑定节点跳过。
     */
    void ensureNodeForms(String defineid, List<FlowNodeDto> nodes);

    /** 按流程 KEY + 节点 ID 拼内联表单 KEY（FLOW_ 前缀，大写标识符清洗，≤64 位） */
    String buildInlineFormKey(String flowkey, String nodeid);

    /**
     * 差集回收（草稿保存后调用）：oldKeys 中已不在 newKeys 的内联表单，
     * 全库（任意流程任意版本/其他模块）无引用才物理删除，仍被引用保留。
     * 须在调用方事务内执行——不 try-catch 吞 form 侧 delete 异常（会毒化事务为 rollback-only）。
     */
    void recycleOrphans(Set<String> oldKeys, Set<String> newKeys);

    /**
     * 按 KEY 前缀回收（流程定义删除时调用）：前缀下全库无引用的内联表单物理删除。
     */
    void recycleByPrefix(String keyPrefix);

    /**
     * 流程复制：把源流程各节点绑定的内联表单整批复制到新流程（新 KEY/名称/分类路径，
     * 表单内容=草稿优先无草稿取当前发布），并生成各节点 PARAS 的重映射结果
     * （formDefineId/formKey/formName 指向新表单）。须在调用方事务内执行。
     *
     * @return 节点 ID → 重映射后的 PARAS JSON（仅含发生复制的节点；调用方复制节点时覆盖）
     */
    Map<String, String> copyInlineForms(FlowDefine sourceDefine, FlowDefine newDefine,
                                        List<FlowNode> sourceNodes);
}
