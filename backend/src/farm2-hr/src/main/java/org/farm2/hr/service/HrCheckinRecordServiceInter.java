package org.farm2.hr.service;

import org.farm2.hr.domain.HrCheckinRecord;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 考勤查询（天级：一人一天一条）
 * <p>
 * 数据由开放平台接入层取数（钉钉/企业微信），farm2-hr 每日定时同步按
 * {@code (SOURCE, EXUSERID, WORKDATE)} 幂等 upsert 写入，本服务只提供查询与字典翻译，
 * 不提供写入路径（手工改动会被下一轮同步覆盖）。
 *
 * @author farm2-hr
 */
public interface HrCheckinRecordServiceInter {

    /** 关键字过滤（配合 DataQuery#setRuleAsSql("default", …)，值按 ALL 模糊）：员工姓名/登录名/第三方用户ID/打卡地点/当日状态 */
    String KEYWORD_FILTER_SQL = "and (B.NAME like ? or B.LOGINNAME like ? or A.EXUSERID like ? "
            + "or A.LOCATION like ? or A.DAYSTATUS like ?)";

    /** 按主键取单条 */
    HrCheckinRecord getCheckinById(String id);

    /** 取列表（不分页） */
    List<HrCheckinRecord> getCheckins(DataQuery query);

    /** 分页查询（联查员工与机构，含渠道字典翻译） */
    DataResult searchCheckin(DataQuery query);

    /** 计数 */
    int getCheckinNum(DataQuery query);

    /** 计数（兼容通用命名） */
    int getNum(DataQuery query);
}
