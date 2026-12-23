package org.farm2.service.dto.api;

import lombok.Data;

import java.util.List;

/**
 * 接口：向量切片(chunk)检索 - 请求参数
 *
 * @author cbtg自动生成
 */
@Data
public class ApiChunkSearchDto {
    /**
     * 全文检索关键字（分词命中切片正文/标题/标签/分类）。
     * 与 vectorWord 至少传一个；都为空时直接返回空列表。
     */
    private String word;

    /**
     * 向量检索关键字。仅在 {@link #embeddingClientId} 不为空时生效，
     * 此时走混合检索（向量召回 + 全文重排）。为空时若 {@code word} 非空，沿用 {@code word} 做向量。
     */
    private String vectorWord;

    /**
     * 向量模型客户端id（{@code LlmClient.id}）。
     * <ul>
     *     <li>不传/空字符串 → 服务端自动匹配一个可用的 EMB 模型客户端走混合检索；
     *         系统若未配置任何可用 EMB 客户端，自动降级为全文检索</li>
     *     <li>非空 → 强制使用指定客户端走混合检索（向量召回 + 全文重排）</li>
     * </ul>
     */
    private String embeddingClientId;

    /**
     * 检索类型，对应索引文档的 model 字段；可多选。
     * 取值参考 {@code F2EObjectT}：KNOW / FQA / TAG / TYPE。
     * 为空时不限定类型。
     */
    private List<String> models;

    /**
     * 仅检索这些业务对象id下的切片（如 KNOW.id / FQA.id 列表），可空。
     */
    private List<String> appIds;

    /**
     * 仅检索带这些分类id的切片，可空。
     */
    private List<String> typeIds;

    /**
     * 仅检索带这些标签key的切片，可空。
     */
    private List<String> tagKeys;

    /**
     * 召回上限，默认 20，最大 100。
     */
    private int limit;
}
