package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 申诉证据锚点（perf_appeal.EVIDENCEJSON 数组元素）。
 * 物理归属走 files 的 PERF_APPEAL 注册类型，本结构只存锚点与展示元信息快照；
 * 字段与 AttachmentView 同构，上传响应可直接落库。
 *
 * @author farm2-perf
 */
@Data
public class EvidenceAnchor {

    /** 文件 ID（32 位，farm2_resource_file 主键） */
    private String fileId;
    /** 展示标题 */
    private String title;
    /** 原始文件名 */
    private String filename;
    /** 扩展名（小写、无点） */
    private String exname;
    /** 文件大小（字节） */
    private Long filesize;
}
