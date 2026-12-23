package org.farm2.flow.service.impl;

import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowNode;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.enums.FlowVersionState;
import org.farm2.form.face.FormRefFace;
import org.farm2.form.face.FormRefInfo;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link FormRefFace} 的 flow 模块实现：上报表单被流程节点参数引用的明细。
 * 匹配口径=flow_node.PARAS 含 "formKey":"<KEY>"（JSON 闭合引号保证精确）；
 * 任意流程、任意版本状态（草稿/发布/历史）的引用都计入——历史版本是冻结快照，引用同样有效。
 * （依赖方向：farm2-flow → farm2-form，与蓝图 ChunkKnowFaceImpl 一致）
 *
 * @author SPL
 */
@Service
public class FlowFormRefFaceImpl implements FormRefFace {

    @Autowired
    private FlowNodeDao flowNodeDao;
    @Autowired
    private FlowVersionDao flowVersionDao;
    @Autowired
    private FlowDefineDao flowDefineDao;

    @Override
    public List<FormRefInfo> getRefs(String formkey) {
        List<FlowNode> nodes = flowNodeDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("PARAS", "\"formKey\":\"" + formkey + "\"", "like"))
                        .setCount(false).setPageSizeAll())
                .getData(FlowNode.class);
        //按版本去重（同版本多节点引用同一表单只报一处），保持命中顺序
        Map<String, FormRefInfo> byVersion = new LinkedHashMap<>();
        for (FlowNode node : nodes) {
            if (byVersion.containsKey(node.getVersionid())) {
                continue;
            }
            FlowVersion version = flowVersionDao.findById(node.getVersionid());
            if (version == null) {
                continue;
            }
            FlowDefine define = flowDefineDao.findById(version.getDefineid());
            String flowName = define == null ? version.getDefineid() : define.getName();
            String versionLabel = version.getVersion() != null && version.getVersion() > 0
                    ? "v" + version.getVersion() : "草稿";
            byVersion.put(node.getVersionid(), new FormRefInfo("流程",
                    flowName + "（" + versionLabel + "·" + stateName(version.getState()) + "）"));
        }
        return new ArrayList<>(byVersion.values());
    }

    private String stateName(String state) {
        if (FlowVersionState.PUBLISHED.equals(state)) {
            return "当前发布";
        }
        if (FlowVersionState.HISTORY.equals(state)) {
            return "历史";
        }
        return "草稿";
    }
}
