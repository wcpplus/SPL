package org.farm2.service.dto.api;

import lombok.Data;

/**
 * 接口：知识检索结果列表项
 * <p>
 * 仅返回知识本身的元数据，不包含任何人员信息（作者编号/姓名等）。
 *
 * @author cbtg自动生成
 */
@Data
public class ApiKnowItemDto {
    /**
     * 索引对象类型：KNOW_DOC=知识，FILE=附件文本（仅当请求开启 includeFiles 时可能返回 FILE）
     */
    private String model;

    /**
     * 索引项id：知识时等于知识id；附件时等于附件id（与 fileId 相同）
     */
    private String id;

    /**
     * 知识id（无论 model 是 KNOW_DOC 还是 FILE 都指向归属知识）
     */
    private String knowId;

    /**
     * 附件id（仅 model=FILE 时有值）
     */
    private String fileId;

    /**
     * 标题：知识时为知识标题；附件时为附件文件标题
     */
    private String title;

    /**
     * 摘要（去掉html标签的纯文本，最多 128 字符）
     */
    private String summary;

    /**
     * 标签名称（多个标签以英文逗号分隔）
     */
    private String tagTitles;

    /**
     * 知识分类id路径，多个分类以英文逗号分隔
     */
    private String typeIds;

    /**
     * 知识分类名称路径，多个分类以英文逗号分隔
     */
    private String typeTitles;

    /**
     * 最近更新时间，格式 yyyyMMddHHmmss
     */
    private String etime;
}
