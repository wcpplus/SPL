package org.farm2.aiflow.service;

import org.farm2.aiflow.app.model.SkcChunkIndexDoc;
import org.farm2.aiflow.app.search.model.RagQuery;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.process.FarmProcessKey;

import java.util.List;

public interface FarmChunkIndexInter {
    /**
     * 添加切片索引（添加和更新）
     *
     * @param appId
     * @param fileId
     */
    public void addIndex(String appId, String fileId);

    /**
     * 添加切片索引（添加和更新）
     *
     * @param appId
     */
    public void addIndex(String appId);

    /**
     * 按切片 ID 列表重建（写入/覆盖）RAG 索引。
     * <p>用于"嵌入向量"功能：在更新切片的 EMBEDDING 后，把最新的向量与文本写回 RAG 索引。
     * 实现内部按 id 读取切片（含向量/正文），实时查询知识/问答/分类/标签信息组装索引文档，
     * 先删后写保证幂等。
     *
     * @param ids 切片 ID 列表
     */
    void addIndexByIds(List<String> ids);

    void deleteIndex(List<String> ids);

    /**
     * 删除单个的业务切片
     *
     * @param appId
     */
    public void deleteAppIndex(String appId);
    public void deleteAppIndex(String appId,String fileId);
    /**
     * 删除一组附件切片
     *
     * @param fileids
     */
    public void deleteFileIndex(List<String> fileids);

    /**
     * 删除业务切片和所有业务附件切片
     *
     * @param appId
     */
    public void deleteAppAndFileIndex(String appId);

    /**
     * 重建全部索引
     *
     * @param reRagIndex
     */
    public void reIndexAll(FarmProcessKey reRagIndex);

    /**
     * 全文检索
     *
     * @return
     */
    public List<SkcChunkIndexDoc> search(RagQuery ragQuery);

    /**
     * 按业务对象 id 顺序拉取切片（不走 Lucene 全文/向量检索），复用现有基于接口用户可读集合的权限过滤链路。
     * <p>
     * 用途：当需要"通读某篇知识（含附件）的全部切片"时使用；与 {@link #search(RagQuery)} 互补：
     * <ul>
     *     <li>{@code search} 要求必传 word/vectorWord，语义是"按问题找相关切片"；</li>
     *     <li>{@code listByAppIds} 要求必传 appIds + model，语义是"按顺序读切片"（不参与打分）。</li>
     * </ul>
     * 排序：{@code appid ASC, fileid ASC (nulls first), partno ASC}，保证同一附件切片相邻且按段落顺序。
     * 权限：调用前需先把当前接口用户放入 SecurityContext，实现内部会取 {@code myKnowIds / myfqaTypes / myTypeids /
     * courseCatgoryIds / userRoomids} 做二次内存过滤（DB 侧仅按 appid/model 收窄）。
     *
     * @param appIds 业务对象 id 列表，非空，服务端会按需截断
     * @param model  {@link F2EObjectT#name()}：KNOW / TAG / TYPE；非空
     * @param fileId 可选，只取某附件的切片；null 表示不限
     * @param offset 起始偏移（&lt;0 按 0）
     * @param limit  单次上限（&lt;=0 按调用方约定的默认值，具体值由控制器层控制）
     * @return 分页切片数据；权限外的记录已剔除
     */
    ListByAppResult listByAppIds(List<String> appIds, String model, String fileId, int offset, int limit);

    /**
     * {@link #listByAppIds} 的返回结构。
     * <p>放在接口内以避免污染 domain / dto 分层；对外映射发生在控制器层。
     */
    class ListByAppResult {
        private final List<SkcChunkIndexDoc> chunks;
        private final int total;
        private final boolean hasMore;

        public ListByAppResult(List<SkcChunkIndexDoc> chunks, int total, boolean hasMore) {
            this.chunks = chunks;
            this.total = total;
            this.hasMore = hasMore;
        }

        public List<SkcChunkIndexDoc> getChunks() {
            return chunks;
        }

        public int getTotal() {
            return total;
        }

        public boolean isHasMore() {
            return hasMore;
        }
    }

    /** 按类型删除所有索引
     * @param f2EObjectT
     */
    public  void deleteAllIndex(F2EObjectT f2EObjectT);
}
