package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.Set;

/**
 * 流程实例
 *
 * @author SPL
 */
@Repository
public class FlowInstanceDao extends SuperDao {
    @Autowired
    private FlowInstanceMapper flowInstanceMapper;
    private static final String TABLE_NAME = "FLOW_INSTANCE";
    private static final String PRIMARY_KEY = "ID";

    public FlowRuntimeInstance findById(String id) {
        return flowInstanceMapper.findById(TABLE_NAME, id);
    }

    public void insert(FlowRuntimeInstance entity) {
        insert(flowInstanceMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FlowRuntimeInstance entity) {
        update(flowInstanceMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 按 id 物理删实例（试运行清理用） */
    public void deleteById(String id) {
        flowInstanceMapper.deleteById(TABLE_NAME, id);
    }

    /**
     * 办理并发护栏：实例仍运行停留在该节点时抢占成功。
     */
    public boolean casTouchForComplete(String id, String nodeid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String userkey = user == null ? null : user.getLoginname();
        return flowInstanceMapper.casTouch(TABLE_NAME, id, nodeid, now(), userkey) == 1;
    }

    /**
     * 定时触发护栏：实例仍运行停留在该 TIMER 节点时抢占成功。
     */
    public boolean casTouchForTimer(String id, String nodeid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String userkey = user == null ? null : user.getLoginname();
        return flowInstanceMapper.casTouchForTimer(TABLE_NAME, id, nodeid, now(), userkey) == 1;
    }

    /** 办理后重渲染标题 */
    public void updateTitle(String id, String title) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        flowInstanceMapper.updateTitle(TABLE_NAME, id, title, now(),
                user == null ? null : user.getLoginname());
    }

    /** 进入人工等待节点 */
    public void updateCurrentNode(String id, String nodeid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        flowInstanceMapper.updateCurrentNode(TABLE_NAME, id, nodeid, now(),
                user == null ? null : user.getLoginname());
    }

    /**
     * 办结并固化结果文本。
     * @param resultText 结果模板渲染文本（可空=前端回退结束节点名）
     */
    public void complete(String id, String resultText) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        flowInstanceMapper.complete(TABLE_NAME, id, now(), resultText,
                now(), user == null ? null : user.getLoginname());
    }

    /** 置异常 */
    public void markError(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        flowInstanceMapper.markError(TABLE_NAME, id, now(),
                user == null ? null : user.getLoginname());
    }

    /** 管理员停止（STATE=4 取消终态）；返回 false=实例已不在运行中（并发护栏） */
    public boolean cancel(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowInstanceMapper.cancel(TABLE_NAME, id, now(), now(),
                user == null ? null : user.getLoginname()) == 1;
    }

    private String now() {
        return org.farm2.tools.time.FarmTimeTool.getTimeDate14();
    }

    /**
     * 按状态集合计数（流程删除保护：flowkey 下存在运行中/异常实例时拒删）。
     * 排除 DEBUG 试运行实例（与实例管理列表同口径；试运行实例随流程删除级联物理删，
     * 见 FlowInstanceServiceInter.clearDebugInstances）
     */
    public int countByFlowkeyAndStates(String flowkey, Set<String> states) {
        return countData(flowInstanceMapper, DataQuery.getInstance()
                .addRule(new DBRule("FLOWKEY", flowkey, "="))
                .addRule(new DBRule("DEBUG", "1", "!="))
                .addRule(new WhereInRule("STATE", states)), addAlias(TABLE_NAME, "A"));
    }

    public DataResult queryData(DataQuery query) {
        return queryData(flowInstanceMapper, query,
                generateSelectFields(FlowRuntimeInstance.class, "A").getTitles(),
                addAlias(TABLE_NAME, "A"));
    }

    /** 某流程的全部试运行实例（DEBUG=1，含已办结；FLOWKEY 锚定，快照版本被删也能定位） */
    public java.util.List<FlowRuntimeInstance> findDebugByFlowkey(String flowkey) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("FLOWKEY", flowkey, "="))
                        .addRule(new DBRule("DEBUG", "1", "="))
                        .setCount(false).setPageSizeAll())
                .getData(FlowRuntimeInstance.class);
    }

    public int countData(DataQuery query) {
        return countData(flowInstanceMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
