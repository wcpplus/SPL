package org.farm2.service.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.hr.service.HrEmpStatusClassifier;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Set;

/**
 * HR 域 Agent 工具共享件（M2）：状态快照请求级缓存、在职集合口径、入参解析、输出常量。
 */
final class HrAgentToolSupport {

    private HrAgentToolSupport() {
    }

    /** 聚合类工具可见权限点（visibleActionKey；明细类=null 公开，视野过滤在 execute 内） */
    static final String VISIBLE_PORTAL_HR = "PORTAL_HR";

    /** 名单/列表输出上限（方案 §四护栏：超出告知总数 + 仅列前 N） */
    static final int LIST_LIMIT = 20;

    static final DateTimeFormatter DATE_FMT = DateTimeFormatter.BASIC_ISO_DATE;

    private static final String SNAPSHOT_ATTR_KEY = HrAgentToolSupport.class.getName() + ".statusSnapshot";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 状态快照请求级缓存：一轮对话多次工具调用复用同一快照
     * （classifier.load() 为三条全量 SQL，不随工具调用次数重复跑）。
     */
    static HrEmpStatusClassifier.Snapshot loadSnapshot(AiAgentToolContext ctx,
                                                       HrEmpStatusClassifier classifier) {
        if (ctx != null) {
            Object cached = ctx.getAttribute(SNAPSHOT_ATTR_KEY);
            if (cached instanceof HrEmpStatusClassifier.Snapshot snap) {
                return snap;
            }
        }
        HrEmpStatusClassifier.Snapshot snap = classifier.load();
        if (ctx != null) {
            ctx.setAttribute(SNAPSHOT_ATTR_KEY, snap);
        }
        return snap;
    }

    /** 在职集合=状态{1 试用, 2 正式}（含正式推定；与门户 KPI/合同徽章口径同源） */
    static Set<String> activeSet(HrEmpStatusClassifier.Snapshot snap) {
        Set<String> active = new HashSet<>();
        snap.statusCodes().forEach((key, code) -> {
            if (HrEmpStatusClassifier.STATUS_PROBATION.equals(code)
                    || HrEmpStatusClassifier.STATUS_REGULAR.equals(code)) {
                active.add(key);
            }
        });
        return active;
    }

    /**
     * 解析入参 JSON 取字符串字段；空白/非法 JSON/不可文本化字段一律 null（弱模型常漏参，不得 NPE）。
     * 数字节点按文本放行（审查 M1：schema 声明 integer 时模型合法传数字，只收 textual 会静默丢弃）。
     */
    static String argString(String argsJson, String field) {
        if (StringUtils.isBlank(argsJson)) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(argsJson);
            JsonNode value = node == null ? null : node.get(field);
            if (value == null || !(value.isTextual() || value.isNumber())) {
                return null;
            }
            return StringUtils.trimToNull(value.asText());
        } catch (Exception e) {
            return null;
        }
    }

    static String yyyyMmDd(LocalDate date) {
        return date.format(DATE_FMT);
    }

    static String iso(LocalDate date) {
        return date.format(DateTimeFormatter.ISO_LOCAL_DATE);
    }

    /** yyyyMMdd → YYYY-MM-DD（非法/空白原样返回） */
    static String isoDate(String yyyyMmDd) {
        if (yyyyMmDd == null || !yyyyMmDd.matches("^\\d{8}$")) {
            return yyyyMmDd;
        }
        return yyyyMmDd.substring(0, 4) + "-" + yyyyMmDd.substring(4, 6) + "-" + yyyyMmDd.substring(6, 8);
    }

    /** 无登录态统一拒绝文案（fail-closed：明细类工具拒绝执行） */
    static final String NEED_LOGIN = "该查询需要登录后使用（无法确定您的数据可见范围）。";

    /** 任职状态码中文名（共享件：roster/current_user_info 等同源，防状态码新增时多轨漂移——审查 F6） */
    static String statusName(String code) {
        if (code == null) {
            return "未入职";
        }
        return switch (code) {
            case "1" -> "试用";
            case "2" -> "正式";
            case "3" -> "离职";
            case "4" -> "退休";
            default -> "未入职";
        };
    }

    /** 档案字段类型中文名（字段清单/拒绝文案用） */
    static String typeName(String fieldtype) {
        return switch (fieldtype == null ? "" : fieldtype) {
            case "1" -> "单行文本";
            case "2" -> "多行文本";
            case "3" -> "数字";
            case "4" -> "日期";
            case "5" -> "字典单选";
            case "6" -> "字典多选";
            case "7" -> "附件";
            case "8" -> "静态文本";
            case "9" -> "人员选择";
            case "10" -> "岗位选择";
            case "11" -> "选项单选";
            case "12" -> "选项多选";
            case "13" -> "用户详情";
            case "14" -> "时间";
            case "15" -> "机构选择";
            case "16" -> "登录名";
            case "17" -> "身份证号";
            case "18" -> "性别";
            case "19" -> "学历";
            case "20" -> "生日";
            case "21" -> "籍贯";
            default -> "未知类型";
        };
    }

    /** 视野说明（必带——回灌文本末尾"按您的可见范围"口径） */
    static String scopeLabel(HrAgentPermissionService.AgentHrScope scope) {
        if (scope.portalHr()) {
            return "全公司";
        }
        if (scope.dutyHolder()) {
            return "您所在机构及下级、职等不高于您的人员";
        }
        return "仅您本人";
    }

    /** "另有 N 人超出可见范围"补充（仅非 PORTAL_HR 且确实有被挡者时输出，否则空串） */
    static String suppressedNote(HrAgentPermissionService.AgentHrScope scope, int suppressedCount) {
        if (scope.portalHr() || suppressedCount <= 0) {
            return "";
        }
        return "另有 " + suppressedCount + " 人超出您的可见范围未列出。";
    }
}
