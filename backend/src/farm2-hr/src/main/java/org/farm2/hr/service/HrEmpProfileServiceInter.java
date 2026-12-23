package org.farm2.hr.service;

import org.farm2.flow.node.FlowDynamicArg;
import org.farm2.hr.dto.profile.ProfileMergeResultDto;
import org.farm2.hr.dto.profile.ProfileValueSaveDto;
import org.farm2.hr.dto.profile.ProfileViewDto;

import java.util.List;
import java.util.Map;

/**
 * 员工档案读取与维护
 *
 * @author SPL
 */
public interface HrEmpProfileServiceInter {

    /** 取员工档案（按当前发布模板组装；无模板/无档案不报错） */
    ProfileViewDto getProfile(String userkey);

    /**
     * 档案完成度（v0.18.0 门户自助数据源）：必填口径 percent + 全字段口径 percentAll，
     * 项口径含明细组与 FILE=7 附件字段（与 mergeProfileFields 返回同源）；
     * 无发布模板返回 null（前端显"—"）。
     */
    ProfileMergeResultDto getCompletion(String userkey);

    /** 整表保存：服务端按模板校验，旧值置 9 + 批量插新值，附件注册对账 */
    void saveProfile(ProfileValueSaveDto dto);

    /**
     * 字段级合并写入（流程业务动作用）：只重写涉及字段，其余字段不动；
     * 附件注册随旧值行移动（先注销旧值行归属、再按新值行注册），幂等可重入。
     *
     * @param userkey 员工登录名
     * @param args    引擎解析后的动态字段参数（空列表=不写入，仅返回完成度）
     * @param sourceNote 来源说明（审计事件内容，如流程实例 ID）
     */
    ProfileMergeResultDto mergeProfileFields(String userkey, List<FlowDynamicArg> args,
                                             String sourceNote);

    /**
     * 导入预检：按当前发布模板对"标量字段值集合"跑与保存同一套校验
     * （必填/长度/正则/数字/日期/字典项/选项/机构），明细组不出现在 map 中。
     * 非法项抛 RuntimeException（消息带列名），供导入器转为逐行错误回执。
     */
    void validateImportValues(Map<String, Object> values);

    /**
     * 员工当前档案值底图（saveImportProfile 合并用；预检更新行时也据此校验必填）：
     * 标量按 SEQ 收单值/List，明细组解析为行数组。
     */
    Map<String, Object> loadExistingProfileValues(String userkey);

    /**
     * 导入写档案：newUser=true 时按导入值整表保存（新人无旧值）；
     * newUser=false 时以现值（全部标量 + 明细组 JSON）为底，导入 map 中的标量列覆盖、
     * 未导入列与明细组原样保留（空白=清空该列），再走同一套校验与落库。
     */
    void saveImportProfile(String userkey, Map<String, Object> values, boolean newUser);
}
