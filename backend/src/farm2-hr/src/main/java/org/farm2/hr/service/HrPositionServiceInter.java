package org.farm2.hr.service;

import org.farm2.auth.domain.Role;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.PositionSyncResultDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;

/**
 * 岗位
 *
 * @author farm2-hr
 */
public interface HrPositionServiceInter {

    public HrPosition insertPositionEntity(HrPosition entity);

    public HrPosition editPositionEntity(HrPosition entity);

    /**
     * 批量复制岗位到目标机构（整批事务，任一失败全部回滚）：逐条生成新岗位
     * （新 ID/新编码、STATE='1'、SORTCODE 追加目标机构末尾、GRADEID 照常按 LEVELID 派生），
     * 默认角色映射随岗复制，任职记录不复制
     *
     * @param ids   源岗位 ID 列表
     * @param orgid 目标机构 ID
     * @return 复制出的新岗位列表
     */
    public List<HrPosition> copyPositions(List<String> ids, String orgid);

    /** 逻辑删除（STATE='9'）+ 引用保护 + 级联逻辑删岗位默认角色映射 */
    public void delPosition(String id);

    public HrPosition getPositionById(String id);

    /**
     * 按 ID 批量查岗位（排除逻辑删，F2a-1），返回 ID→岗位 Map；
     * 缺失/已删 ID 不在 Map 中；null/空入参返空 Map。供绩效 3 型解析批量取岗位（含 DUTYID）避免 N+1。
     */
    public Map<String, HrPosition> findPositionsByIds(java.util.Collection<String> ids);

    /** 按岗位编码取启用岗位（STATE='1'）；无则 null */
    public HrPosition getByCode(String code);

    public List<HrPosition> getPositionList(DataQuery query);

    public DataResult searchPosition(DataQuery query);

    public int getPositionNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 按机构分组统计直属岗位数（排除逻辑删除 STATE='9'），机构树节点数量展示用
     *
     * @return key=机构ID，value=该机构直属岗位数
     */
    public Map<String, Integer> countPositionsGroupByOrg();

    /**
     * 保存岗位默认角色（全量替换语义：入参为角色 KEYID 列表，后端解析为 ROLEID；
     * 旧映射差量逻辑删、新映射差量插入）
     *
     * @param positionId 岗位 ID
     * @param roleKeyids 角色 KEYID 列表
     */
    public void saveDefaultRoles(String positionId, List<String> roleKeyids);

    /**
     * 批量保存岗位默认角色（整批事务，任一失败全部回滚）。
     * mode=replace：全量替换，所选岗位统一替换为同一角色集，空列表=批量清空默认角色；
     * mode=fill：增量追加，保留各岗位现有默认角色，只插入缺失项（空列表抛参数错）。
     * 角色 KEYID 只解析一次。
     *
     * @param positionIds 岗位 ID 列表
     * @param roleKeyids  角色 KEYID 列表
     * @param mode        replace=清理后添加 / fill=增量添加
     * @return 成功设置的岗位数
     */
    public int batchSaveDefaultRoles(List<String> positionIds, List<String> roleKeyids, String mode);

    /**
     * 查询岗位默认角色（回显用，返回完整 Role 含 KEYID/NAME）
     *
     * @param positionId 岗位 ID
     * @return 角色列表
     */
    public List<Role> getDefaultRoles(String positionId);

    /**
     * 批量同步岗位默认角色到在岗用户（口径与 EMPNUM 一致），整批事务，按用户聚合：
     * 同一用户在多个选中岗位任职时只处理一次，其应得角色=所属选中岗位默认角色并集（避免逐岗 replace 互相清除）。
     * mode=replace 清空用户全部角色后写入并集（副岗/手工授予的角色一并清，预览明细人工把关）；
     * mode=fill 只补缺不清多（对存量在岗用户补跑规则 12）
     *
     * @param positionIds 岗位 ID 列表
     * @param mode        replace=清理后同步 / fill=只添加增量
     * @param dryRun      true=只计算计划不执行（预览）
     * @return 同步计划/执行结果（含每用户涉及岗位、添加、清理的角色明细）
     */
    public PositionSyncResultDto syncRolesToEmps(List<String> positionIds, String mode, boolean dryRun);
}
