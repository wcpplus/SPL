package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfTtag;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 目标标签
 *
 * @author farm2-perf
 */
@Repository
public class PerfTtagDao extends SuperDao {
    @Autowired
    private PerfTtagMapper perfTtagMapper;
    private static String TABLE_NAME = "PERF_TTAG";
    private static String PRIMARY_KEY = "ID";

    public PerfTtag findById(String id) {
        return perfTtagMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfTtag entity) {
        insert(perfTtagMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfTtag entity) {
        update(perfTtagMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfTtagMapper.deleteById(TABLE_NAME, id);
    }

    /** 清空颜色列（通用 update 跳过 null 字段，清除需专用语句） */
    public void clearColor(String id) {
        perfTtagMapper.clearColor(TABLE_NAME, id);
    }

    /** 清空备注列（同上） */
    public void clearNote(String id) {
        perfTtagMapper.clearNote(TABLE_NAME, id);
    }

    /** 按标签key查（唯一） */
    public PerfTtag findByTagkey(String tagkey) {
        List<PerfTtag> rows = queryData(DataQuery.getInstance()
                        .addRule(new DBRule("TAGKEY", tagkey, "="))
                        .setCount(false))
                .getData(PerfTtag.class);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 全表按排序号升序（位次制作用域=全表；setPageSizeAll 全量——默认 pageSize=10 会截断） */
    public List<PerfTtag> findAll() {
        return queryData(DataQuery.getInstance()
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(PerfTtag.class);
    }

    /** 标签被目标引用的数量（删除保护用） */
    public int countTargetRefs(String tagkey) {
        return perfTtagMapper.countTargetRefs(tagkey);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfTtagMapper, query,
                generateSelectFields(PerfTtag.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfTtagMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
