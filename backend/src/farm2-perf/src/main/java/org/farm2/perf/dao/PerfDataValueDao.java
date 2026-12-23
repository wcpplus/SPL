package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfDataValue;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 数据池值（P4-F1 骨架；F6-1 补作废）
 *
 * @author farm2-perf
 */
@Repository
public class PerfDataValueDao extends SuperDao {
    @Autowired
    private PerfDataValueMapper perfDataValueMapper;
    private static String TABLE_NAME = "PERF_DATA_VALUE";
    private static String PRIMARY_KEY = "ID";

    public PerfDataValue findById(String id) {
        return perfDataValueMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfDataValue entity) {
        insert(perfDataValueMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfDataValue entity) {
        update(perfDataValueMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfDataValueMapper.deleteById(TABLE_NAME, id);
    }

    /** 批量作废（STATE 1→9，带 STATE='1' 幂等谓词），返回实际受影响行数 */
    public int cancelByIds(List<String> ids, String etime, String euserKey) {
        return perfDataValueMapper.cancelByIds(ids, etime, euserKey);
    }

    /** F6-4 取数：注册行×主体×周期区间有效池行（确定性排序），空参安全 */
    public List<PerfDataValue> listForExtract(String registerId, String subjectKey,
                                              String beginDate, String endDate) {
        if (registerId == null || registerId.isBlank() || subjectKey == null || subjectKey.isBlank()) {
            return List.of();
        }
        return perfDataValueMapper.listForExtract(registerId, subjectKey, beginDate, endDate);
    }

    /** 注册行有效数据量批量统计（REGISTERID/CNT 大写列 Map；无数据的行不返回，调用方按 0 兜底） */
    public List<java.util.Map<String, Object>> countValidByRegisterIds(List<String> registerIds) {
        if (registerIds == null || registerIds.isEmpty()) {
            return List.of();
        }
        return perfDataValueMapper.countValidByRegisterIds(registerIds);
    }

    /** 按注册行物理删除全部池行（回收站彻底删除级联），返回删除行数 */
    public int deleteByRegisterIds(List<String> registerIds) {
        if (registerIds == null || registerIds.isEmpty()) {
            return 0;
        }
        return perfDataValueMapper.deleteByRegisterIds(registerIds);
    }

    /** F6-5 保留期清理：有池行的注册行 ID 去重清单（含软删注册行） */
    public List<String> listDistinctRegisterIds() {
        return perfDataValueMapper.listDistinctRegisterIds();
    }

    /** F6-5 看板定格来源失效检测：按 ID 批量回查池行状态（ID/STATE 大写列），空参安全短路 */
    public List<java.util.Map<String, Object>> mapStatesByIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return perfDataValueMapper.mapStatesByIds(ids);
    }

    /** F6-5 保留期清理：按 RECEIVETIME 截止点批量物理删，STATE 无关节，返删除行数 */
    public int deleteExpiredByRegister(String registerId, String cutoff, int batchSize) {
        return perfDataValueMapper.deleteExpiredByRegister(registerId, cutoff, batchSize);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfDataValueMapper, query,
                generateSelectFields(PerfDataValue.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfDataValueMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
