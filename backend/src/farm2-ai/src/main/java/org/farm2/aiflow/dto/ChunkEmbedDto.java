package org.farm2.aiflow.dto;

import lombok.Data;
import org.farm2.tools.db.DataQueryDto;

import java.util.List;

/**
 * 切片批量嵌入向量请求。
 * <p>两种入口：
 * <ul>
 *     <li>选中嵌入：传 {@link #ids}（勾选行的切片 ID）；</li>
 *     <li>全部嵌入：传 {@link #query}（当前列表的查询条件），服务端按条件跨分页取全部命中切片。</li>
 * </ul>
 * {@link #llmClientId} 为弹窗中用户选定的向量模型客户端 ID（EMB 类型），必填。
 *
 * @author cbtg
 */
@Data
public class ChunkEmbedDto {
    /** 向量模型客户端 ID（LlmClient，funckey=EMB）。 */
    private String llmClientId;

    /** "选中嵌入"时的切片 ID 列表。 */
    private List<String> ids;

    /** "全部嵌入"时的当前列表查询条件（含 rules/sorts），服务端据此取全部命中切片。 */
    private DataQueryDto query;
}
