package org.farm2.flow.service;

import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.dto.FlowDraftDto;
import org.farm2.flow.dto.FlowPublishResultDto;

import java.util.List;

/**
 * 流程版本维护：草稿保存（图+节点参数）+ 发布冻结（定义内版本号递增，旧发布置历史）。
 *
 * @author SPL
 */
public interface FlowVersionServiceInter {

    /** 取草稿（无草稿从当前发布复制；无发布则空图） */
    FlowDraftDto getDraft(String defineid);

    /** 草稿保存（FLOWJSON + 节点参数整批重建） */
    FlowDraftDto saveDraft(String defineid, FlowDraftDto draft);

    /** 结构校验 + 级联发布内联表单 + 保存并发布为新版本 */
    FlowPublishResultDto publish(String defineid, FlowDraftDto draft);

    /** 定义下全部版本行（按版本号倒序，历史版本列表用） */
    List<FlowVersion> getVersions(String defineid);

    /** 取指定版本图（含节点参数；查看发布/历史版本用） */
    FlowDraftDto getVersionDto(String versionid);

    /** 取当前发布版本行（无发布返回 null）；运行时锚定快照用 */
    FlowVersion getPublishedRow(String defineid);

    /**
     * 将草稿重置为「当前已发布版本」：流程草稿恢复为当前发布的流程图/条件/绑定，
     * 并把该流程引用的每个内联表单草稿也重置为其当前发布版本（未发布改动一并丢弃）。
     * 不改变任何已发布版本、不影响运行中的实例；之后由用户检查并正常发布。
     * 从未发布过（无当前发布版本）时拒绝执行。
     */
    void resetToPublished(String defineid);
}
