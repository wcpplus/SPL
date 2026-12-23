package org.farm2.service.dto.api;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 接口：按业务对象 id 顺序拉取切片 - 分页响应
 * <p>
 * 与 {@link ApiChunkItemDto} 的 List 直返不同，本结构额外携带分页元数据，
 * 用于 LLM/客户端在"通读一篇知识（含附件）"场景下按序翻页读取。
 *
 * @author cbtg自动生成
 */
@Data
public class ApiChunkListResult {
    /**
     * 切片列表，按 {@code appid ASC, fileid ASC (nulls first), partno ASC} 稳定排序；
     * 已剥离高亮 html 标签；不含任何人员信息。
     */
    private List<ApiChunkItemDto> chunks = new ArrayList<>();

    /**
     * 权限过滤 + fileId 过滤后的总切片数（不含被"字符数硬上限"截断的部分——总数按记录计）。
     * 用于客户端预判翻页规模。
     */
    private int total;

    /**
     * 下一页起始 offset；若 {@code hasMore=false} 则该值 = 当前 offset + 已返回条数（可继续用于对齐，但无更多数据）。
     */
    private int nextOffset;

    /**
     * 是否还有更多切片可翻页。
     * <p>触发 false 的场景：
     * <ul>
     *     <li>当前 offset + chunks.size() &gt;= total；</li>
     *     <li>或本次响应因命中"字符累计硬上限"提前截断（此时 hasMore=true，客户端应继续翻页）。</li>
     * </ul>
     */
    private boolean hasMore;
}
