package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfEtaskDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/**
 * F4 过程数据两族服务（check-in/keyevent）共用的硬校验公共件。
 *
 * <p>硬条收口在此、单测集中覆盖：①考核表有效性+员工属主条；
 * ②双白名单写门禁（审查 M1：CSTATE∈{2,3,4} 且 SSTATE∈{1,2,3,4}）；
 * ③评分窗 view 通道的评价人属主+匿名拒绝双硬条；④业务日期严格日历+周期区间校验。
 *
 * @author farm2-perf
 */
@Component
public class PerfProcessGuard {

    /**
     * 严格模式定宽日期：默认 SMART 会把 20260230 这类伪日期"纠正"成 0228 而不报错，
     * STRICT + uuuu 让非法日历日直接抛 DateTimeParseException。
     */
    private static final DateTimeFormatter D8 = DateTimeFormatter.ofPattern("uuuuMMdd")
            .withResolverStyle(ResolverStyle.STRICT);

    private final PerfSheetDao sheetDao;
    private final PerfCycleDao cycleDao;
    private final PerfEtaskDao etaskDao;

    public PerfProcessGuard(PerfSheetDao sheetDao, PerfCycleDao cycleDao, PerfEtaskDao etaskDao) {
        this.sheetDao = sheetDao;
        this.cycleDao = cycleDao;
        this.etaskDao = etaskDao;
    }

    /** 考核表存在且骨架有效，否则抛业务异常 */
    public PerfSheet requireActiveSheet(String sheetId) {
        if (sheetId == null || sheetId.isBlank()) {
            throw new RuntimeException("考核表 ID 不能为空");
        }
        PerfSheet sheet = sheetDao.findById(sheetId.trim());
        if (sheet == null || !PerfProcessConstants.STATE_ACTIVE.equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在或已失效");
        }
        return sheet;
    }

    /** 员工自助硬条：只能操作本人考核表（sheet.OBJKEY=登录人） */
    public void requireOwned(PerfSheet sheet, String loginname) {
        if (!loginname.equals(sheet.getObjkey())) {
            throw new RuntimeException("只能操作本人考核表的过程沟通");
        }
    }

    /**
     * 双白名单写门禁：周期 CSTATE∈{2,3,4} 且考核表 SSTATE∈{1,2,3,4}。
     * SSTATE=5（关窗定格）/9（特殊处理）、CSTATE=1（未启动）/8（强停）一律拒写。
     */
    public void requireWritable(PerfSheet sheet) {
        requireWritableCycle(sheet);
    }

    /**
     * 同 {@link #requireWritable(PerfSheet)}，并返回周期实体供调用方做区间类附加校验
     * （keyevent 的事件发生日必须落在周期 BEGINDATE~ENDDATE 内）。
     */
    public PerfCycle requireWritableCycle(PerfSheet sheet) {
        PerfCycle cycle = cycleDao.lockById(sheet.getCycleid());
        if (cycle == null || !PerfProcessConstants.STATE_ACTIVE.equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在或已失效");
        }
        if (!PerfProcessConstants.WRITABLE_CSTATES.contains(cycle.getCstate())) {
            throw new RuntimeException("当前考核周期状态不允许登记过程数据（仅确认中/待开窗/评价中可写）");
        }
        if (!PerfProcessConstants.WRITABLE_SSTATES.contains(sheet.getSstate())) {
            throw new RuntimeException("当前考核表状态不允许登记过程数据（已定格或特殊处理的表只读）");
        }
        return cycle;
    }

    /**
     * 评分窗 view 通道硬条：etask 有效、非匿名、登录人就是评价人。
     * 匿名拒绝是后端纵深防御——前端隐藏分区之外，直调 view 端点同样挡住。
     */
    public PerfEtask requireViewEtask(String etaskId, String loginname) {
        if (etaskId == null || etaskId.isBlank()) {
            throw new RuntimeException("评价任务 ID 不能为空");
        }
        PerfEtask etask = etaskDao.findById(etaskId.trim());
        if (etask == null || !PerfProcessConstants.STATE_ACTIVE.equals(etask.getState())) {
            throw new RuntimeException("评价任务不存在或已失效");
        }
        if (PerfProcessConstants.STATE_ACTIVE.equals(etask.getAnonymous())) {
            throw new RuntimeException("匿名评价任务不提供过程数据查看");
        }
        if (!loginname.equals(etask.getRaterkey())) {
            throw new RuntimeException("只能查看本人评价任务对应的过程数据");
        }
        return etask;
    }

    /**
     * 业务日期归一+校验（check-in/keyevent 共用）：空白取登记当天；
     * 非空必须 8 位合法日历日（STRICT 拒绝 20260230 这类伪日期）且落在周期 BEGINDATE~ENDDATE 内。
     * 定宽字符串字典序即时间序，直接 compareTo 做区间比较。
     */
    public String normalizeDateInCycle(String date8, PerfCycle cycle) {
        if (date8 == null || date8.isBlank()) {
            return FarmTimeTool.getTimeDate14().substring(0, 8);
        }
        String date = date8.trim();
        if (date.length() != PerfProcessConstants.EVENTDATE_LEN) {
            throw new RuntimeException("日期必须为 8 位（yyyyMMdd）");
        }
        try {
            LocalDate.parse(date, D8);
        } catch (DateTimeParseException e) {
            throw new RuntimeException("不是合法日历日期：" + date);
        }
        if (cycle.getBegindate() != null && date.compareTo(cycle.getBegindate()) < 0) {
            throw new RuntimeException("日期不能早于考核周期开始日 " + cycle.getBegindate());
        }
        if (cycle.getEnddate() != null && date.compareTo(cycle.getEnddate()) > 0) {
            throw new RuntimeException("日期不能晚于考核周期结束日 " + cycle.getEnddate());
        }
        return date;
    }
}
