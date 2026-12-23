package org.farm2.service.dto.api;

import lombok.Data;
import org.farm2.search.api.dto.SearchLimitDto;

import java.util.List;

/**
 * 接口：全文检索知识列表 - 请求参数
 *
 * @author cbtg自动生成
 */
@Data
public class ApiKnowSearchDto {
    /**
     * 检索关键字，可为空（为空时按权限范围+高级条件返回最新结果）
     * 支持空格分隔多关键词；支持 TAG-xxx / TYPE-xxx 前缀做标签/分类检索
     */
    private String word;

    /**
     * 当前页，从 1 开始；不传或 <=0 时按 1 处理
     */
    private int page;

    /**
     * 每页数量，<5 时按 10 处理（与 WebSearchService 行为一致）
     */
    private int pagesize;

    /**
     * 高级检索条件，支持的 model：
     * <ul>
     *     <li>DATE  : val=[startDate, endDate]，格式 yyyyMMdd 或 yyyyMMddHHmmss</li>
     *     <li>TAGS  : val=[tagKey1, tagKey2 ...]，按标签key精确过滤</li>
     *     <li>TYPES : val=[typeId1, typeId2 ...]，按分类id精确过滤</li>
     *     <li>WORD  : val=[word]，对标题和正文做精确匹配</li>
     *     <li>ACCURATE : val=["2"]，关键词不分词精确匹配</li>
     * </ul>
     */
    private List<SearchLimitDto> limits;

    /**
     * 是否同时检索附件文本，默认 false（仅检索知识）。
     * <p>
     * 为 true 时返回的列表项 {@code model} 字段会包含 KNOW_DOC（知识）和 FILE（附件）两类，
     * 附件项的 {@code fileId} 不为空，可通过现有附件下载接口取原文件。
     */
    private boolean includeFiles;
}
