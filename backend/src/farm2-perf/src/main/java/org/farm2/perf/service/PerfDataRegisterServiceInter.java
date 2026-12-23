package org.farm2.perf.service;

import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.dto.data.PerfDataRegisterSaveDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 数据注册治理服务（F6-1，菜单 027）。
 *
 * <p>注册行 CRUD/僵尸对账/池行作废/批次日志；三入口（HTTP/Excel/事件）的接收逻辑在 F6-2/F6-3 接入。
 *
 * @author farm2-perf
 */
public interface PerfDataRegisterServiceInter {

    /** 分页查询注册行（大写列 DataResult，附 ZOMBIE/ZOMBIEFLAGS 僵尸红标列） */
    DataResult search(DataQuery query);

    /** 详情（含 9 删除态由调用方按需拦截；本方法只透传实体） */
    PerfDataRegister getById(String id);

    /** 单条注册行的僵尸原因列表（空列表=健康） */
    List<String> zombieReasons(String registerId);

    /** 新建注册行，返回新 ID */
    String create(PerfDataRegisterSaveDto dto);

    /** 修改注册行（坐标段不可变；快照四列在指标值仍存在时刷新） */
    void update(String id, PerfDataRegisterSaveDto dto);

    /** 批量软删（STATE→9），逐条审计，结束后全表位次收编 */
    void delete(List<String> ids);

    /**
     * 回收站物理删除：仅接受 STATE=9 的注册行，级联物理删除其名下全部池行后删除注册行本身。
     * 软删审计（REGDATA_DELETE）已留痕，物理删作为存储回收不再写审计；任一活跃行混入即整批拒绝。
     */
    void purge(List<String> ids);

    /** 池行分页查询（只认 STATE=1 的谓词由前端查询规则/调用方约束） */
    DataResult searchValues(DataQuery query);

    /** 池行批量作废（STATE 1→9，逐条 REGDATA_VALUE_CANCEL 审计，reason 落审计 REASON） */
    void cancelValues(List<String> ids, String reason);

    /** 推送批次日志分页 */
    DataResult searchBatchLog(DataQuery query);
}
