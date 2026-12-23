package org.farm2.perf.dto.etask;

import lombok.Data;

/**
 * 评分附件上传成功视图（F3-3，POST /api/perfetask/attachment/upload 响应）。
 *
 * <p>显式 DTO 而非直接下发 files 模块 ResourceFile 实体：后者带 relativepath/resourcekey
 * 等服务器存储路径，不下发到前端。前端拿到 id 后随评分票 VALUESJSON 保存（附件 ID 清单）。
 *
 * @author farm2-perf
 */
@Data
public class AttachmentView {
    /** 文件 ID（32 位，farm2_resource_file 主键） */
    private String id;
    /** 展示标题（默认=上传文件名） */
    private String title;
    /** 原始文件名 */
    private String filename;
    /** 扩展名（小写、无点） */
    private String exname;
    /** 文件大小（字节） */
    private Long filesize;
}
