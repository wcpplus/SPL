package org.farm2.openplatform.api;

import org.farm2.openplatform.dto.TpCheckin;
import org.farm2.openplatform.dto.TpOrg;
import org.farm2.openplatform.dto.TpUser;
import org.farm2.openplatform.enums.TpSource;

import java.util.List;

/**
 * 开放平台数据处理器（调用方实现）
 * <p>
 * 模块只取数、不落库：调用方实现本接口，把数据比对/写入自己的业务表。
 * 三个方法均为 default，调用方只关心哪类数据就覆写哪个。
 * <p>
 * 约定：
 * <ul>
 *     <li>机构/人员为<b>全量快照</b>：调用方需与本地比对，"本地有、远端无" = 离职/删除 → 软删。</li>
 *     <li>打卡为<b>时间窗流水</b>：存在重复投递（时间窗重叠），调用方按幂等键
 *     {@code (SOURCE, EXUSERID, CHECKINTIME, CHECKINTYPE)} 做 upsert。</li>
 *     <li>回调内抛异常不会中断模块主流程，异常记入事件日志。</li>
 * </ul>
 *
 * @author farm2-openplatform
 */
public interface OpenApiDataHandle {

    /**
     * 机构（部门）全量快照
     *
     * @param src  渠道
     * @param orgs 机构列表
     */
    default void onOrgs(TpSource src, List<TpOrg> orgs) {
    }

    /**
     * 人员全量快照
     *
     * @param src   渠道
     * @param users 人员列表
     */
    default void onUsers(TpSource src, List<TpUser> users) {
    }

    /**
     * 打卡流水（时间窗）
     *
     * @param src     渠道
     * @param records 打卡流水
     */
    default void onCheckins(TpSource src, List<TpCheckin> records) {
    }
}
