package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.perf.dao.PerfRecalcRetryMapper;
import org.farm2.perf.domain.PerfRecalcRetry;
import org.farm2.perf.service.PerfRecalcRetryServiceInter;
import org.farm2.perf.timer.PerfScanConstants;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 重算失败重试队列服务（F5，D-82）。
 *
 * <p>退避：首次入队下次=+1 分钟；每次重试失败后次数+1，下次=+2^n 分钟（2/4/8/16）；
 * 第 5 次失败转待人工并释放 uk。全部跨 bean 调用，REQUIRES_NEW 经 Spring 代理生效。
 *
 * @author farm2-perf
 */
@Service
@Slf4j
public class PerfRecalcRetryServiceImpl implements PerfRecalcRetryServiceInter {

    private static final DateTimeFormatter D14 = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final PerfRecalcRetryMapper retryMapper;

    public PerfRecalcRetryServiceImpl(PerfRecalcRetryMapper retryMapper) {
        this.retryMapper = retryMapper;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void enqueue(String sheetId, String cycleId, String error) {
        try {
            String now = FarmTimeTool.getTimeDate14();
            //首次入队：RETRYCOUNT=0，1 分钟后首次重试（2^0）
            String nextTime = plusMinutes(now, 1);
            retryMapper.upsertEnqueue(FarmUUID.getUUID32(), sheetId, cycleId,
                    abbreviate(error), nextTime, now);
        } catch (Exception e) {
            //双保险：入队本身失败只记日志，绝不破坏 D-27"重算失败不外抛"承诺
            log.error("F5 重算失败入队异常 sheet={}", sheetId, e);
        }
    }

    @Override
    public List<PerfRecalcRetry> findDue() {
        return retryMapper.findDue(FarmTimeTool.getTimeDate14());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyRetryOutcome(String retryId) {
        PerfRecalcRetry latest = retryMapper.findRetryById(retryId);
        if (latest == null) {
            //重算成功路径已物理删行，无事发生
            return;
        }
        String now = FarmTimeTool.getTimeDate14();
        int newCount = (latest.getRetrycount() == null ? 0 : latest.getRetrycount()) + 1;
        if (newCount >= PerfScanConstants.MAX_RETRY) {
            retryMapper.markManual(retryId, now);
            log.warn("F5 重算重试 {} 次仍失败，转待人工 sheet={} error={}",
                    newCount, latest.getSheetid(), abbreviate(latest.getLasterror()));
            return;
        }
        //退避 2^n 分钟：n=1→2、2→4、3→8、4→16；错误摘要沿用行内值
        String nextTime = plusMinutes(now, 1 << newCount);
        retryMapper.incrementFailure(retryId, abbreviate(latest.getLasterror()), nextTime, now);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void clearOnSuccess(String sheetId) {
        retryMapper.deleteActiveBySheet(sheetId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteActiveByCycle(String cycleId) {
        retryMapper.deleteActiveByCycle(cycleId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAllByCycle(String cycleId) {
        retryMapper.deleteAllByCycle(cycleId);
    }

    /** 14 位时刻加分钟 */
    static String plusMinutes(String time14, long minutes) {
        return LocalDateTime.parse(time14, D14).plusMinutes(minutes).format(D14);
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= PerfScanConstants.ERROR_MAX_LEN
                ? text : text.substring(0, PerfScanConstants.ERROR_MAX_LEN);
    }
}
