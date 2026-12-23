package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/**
 * 数据注册（P4-F1 骨架；F6-1 补治理面查询）
 *
 * @author farm2-perf
 */
@Repository
public class PerfDataRegisterDao extends SuperDao {
    @Autowired
    private PerfDataRegisterMapper perfDataRegisterMapper;
    private static String TABLE_NAME = "PERF_DATA_REGISTER";
    private static String PRIMARY_KEY = "ID";

    public PerfDataRegister findById(String id) {
        return perfDataRegisterMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfDataRegister entity) {
        insert(perfDataRegisterMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfDataRegister entity) {
        update(perfDataRegisterMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 治理面窄更新（白名单全字段 SET，null 可清空；通用 update 跳过 null 不适用） */
    public int updateEditable(PerfDataRegister entity) {
        return perfDataRegisterMapper.updateEditable(entity);
    }

    public void deleteById(String id) {
        perfDataRegisterMapper.deleteById(TABLE_NAME, id);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfDataRegisterMapper, query,
                generateSelectFields(PerfDataRegister.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfDataRegisterMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /** 坐标定位（排除 9 软删）：uk 友好报错/接收服务坐标闸复用 */
    public List<PerfDataRegister> listByCoordinate(String subjectType, String indid, String valuekey) {
        return perfDataRegisterMapper.listByCoordinate(subjectType, indid, valuekey);
    }

    /** 坐标全状态定位（含 9 软删）：保存期 uk 物理冲突预检 */
    public List<PerfDataRegister> listByCoordinateAllStates(String subjectType, String indid, String valuekey) {
        return perfDataRegisterMapper.listByCoordinateAllStates(subjectType, indid, valuekey);
    }

    /** 僵尸对账原始行（REGISTERID/REASON 大写列 Map） */
    public List<Map<String, Object>> findZombieFlags() {
        return perfDataRegisterMapper.findZombieFlags();
    }

    /** 全表有效行（1/0 态）按位次升序，FarmSortUtils 兄弟集 */
    public List<PerfDataRegister> findAllActive() {
        return perfDataRegisterMapper.findAllActive();
    }

    /** F6-4 按指标值坐标查全部启用注册行（不限主体类型），无命中返空列表 */
    public List<PerfDataRegister> listEnabledByIndAndValue(String indId, String valueKey) {
        if (indId == null || indId.isBlank() || valueKey == null || valueKey.isBlank()) {
            return List.of();
        }
        return perfDataRegisterMapper.listEnabledByIndAndValue(indId, valueKey);
    }

    /** F6-2 按注册 key 定位启用行（STATE=1），无命中返 null */
    public PerfDataRegister findEnabledByRegKey(String regKey) {
        return perfDataRegisterMapper.findEnabledByRegKey(regKey);
    }

    /** F6-2 停用区分：同 regKey 非删除态（1/0）注册行，无命中返 null */
    public PerfDataRegister findActiveByRegKey(String regKey) {
        return perfDataRegisterMapper.findActiveByRegKey(regKey);
    }

    /** F6-3 事件通用绑定：按事件身份查全部启用注册行，无命中返空列表 */
    public List<PerfDataRegister> findEnabledByEventKey(String eventKey) {
        if (eventKey == null || eventKey.isBlank()) {
            return List.of();
        }
        return perfDataRegisterMapper.findEnabledByEventKey(eventKey);
    }

    /** F6-2 Excel 导入：按 ID 集合取启用注册行，空集合短路返空列表 */
    public List<PerfDataRegister> findEnabledByIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return perfDataRegisterMapper.findEnabledByIds(ids);
    }
}
