package org.farm2.service.dto.api;

import lombok.Data;

import java.util.List;

/**
 * 接口：按业务对象 id 顺序拉取切片（不走全文/向量检索） - 请求参数
 * <p>
 * 与 {@link ApiChunkSearchDto} 的区别：
 * <ul>
 *     <li>本 DTO 不接受 word/vectorWord，走"顺序读切片"语义，不需要问题；</li>
 *     <li>{@code appIds + model} 必传，防止误传空条件扫全表；</li>
 *     <li>{@code fileId} 可选，仅在需要精确读某个附件的切片时传；</li>
 *     <li>结果按 {@code appid ASC, fileid ASC (nulls first), partno ASC} 稳定排序。</li>
 * </ul>
 *
 * @author cbtg自动生成
 */
@Data
public class ApiChunkListByAppDto {
    /**
     * 业务对象 id 列表（必填，非空）。
     * 对应 {@code AiflowChunkInfo.appid}；例如 model=KNOW 时为知识 id 列表。
     * <p>为防止误用，服务端会截断到最多 10 个。
     */
    private List<String> appIds;

    /**
     * 业务对象类型（必填，单选）。取值参考 {@code F2EObjectT}：
     * KNOW / FQA / TAG / TYPE。
     * <p>作用：既参与查询条件，又用于选择相应的"接口用户可读集合"做权限过滤，
     * 避免不同 model 的权限维度串扰。
     */
    private String model;

    /**
     * 可选：只取某附件的切片；不传则返回该业务对象下所有切片（含主文档切片，其 fileid 通常为空）。
     */
    private String fileId;

    /**
     * 起始偏移（从 0 开始），用于翻页。默认 0；负值按 0。
     */
    private Integer offset;

    /**
     * 单次返回上限。默认 50，最大 100；<=0 按默认。
     * 服务端还会在字符累计上限之外做二次截断（详见控制器实现）。
     */
    private Integer limit;
}
