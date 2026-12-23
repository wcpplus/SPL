package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * F6-5 数据池保留期清理服务（A8 拍板独立组件）。
 *
 * <p>口径（施工方案 §4.7）：按注册行 RETAINDAYS 以 <b>RECEIVETIME</b>（非 OCCURDATE，
 * 防错杀窗口外迟到数据）为基准物理删超期池行；STATE 无关节（有效/作废行同删）；
 * 软删注册行（STATE=9）名下池行一并兼扫（F6-1 遗留挂账③）。
 *
 * <p>逐注册行隔离：单行异常只 warn 不中断其他注册行清理；每注册行按 {@link #BATCH} 分批
 * 循环删除到不足一批即清完，避免大事务长锁。物理删不逐行审计（回收站级联同口径），
 * 整体删除量走日志与返回值，保留期治理事实在注册行 RETAINDAYS 配置本身可溯。
 *
 * <p>注册行已物理删但池行残留（理论上 purge 已级联，纯防御）：不猜保留期，跳过并 warn。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfDataRetainService {

    /** 单批删除上限（施工方案 §4.7：批 50 单行隔离） */
    static final int BATCH = 50;
    private static final DateTimeFormatter FMT_14 = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final PerfDataValueDao valueDao;
    private final PerfDataRegisterDao registerDao;

    public PerfDataRetainService(PerfDataValueDao valueDao, PerfDataRegisterDao registerDao) {
        this.valueDao = valueDao;
        this.registerDao = registerDao;
    }

    /** 扫描入口（扫描器 SYSTEM 上下文内调用）：返本轮物理删除总行数 */
    public int purgeExpired() {
        return purgeExpiredAt(FarmTimeTool.getTimeDate14());
    }

    /**
     * 可注入当前时刻的内核（yyyyMMddHHmmss），单测确定性驱动；
     * 截止点=当前时刻减注册行保留天数，RECEIVETIME 早于截止点即超期。
     */
    int purgeExpiredAt(String now14) {
        List<String> registerIds = valueDao.listDistinctRegisterIds();
        if (registerIds == null || registerIds.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.parse(now14, FMT_14);
        int total = 0;
        for (String registerId : registerIds) {
            try {
                total += purgeOneRegister(registerId, now);
            } catch (Exception e) {
                //单行隔离：本注册行下轮还会被 DISTINCT 清单捞到重试，不影响其他注册行
                log.warn("F6-5 保留期清理单注册行异常，留待下轮: register={} {}", registerId, e.getMessage());
            }
        }
        if (total > 0) {
            log.info("F6-5 保留期清理完成：扫描注册行 {} 个，物理删超期池行 {} 行", registerIds.size(), total);
        }
        return total;
    }

    private int purgeOneRegister(String registerId, LocalDateTime now) {
        PerfDataRegister register = registerDao.findById(registerId);
        if (register == null) {
            //注册行已物理删的残留池行：purge 级联本应清掉，不猜保留期，留日志待人工核对
            log.warn("F6-5 保留期清理遇到无注册行的池行数据，跳过: register={}", registerId);
            return 0;
        }
        int retainDays = register.getRetaindays() == null
                ? PerfDataConstants.RETAIN_DAYS_DEFAULT : register.getRetaindays();
        String cutoff = now.minusDays(retainDays).format(FMT_14);

        int deleted = 0;
        while (true) {
            int batch = valueDao.deleteExpiredByRegister(registerId, cutoff, BATCH);
            deleted += batch;
            if (batch < BATCH) {
                break;
            }
        }
        if (deleted > 0) {
            log.info("F6-5 保留期清理 register={} retainDays={} cutoff={} 物理删 {} 行",
                    registerId, retainDays, cutoff, deleted);
        }
        return deleted;
    }
}
