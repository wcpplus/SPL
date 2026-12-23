package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrContract;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 劳动合同台账
 *
 * @author farm2-hr
 */
@Repository
public class HrContractDao extends SuperDao {
    @Autowired
    private HrContractMapper hrContractMapper;
    private static String TABLE_NAME = "HR_CONTRACT";
    private static String PRIMARY_KEY = "ID";

    public HrContract findById(String id) {
        return hrContractMapper.findById(TABLE_NAME, id);
    }

    public void insert(HrContract entity) {
        insert(hrContractMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrContract entity) {
        update(hrContractMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 同员工同编号的有效行 id（编号唯一校验；excludeId 编辑场景排除自身），无重复返回 null */
    public String findDupId(String userkey, String ctno, String excludeId) {
        return hrContractMapper.findDupId(TABLE_NAME, userkey, ctno, excludeId);
    }

    /** 到期提醒候选（ID/USERKEY/CTNO/CTEND/EMPNAME），扫描器按档位判缺后逐行处理 */
    public java.util.List<java.util.Map<String, Object>> findExpiringCandidates(String today, String day60, int limit) {
        return hrContractMapper.findExpiringCandidates(TABLE_NAME, today, day60, limit);
    }

    /** 按来源键查有效合同行（D10 幂等锚）；无行返回 null */
    public HrContract findBySrckey(String srckey) {
        return hrContractMapper.findBySrckey(TABLE_NAME, srckey);
    }

    /**
     * 30 天到期聚合（去重人数 + 最早到期日），行键 CNT/NEAREST；
     * 员工集合为空直接返回 0/null，不生成非法 IN ()。
     */
    public java.util.Map<String, Object> countExpiring30d(String today, String day30,
                                                          java.util.Collection<String> userkeys) {
        if (userkeys == null || userkeys.isEmpty()) {
            //HashMap 允许 null 值：空窗口 NEAREST 必须为 null（Map.of 不接受 null）
            java.util.Map<String, Object> empty = new java.util.HashMap<>();
            empty.put("CNT", 0L);
            empty.put("NEAREST", null);
            return empty;
        }
        return hrContractMapper.countExpiring30d(TABLE_NAME, today, day30, userkeys);
    }

    /** 60 天到期合同份数（按份）；员工集合为空返回 0 */
    public int countExpiring60dByContract(String today, String day60,
                                          java.util.Collection<String> userkeys) {
        if (userkeys == null || userkeys.isEmpty()) {
            return 0;
        }
        return hrContractMapper.countExpiring60dByContract(TABLE_NAME, today, day60, userkeys);
    }

    /**
     * 台账联查：join 用户表（姓名/登录名/机构/头像等身份列），机构名经 B 别名透出。
     * 规则列名必须带 A./B. 前缀（DBRule 强制 toUpperCase）。
     */
    public DataResult queryData(DataQuery query) {
        return queryData(hrContractMapper, query,
                generateSelectFields(HrContract.class, "A").getTitles()
                        + ", B.NAME AS EMPNAME, B.LOGINNAME AS EMPLOGINNAME, B.PHOTOID AS PHOTOID"
                        + ", B.TYPE AS EMPTYPE, B.STATE AS EMPSTATE, B.LOGINTIME AS LOGINTIME"
                        + ", B.NOTE AS EMPNOTE, B.ORGID AS ORGID, C.NAME AS ORGNAME",
                addAlias(TABLE_NAME, "A")
                        + " left join FARM2_LOCAL_USER AS B on A.USERKEY=B.LOGINNAME"
                        + " left join FARM2_LOCAL_ORG AS C on B.ORGID=C.ID");
    }

    public int countData(DataQuery query) {
        return countData(hrContractMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
