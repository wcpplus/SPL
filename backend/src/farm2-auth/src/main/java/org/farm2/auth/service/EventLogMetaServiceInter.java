package org.farm2.auth.service;

/**
 * 事件日志元数据服务
 */
public interface EventLogMetaServiceInter {

    /**
     * 保存元数据（REQUIRES_NEW 独立事务：元数据写入失败不连累主表审计行）
     *
     * @param id      与事件日志ID同源
     * @param ctime   事件日志创建时间（冗余，供短期范围清理）
     * @param content 事件描述（可空）
     * @param params  事件参数JSON（可空）
     */
    void saveMeta(String id, String ctime, String content, String params);
}
