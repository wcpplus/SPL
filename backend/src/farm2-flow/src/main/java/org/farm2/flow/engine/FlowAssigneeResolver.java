package org.farm2.flow.engine;

import org.farm2.auth.dao.UserRoleDao;
import org.farm2.flow.face.FlowAssigneeFace;
import org.farm2.luser.dao.LocalUserDao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 人工节点候选人解析器（M4.2）：USER / ROLE / POSITION / MANAGER / STARTER / DUTY_UPORG 六规则。
 *
 * <p>解析结果：去空、去重（保序）、仅保留当前可用（STATE=1）用户。
 * 非会签节点多候选人=任一办理（or-sign）；POSITION/ROLE 等多候选人配合会签开关才构成会签。
 *
 * <p>无状态、线程安全（依赖的 DAO/face 均为线程安全单例）。
 *
 * @author SPL
 */
@Component
public class FlowAssigneeResolver {
    private static final Logger log = LoggerFactory.getLogger(FlowAssigneeResolver.class);

    private final LocalUserDao localUserDao;
    private final UserRoleDao userRoleDao;
    /** HR 模块缺席时为 null：MANAGER / DUTY_UPORG 规则解析为空，由引擎 failFast */
    private final FlowAssigneeFace assigneeFace;

    @Autowired
    public FlowAssigneeResolver(LocalUserDao localUserDao,
                                UserRoleDao userRoleDao,
                                /** HR 模块缺席不致命（face 为可选依赖） */
                                @Autowired(required = false) FlowAssigneeFace assigneeFace) {
        this.localUserDao = localUserDao;
        this.userRoleDao = userRoleDao;
        this.assigneeFace = assigneeFace;
    }

    /**
     * @param rule              指派规则
     * @param assigneeKeys      USER=登录名集合 / ROLE=角色 KEYID 集合 / POSITION=hr_position.ID 集合
     * @param dutyid            DUTY_UPORG 的 hr_duty.ID
     * @param starterKey        发起人登录名（STARTER 锚点/默认锚点）
     * @param anchorUserKey     基准人登录名（anchorUserVar 解析值，U 型）
     * @param anchorPositionCode 基准岗位编码（anchorPositionVar 解析值，P 型）；
     *                          与 anchorUserKey 互斥；二者都空时回退发起人
     * @return 可用候选人登录名列表（可能为空，由引擎置实例异常）
     */
    public List<String> resolve(FlowAssigneeRule rule,
                                Collection<String> assigneeKeys,
                                String dutyid,
                                String starterKey,
                                String anchorUserKey,
                                String anchorPositionCode) {
        Set<String> candidates = collectRaw(rule, assigneeKeys, dutyid,
                starterKey, anchorUserKey, anchorPositionCode, null);
        if (candidates.isEmpty()) {
            log.warn("指派人规则 {} 未解析出任何候选人（starter={}）", rule, starterKey);
            return List.of();
        }
        //批量启用过滤（禁用 0/停用 8/删除 9 一律剔除；删除账号后候选人不落空才怪）
        Set<String> enabled = localUserDao.findEnabledLoginnames(candidates);
        List<String> result = new ArrayList<>();
        for (String key : candidates) {
            if (enabled.contains(key)) {
                result.add(key);
            }
        }
        if (result.size() < candidates.size()) {
            log.warn("指派人规则 {}：{} 名候选人因账号不可用被剔除，剩余 {} 名",
                    rule, candidates.size() - result.size(), result.size());
        }
        return result;
    }

    /** 解析结果（含推导路径轨迹；执行人测试面板用，引擎运行时仍走 resolve()） */
    public record ResolvedAssignees(List<String> assignees, List<String> trace) {}

    /**
     * 带推导路径的解析（执行人测试面板专用）：在 resolve() 同一逻辑上逐步记录
     * 锚点选择→规则解析→候选汇总→可用性过滤，轨迹行序即解析顺序。
     */
    public ResolvedAssignees resolveWithTrace(FlowAssigneeRule rule,
                                              Collection<String> assigneeKeys,
                                              String dutyid,
                                              String starterKey,
                                              String anchorUserKey,
                                              String anchorPositionCode) {
        List<String> trace = new ArrayList<>();
        //锚点优先级：基准岗位（P）> 基准人员（U）> 发起人（默认）
        if (notBlank(anchorPositionCode)) {
            trace.add("锚点：基准岗位=" + anchorPositionCode.trim());
        } else if (notBlank(anchorUserKey)) {
            trace.add("锚点：基准人员=" + anchorUserKey.trim());
        } else {
            trace.add("锚点：未配置基准，回退发起人=" + starterKey);
        }
        Set<String> candidates = collectRaw(rule, assigneeKeys, dutyid,
                starterKey, anchorUserKey, anchorPositionCode, trace);
        if (candidates.isEmpty()) {
            trace.add("未解析出任何候选人");
            return new ResolvedAssignees(List.of(), trace);
        }
        trace.add("候选 " + candidates.size() + " 人：" + String.join("、", candidates));
        Set<String> enabled = localUserDao.findEnabledLoginnames(candidates);
        List<String> result = new ArrayList<>();
        for (String key : candidates) {
            if (enabled.contains(key)) {
                result.add(key);
            }
        }
        int removed = candidates.size() - result.size();
        trace.add(removed > 0
                ? "可用性过滤：剔除 " + removed + " 名不可用账号（禁用/停用/删除），剩余 " + result.size() + " 名"
                : "可用性校验通过：" + result.size() + " 名候选均可用");
        return new ResolvedAssignees(result, trace);
    }

    /** trace 非空时逐步记录推导路径（运行时传 null 零开销） */
    private Set<String> collectRaw(FlowAssigneeRule rule,
                                   Collection<String> assigneeKeys,
                                   String dutyid,
                                   String starterKey,
                                   String anchorUserKey,
                                   String anchorPositionCode,
                                   List<String> trace) {
        Set<String> raw = new LinkedHashSet<>();
        //锚点优先级：基准岗位（P）> 基准人员（U）> 发起人（默认）。岗位/人员互斥由引擎保证
        boolean usePosition = notBlank(anchorPositionCode);
        String userAnchor = notBlank(anchorUserKey) ? anchorUserKey.trim() : starterKey;
        switch (rule) {
            case USER -> {
                Set<String> keys = sanitize(assigneeKeys);
                if (trace != null) {
                    trace.add("规则=指定人员：直接指定 " + keys.size() + " 人");
                }
                addAll(raw, keys);
            }
            case STARTER -> {
                if (trace != null) {
                    trace.add("规则=发起人：取流程发起人 sys.starterKey");
                }
                if (notBlank(starterKey)) {
                    raw.add(starterKey);
                }
            }
            case MANAGER -> {
                if (assigneeFace == null) {
                    if (trace != null) {
                        trace.add("规则=直属上级：HR 模块缺席，无法解析");
                    }
                    log.warn("HR 模块缺席，MANAGER 规则无法解析");
                } else if (usePosition) {
                    if (trace != null) {
                        trace.add("规则=直属上级（岗位基准）：取基准岗位在任者的汇报线");
                    }
                    addIfNotBlank(raw,
                            assigneeFace.getManagerByPosition(anchorPositionCode.trim()));
                } else if (notBlank(userAnchor)) {
                    if (trace != null) {
                        //face 提供台账事实解说（手工/自动线、备注）；未实现回退通用文案
                        String faceTrace = assigneeFace.getDirectManagerTrace(userAnchor);
                        trace.add(faceTrace != null
                                ? "规则=直属上级：" + faceTrace
                                : "规则=直属上级：取基准人员的当前有效汇报线");
                    }
                    addIfNotBlank(raw, assigneeFace.getDirectManager(userAnchor));
                }
            }
            case DUTY_UPORG -> {
                if (assigneeFace == null) {
                    if (trace != null) {
                        trace.add("规则=上级机构职务：HR 模块缺席，无法解析");
                    }
                    log.warn("HR 模块缺席，DUTY_UPORG 规则无法解析");
                } else if (usePosition) {
                    if (trace != null) {
                        String faceTrace = assigneeFace.getDutyUporgByPositionTrace(
                                anchorPositionCode.trim(), dutyid);
                        trace.add(faceTrace != null
                                ? "规则=上级机构职务：" + faceTrace
                                : "规则=上级机构职务（岗位基准）：自岗位所属机构沿父链查找职务在任者");
                    }
                    addIfNotBlank(raw,
                            assigneeFace.getDutyUporgByPosition(anchorPositionCode.trim(), dutyid));
                } else if (notBlank(userAnchor)) {
                    if (trace != null) {
                        String faceTrace = assigneeFace.getDutyUporgTrace(userAnchor, dutyid);
                        trace.add(faceTrace != null
                                ? "规则=上级机构职务：" + faceTrace
                                : "规则=上级机构职务：自主岗机构沿父链查找职务在任者");
                    }
                    addIfNotBlank(raw, assigneeFace.getDutyUporg(userAnchor, dutyid));
                }
            }
            case ROLE -> {
                Set<String> roleIds = sanitize(assigneeKeys);
                if (roleIds.isEmpty()) {
                    if (trace != null) {
                        trace.add("规则=角色：未配置任何角色");
                    }
                    break;
                }
                List<String> members = userRoleDao.findUserkeysByRoleIds(roleIds);
                if (trace != null) {
                    trace.add("规则=角色：" + roleIds.size() + " 个角色命中 " + members.size() + " 名成员");
                }
                addAll(raw, members);
            }
            case POSITION -> {
                if (assigneeFace == null) {
                    if (trace != null) {
                        trace.add("规则=指定岗位：HR 模块缺席，无法解析");
                    }
                    log.warn("HR 模块缺席，POSITION 规则无法解析");
                    break;
                }
                Set<String> positionIds = sanitize(assigneeKeys);
                if (positionIds.isEmpty()) {
                    if (trace != null) {
                        trace.add("规则=指定岗位：未配置任何岗位");
                    }
                    break;
                }
                List<String> holders = assigneeFace.getPositionHolders(positionIds);
                if (trace != null) {
                    trace.add("规则=指定岗位：" + positionIds.size() + " 个岗位当前在任 "
                            + holders.size() + " 人（主岗/兼岗均算）");
                }
                addAll(raw, holders);
            }
        }
        return raw;
    }

    private Set<String> sanitize(Collection<String> values) {
        Set<String> set = new HashSet<>();
        if (values != null) {
            for (String v : values) {
                if (notBlank(v)) {
                    set.add(v.trim());
                }
            }
        }
        return set;
    }

    private void addAll(Set<String> target, Collection<String> values) {
        if (values != null) {
            for (String v : values) {
                addIfNotBlank(target, v);
            }
        }
    }

    private void addIfNotBlank(Set<String> target, String value) {
        if (notBlank(value)) {
            target.add(value.trim());
        }
    }

    private boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty() && !"NONE".equals(value.trim());
    }
}
