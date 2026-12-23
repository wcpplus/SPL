package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.perf.constant.PerfGroupType;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.event.PerfEventEmitter;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfScanServiceInter;
import org.farm2.perf.timer.PerfScanConstants;
import org.farm2.perf.utils.PerfWarnJsonTool;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * F5 周期状态扫描内核（D-76~D-78）。
 *
 * <p>四车道固定顺序：①确认兜底 → ②到点开窗 → ③到点关窗 → ④催办。
 * 无类级事务外壳：开窗/关窗走 {@link PerfCycleServiceInter} 代理方法各自独立事务，
 * 催办认领是单条条件 UPDATE 自动提交；每行 try/catch 隔离，单行失败不影响后续，本行下轮再捞。
 *
 * <p>多实例安全全部靠数据库条件认领（claimForOpen/claimForClose/claimWarned），
 * 本服务不做任何内存锁；SYSTEM 合成身份由 timer 薄壳在调用前放入上下文。
 *
 * <p>纪律（D-81）：确认兜底只允许调 advanceCycleIfAllConfirmed 安全语句，
 * 本类刻意不注入 PerfConfirmService，编译期断掉误用 force 系列批量代签的路。
 *
 * @author farm2-perf
 */
@Service
@Slf4j
public class PerfScanServiceImpl implements PerfScanServiceInter {

    private static final DateTimeFormatter D8 = DateTimeFormatter.BASIC_ISO_DATE;

    private final PerfCycleWindowMapper windowMapper;
    private final PerfCycleMapper cycleMapper;
    private final PerfEtaskMapper etaskMapper;
    private final PerfCycleDao cycleDao;
    private final PerfProjectDao projectDao;
    private final PerfCycleServiceInter cycleService;
    private final PerfSheetDao sheetDao;
    private final PerfGroupDao groupDao;
    private final PerfEunitDao eunitDao;
    private final PerfEventEmitter eventEmitter;

    /**
     * P8-2 确认兜底 2→3 收口（含 EXECUTION_ENTER 发射）。字段注入避免扩构造器，
     * advancer 只依赖 mapper/发射器，无循环依赖；不破坏"本类不注入 ConfirmService"的编译期纪律。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private PerfCycleStageAdvancer stageAdvancer;

    public PerfScanServiceImpl(PerfCycleWindowMapper windowMapper,
                               PerfCycleMapper cycleMapper,
                               PerfEtaskMapper etaskMapper,
                               PerfCycleDao cycleDao,
                               PerfProjectDao projectDao,
                               PerfCycleServiceInter cycleService,
                               PerfSheetDao sheetDao,
                               PerfGroupDao groupDao,
                               PerfEunitDao eunitDao,
                               PerfEventEmitter eventEmitter) {
        this.windowMapper = windowMapper;
        this.cycleMapper = cycleMapper;
        this.etaskMapper = etaskMapper;
        this.cycleDao = cycleDao;
        this.projectDao = projectDao;
        this.cycleService = cycleService;
        this.sheetDao = sheetDao;
        this.groupDao = groupDao;
        this.eunitDao = eunitDao;
        this.eventEmitter = eventEmitter;
    }

    @Override
    public void scanCycleLanes() {
        scanCycleLanesAt(FarmTimeTool.getTimeDate14());
    }

    @Override
    public void scanCycleLanesAt(String now14) {
        laneConfirmFallback(now14);
        laneDueOpen(now14);
        laneDueClose(now14);
        laneWarn(now14);
    }

    /*--------------------------------- 车道①确认兜底（D-81） ---------------------------------*/

    private void laneConfirmFallback(String now14) {
        List<PerfCycle> pending;
        try {
            pending = cycleMapper.listConfirmPendingCycles();
        } catch (Exception e) {
            log.warn("F5 确认兜底候选查询异常，留待下轮: {}", e.getMessage());
            return;
        }
        for (PerfCycle cycle : pending) {
            try {
                //NOT EXISTS 原子语句：全签齐才 2→3，0 行=尚有未确认或已推进，无事发生；绝不代签
                //P8-2 收口到 advancer，返 1 时发 EXECUTION_ENTER
                stageAdvancer.tryEnterExecutionByAllConfirmed(cycle.getId(), now14);
            } catch (Exception e) {
                log.warn("F5 确认兜底推进异常 cycle={} 留待下轮: {}", cycle.getId(), e.getMessage());
            }
        }
    }

    /*--------------------------------- 车道②到点开窗（D-77） ---------------------------------*/

    private void laneDueOpen(String now14) {
        List<PerfCycleWindow> dueWindows;
        try {
            dueWindows = windowMapper.findDueOpen(now14);
        } catch (Exception e) {
            log.warn("F5 开窗候选查询异常，留待下轮: {}", e.getMessage());
            return;
        }
        for (PerfCycleWindow win : dueWindows) {
            try {
                //openWindow 自带 CSTATE 3/4 硬闸与 claim 0 行幂等；CSTATE=2 的行 SQL 层已不捞
                cycleService.openWindow(win.getCycleid(), win.getUnitid());
            } catch (Exception e) {
                //单行隔离：失败行下轮仍被 findDueOpen 捞到，自动重试
                log.warn("F5 自动开窗异常 cycle={} unit={} 留待下轮: {}",
                        win.getCycleid(), win.getUnitid(), e.getMessage());
            }
        }
    }

    /*--------------------------------- 车道③到点关窗 ---------------------------------*/

    private void laneDueClose(String now14) {
        List<PerfCycleWindow> dueWindows;
        try {
            dueWindows = windowMapper.findDueClose(now14);
        } catch (Exception e) {
            log.warn("F5 关窗候选查询异常，留待下轮: {}", e.getMessage());
            return;
        }
        for (PerfCycleWindow win : dueWindows) {
            try {
                //closeWindow 五步定格（未交 1→4/台账收口/系统票冻结/考核表 4→5），claim 0 行幂等
                cycleService.closeWindow(win.getCycleid(), win.getUnitid());
            } catch (Exception e) {
                log.warn("F5 自动关窗异常 cycle={} unit={} 留待下轮: {}",
                        win.getCycleid(), win.getUnitid(), e.getMessage());
            }
        }
    }

    /*--------------------------------- 车道④催办（D-78） ---------------------------------*/

    private void laneWarn(String now14) {
        List<PerfCycleWindow> openWindows;
        try {
            openWindows = windowMapper.listOpenForWarn();
        } catch (Exception e) {
            log.warn("F5 催办窗口查询异常，留待下轮: {}", e.getMessage());
            return;
        }
        //组实体一轮 IN 批量查同时装名称与组型（F7-S3 刀6 催办文案分流），防同批 ID 两次 N+1；
        //ID 全局唯一，map 跨周期复用
        List<PerfGroup> groups = loadGroupEntities(openWindows);
        Map<String, String> groupNames = groups.stream()
                .collect(Collectors.toMap(PerfGroup::getId, PerfGroup::getName, (a, b) -> a));
        Map<String, String> groupTypes = groups.stream()
                .filter(g -> g.getGrouptype() != null)
                .collect(Collectors.toMap(PerfGroup::getId, PerfGroup::getGrouptype, (a, b) -> a));
        Map<String, String> unitNames = loadUnitNames(openWindows);
        //一轮扫描内的本地缓存，防同周期多窗口 N+1 查 cycle/project
        Map<String, PerfCycle> cycleCache = new HashMap<>();
        Map<String, Integer> remindDaysCache = new HashMap<>();
        for (PerfCycleWindow win : openWindows) {
            try {
                PerfCycle cycle = cycleCache.computeIfAbsent(win.getCycleid(), cycleDao::findById);
                if (cycle == null) {
                    continue;
                }
                Integer days = remindDaysCache.computeIfAbsent(cycle.getProjectid(),
                        pid -> resolveRemindDays(pid));
                if (days == null) {
                    continue;//口径 B：未配置/0/坏 JSON=整个项目不催
                }
                //日期粒度（自然日）：窗止日期 -N 天的 000000 为催办带起点，定宽字符串比较
                String threshold = warnThreshold(win.getWinend(), days);
                if (now14.compareTo(threshold) < 0) {
                    continue;//尚未进入催办带
                }
                List<PerfEtask> candidates =
                        etaskMapper.findWarnCandidates(win.getCycleid(), win.getUnitid());
                if (candidates.isEmpty()) {
                    continue;
                }
                String groupName = nameOrId(groupNames, win.getGroupid());
                String unitName = nameOrId(unitNames, win.getUnitid());
                //F7-S3 刀6：共评组催办走"待填写/窗口将关闭"（窗口级标志，同窗口组型唯一）
                boolean shared = PerfGroupType.SHARED.equals(groupTypes.get(win.getGroupid()));
                //P8-3：逐行条件认领 0→1 防重保留，认领成功的评价人收齐后聚合发 1 条 WARN
                java.util.LinkedHashSet<String> warnedRaters = new java.util.LinkedHashSet<>();
                for (PerfEtask task : candidates) {
                    //条件认领 0→1：多实例/多轮只一行成功，0 行=被抢发，跳过且不计入名单
                    int claimed = etaskMapper.claimWarned(task.getId(), now14,
                            PerfScanConstants.SYSTEM_LOGIN);
                    if (claimed == 0) {
                        continue;
                    }
                    warnedRaters.add(task.getRaterkey());
                }
                eventEmitter.emitTaskWarn(cycle, groupName, unitName,
                        win.getWinend(), List.copyOf(warnedRaters), shared);
            } catch (Exception e) {
                log.warn("F5 催办处理异常 cycle={} unit={} 留待下轮: {}",
                        win.getCycleid(), win.getUnitid(), e.getMessage());
            }
        }
    }

    /** 读项目活表 WARNJSON（不入快照，改了立即生效）；项目缺失按不催处理 */
    private Integer resolveRemindDays(String projectId) {
        PerfProject project = projectDao.findById(projectId);
        if (project == null) {
            return null;
        }
        return PerfWarnJsonTool.parseRemindDays(project.getWarnjson());
    }

    /** 催办窗口涉及组一次 IN 批量查回实体（名称+组型同源，F7-S3 刀6 起供文案分流） */
    private List<PerfGroup> loadGroupEntities(List<PerfCycleWindow> windows) {
        List<String> ids = windows.stream().map(PerfCycleWindow::getGroupid)
                .filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        return groupDao.findByIds(ids);
    }

    private Map<String, String> loadUnitNames(List<PerfCycleWindow> windows) {
        List<String> ids = windows.stream().map(PerfCycleWindow::getUnitid)
                .filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return eunitDao.findByIds(ids).stream()
                .collect(Collectors.toMap(PerfEunit::getId, PerfEunit::getName, (a, b) -> a));
    }

    /** 名称 map 空安全取值：id 为 null 原样返 null；查不到名称兜底显示 ID */
    private static String nameOrId(Map<String, String> names, String id) {
        return id == null ? null : names.getOrDefault(id, id);
    }

    /**
     * 催办带起点：窗止（yyyyMMddHHmmss）取日期部分减 N 个自然日，拼当天 000000。
     * 跨月/跨年由 LocalDate 保证，边界由单测锁死。
     */
    static String warnThreshold(String winEnd14, int days) {
        LocalDate endDate = LocalDate.parse(winEnd14.substring(0, 8), D8);
        return endDate.minusDays(days).format(D8) + "000000";
    }
}
