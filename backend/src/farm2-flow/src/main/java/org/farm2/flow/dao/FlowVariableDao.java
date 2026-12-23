package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.enums.FlowVariableType;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 上下文变量
 *
 * @author SPL
 */
@Repository
public class FlowVariableDao extends SuperDao {
    @Autowired
    private FlowVariableMapper flowVariableMapper;
    private static final String TABLE_NAME = "FLOW_VARIABLE";

    /**
     * 批量 upsert（同 INSTANCEID+VKEY 覆盖）。骨架字段在此统一填充。
     *
     * @param instanceId 归属实例（必填；工厂产出的变量行不带实例 id，在此统一绑定）
     */
    public void upsert(String instanceId, List<FlowRuntimeVariable> variables) {
        if (variables == null || variables.isEmpty()) {
            return;
        }
        if (instanceId == null || instanceId.isBlank()) {
            throw new RuntimeException("上下文变量必须归属某个流程实例");
        }
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String userkey = user == null ? null : user.getLoginname();
        String now = FarmTimeTool.getTimeDate14();
        for (FlowRuntimeVariable v : variables) {
            FarmUUID.to(v, "ID");
            v.setInstanceid(instanceId);
            v.setCtime(now);
            v.setEtime(now);
            v.setState("1");
            v.setCuserkey(userkey);
            v.setEuserkey(userkey);
            if (v.getVtype() == null) {
                v.setVtype(FlowVariableType.STRING);
            }
            v.setVvalue(stripMb4(v.getVvalue()));
        }
        flowVariableMapper.upsertBatch(TABLE_NAME, variables);
    }

    /**
     * 剔除 4 字节 UTF-8 字符（emoji 等增补平面字符，codePoint>0xFFFF）：
     * 库表字符集为 utf8（3 字节上限），此类字符直接落库报 1366 Incorrect string value。
     * 统一在变量写入口过滤（AI 返回/表单输入/决策值均经此），emoji 在流程变量中无业务语义。
     */
    private static String stripMb4(String value) {
        if (value == null) {
            return null;
        }
        return value.codePoints().filter(cp -> cp <= 0xFFFF)
                .collect(StringBuilder::new,
                        StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }

    /** 实例全部有效变量（引擎推进/条件求值载入） */
    public List<FlowRuntimeVariable> findValidByInstance(String instanceid) {
        return queryData(flowVariableMapper, DataQuery.getInstance()
                        .addRule(new DBRule("INSTANCEID", instanceid, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false).setPageSizeAll(),
                generateSelectFields(FlowRuntimeVariable.class, "A").getTitles(),
                addAlias(TABLE_NAME, "A")).getData(FlowRuntimeVariable.class);
    }

    /** 删除实例下全部上下文变量（试运行清理用） */
    public void deleteByInstance(String instanceid) {
        flowVariableMapper.delete(TABLE_NAME,
                List.of(new DBRule("INSTANCEID", instanceid, "=")));
    }
}
