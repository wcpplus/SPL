package org.farm2.flow.dto;

import lombok.Data;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.flow.engine.model.NodeAction;

import java.util.List;
import java.util.Map;

/**
 * 待办办理窗装配数据。
 *
 * @author SPL
 */
@Data
public class TaskFormDto {
    private String instanceid;
    private String instanceTitle;
    private String taskid;
    private String nodeid;
    private String nodename;
    private String flowkey;
    private String flowname;
    /** 节点表单发布树（版本快照口径） */
    private FormTreeDto formTree;
    /** 表单预填值（key=FIELDKEY；原地喂给渲染组件） */
    private Map<String, Object> model;
    /** 办理按钮（无配置时后端补默认单按钮 提交=1） */
    private List<NodeAction> actions;
    /** 附件元数据（key=FIELDKEY → 文件元数据数组；附件字段渲染用） */
    private Map<String, List<FileMetaView>> fileMetas;
    /** 1允许转交 */
    private String allowTransfer;
    /** 会签进度（仅会签节点；普通节点 null） */
    private CsFormSummary countersign;
}
