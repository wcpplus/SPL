package org.farm2.perf.service;

/**
 * 考核项目发布状态服务（PUB-1~PUB-10）。
 * 0 草稿 / 1 已发布；仅已发布项目可启动考核周期，方案配置保存后自动回草稿。
 *
 * @author farm2-perf
 */
public interface PerfProjectPubstateServiceInter {

    /**
     * 方案配置写口回草稿（PUB-2）：条件更新，已是草稿时零行影响。
     * 加入调用方事务（默认 REQUIRED），业务保存失败随之一并回滚。
     */
    void touchToDraft(String projectId);

    /**
     * 发布（PUB-5）：强制跑方案校验，error=0 才置已发布；有错误抛业务异常，
     * 前端凭异常消息后调 validate 拉取完整报告窗。已是发布态幂等放行。
     */
    void publish(String projectId);

    /**
     * 撤回发布（PUB-7）：不设硬条件，只拦新周期启动，在跑周期吃冻结快照不受影响。
     */
    void unpublish(String projectId);
}
