package org.farm2.hr.flow;

import org.apache.commons.lang3.StringUtils;
import org.farm2.flow.enums.FlowVariableType;
import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionOutput;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.luser.dto.ContactCollectResult;
import org.farm2.luser.dto.LocalContactDto;
import org.farm2.luser.service.LocalContactsServiceInter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 收集联系方式业务动作（v0.17.0）：把流程表单中的手机/邮箱/座机/QQ/微信/钉钉
 * 经"参数映射"写入目标用户的联系方式台账。
 *
 * <p><b>参数模式选型</b>：目标是 farm2_local_contacts 固定表固定列，选静态 {@link #getParams()}
 * 固定行（与入职/建合同同形态，选型判据见 docs/2-开发指南/开发规范/SPL工作流节点开发规范.md §5.0）。
 * 一个动作支持一次收集多种类型：映射了哪种写哪种，全未映射/全空则中止流程；
 * 同一类型同值已存在时该条跳过（不报错），该用户该类型尚无任何联系方式时首条自动成为首选。
 *
 * <p>写入复用 {@link LocalContactsServiceInter#collect}（用户行锁 + 类型/格式校验全套）；
 * 幂等锚 = SRCKEY('FLW:'+实例ID+':'+runToken(jobId:stepNo))，同一作业同一步骤崩溃重入整批跳过；
 * 同一实例放多个收集节点（步骤号不同）或并行支路各收集一人互不碰撞。
 *
 * @author farm2-hr
 */
@Component
public class HrContactsCollectBizActionHandler implements FlowBizActionHandler {

    public static final String ACTION_KEY = "HR_CONTACTS_COLLECT";
    /** 来源键前缀（幂等锚）：FLW:实例ID:作业ID:步骤号——同一步骤重跑值稳定（崩溃重入幂等），
     * 同一流程实例放多个收集节点（或并行支路各收集一人）步骤号不同，互不碰撞 */
    public static final String SRC_PREFIX = "FLW:";
    /** 输出 key（actionKey 命名空间） */
    public static final String OUT_CREATED_IDS = ACTION_KEY + ".createdIds";
    public static final String OUT_CREATED_COUNT = ACTION_KEY + ".createdCount";

    /** 参数名 → MODEL 类型码（声明顺序即配置窗展示顺序：常用类型在前） */
    private static final String[][] PARAM_MODELS = {
            {"mobile", "MOBILE"},
            {"email", "EMAIL"},
            {"telephone", "TELEPHONE"},
            {"qq", "QQ"},
            {"wechat", "WECHAT"},
            {"dingtalk", "DINGTALK"},
    };

    private static final String[] MODEL_LABELS = {"手机", "邮箱", "座机", "QQ", "微信", "钉钉"};

    private final LocalContactsServiceInter localContactsService;

    public HrContactsCollectBizActionHandler(LocalContactsServiceInter localContactsService) {
        this.localContactsService = localContactsService;
    }

    @Override
    public String getActionKey() {
        return ACTION_KEY;
    }

    @Override
    public String getGroup() {
        //v0.19 分组拆分：账号与人员主数据类动作归"人员管理"，人事事件/合同类留"人事管理"
        return "人员管理";
    }

    @Override
    public String getTitle() {
        return "收集联系方式";
    }

    @Override
    public String getDescription() {
        return "把流程表单的手机/邮箱/座机/QQ/微信/钉钉写入目标用户联系方式（行锁+格式校验），"
                + "映射哪种写哪种，全未映射中止流程；同类型同值已存在则跳过，该类型首条自动设为首选；"
                + "同实例重复执行幂等跳过。";
    }

    @Override
    public List<FlowBizActionParam> getParams() {
        List<FlowBizActionParam> params = new ArrayList<>();
        params.add(new FlowBizActionParam("userkey", true, FlowVariableType.USER, "目标用户（登录名）"));
        for (int i = 0; i < PARAM_MODELS.length; i++) {
            params.add(new FlowBizActionParam(PARAM_MODELS[i][0], false, FlowVariableType.STRING,
                    MODEL_LABELS[i] + "号码/地址（映射表单文本字段）"));
        }
        return params;
    }

    @Override
    public List<FlowBizActionOutput> getOutputs() {
        return List.of(
                new FlowBizActionOutput(OUT_CREATED_IDS, FlowVariableType.STRING, "新建联系方式行ID（逗号分隔）"),
                new FlowBizActionOutput(OUT_CREATED_COUNT, FlowVariableType.NUMBER, "新建条数（幂等重入为0）"));
    }

    @Override
    public FlowBizActionResult execute(FlowBizActionContext ctx) {
        Map<String, Object> params = ctx.getParams() == null ? Map.of() : ctx.getParams();
        String userkey = text(params, "userkey");
        if (StringUtils.isBlank(userkey)) {
            throw new IllegalStateException("收集联系方式：目标用户未映射");
        }
        //映射了且非空白的类型才收集；全空=表单没填或节点没配，严格中止不留半成品
        List<LocalContactDto> items = new ArrayList<>();
        for (String[] pm : PARAM_MODELS) {
            String value = text(params, pm[0]);
            if (StringUtils.isNotBlank(value)) {
                LocalContactDto item = new LocalContactDto();
                item.setModel(pm[1]);
                item.setContact(value.trim());
                items.add(item);
            }
        }
        if (items.isEmpty()) {
            throw new IllegalStateException("收集联系方式：手机/邮箱/座机/QQ/微信/钉钉至少需要映射并填写一项");
        }
        //幂等锚含 runToken(jobId:stepNo)：同一步骤崩溃重入幂等，同实例多个收集节点不互相跳过
        String srckey = SRC_PREFIX + ctx.getInstanceId() + ":" + ctx.getRunToken();
        ContactCollectResult result = localContactsService.collect(userkey.trim(), items, srckey);
        Map<String, Object> outputs = new LinkedHashMap<>();
        outputs.put(OUT_CREATED_IDS, String.join(",", result.getCreatedIds()));
        outputs.put(OUT_CREATED_COUNT, result.getCreatedIds().size());
        if (result.isIdempotentHit()) {
            return FlowBizActionResult.ok(
                    "联系方式已收集过（流程实例重复执行，幂等跳过），既有行 " + result.getExistingIds().size() + " 条",
                    outputs);
        }
        return FlowBizActionResult.ok(
                "联系方式收集完成：新建 " + result.getCreatedIds().size() + " 条"
                        + (result.getSkippedModels().isEmpty() ? ""
                        : "，同值跳过 " + result.getSkippedModels().size() + " 条"),
                outputs);
    }

    /** 参数取值：null（选填未映射）保持 null；禁止 String.valueOf(null) */
    private String text(Map<String, Object> params, String key) {
        Object value = params.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
