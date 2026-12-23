package org.farm2.service.dto.api;

import lombok.Data;

/**
 * 接口：附件信息（不含任何人员相关信息）
 *
 * @author cbtg自动生成
 */
@Data
public class ApiFileInfoDto {
    /**
     * 附件id（即 ResourceFile.id），可通过 /api/v1/file/download/{fileId} 下载原文件
     */
    private String fileId;

    /**
     * 附件标题（业务上展示用的名称，与上传时的原文件名基本一致）
     */
    private String title;

    /**
     * 实际存储的文件名（含扩展名）
     */
    private String filename;

    /**
     * 扩展名（不含点，如 pdf / docx / mp4），全小写
     */
    private String exname;

    /**
     * 文件字节大小
     */
    private Long filesize;

    /**
     * 上传时间，格式 yyyyMMddHHmmss
     */
    private String ctime;
}
