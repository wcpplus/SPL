package org.farm2.service.agent;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Agent 工具：当前登录用户信息（current_user_info）。
 *
 * <p>第一人称问题的身份锚点：模型不知道提问者是谁，遇"我/我的"类问题先调本工具确定身份，
 * 再以本人姓名接力其他工具（hr_emp_profile_get 查本人档案等）。
 * 公开工具（查的就是提问者本人，本人恒可见，无需三档视野过滤）；
 * 明确不含身份证/生日/联系方式等敏感项（敏感项走 hr_emp_profile_get 的脱敏链路）。
 * 直接领导直接放进返回体："我的领导是谁"一次调用答完，无需二次接力。
 */
public class CurrentUserInfoTool implements AiAgentTool {

    private final HrEmpRosterServiceInter rosterService;
    private final HrEmpPositionServiceInter empPositionService;
    private final HrEmpManagerServiceInter managerService;

    public CurrentUserInfoTool(HrEmpRosterServiceInter rosterService,
                               HrEmpPositionServiceInter empPositionService,
                               HrEmpManagerServiceInter managerService) {
        this.rosterService = rosterService;
        this.empPositionService = empPositionService;
        this.managerService = managerService;
    }

    @Override
    public String name() {
        return "current_user_info";
    }

    @Override
    public String displayName() {
        return "当前用户信息";
    }

    @Override
    public String description() {
        return "查询当前登录用户（提问者本人）的身份信息：姓名、登录名、所在机构、主岗岗位、职务、"
                + "入职日期、直接领导，并附今天日期（用于计算司龄、生日/合同倒计时等）。"
                + "当用户以第一人称提问（我/我的/自己，如\"我的领导是谁\"\"我的档案\""
                + "\"我什么时候入职\"\"我入职多久了\"）时，必须先调用本工具确定提问者是谁，"
                + "再以本人姓名调用其他工具（如 hr_emp_profile_get 查本人档案）作答。"
                + "口径：主岗=当前有效主岗任职；直接领导=当前有效汇报关系（可能未维护，如实返回）。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{}}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        FarmUserContext user = ctx == null ? null : ctx.getCurrentUser();
        if (user == null || StringUtils.isBlank(user.getLoginname())) {
            return HrAgentToolSupport.NEED_LOGIN;
        }
        String loginname = user.getLoginname();
        // 本人花名册行（机构/状态/入职日期；不限状态码——本人即使离职/未入职也要能回答身份）
        Map<String, Object> selfRow = firstRosterRow(loginname);
        // 主岗富化（岗位/序列/职级/职务名称，服务端已解析好）
        Map<String, Object> main = firstMainInfo(loginname);
        // 直接领导（当前有效汇报关系）
        HrEmpManager rel = managerService.getCurrentManager(loginname);
        String managerkey = rel == null ? null : StringUtils.trimToNull(rel.getManagerkey());
        boolean hasManager = managerkey != null && !"NONE".equals(managerkey);
        Map<String, Object> managerRow = hasManager ? firstRosterRow(managerkey) : null;
        Map<String, Object> managerMain = hasManager ? firstMainInfo(managerkey) : null;
        return render(user, selfRow, main, managerkey, managerRow, managerMain, LocalDate.now());
    }

    static String render(FarmUserContext user, Map<String, Object> selfRow, Map<String, Object> main,
                         String managerkey, Map<String, Object> managerRow, Map<String, Object> managerMain,
                         LocalDate today) {
        String selfName = selfRow != null ? str(selfRow.get("NAME")) : null;
        if (StringUtils.isBlank(selfName)) {
            selfName = StringUtils.defaultIfBlank(user.getName(), user.getLoginname());
        }
        StringBuilder sb = new StringBuilder();
        sb.append("当前登录用户：").append(selfName).append("（登录名 ").append(user.getLoginname()).append("）。");
        // 机构/岗位/职务/入职
        String org = selfRow == null ? null : str(selfRow.get("ORGNAME"));
        sb.append("所在机构：").append(StringUtils.defaultIfBlank(org, "未分配机构")).append("；");
        String position = main == null ? null : str(main.get("POSITIONNAME"));
        String series = main == null ? null : str(main.get("SERIESNAME"));
        String duty = main == null ? null : str(main.get("DUTYNAME"));
        if (StringUtils.isBlank(position)) {
            sb.append("主岗岗位：未配主岗；");
        } else {
            sb.append("主岗岗位：").append(position);
            if (StringUtils.isNotBlank(series)) {
                sb.append("（").append(series).append("）");
            }
            sb.append("；");
        }
        sb.append("职务：").append(StringUtils.defaultIfBlank(duty, "无")).append("；");
        String entry = selfRow == null ? null : HrAgentToolSupport.isoDate(str(selfRow.get("ENTRYDATE")));
        sb.append("入职日期：").append(StringUtils.defaultIfBlank(entry, "未维护")).append("；");
        sb.append("任职状态：")
                .append(HrAgentToolSupport.statusName(selfRow == null ? null : str(selfRow.get("STATUSCODE"))))
                .append("。");
        // 直接领导
        if (StringUtils.isBlank(managerkey) || "NONE".equals(managerkey)) {
            sb.append("直接领导：未维护（当前无有效汇报关系）。");
        } else if (managerRow == null) {
            sb.append("直接领导：登录名 ").append(managerkey).append("（该账号不在员工台账或已删除）。");
        } else {
            // 姓名缺失回落登录名（审查 F4：NAME 为 null 会输出字面量 "null" 回灌模型）
            sb.append("直接领导：")
                    .append(StringUtils.defaultIfBlank(str(managerRow.get("NAME")), managerkey)).append("（");
            String mOrg = str(managerRow.get("ORGNAME"));
            String mPosition = managerMain == null ? null : str(managerMain.get("POSITIONNAME"));
            String mDuty = managerMain == null ? null : str(managerMain.get("DUTYNAME"));
            sb.append(StringUtils.defaultIfBlank(mOrg, "未分配机构"));
            if (StringUtils.isNotBlank(mPosition)) {
                sb.append("，").append(mPosition);
            }
            if (StringUtils.isNotBlank(mDuty)) {
                sb.append("，").append(mDuty);
            }
            sb.append("）。");
        }
        // 今天日期（司龄/倒计时等计算的锚点——模型自身拿不到可靠当前日期）
        sb.append("今天日期：").append(HrAgentToolSupport.iso(today)).append("。");
        // 口径+接力引导（模型拿本人姓名去调档案等工具的明确指令）
        sb.append("（口径：以上为提问者本人信息，无可见范围限制；后续涉及\"我/我的\"的问题，")
                .append("请以 \"").append(selfName)
                .append("\" 为基准调用其他工具作答，如 hr_emp_profile_get 查本人档案。）");
        return sb.toString();
    }

    /** 查某登录名的花名册首行（不限状态码——本人/领导即使离职退休也要能回答身份）；查不到返回 null */
    private Map<String, Object> firstRosterRow(String loginname) {
        // 必须显式传全状态码：缺省时 searchRoster 回落 DEFAULT_STATUS=0,1,2，
        // 离职(3)/退休(4)的本人与领导会被静默过滤（审查 F2 实踩——与本注释意图直接矛盾）
        DataQuery query = new DataQuery().setPage(1).setPageSize(1)
                .addRule(new DBRule("HR_STATUS", "0,1,2,3,4", "="));
        DataResult result = rosterService.searchRoster(query, List.of(), List.of(loginname));
        List<Map<String, Object>> data = result.getData();
        return data == null || data.isEmpty() ? null : data.get(0);
    }

    /** 查某登录名的当前主岗富化信息；无主岗返回 null */
    private Map<String, Object> firstMainInfo(String loginname) {
        List<Map<String, Object>> mains = empPositionService.getCurrentMainsInfo(List.of(loginname));
        return mains == null || mains.isEmpty() ? null : mains.get(0);
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
