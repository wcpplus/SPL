package org.farm2.hr.service.impl;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.hr.service.AttendanceSyncScope;
import org.farm2.hr.service.AttendanceSyncServiceInter;
import org.farm2.openplatform.api.OpenApiServiceInter;
import org.farm2.openplatform.dto.TpTimeWindow;
import org.farm2.openplatform.enums.TpSource;
import org.farm2.openplatform.support.TpConfig;
import org.farm2.openplatform.support.TpTimes;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 考勤同步服务实现：定时任务与页面两个按钮（「同步考勤」「同步人员」）共用同一执行体
 * <p>
 * 执行窗口取「今日 00:00 往前 N 天 ~ 今日 00:00」，只含完整自然日（当天数据留待次日）；
 * 渠道之间 try/catch 隔离，单渠道失败不影响另一渠道，失败原因写入状态供前端展示。
 * <p>
 * <b>同步范围按入口区分（{@link AttendanceSyncScope}）</b>：
 * <ul>
 *     <li>定时（AUTO，ALL）：机构 → 人员 → 打卡全量同步；</li>
 *     <li>人工「同步考勤」（MANUAL，CHECKINS）：只拉打卡；</li>
 *     <li>人工「同步人员」（MANUAL，ORGS_USERS）：只做机构 → 人员全量比对，不拉打卡。</li>
 * </ul>
 * 拆开的原因：机构/人员全量比对会软删远端缺失项、覆盖管理员手工调整的部门与绑定关系
 * （{@code HrOpenApiDataHandle#onOrgs/onUsers}），不应被一次“刷新考勤”顺手执行；
 * 反过来，只想补人员时也不该白耗打卡接口额度。
 * <p>
 * 同步在独立单线程中异步执行（HTTP 请求立即返回，前端轮询 {@code /sync/state}），
 * 避免 31 天 × 多人的外部调用链把请求线程拖到超时。
 *
 * @author farm2-hr
 */
@Slf4j
@Service
public class AttendanceSyncServiceImpl implements AttendanceSyncServiceInter {

    /**
     * 定时同步开关参数（默认关闭，避免未配置凭据的部署夜间刷错误）
     */
    public static final String P_SYNC_ENABLE = "farm2.config.hr.attendance.syncEnable";

    /**
     * 回溯天数参数（滑动窗口，单位：天）
     */
    public static final String P_WINDOW_DAYS = "farm2.config.hr.attendance.windowDays";

    /**
     * 默认回溯天数：一个自然月 + 1 天，覆盖跨月补卡
     */
    private static final long DEFAULT_WINDOW_DAYS = 31L;

    /**
     * 窗口上限保护：参数误填时避免一次拉取跨度过大
     */
    private static final long MAX_WINDOW_DAYS = 180L;

    private static final String SYSTEM_KEY = "SYSTEM";
    private static final String SYSTEM_NAME = "系统";
    private static final String TRIGGER_AUTO = "AUTO";
    private static final String TRIGGER_MANUAL = "MANUAL";
    private static final String USER_TYPE_SYSTEM = "9";

    @Autowired
    private OpenApiServiceInter openApiService;
    @Autowired
    private FarmParameterInter farmParameter;
    @Autowired
    private TpConfig tpConfig;

    /**
     * 执行占用标志：同一时刻只跑一轮（人工连点 / 人工与定时叠加均被拒绝）
     */
    private final AtomicBoolean running = new AtomicBoolean(false);

    /**
     * 同步执行线程（单线程串行，天然避免并发写同一批 (人,日) 记录）
     */
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "attendance-sync");
        thread.setDaemon(true);
        return thread;
    });

    private volatile String trigger;
    private volatile String operator;
    private volatile String startedAt;
    private volatile String finishedAt;
    private volatile long windowDays = DEFAULT_WINDOW_DAYS;
    private volatile boolean switchEnabled;
    /**
     * 本轮同步范围（CHECKINS 仅考勤 / ORGS_USERS 机构与人员 / ALL 全量）
     */
    private volatile AttendanceSyncScope scope = AttendanceSyncScope.CHECKINS;
    private volatile List<Map<String, Object>> channels = new ArrayList<>();

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    @Override
    public boolean triggerAuto() {
        if (!farmParameter.getBooleanParameter(P_SYNC_ENABLE)) {
            log.debug("[考勤同步] 未开启（{}），跳过本轮", P_SYNC_ENABLE);
            return false;
        }
        //定时任务负责机构与人员的全量比对
        return submit(TRIGGER_AUTO, SYSTEM_KEY, SYSTEM_NAME, AttendanceSyncScope.ALL);
    }

    @Override
    public boolean triggerManual(String operatorKey, String operatorName) {
        String key = isBlank(operatorKey) ? SYSTEM_KEY : operatorKey.trim();
        String name = isBlank(operatorName) ? key : operatorName.trim();
        //人工「同步考勤」只重算考勤：不动机构与人员（避免覆盖人工调整的部门/绑定）
        return submit(TRIGGER_MANUAL, key, name, AttendanceSyncScope.CHECKINS);
    }

    @Override
    public boolean triggerManualOrgsUsers(String operatorKey, String operatorName) {
        String key = isBlank(operatorKey) ? SYSTEM_KEY : operatorKey.trim();
        String name = isBlank(operatorName) ? key : operatorName.trim();
        //人工「同步人员」：只做机构与人员全量比对，不动打卡（避免白耗额度）
        return submit(TRIGGER_MANUAL, key, name, AttendanceSyncScope.ORGS_USERS);
    }

    @Override
    public Map<String, Object> getState() {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("RUNNING", running.get());
        state.put("TRIGGER", trigger);
        state.put("OPERATOR", operator);
        state.put("STARTEDAT", startedAt);
        state.put("FINISHEDAT", finishedAt);
        state.put("WINDOWDAYS", windowDays);
        state.put("SWITCHENABLED", switchEnabled);
        //同步范围：CHECKINS 仅考勤 / ORGS_USERS 机构与人员 / ALL 机构+人员+打卡
        state.put("SCOPE", scope.name());
        state.put("CHANNELS", channels);
        return state;
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    /**
     * 受理一轮同步（占用标志 + 异步提交）
     *
     * @param trig   触发方式 AUTO / MANUAL
     * @param opKey  操作者登录名
     * @param opName 操作者姓名
     * @param scope  同步范围
     * @return 是否受理
     */
    private boolean submit(String trig, String opKey, String opName, AttendanceSyncScope scope) {
        if (!running.compareAndSet(false, true)) {
            log.info("[考勤同步] 上一轮尚未结束，本次 {} 触发被忽略", trig);
            return false;
        }
        windowDays = resolveWindowDays();
        switchEnabled = farmParameter.getBooleanParameter(P_SYNC_ENABLE);
        this.scope = scope;
        trigger = trig;
        operator = opKey;
        startedAt = TpTimes.format(LocalDateTime.now());
        finishedAt = null;
        channels = new ArrayList<>();
        try {
            executor.submit(() -> runSync(opKey, opName, scope));
            return true;
        } catch (RejectedExecutionException e) {
            //执行器已关闭（应用停机中）：回滚占用标志
            finishedAt = startedAt;
            running.set(false);
            log.warn("[考勤同步] 执行线程已关闭，本次 {} 触发被丢弃", trig);
            return false;
        }
    }

    /**
     * 执行一轮同步（异步线程内）
     *
     * @param opKey  操作者登录名
     * @param opName 操作者姓名
     * @param scope  同步范围
     */
    private void runSync(String opKey, String opName, AttendanceSyncScope scope) {
        long begin = System.currentTimeMillis();
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(opKey);
        synth.setName(opName);
        synth.setType(USER_TYPE_SYSTEM);
        FarmUserContextLoader.put(synth);
        LocalDateTime to = LocalDate.now(TpTimes.ZONE).atStartOfDay();
        LocalDateTime from = to.minusDays(windowDays);
        TpTimeWindow window = TpTimeWindow.of(from, to);
        List<Map<String, Object>> stats = new ArrayList<>();
        try {
            log.info("[考勤同步] 开始：触发={}，范围={}，操作者={}，窗口 {}~{}（{} 天）",
                    trigger, scope.name(), opKey,
                    TpTimes.format(from), TpTimes.format(to), windowDays);
            for (TpSource src : TpSource.values()) {
                stats.add(syncChannel(src, window, scope));
            }
        } catch (Exception e) {
            log.error("[考勤同步] 执行异常：{}", e.getMessage(), e);
        } finally {
            channels = stats;
            finishedAt = TpTimes.format(LocalDateTime.now());
            running.set(false);
            SecurityContextHolder.clearContext();
            log.info("[考勤同步] 结束：触发={}，耗时 {}ms", trigger, System.currentTimeMillis() - begin);
        }
    }

    /**
     * 同步单个渠道（按范围裁剪调用链）
     * <p>
     * ALL：机构 → 人员 → 打卡窗口；ORGS_USERS：机构 → 人员；CHECKINS：只拉打卡窗口。
     *
     * @param src    渠道
     * @param window 打卡时间窗
     * @param scope  同步范围
     * @return 渠道执行摘要
     */
    private Map<String, Object> syncChannel(TpSource src, TpTimeWindow window, AttendanceSyncScope scope) {
        Map<String, Object> stat = new LinkedHashMap<>();
        stat.put("SOURCE", src.name());
        stat.put("SOURCENAME", src.getTitle());
        boolean enabled = tpConfig.isEnabled(src);
        stat.put("ENABLED", enabled);
        if (!enabled) {
            stat.put("SKIPPED", "渠道未启用");
            log.info("[考勤同步] 渠道 {} 未启用，跳过", src.name());
            return stat;
        }
        //机构/人员的全量比对只在 ORGS_USERS、ALL 范围执行；打卡只在 CHECKINS、ALL 范围拉取
        boolean withOrgsUsers = scope != AttendanceSyncScope.CHECKINS;
        boolean withCheckins = scope != AttendanceSyncScope.ORGS_USERS;
        try {
            if (withOrgsUsers) {
                stat.put("ORGS", openApiService.listOrgs(src).getItems().size());
                stat.put("USERS", openApiService.listUsers(src).getItems().size());
            }
            if (withCheckins) {
                stat.put("CHECKINS", openApiService.listCheckins(src, window).getItems().size());
            }
            log.info("[考勤同步] {} 完成（{}）：机构 {}，人员 {}，打卡流水 {}（窗口 {}~{}）",
                    src.name(), scope.name(),
                    stat.getOrDefault("ORGS", "-"), stat.getOrDefault("USERS", "-"),
                    stat.getOrDefault("CHECKINS", "-"),
                    TpTimes.format(window.getFrom()), TpTimes.format(window.getTo()));
        } catch (Exception e) {
            //单渠道隔离：钉钉失败不阻断企微
            stat.put("ERROR", e.getMessage());
            log.error("[考勤同步] 渠道 {} 同步异常：{}", src.name(), e.getMessage(), e);
        }
        return stat;
    }

    /**
     * 回溯天数（参数缺省/非法时用默认值，上限保护）
     *
     * @return 天数
     */
    private long resolveWindowDays() {
        Long value = farmParameter.getLongParameter(P_WINDOW_DAYS);
        if (value == null || value <= 0) {
            return DEFAULT_WINDOW_DAYS;
        }
        return Math.min(value, MAX_WINDOW_DAYS);
    }

    private boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
