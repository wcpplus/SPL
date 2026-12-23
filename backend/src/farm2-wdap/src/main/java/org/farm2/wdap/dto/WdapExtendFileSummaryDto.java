package org.farm2.wdap.dto;

import lombok.Data;

/**
 * 扩展文件（输出预览）摘要。
 * <p>
 * 完整字段见 {@link org.farm2.wdap.domain.WdapExtendFile}，
 * 本 DTO 只暴露管理页"当前正在转换"卡片需要的字段，避免把
 * TASKID / FILEID / NOTE / VIEWIS / SERVERID 等内部字段全部下发给前端。
 * 一个任务当前只会产生一个输出文件，但保留单对象（而非 List）以贴合实际语义。
 *
 * @see org.farm2.wdap.domain.WdapExtendFile
 */
@Data
public class WdapExtendFileSummaryDto {
    private String id;
    /** 输出文件模型：PDF_FILE / IMGS_FILE / TEXT_FILE 等。 */
    private String filemodel;
    private String state;
    private String ctime;
    private String resourcekey;
}
