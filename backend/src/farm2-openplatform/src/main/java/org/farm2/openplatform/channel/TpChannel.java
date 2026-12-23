package org.farm2.openplatform.channel;

import org.farm2.openplatform.dto.TpCheckin;
import org.farm2.openplatform.dto.TpOrg;
import org.farm2.openplatform.dto.TpTimeWindow;
import org.farm2.openplatform.dto.TpUser;
import org.farm2.openplatform.enums.TpSource;

import java.util.List;

/**
 * 渠道实现契约（钉钉 / 企业微信共用一套）
 * <p>
 * 语义约定（两渠道一致，由契约测试保证）：
 * <ul>
 *     <li>{@link #listOrgs()} / {@link #listUsers()}：返回<b>全量</b>快照，分页已在实现内部闭环；</li>
 *     <li>{@link #listCheckins(TpTimeWindow)}：返回时间窗内的<b>打卡流水</b>（非考勤结果汇总）；</li>
 *     <li>时间统一为 {@code yyyyMMddHHmmss} / {@code yyyyMMdd}，时区 Asia/Shanghai。</li>
 * </ul>
 *
 * @author farm2-openplatform
 */
public interface TpChannel {

    /**
     * 渠道
     *
     * @return 渠道
     */
    TpSource source();

    /**
     * 渠道是否启用（参数开关）
     *
     * @return 是否启用
     */
    boolean enabled();

    /**
     * 拉取全量机构（部门）
     *
     * @return 机构列表
     */
    List<TpOrg> listOrgs();

    /**
     * 拉取全量人员
     *
     * @return 人员列表
     */
    List<TpUser> listUsers();

    /**
     * 拉取打卡流水（时间窗）
     *
     * @param window 时间窗
     * @return 打卡流水
     */
    List<TpCheckin> listCheckins(TpTimeWindow window);
}
