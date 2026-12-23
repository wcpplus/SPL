package org.farm2.perf.service.resolve;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 单评分单元对单考核表的评价人解析结果（F2a-2，纯内存对象不落库）。
 * action 决定开窗服务后续动作；失败信息与 PerfResolveFail 台账字段同口径。
 *
 * @author farm2-perf
 */
@Data
public class RaterResolveResult {

    /** 开窗动作：BUILD=按 raterKeys 建任务 / SKIP=跳过占位 / MANUAL=转人工台账 / EXTRACT=7 型无任务 */
    public enum Action {
        BUILD, SKIP, MANUAL, EXTRACT
    }

    /** 解析失败类型（对齐 PerfResolveFail.FAILTYPE：1无直属/2链断或环/3岗位职务空缺/4候选不足/5停用离职/9其他） */
    public static final String FAIL_NO_MANAGER = "1";
    public static final String FAIL_CHAIN = "2";
    public static final String FAIL_VACANCY = "3";
    public static final String FAIL_NOT_ENOUGH = "4";
    public static final String FAIL_DISABLED = "5";
    public static final String FAIL_OTHER = "9";

    private Action action;
    /** BUILD 时的评价人登录名（去重保序） */
    private List<String> raterKeys = new ArrayList<>();
    /** 失败时的类型码；BUILD/EXTRACT 为 null */
    private String failType;
    /** 失败人话原因（进台账 REASON 或开窗报告） */
    private String reason;
    /** FAILSAFE=2 回退直属上级生效（原解析失败、回退成功） */
    private boolean fallbackDirect;

    public static RaterResolveResult build(List<String> raterKeys) {
        RaterResolveResult r = new RaterResolveResult();
        r.action = Action.BUILD;
        r.raterKeys = new ArrayList<>(raterKeys);
        return r;
    }

    /** 7 型数据提取：开窗不建任务（初取在 F6） */
    public static RaterResolveResult extract() {
        RaterResolveResult r = new RaterResolveResult();
        r.action = Action.EXTRACT;
        return r;
    }

    public static RaterResolveResult failed(Action action, String failType, String reason) {
        RaterResolveResult r = new RaterResolveResult();
        r.action = action;
        r.failType = failType;
        r.reason = reason;
        return r;
    }
}
