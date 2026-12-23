package org.farm2.openplatform.api;

import org.farm2.openplatform.dto.TpCheckin;
import org.farm2.openplatform.dto.TpOrg;
import org.farm2.openplatform.dto.TpResult;
import org.farm2.openplatform.dto.TpTimeWindow;
import org.farm2.openplatform.dto.TpUser;
import org.farm2.openplatform.enums.TpSource;

/**
 * 开放平台接入层对外接口（钉钉 / 企业微信统一口径）
 * <p>
 * 设计口径（v0.0.6）：
 * <ul>
 *     <li><b>纯拉取</b>：不提供订阅推送、回调端点、游标；分页在模块内闭环，调用方只拿到完整列表。</li>
 *     <li><b>机构/人员=全量快照</b>：调用方与本地数据比对落库（新增/更新/软删离职），天然自愈。</li>
 *     <li><b>打卡=时间窗流水</b>：按时间区间取"打卡流水"（非考勤结果汇总），调用方按天聚合后 upsert。</li>
 *     <li><b>零业务落库</b>：本模块不建业务表、不写业务数据，谁调用谁处理数据。</li>
 *     <li><b>无定时、无运维</b>：调度由调用方（当前为 farm2-hr）负责，本接口只被动提供取数。</li>
 * </ul>
 * 跨模块 SPI 演进规则：<b>只增不改</b>，新增能力请新增方法而非修改既有签名。
 *
 * @author farm2-openplatform
 */
public interface OpenApiServiceInter {

    /**
     * 拉取全量机构（部门）快照
     *
     * @param src 渠道
     * @return 全部机构（分页已闭环）；渠道未启用时返回空结果
     */
    TpResult<TpOrg> listOrgs(TpSource src);

    /**
     * 拉取全量人员快照
     *
     * @param src 渠道
     * @return 全部人员（分页已闭环）；渠道未启用时返回空结果
     */
    TpResult<TpUser> listUsers(TpSource src);

    /**
     * 拉取打卡流水（按时间窗）
     *
     * @param src    渠道
     * @param window 时间窗（模块内部按重叠窗口补齐边界，避免漏数）
     * @return 时间窗内的打卡流水（打卡级，调用方按天聚合）；渠道未启用时返回空结果
     */
    TpResult<TpCheckin> listCheckins(TpSource src, TpTimeWindow window);

    /**
     * 注册数据处理器（模块拉到数据后回调到位数据）
     *
     * @param handler 处理器
     */
    void registerHandler(OpenApiDataHandle handler);

    /**
     * 注销数据处理器
     *
     * @param handler 处理器
     */
    void unregisterHandler(OpenApiDataHandle handler);
}
