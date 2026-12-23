package org.farm2.flow.engine;

/**
 * 作业租约已失效：worker 在 ENTER/FINISH 时按 WORKERTOKEN 更新作业返回 0 行
 * （通常因执行超时被扫描器回收、改由新 worker 认领）。
 *
 * <p>属正常的并发回收信号，worker 收到后应静默退出、不做重试（重试归新认领者）。
 *
 * @author SPL
 */
public class StaleLeaseException extends RuntimeException {
    public StaleLeaseException(String message) {
        super(message);
    }
}
