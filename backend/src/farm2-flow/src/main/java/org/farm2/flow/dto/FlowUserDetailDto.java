package org.farm2.flow.dto;

import lombok.Data;

/**
 * 用户只读详情视图（人工表单「用户详情」字段聚合数据）。
 *
 * <p>由 farm2-hr 经 face 组装：基础信息 + 当前任职 + 员工档案；
 * 不含任职/生命周期/汇报关系等完整履历。{@code profile} 以通用结构承载
 * （序列化为 {@code {groups:[...]}}），使 farm2-flow 对 farm2-hr 保持零编译依赖。
 *
 * @author SPL
 */
@Data
public class FlowUserDetailDto {

    /** 登录名（即用户 KEY） */
    private String loginname;
    /** 姓名 */
    private String name;
    /** 状态：1 正常 / 0 停用等 */
    private String state;
    /** 用户类型 */
    private String type;
    /** 所属机构名称（取不到为空） */
    private String orgname;
    /** 头像文件 ID */
    private String photoid;
    /** 最近登录时间 */
    private String logintime;
    /** 创建时间 */
    private String ctime;
    /** 备注 */
    private String note;
    /** 当前主岗富化信息（无主岗为 null） */
    private CurrentMain currentMain;
    /** 员工档案视图（{groups:[...]}；未建立档案为 null） */
    private Object profile;

    /** 当前任职（岗位/序列/职级/职务名称） */
    @Data
    public static class CurrentMain {
        private String positionId;
        private String positionName;
        private String seriesName;
        private String levelName;
        private String dutyName;
    }
}
