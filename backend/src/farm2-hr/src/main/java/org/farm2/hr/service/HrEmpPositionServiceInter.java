package org.farm2.hr.service;

import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.dto.HrSeriesStructureItemDto;
import org.farm2.hr.dto.EmpAssignDto;
import org.farm2.hr.dto.EmpCorrectDto;
import org.farm2.hr.dto.EmpEndDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;

/**
 * 员工任职（只追加留痕；写操作均为事务：结束旧记录+插入新记录+单主岗校验+汇报关系推导+默认角色补齐）
 *
 * @author farm2-hr
 */
public interface HrEmpPositionServiceInter {

    /** 定岗（员工当前无有效主岗；有则报错应走调岗） */
    public HrEmpPosition assign(EmpAssignDto dto);

    /** 调岗/晋升（结束旧主岗+开新岗；员工当前无有效主岗则报错应走定岗） */
    public HrEmpPosition transfer(EmpAssignDto dto);

    /** 结束任职/离职（填 ENDDATE 不插新行，同事务结束有效汇报关系） */
    public void endEmpPosition(EmpEndDto dto);

    /** 历史纠错（旧记录 STATE='0' 作废 + 重开一条正确记录） */
    public HrEmpPosition correct(EmpCorrectDto dto);

    /** 当前有效主岗（USERKEY + ISMAIN='1' + STATE='1' + ENDDATE='NONE'），无则 null */
    public HrEmpPosition getCurrentMain(String userkey);

    /**
     * 按人批量查当前在任任职（STATE='1' + ENDDATE='NONE'；主岗兼岗全含，F2a-1）：
     * 每个入参登录名都有键，无在任任职者对应空列表（不丢键）；Dao 层 500 分批，避免逐人 N+1。
     * 供绩效开窗解析 3/4 型评价人（沿上级链逐跳匹配岗位/职务）等批量场景。
     */
    public Map<String, List<HrEmpPosition>> findCurrentPostsByUserKeys(java.util.Collection<String> userKeys);

    /** 岗位当前在岗人员 */
    public List<HrEmpPosition> getCurrentByPosition(String positionId);

    /** 岗位当前在岗人数 */
    public int getCurrentEmpNum(String positionId);

    /**
     * 超编预检（定岗/调岗保存前前端调用）：返回岗位编制、当前在岗数与是否超编。
     * headcount 为空或 ≤0 视为未维护编制，overStaff 恒 false。
     */
    public Map<String, Object> checkHeadcount(String positionId);

    /** 删除任职记录（逻辑删 STATE='9'；当前有效记录禁止删除，应先结束任职） */
    public void delEmpPosition(String id);

    /** 物理删除该用户全部任职记录（管理员清理HR数据用，绕过只追加护栏） */
    public void purgeAllByUserkey(String userkey);

    /**
     * 批量查询员工当前主岗信息（列表富化展示用，如用户管理列表"岗位"列）：
     * 入参 loginname 数组，返回行 USERKEY/POSITIONID/POSITIONNAME/SERIESNAME/LEVELNAME/DUTYNAME
     * （名称服务端解析好，无关联字段为空串；无主岗员工不出现在结果中）
     */
    public List<Map<String, Object>> getCurrentMainsInfo(List<String> userkeys);

    public HrEmpPosition getEmpPositionById(String id);

    public DataResult searchEmpPosition(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 区间内发生调岗的去重人数（HR 门户"本月人事变动"调岗格）：
     * STATE='1' + CHANGETYPE='2' + STARTDATE 闭区间 [from,to]（yyyyMMdd），一人当月多调计 1。
     */
    int countTransferUsers(String from, String to);

    /**
     * 人员结构环图数据（HR 门户）：当前有效主岗按岗位所属序列去重计人，
     * 元素 SERIESID/SERIESNAME/COUNT 均已装配；无序列主岗的员工不计入任何扇区。
     */
    List<HrSeriesStructureItemDto> listSeriesStructure();
}
