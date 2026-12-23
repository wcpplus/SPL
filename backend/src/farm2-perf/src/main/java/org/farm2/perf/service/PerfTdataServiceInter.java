package org.farm2.perf.service;

import org.farm2.perf.domain.PerfTdata;

import java.util.List;
import java.util.Map;

/**
 * 测试数据套维护（P3-F6a，详设 §2.3/R15）：套 CRUD/启用切换/人档案/参数值/组级 DATAJSON。
 * 管理入口长在组编辑绿卡内，不设独立后台页；全部门控 perfProject.edit（Controller 层）。
 *
 * @author farm2-perf
 */
public interface PerfTdataServiceInter {

    /** 项目内全部套（套排序） */
    List<PerfTdata> listByProject(String projectId);

    /** 新建套（落项目末位；不自动启用） */
    PerfTdata createSet(String projectId, String setName);

    /** 改套名 */
    void renameSet(String id, String setName);

    /** 删套（级联组级行；删的是启用套则项目回到"未启用任何套"） */
    void deleteSet(String id);

    /** 切换启用套（项目级全局语义：先全置 0 再置 1，事务内） */
    void switchActive(String id);

    /** 套级人档案（无档案返回 {"persons":[]}；返回解析后对象） */
    Object getPersons(String id);

    /** 保存套级人档案（形状校验；删除的被评人级联清其全部票与引用分；
     *  renameFrom 非空=单人改名场景，其票与引用分键跟随迁移到新名） */
    void savePersons(String id, String personsJson, String renameFrom);

    /** 套级参数值 {paramKey:分}（返回解析后对象，无=null） */
    Object getParams(String id);

    /** 保存套级参数值（{key:数值} 校验） */
    void saveParams(String id, String paramValsJson);

    /** 组级 DATAJSON（无行返回目标组类型的空形状） */
    Object getGroupData(String tdataId, String groupId);

    /**
     * 保存组级 DATAJSON（按目标组类型校验形状；评价组按 objkey×unitId×raterKey 查重；
     * 票/引用分中出现的未建档被评人自动入档案（默认属性）；聚合组拒绝）。
     */
    void saveGroupData(String tdataId, String groupId, String dataJson);

    /** 摘要（绿卡常显）：套×组是否有数据行/被评人数（coverage 用，轻量） */
    Map<String, Object> summary(String tdataId);
}
