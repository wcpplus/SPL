package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrCheckinRecord;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 考勤记录（天级：一人一天一条）
 * <p>
 * 注意：不提供物理删除方法，HR 表一律逻辑删（STATE='9'）。
 *
 * @author farm2-hr
 */
@Repository
public class HrCheckinRecordDao extends SuperDao {
    @Autowired
    private HrCheckinRecordMapper hrCheckinRecordMapper;
    private static String TABLE_NAME = "HR_CHECKIN_RECORD";
    private static String PRIMARY_KEY = "ID";

    public HrCheckinRecord findById(String id) {
        return hrCheckinRecordMapper.findById(TABLE_NAME, id);
    }

    /**
     * 按天级幂等键查唯一记录
     *
     * @param source   来源渠道
     * @param exuserid 第三方用户ID
     * @param workdate 归属日期 yyyyMMdd
     * @return 记录，无则返回 null
     */
    public HrCheckinRecord findByDayKey(String source, String exuserid, String workdate) {
        return hrCheckinRecordMapper.findByDayKey(TABLE_NAME, source, exuserid, workdate);
    }

    public void insert(HrCheckinRecord entity) {
        insert(hrCheckinRecordMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrCheckinRecord entity) {
        update(hrCheckinRecordMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /**
     * 列表联查：join 用户表（姓名/登录名）与机构表（机构名）。
     * 规则列名必须带 A./B. 前缀（DBRule 强制 toUpperCase）。
     *
     * @param query 查询条件
     * @return 分页结果
     */
    public DataResult queryData(DataQuery query) {
        return queryData(hrCheckinRecordMapper, query,
                generateSelectFields(HrCheckinRecord.class, "A").getTitles()
                        + ", B.NAME AS EMPNAME, B.LOGINNAME AS EMPLOGINNAME, B.ORGID AS ORGID"
                        + ", C.NAME AS ORGNAME",
                addAlias(TABLE_NAME, "A")
                        + " left join FARM2_LOCAL_USER AS B on A.USERKEY=B.LOGINNAME"
                        + " left join FARM2_LOCAL_ORG AS C on B.ORGID=C.ID");
    }

    public int countData(DataQuery query) {
        return countData(hrCheckinRecordMapper, query, addAlias(TABLE_NAME, "A"));
    }
}