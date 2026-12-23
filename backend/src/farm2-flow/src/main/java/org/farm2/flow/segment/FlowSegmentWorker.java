package org.farm2.flow.segment;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowSegmentJobDao;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.engine.FlowEngine;
import org.farm2.flow.engine.FlowEngineResult;
import org.farm2.flow.engine.StaleLeaseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 自动推进作业 worker：认领 → 建合成用户上下文 → 引擎推进段。
 *
 * <p>异常分三类处理：
 * <ul>
 *   <li>{@link StaleLeaseException}：租约被回收，静默退出（新认领者接管）；</li>
 *   <li>引擎内已处理的业务失败（失败边）不逃逸；</li>
 *   <li>其它系统性异常逃逸：退避重试，超限置实例异常。</li>
 * </ul>
 * finally 清理安全上下文，防线程复用串身份。
 *
 * @author SPL
 */
@Component
public class FlowSegmentWorker {
    private static final Logger log = LoggerFactory.getLogger(FlowSegmentWorker.class);
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    @Autowired
    private FlowSegmentJobDao jobDao;
    @Autowired
    private FlowEngine engine;

    public void run(String jobId) {
        FlowSegmentJob loaded = jobDao.findById(jobId);
        if (loaded == null) {
            return;
        }
        String opKey = loaded.getOperatorkey();
        //合成用户上下文（worker 线程无请求线程的 ThreadLocal；审计/留痕靠它）
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(opKey);
        synth.setName(loaded.getOperatorname() == null ? opKey : loaded.getOperatorname());
        synth.setType("9");//接口/系统触发（非管理员）
        FarmUserContextLoader.put(synth);

        //凭证=UUID（36 字符，WORKERTOKEN varchar64 足够；只须唯一，不拼作业 ID）
        String token = UUID.randomUUID().toString();
        try {
            String now = FlowSegmentConstants.now14();
            //认领（0→1）：0 行=已被他人认领/未到时刻
            if (jobDao.claim(jobId, now, token, FlowSegmentConstants.lease14(), opKey) == 0) {
                return;
            }
            loaded.setState("1");
            loaded.setWorkertoken(token);
            loaded.setLeaseexpiretime(FlowSegmentConstants.lease14());
            FlowEngineResult result = engine.runSegment(loaded);
            if (result == FlowEngineResult.ERROR) {
                log.warn("自动推进段以异常结束: job={} instance={}", jobId, loaded.getInstanceid());
            }
        } catch (StaleLeaseException e) {
            //租约被回收：静默退出
        } catch (Throwable t) {
            log.warn("自动推进段系统性异常，尝试重试: job={} {}", jobId, t.getMessage());
            handleFailure(jobId, token, opKey, t);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 系统性异常：写原因 + 计数 + 退避，超限置实例异常 + 作业失败。
     * 覆盖两种时机：STATE=0（认领 claim 本身失败）与 STATE=1（认领后执行失败）；已结束(2/3)则退出。
     */
    private void handleFailure(String jobId, String token, String opKey, Throwable t) {
        FlowSegmentJob fresh = jobDao.findById(jobId);
        if (fresh == null) {
            return;
        }
        String state = fresh.getState();
        //认领失败(STATE=0) / 执行失败(STATE=1) 都要记录；已结束或被处置则交给他人
        if (!"0".equals(state) && !"1".equals(state)) {
            return;
        }
        String reason = t.getMessage() == null || t.getMessage().isBlank()
                ? t.getClass().getSimpleName() : t.getMessage();
        //截断到 LASTFAILREASON(1014) 容量：错误处理路径不能再因原因过长二次截断、掩盖原始错误
        if (reason.length() > 1000) {
            reason = reason.substring(0, 1000);
        }
        int nextRetry = (fresh.getRetrycount() == null ? 0 : fresh.getRetrycount()) + 1;
        String now = FlowSegmentConstants.now14();
        if (nextRetry > FlowSegmentConstants.RETRY_MAX) {
            String msg = "自动处理重试超限：" + reason;
            engine.failInstanceForSegment(fresh, msg);
            jobDao.markFailed(jobId, now, opKey, msg);
            return;
        }
        String nextRuntime = LocalDateTime.now()
                .plusSeconds(FlowSegmentConstants.backoffSeconds(nextRetry)).format(FMT);
        if ("1".equals(state)) {
            //已认领：带 token 校验回 0（0 行=租约被回收）
            jobDao.requeue(jobId, now, opKey, token, nextRuntime, nextRetry, reason);
        } else {
            //认领阶段失败：作业仍 STATE=0，直接记原因/次数，不静默吞错
            jobDao.noteClaimFailure(jobId, now, opKey, nextRuntime, nextRetry, reason);
        }
    }
}
