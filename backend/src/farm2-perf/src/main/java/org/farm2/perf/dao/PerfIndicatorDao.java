package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfItypeRel;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 指标库
 *
 * @author farm2-perf
 */
@Repository
public class PerfIndicatorDao extends SuperDao {
    @Autowired
    private PerfIndicatorMapper perfIndicatorMapper;
    @Autowired
    private PerfItypeRelMapper perfItypeRelMapper;
    private static String TABLE_NAME = "PERF_INDICATOR";
    private static String PRIMARY_KEY = "ID";
    private static String REL_TABLE_NAME = "PERF_ITYPE_REL";

    public PerfIndicator findById(String id) {
        return perfIndicatorMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfIndicator entity) {
        insert(perfIndicatorMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfIndicator entity) {
        update(perfIndicatorMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfIndicatorMapper.deleteById(TABLE_NAME, id);
    }

    public PerfIndicator findByIndkey(String indkey) {
        return perfIndicatorMapper.findByIndkey(indkey);
    }

    /** 批量按 ID 取指标（/design 合并 gitems 防 N+1；空集返回空表） */
    public List<PerfIndicator> findByIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return perfIndicatorMapper.findByIds(ids);
    }

    /** 库级 i### 自动命名的当前最大号（无则 null） */
    public Long findMaxAutoIndkeyNum() {
        return perfIndicatorMapper.findMaxAutoIndkeyNum();
    }

    /** 目标 ID→直属绑定指标数（目标树表格/目标地图 INDICATORCOUNT 徽标；一次 GROUP BY） */
    public java.util.Map<String, Integer> countIndicatorsByTarget() {
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        for (java.util.Map<String, Object> row : perfIndicatorMapper.countGroupByTarget()) {
            Object targetId = row.get("TARGETID");
            Object cnt = row.get("CNT");
            if (targetId != null && cnt instanceof Number) {
                counts.put(targetId.toString(), ((Number) cnt).intValue());
            }
        }
        return counts;
    }

    /**
     * 列表查询：裁剪 CONTENT 富文本大字段（列表不展示，避免大结果集拖行）；
     * 详情走 findById（SELECT *）取全。
     */
    public DataResult queryData(DataQuery query) {
        return queryData(perfIndicatorMapper, query,
                generateSelectFields(PerfIndicator.class, "A")
                        .ignore("CONTENT").getTitles(),
                addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfIndicatorMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /*------------ perf_itype_rel 归属（随指标保存删旧插新） ------------*/

    /** 指标的归属分类 ID（CTIME 升序） */
    public List<String> findRelTypeids(String indid) {
        return perfItypeRelMapper.findTypeidsByIndid(indid);
    }

    public void insertRel(PerfItypeRel rel) {
        insert(perfItypeRelMapper, rel, REL_TABLE_NAME, PRIMARY_KEY);
    }

    public int deleteRel(String indid) {
        return perfItypeRelMapper.deleteByIndid(indid);
    }

    /*------------ 清空类专用语句（通用 update 跳过 null） ------------*/

    public void clearScoreFormula(String id) {
        perfIndicatorMapper.clearScoreFormula(id);
    }

    public void clearTags(String id) {
        perfIndicatorMapper.clearTags(id);
    }

    public void clearContent(String id) {
        perfIndicatorMapper.clearContent(id);
    }

    public void clearNote(String id) {
        perfIndicatorMapper.clearNote(id);
    }

    /** 解绑目标（专用单条 UPDATE，只改 TARGETID 一列） */
    public int unbindTarget(String id, String etime, String euserkey) {
        return perfIndicatorMapper.unbindTarget(id, etime, euserkey);
    }
}
