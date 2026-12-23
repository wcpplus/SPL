package org.farm2.service.agent;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.luser.domain.LocalUser;
import org.farm2.hr.dao.HrContractDao;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agent 工具：个人劳动合同查询（hr_contract_query）。
 *
 * <p>补"我的/某人的合同什么时候到期"缺口（hr_contract_expiring 只有公司级 N 天名单，
 * 按人查合同此前无接口）。人员解析与视野口径照 hr_emp_profile_get：
 * 登录名精确→姓名精确→三档视野过滤（越界不泄露存在性）→重名报歧义；本人恒可见。
 * 一行一合同（续签=追加），按签订日倒序列出；解除/无固定期限/已到期如实标注。
 */
public class HrContractQueryTool implements AiAgentTool {

    private final HrContractDao hrContractDao;
    private final LocalUserServiceInter localUserService;
    private final HrAgentPermissionService permissionService;

    public HrContractQueryTool(HrContractDao hrContractDao,
                               LocalUserServiceInter localUserService,
                               HrAgentPermissionService permissionService) {
        this.hrContractDao = hrContractDao;
        this.localUserService = localUserService;
        this.permissionService = permissionService;
    }

    @Override
    public String name() {
        return "hr_contract_query";
    }

    @Override
    public String displayName() {
        return "个人合同查询";
    }

    @Override
    public String description() {
        return "查询某位员工的劳动合同：合同编号、签订日期、到期日期、状态（生效中/已到期/已解除/"
                + "无固定期限）、剩余天数。当用户询问某人的合同什么时候到期、合同还有多久、"
                + "签了哪些合同时使用；用户问\"我的合同\"时，先调 current_user_info 拿本人姓名再调本工具。"
                + "口径：续签为多行、按签订日倒序；结果按调用方职务范围过滤，查不到或越界时不告知存在性。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"person\":{\"type\":\"string\",\"description\":\"员工姓名或登录名\"}"
                + "},\"required\":[\"person\"]}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        HrAgentPermissionService.AgentHrScope scope = permissionService.resolveScopeCached(ctx);
        if (scope.loginname() == null) {
            return HrAgentToolSupport.NEED_LOGIN;
        }
        String person = HrAgentToolSupport.argString(argsJson, "person");
        if (StringUtils.isBlank(person)) {
            return "请提供要查询的员工姓名或登录名（参数 person）。";
        }
        // 人→userkey：登录名精确 + 姓名精确（与 hr_emp_profile_get 同路径同口径）
        Map<String, String> candidates = findCandidates(person);
        if (candidates.isEmpty()) {
            return "未找到名为「" + person + "」的员工。";
        }
        Set<String> visible = permissionService.filterVisibleUserkeys(scope, candidates.keySet());
        if (visible.isEmpty()) {
            return "未找到名为「" + person + "」的员工，或该员工超出您的可见范围。";
        }
        if (visible.size() > 1) {
            List<String> lines = new ArrayList<>();
            for (String key : visible) {
                lines.add(candidates.get(key) + "（登录名 " + key + "）");
            }
            return "找到 " + visible.size() + " 位名为「" + person + "」的可见员工："
                    + String.join("；", lines) + "。请改用登录名或补充说明后重试。";
        }
        String userkey = visible.iterator().next();
        // 合同台账联查（A=合同 B=用户 C=机构；规则列带别名前缀防 join 歧义）
        DataResult result = hrContractDao.queryData(DataQuery.getInstance()
                .addRule(new DBRule("A.USERKEY", userkey, "="))
                .addRule(new DBRule("A.STATE", "1", "="))
                .addSort(new DBSort("A.CTSTART", DBSort.SORT_TYPE.DESC))
                .setCount(false).setPageSizeAll());
        return render(candidates.get(userkey), result.getData(), scope, LocalDate.now());
    }

    /** 候选员工（userkey→姓名）：登录名精确优先，否则姓名精确匹配（A. 前缀防机构 join 列歧义 1052） */
    private Map<String, String> findCandidates(String person) {
        Map<String, String> candidates = new LinkedHashMap<>();
        LocalUser byLoginname = localUserService.getLocalUserByLoginName(person, true);
        if (byLoginname != null) {
            candidates.put(byLoginname.getLoginname(),
                    StringUtils.isBlank(byLoginname.getName())
                            ? byLoginname.getLoginname() : byLoginname.getName());
            return candidates;
        }
        List<LocalUser> byName = localUserService.getLocalUsers(DataQuery.getInstance()
                .addRule(new DBRule("A.NAME", person, "=")).setCount(false).setPageSizeAll());
        for (LocalUser user : byName) {
            candidates.put(user.getLoginname(),
                    StringUtils.isBlank(user.getName()) ? user.getLoginname() : user.getName());
        }
        return candidates;
    }

    static String render(String empName, List<Map<String, Object>> rows,
                         HrAgentPermissionService.AgentHrScope scope, LocalDate today) {
        StringBuilder sb = new StringBuilder();
        if (rows == null || rows.isEmpty()) {
            sb.append("员工「").append(empName).append("」没有劳动合同记录。");
        } else {
            List<String> lines = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                String ctEnd = str(row.get("CTEND"));
                String ctTerminate = str(row.get("CTTERMINATE"));
                StringBuilder line = new StringBuilder();
                line.append("合同号 ").append(str(row.get("CTNO")))
                        .append("，").append(HrAgentToolSupport.isoDate(str(row.get("CTSTART")))).append(" 签订");
                if (!isNone(ctTerminate)) {
                    line.append("，已于 ").append(HrAgentToolSupport.isoDate(ctTerminate)).append(" 解除");
                } else if (isNone(ctEnd)) {
                    line.append("，无固定期限");
                } else {
                    line.append("，").append(HrAgentToolSupport.isoDate(ctEnd)).append(" 到期");
                    long left = ChronoUnit.DAYS.between(today,
                            LocalDate.parse(ctEnd, HrAgentToolSupport.DATE_FMT));
                    line.append(left < 0 ? "（已到期）" : "（剩 " + left + " 天）");
                }
                lines.add(line.toString());
            }
            sb.append("员工「").append(empName).append("」共 ").append(lines.size())
                    .append(" 份劳动合同（按签订日倒序）：").append(String.join("；", lines)).append("。");
        }
        sb.append("（口径：有效台账行；视野：").append(HrAgentToolSupport.scopeLabel(scope)).append("）");
        return sb.toString();
    }

    /** 'NONE' 占位/空白判定（hr_contract 空值口径：CTEND/CTTERMINATE 一律 'NONE' 占位） */
    private static boolean isNone(String v) {
        return v == null || v.isBlank() || "NONE".equals(v);
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
