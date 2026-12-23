package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.dao.HrCheckinRecordDao;
import org.farm2.hr.domain.HrCheckinRecord;
import org.farm2.hr.service.HrCheckinRecordServiceInter;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 考勤日记录
 * <p>
 * 只读服务：写入由开放平台取数 + farm2-hr 天级聚合同步负责（幂等 upsert），手工维护会与同步冲突。
 *
 * @author farm2-hr
 */
@Service
@Slf4j
public class HrCheckinRecordServiceImpl implements HrCheckinRecordServiceInter {

    /** 允许前端传入的固定规则 key（其余一律拒绝，避免被当列名拼进 SQL） */
    private static final Set<String> ALLOWED_KEYS = Set.of(
            "DEFAULT", "USERKEY", "ORGID", "SOURCE", "DAYSTATUS",
            "WORKDATE_FROM", "WORKDATE_TO");

    /** 排序白名单（join 富化列不在 SQL，排序会 unknown-column） */
    private static final Set<String> SORTABLE_FIELDS = Set.of(
            "CHECKINTIME", "WORKDATE", "RECEIVETIME", "CTIME", "ID");

    /** 逻辑删除状态（HR 表软删口径） */
    private static final String STATE_DELETED = "9";

    /** 来源渠道中文名 */
    private static final Map<String, String> SOURCE_NAMES = Map.of(
            "WECOM", "企业微信", "DINGTALK", "钉钉");

    @Autowired
    private HrCheckinRecordDao hrCheckinRecordDao;
    @Autowired
    private LocalOrgDao localOrgDao;

    @Override
    public HrCheckinRecord getCheckinById(String id) {
        return hrCheckinRecordDao.findById(id);
    }

    @Override
    public List<HrCheckinRecord> getCheckins(DataQuery query) {
        return hrCheckinRecordDao.queryData(query.setCount(false)).getData(HrCheckinRecord.class);
    }

    @Override
    public DataResult searchCheckin(DataQuery query) {
        //1. 规则白名单（fail-closed）
        for (QueryRule rule : query.getRules()) {
            if (rule instanceof DBRule dbRule && !ALLOWED_KEYS.contains(dbRule.getKey())) {
                throw new RuntimeException(I18n.msg("打卡流水不支持的查询条件:?", dbRule.getKey()));
            }
        }
        //2. 取走维度规则（default 关键字留给 setRuleAsSql；维度不能以裸列名流入 SQL）
        String userkey = takeRule(query, "USERKEY");
        String orgid = takeRule(query, "ORGID");
        String source = takeRule(query, "SOURCE");
        String dayStatus = takeRule(query, "DAYSTATUS");
        String workDateFrom = takeRule(query, "WORKDATE_FROM");
        String workDateTo = takeRule(query, "WORKDATE_TO");

        //3. 排序白名单 + 默认归属日期倒序（最近的在前）
        query.getSorts().removeIf(sort -> sort.getField() == null
                || !SORTABLE_FIELDS.contains(sort.getField().toUpperCase()));
        query.addDefaultSort(new DBSort("WORKDATE", DBSort.SORT_TYPE.DESC));

        //4. 基础规则：排除软删
        query.addRule(new DBRule("A.STATE", STATE_DELETED, "<>"));
        if (StringUtils.isNotBlank(userkey)) {
            query.addRule(new DBRule("A.USERKEY", userkey.trim(), "="));
        }
        if (StringUtils.isNotBlank(orgid)) {
            LocalOrg org = localOrgDao.findById(orgid.trim());
            FarmExceptionUtils.throwNullEx(org, I18n.msg("机构不存在:?", orgid));
            query.addRule(new SqlRule(" and (C.TREECODE like ?)", org.getTreecode() + "%"));
        }
        //来源渠道（多选逗号串 → IN）
        if (StringUtils.isNotBlank(source)) {
            query.addRule(new WhereInRule("A.SOURCE", new HashSet<>(splitValues(source))));
        }
        //当日状态（标签串，模糊匹配：如“迟到”命中“迟到,出差”）
        if (StringUtils.isNotBlank(dayStatus)) {
            query.addRule(new DBRule("A.DAYSTATUS", dayStatus.trim(), "LIKE"));
        }
        //归属日期区间（yyyyMMdd，字典序即可比大小）
        if (StringUtils.isNotBlank(workDateFrom)) {
            query.addRule(new DBRule("A.WORKDATE", workDateFrom.trim(), ">="));
        }
        if (StringUtils.isNotBlank(workDateTo)) {
            query.addRule(new DBRule("A.WORKDATE", workDateTo.trim(), "<="));
        }

        //5. join 联查（考勤日记录 A × 用户 B × 机构 C）
        DataResult result = hrCheckinRecordDao.queryData(query);
        //6. 当前页富化：渠道中文名（区分钉钉/企业微信）
        enrichRows(result);
        return result;
    }

    @Override
    public int getCheckinNum(DataQuery query) {
        return hrCheckinRecordDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return hrCheckinRecordDao.countData(query);
    }

    /** 当前页富化：渠道中文名（区分钉钉/企业微信） */
    private void enrichRows(DataResult result) {
        List<Map<String, Object>> rows = result.getData();
        if (rows == null || rows.isEmpty()) {
            return;
        }
        for (Map<String, Object> row : rows) {
            row.put("SOURCENAME", SOURCE_NAMES.getOrDefault(str(row.get("SOURCE")), str(row.get("SOURCE"))));
        }
    }

    /** 取走指定规则的值（并从查询中移除，避免裸列名流入 SQL） */
    private String takeRule(DataQuery query, String key) {
        Object value = query.getRuleValue(key);
        query.removeRule(key);
        return value == null ? null : String.valueOf(value);
    }

    /** 逗号串拆值（去空白），空串返回空列表 */
    private List<String> splitValues(String raw) {
        List<String> values = new ArrayList<>();
        for (String part : raw.split(",")) {
            if (StringUtils.isNotBlank(part)) {
                values.add(part.trim());
            }
        }
        return values;
    }

    /** 取字符串值（null → 空串） */
    private String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
