package org.farm2.service.dto.api;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 接口：知识详情项（不含任何人员相关信息）
 *
 * @author cbtg自动生成
 */
@Data
public class ApiKnowDetailDto {
    /**
     * 知识id
     */
    private String id;

    /**
     * 知识标题
     */
    private String title;

    /**
     * 知识简述（业务上的"docdescribe"，可能为空，存的是带 html 的简述）
     */
    private String docdescribe;

    /**
     * 知识正文 HTML（含图片/附件链接的渲染版本，与 web 端 /api/wknow/view 接口一致）
     */
    private String text;

    /**
     * 知识当前版本id
     */
    private String versionId;

    /**
     * 来源
     */
    private String source;

    /**
     * 创建时间，格式 yyyyMMddHHmmss
     */
    private String ctime;

    /**
     * 最近更新时间，格式 yyyyMMddHHmmss
     */
    private String etime;

    /**
     * 发布时间，格式 yyyyMMddHHmmss
     */
    private String pubtime;

    /**
     * 检索号
     */
    private Integer sno;

    /**
     * 标签 keys（多个以英文逗号分隔）
     */
    private String tagKeys;

    /**
     * 标签名称（多个以英文逗号分隔）
     */
    private String tagTitles;

    /**
     * 分类id路径，多个分类以英文逗号分隔
     */
    private String typeIds;

    /**
     * 分类名称路径，多个分类以英文逗号分隔
     */
    private String typeTitles;

    /**
     * 当前版本附件列表（不含图片/媒体内嵌资源，仅 type=2 的"知识附件"）。
     * 列表项含附件id/标题/文件名/扩展名/大小/上传时间，
     * 调用方拿到 fileId 后，可通过 /api/v1/file/download/{fileId} 下载原文件。
     */
    private List<ApiFileInfoDto> files = new ArrayList<>();
}
