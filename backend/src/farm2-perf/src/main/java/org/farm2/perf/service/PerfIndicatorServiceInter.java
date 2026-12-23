package org.farm2.perf.service;

import org.farm2.perf.dto.PerfIndicatorDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 指标库
 *
 * @author farm2-perf
 */
public interface PerfIndicatorServiceInter {

    /** 批量分类模式：追加归属（只增不减，原有分类保留） */
    String BATCH_MODE_APPEND = "APPEND";
    /** 批量分类模式：替换归属（整体重写，空分类集合=清空全部归属） */
    String BATCH_MODE_REPLACE = "REPLACE";

    /** 条件查询（分页，DataResult 大写列 Map 行；列表已裁剪 text 大字段） */
    DataResult searchPerfIndicator(DataQuery query);

    /** 新建指标（含分类归属 rel 删旧插新——新建即插入，同事务） */
    String insertPerfIndicator(PerfIndicatorDto dto);

    /** 修改指标（INDKEY 锁定；白名单更新；rel 同事务整体重写） */
    void editPerfIndicator(String id, PerfIndicatorDto dto);

    /** 删除指标（物理删；级联物理删 rel 与指标值 perf_ivalue；挂接引用检查 P2） */
    void delPerfIndicator(String id);

    /** 解绑目标（R15/F6a.2：TARGETID 置 NONE，指标本身不删除，只更新这一列语义） */
    void unbindTarget(String id);

    /** 详情（实体字段 + typeIds + values 指标值数组） */
    PerfIndicatorDto getDetail(String id);

    /**
     * 下一个自动 INDKEY（F4，P2-20：i### 库级 max+1，替代 ind_+随机码；前端新建指标时调用填默认值，
     * 仍可手改）。注意口径：物理删除下仅非最大号删除保证不复用（与 g/u 短码对齐，详设 §3.1 注记）。
     */
    String nextAutoIndkey();

    /**
     * 批量设置分类归属（单事务整体成败）：
     * APPEND=在各指标现有归属上补缺（已挂的分类不重插，无新增则该指标不写库）；
     * REPLACE=各指标归属整体重写为 typeIds（空集合=清空全部归属）。
     * 指标/分类存在性前置校验，任一无效整体回滚。
     */
    void batchUpdateTypes(List<String> ids, List<String> typeIds, String mode);

    /**
     * 批量统计指标的引用方案数（perf_gitem 有效挂接按 PROJECTID 去重）。
     * 键=指标 ID，值=方案数；无引用的指标不出现，调用端按缺省 0 回填。空集合返回空 Map。
     */
    java.util.Map<String, Integer> countRefProjects(java.util.Collection<String> indIds);

    /**
     * 指标的引用方案清单（弹窗用）：仅有效挂接（gitem STATE='1'）且方案有效，
     * 按方案创建时间倒序，每方案带挂接涉及的评价组明细；无引用返回空表。
     */
    List<org.farm2.perf.dto.PerfIndicatorRefDto> listRefProjects(String indid);
}
