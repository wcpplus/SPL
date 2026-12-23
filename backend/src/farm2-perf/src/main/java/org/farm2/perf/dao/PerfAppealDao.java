package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.AppealCountRow;
import org.farm2.perf.domain.PerfAppeal;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/**
 * 申诉工单数据访问（P5-R3）。通用 CRUD 走 SuperDao 反射，条件 SQL 委托 PerfAppealMapper。
 *
 * @author farm2-perf
 */
@Repository
public class PerfAppealDao extends SuperDao {

    @Autowired
    private PerfAppealMapper perfAppealMapper;

    private static final String TABLE_NAME = "PERF_APPEAL";
    private static final String PRIMARY_KEY = "ID";

    public PerfAppeal findById(String id) {
        return perfAppealMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfAppeal entity) {
        insert(perfAppealMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfAppeal entity) {
        update(perfAppealMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public List<PerfAppeal> listMine(String login, String cycleId) {
        return perfAppealMapper.listMine(login, cycleId);
    }

    public PerfAppeal findMineById(String id, String login) {
        return perfAppealMapper.findMineById(id, login);
    }

    public int withdrawSelf(String id, String login, String now, String editor) {
        return perfAppealMapper.withdrawSelf(id, login, now, editor);
    }

    public int countOpenBySheet(String sheetId) {
        return perfAppealMapper.countOpenBySheet(sheetId);
    }

    /** 批量考核表未办结工单数（我的绩效列表富化，一次 GROUP BY）。 */
    public List<AppealCountRow> countOpenBySheets(Collection<String> sheetIds) {
        return perfAppealMapper.countOpenBySheets(sheetIds);
    }

    public int countPendingBefore(String sheetId, String ctime, String id) {
        return perfAppealMapper.countPendingBefore(sheetId, ctime, id);
    }

    public List<PerfAppeal> listByCycle(String cycleId) {
        return perfAppealMapper.listByCycle(cycleId);
    }

    /** R3d 刀3 发布闸：周期内未办结工单（1/2/3 态），按提交时间升序。 */
    public List<PerfAppeal> listOpenByCycle(String cycleId) {
        return perfAppealMapper.listOpenByCycle(cycleId);
    }

    /** R3d 删周期级联：物理清空该周期全部申诉工单（日志/快照块/附件由服务层先清）。 */
    public int deleteByCycleId(String cycleId) {
        return perfAppealMapper.deleteByCycleId(cycleId);
    }

    /** R3c 保存草稿：四谓词条件 UPDATE，0 行=状态/属主/编辑版本已变，服务层翻中文冲突。 */
    public int saveDraft(String id, String login, Integer expectedEditRev,
                         String metaJson, Integer draftRev, String now, String editor) {
        return perfAppealMapper.saveDraft(id, login, expectedEditRev, metaJson, draftRev, now, editor);
    }

    /** R3c 退回受理：回 1 态＋释放通道/处理人＋清草稿＋EDITREV+1，四谓词 0 行=冲突。 */
    public int returnToPending(String id, String login, Integer expectedEditRev,
                               String now, String editor) {
        return perfAppealMapper.returnToPending(id, login, expectedEditRev, now, editor);
    }

    /** R3c 办结：申诉单行 FOR UPDATE（锁序第三级，等待后当前读，禁止用预读状态）。 */
    public PerfAppeal lockById(String id) {
        return perfAppealMapper.lockById(id);
    }

    /** R3c 办结：2/3→4 收口（释放通道/清草稿/写办结时间意见版本/EDITREV+1），五谓词 0 行=冲突。 */
    public int finishAppeal(String id, String login, Integer expectedEditRev,
                            String result, String versionId, String now, String editor) {
        return perfAppealMapper.finishAppeal(id, login, expectedEditRev, result, versionId, now, editor);
    }

    /** R3b 物理删除工单本身（仅 purge 端点；SuperMapper 通用 DELETE BY ID）。 */
    public void physicalDelete(String id) {
        perfAppealMapper.deleteById(TABLE_NAME, id);
    }

    /** R3b 分派：1→2 并占 WORKGUARD（撞 uk 抛 DuplicateKeyException，服务层翻中文）。 */
    public int assignPending(String id, String resolverKey, String resolverName, String now, String editor) {
        return perfAppealMapper.assignPending(id, resolverKey, resolverName, now, editor);
    }

    /** R3b 改派：旧处理人谓词条件更新，0 行=状态/属主已变。 */
    public int reassignWritable(String id, String oldKey, String newKey, String newName,
                                String now, String editor) {
        return perfAppealMapper.reassignWritable(id, oldKey, newKey, newName, now, editor);
    }

    /** R3b 改派草稿归档后清场（3→2，DRAFTEDITREV+1）。 */
    public int clearDraftForReassign(String id, String now, String editor) {
        return perfAppealMapper.clearDraftForReassign(id, now, editor);
    }

    /** 终止 1 态简路径（DESK 作废/STOP 强停共用，来源由 cancelSource 入参）。 */
    public int cancelPending(String id, String cancelSource, String reason, String now, String editor) {
        return perfAppealMapper.cancelPending(id, cancelSource, reason, now, editor);
    }

    /** 终止 2/3 态（清草稿+释放 WORKGUARD+DRAFTEDITREV+1；DESK/STOP 共用）。 */
    public int cancelWritable(String id, String cancelSource, String reason, String now, String editor) {
        return perfAppealMapper.cancelWritable(id, cancelSource, reason, now, editor);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfAppealMapper, query,
                generateSelectFields(PerfAppeal.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfAppealMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
