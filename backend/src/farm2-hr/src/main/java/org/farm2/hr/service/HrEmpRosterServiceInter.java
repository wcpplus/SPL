package org.farm2.hr.service;

import org.farm2.hr.dto.RosterProfileFieldsDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.Collection;
import java.util.List;

/**
 * HR 员工管理查询：用户/机构/分页复用 farm2-auth 的用户查询（共源不 fork），
 * HR 维度（任职状态/岗位/序列/职级/入职日期）与档案动态条件（PF_ 前缀）在本服务翻译成 LOGINNAME 集合后收敛。
 *
 * @author SPL
 */
public interface HrEmpRosterServiceInter {

    /**
     * 员工管理条件分页查询（规则白名单、维度翻译、强制排除删除/接口账号、当前页 HR 富化均在实现内完成）。
     *
     * @param query         查询（rules 已按白名单校验，PF_ 动态条件已在实现内取走翻译）
     * @param profileFields 动态档案列 fieldkey 清单（null/空=不带动态列；非法字段忽略）
     */
    DataResult searchRoster(DataQuery query, List<String> profileFields);

    /**
     * 门户专用：在 {@link #searchRoster} 基础上额外用一组服务端内部算出的登录名集合做交集
     * （如"本月离职"预置=本月离职事件人）。该集合不接受 HTTP 入参，仅由服务端装配传入。
     * 语义：null=不收敛；非 null（含空集合）=交集收敛——空集合时结果为零行
     * （与"本月零事件=弹窗零行/徽章零"一致）。
     */
    DataResult searchRoster(DataQuery query, List<String> profileFields, Collection<String> limitUserkeys);

    /**
     * 当前发布档案模板的可成列/可筛选标量字段元数据（含字典项/选项清单，供前端动态列与高级筛选渲染）。
     */
    RosterProfileFieldsDto getProfileFields();

    /**
     * 档案内禀选项维度分布（性别 18/学历 19）：按模板中该类型首个字段聚合在职人数，
     * 选项按定义顺序输出（含 0 计数项），最后追加"未填"桶（在职集合中未采集该字段的人数）。
     * 模板未配置该类型字段时返回 null（调用方隐藏图表，不报空表）。
     *
     * @param fieldtype     内禀选项类型（FormFieldType.GENDER/EDUCATION/NATIVE_PLACE）
     * @param activeUserkeys 统计范围（在职登录名集合；null=全量有值用户，空集合=零人各选项计 0）
     */
    java.util.List<org.farm2.hr.dto.HrProfileDistItemDto> distByBuiltinField(
            String fieldtype, Collection<String> activeUserkeys);
}
