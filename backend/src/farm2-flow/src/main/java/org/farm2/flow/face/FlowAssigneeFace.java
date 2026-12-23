package org.farm2.flow.face;

/**
 * 工作流运行时的 HR 能力 SPI（M4.2）。
 *
 * <p>接口定义在 farm2-flow、实现在 farm2-hr（依赖倒置），使 farm2-flow
 * 对 farm2-hr 保持编译期零依赖；实现类由 Spring 扫描注入，HR 模块缺席时
 * 使用方须自行处理无实现场景。
 *
 * @author SPL
 */
public interface FlowAssigneeFace {

    /**
     * 直属上级 userkey（MANAGER 规则）。
     *
     * @param userkey 锚点用户（本批=流程发起人）
     * @return 当前有效汇报线的上级 userkey；无有效汇报线（含落空 NONE）返回 null
     */
    String getDirectManager(String userkey);

    /**
     * 上级机构某职务的在任者（DUTY_UPORG 规则）：
     * 从锚点用户当前主岗所属机构起，沿机构树向父级递归，
     * 返回首个在该机构内任指定职务（dutyid）的员工。
     *
     * @param anchorUserKey 锚点用户（本批=流程发起人）
     * @param dutyid        hr_duty.ID
     * @return 职务在任者 userkey；锚点用户无主岗或递归到顶仍无任职者返回 null
     */
    String getDutyUporg(String anchorUserKey, String dutyid);

    /**
     * 直属上级（岗位基准）：岗位当前在任者（主岗）的直属上级。
     *
     * @param positionCode 基准岗位编码
     * @return 在任者的直属上级 userkey；岗位不存在/当前无人在任/在任者无上级返回 null
     */
    String getManagerByPosition(String positionCode);

    /**
     * 上级机构某职务在任者（岗位基准）：从基准岗位所属机构起沿父链递归，
     * 返回首个担任目标职务的在任者。
     *
     * @param positionCode 基准岗位编码
     * @param dutyid       hr_duty.ID
     * @return 职务在任者 userkey；岗位不存在或递归到顶无任职者返回 null
     */
    String getDutyUporgByPosition(String positionCode, String dutyid);

    /**
     * 多个岗位的全部当前在任者（POSITION 规则）：按任职台账取 STATE=1 + ENDDATE=NONE，
     * 主岗/兼岗均算；结果去重。仅启用状态岗位上的任职计入。
     *
     * @param positionIds hr_position.ID 集合
     * @return 在任者 userkey 集合；岗位全部空挂返回空集合
     */
    java.util.List<String> getPositionHolders(java.util.Collection<String> positionIds);

    /**
     * 发起范围岗位命中（SCOPETYPE=2）：用户当前是否在任指定岗位（按任职台账，
     * STATE=1 + ENDDATE=NONE；主岗/兼岗均算命中）。
     *
     * @param userkey    被校验用户
     * @param positionId hr_position.ID
     */
    boolean userHoldsPosition(String userkey, String positionId);

    /**
     * 查询用户当前任职状态码（流程发起资格-任职状态维度用）。
     * 口径与 HR 侧 HrEmpStatusClassifier 单点一致：
     * 最新有效生命周期事件推导（1试用/2正式/3离职/4退休），无事件但有当前主岗=2正式(推定)，
     * 两者皆无（含无 HR 档案的管理员）=0未入职。
     *
     * @param userkey 被校验用户登录名
     * @return 状态码 "0"~"4"，永不返回 null
     */
    String getEmpStatus(String userkey);

    /**
     * 按岗位编码取岗位名称（表单只读回显/快照名称解析用）。
     *
     * @return 岗位名称；编码不存在返回 null（调用方回退显示编码）
     */
    default String getPositionNameByCode(String positionCode) {
        return null;
    }

    //-------------------------------------------------------------------
    //推导路径解说（执行人测试面板用；default null=未实现，调用方回退通用文案）

    /**
     * 直属上级的台账事实解说（MANAGER 规则轨迹）：
     * 汇报线为定岗/换上级时落库的快照，"当时为什么选他"未存过程，
     * 故轨迹=线本身（手工/自动、备注、生效日），非重演推导。
     *
     * @return 人可读轨迹文本；未实现/无法解说返回 null（调用方回退）
     */
    default String getDirectManagerTrace(String userkey) {
        return null;
    }

    /**
     * 上级机构职务的机构链重演解说（DUTY_UPORG·人员基准）：
     * 实时沿机构父链重走一遍，逐步记录 命中/未命中。
     *
     * @return 人可读轨迹文本；未实现返回 null（调用方回退）
     */
    default String getDutyUporgTrace(String anchorUserKey, String dutyid) {
        return null;
    }

    /**
     * 上级机构职务的机构链重演解说（DUTY_UPORG·岗位基准）。
     *
     * @return 人可读轨迹文本；未实现返回 null（调用方回退）
     */
    default String getDutyUporgByPositionTrace(String positionCode, String dutyid) {
        return null;
    }
}
