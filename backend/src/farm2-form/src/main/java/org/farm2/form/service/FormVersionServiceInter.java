package org.farm2.form.service;

import org.farm2.form.domain.FormVersion;
import org.farm2.form.dto.FormPublishResultDto;
import org.farm2.form.dto.FormTreeDto;

/**
 * 表单版本维护：草稿整树保存 + 发布整树复制（defineid 维度）。
 *
 * @author SPL
 */
public interface FormVersionServiceInter {

    /** 取草稿树（无草稿从当前发布复制；无发布则空树） */
    FormTreeDto getDraft(String defineid);

    /**
     * 只读取树：底本口径与 getDraft 一致（草稿优先、无草稿取当前发布；无版本则空树），
     * 但不建行——预览场景用（如流程设计器「复制分组」浏览源表单分组），GET 预览不应在他人定义下产生草稿行。
     */
    FormTreeDto getDraftReadonly(String defineid);

    /** 草稿整树保存 */
    FormTreeDto saveDraft(String defineid, FormTreeDto tree);

    /** 保存草稿并发布为新版本（定义内版本号递增，旧发布置历史） */
    FormPublishResultDto publish(String defineid, FormTreeDto tree);

    /** 取当前发布树（无发布返回 null） */
    FormTreeDto getPublished(String defineid);

    /** 取当前发布版本行（无发布返回 null）；HR 等业务装配值数据用 */
    FormVersion getPublishedRow(String defineid);

    /** 按定义 KEY 取当前发布树（业务绑定入口；定义不存在/无发布返回 null） */
    FormTreeDto getPublishedByKey(String definekey);

    /**
     * 把源定义的当前内容（草稿优先、无草稿取当前发布）整树复制到目标定义的新草稿
     * （FIELDKEY 不变，引用不断；流程复制级联内联表单用）。源无任何版本时不动（目标保持空表单）。
     */
    void copyTreeToDefine(String sourceDefineid, String targetDefineid);
}
