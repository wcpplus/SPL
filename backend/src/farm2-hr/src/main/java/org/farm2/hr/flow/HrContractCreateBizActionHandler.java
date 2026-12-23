package org.farm2.hr.flow;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.flow.enums.FlowVariableType;
import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionOutput;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.form.service.impl.FormFieldType;
import org.farm2.hr.domain.HrContract;
import org.farm2.hr.service.HrContractServiceInter;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 创建劳动合同业务动作（D10）：把流程表单字段经"参数映射"写入合同台账新行。
 *
 * <p><b>参数模式选型</b>：合同是固定 schema 独立表（hr_contract 列固定、不随表单模板变化），
 * 选静态 {@link #getParams()} 固定行（与入职/转正同形态），不用动态字段映射
 * （动态映射服务于"写入目标字段集合随已发布表单变化、用户挑着写"的场景，如员工档案）。
 * 选型判据见 docs/2-开发指南/开发规范/SPL工作流节点开发规范.md §5.0 参数模式选择。
 *
 * <p>附件（ctfiles）用静态参数的<strong>多值标记</strong>（multiType=附件字段类型，v0.16.0 引入）：
 * 引擎把表单附件字段的 JSON 数组文本解码为 List 传入，本动作序列化为 CTFILES 并随
 * insertContractEntity 注册到 (HR_CONTRACT, 合同行ID)——文件同时保留 FLOW_INSTANCE 注册，
 * 引用计数双归属。
 *
 * <p>写入复用 {@link HrContractServiceInter#insertContractEntity}（行锁/行级校验/审计全套）；
 * 幂等锚=SRCKEY('FLW:'+实例ID) 按实例全表查重——崩溃重入跳过不重复建行。
 *
 * @author farm2-hr
 */
@Component
public class HrContractCreateBizActionHandler implements FlowBizActionHandler {

    public static final String ACTION_KEY = "HR_CONTRACT_CREATE";
    /** 来源键前缀（幂等锚）：FLW:实例ID */
    public static final String SRC_PREFIX = "FLW:";
    /** 输出 key（actionKey 命名空间） */
    public static final String OUT_CONTRACT_ID = ACTION_KEY + ".contractId";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HrContractServiceInter hrContractService;

    public HrContractCreateBizActionHandler(HrContractServiceInter hrContractService) {
        this.hrContractService = hrContractService;
    }

    @Override
    public String getActionKey() {
        return ACTION_KEY;
    }

    @Override
    public String getGroup() {
        return "人事管理";
    }

    @Override
    public String getTitle() {
        return "创建劳动合同";
    }

    @Override
    public String getDescription() {
        return "把流程表单字段写入合同台账新行（行锁+校验），输出合同行ID；同实例重复执行幂等跳过。"
                + "必填参数未映射将中止流程；到期日期留空=无固定期限；合同附件可选映射（多值附件字段）";
    }

    @Override
    public List<FlowBizActionParam> getParams() {
        return List.of(
                new FlowBizActionParam("userkey", true, FlowVariableType.USER, "员工登录名"),
                new FlowBizActionParam("cttype", true, FlowVariableType.STRING, "合同类型（字典项key）"),
                new FlowBizActionParam("ctno", true, FlowVariableType.STRING, "合同编号"),
                new FlowBizActionParam("ctstart", true, FlowVariableType.STRING, "签订/起始日期"),
                new FlowBizActionParam("ctend", false, FlowVariableType.STRING, "到期日期（空=无固定期限）"),
                new FlowBizActionParam("ctfiles", false, FlowVariableType.STRING,
                        "合同附件（流程表单的附件字段，多选）", FormFieldType.FILE),
                new FlowBizActionParam("ctnote", false, FlowVariableType.STRING, "备注"));
    }

    @Override
    public List<FlowBizActionOutput> getOutputs() {
        return List.of(new FlowBizActionOutput(OUT_CONTRACT_ID, FlowVariableType.STRING,
                "新建合同行ID（下游连线条件/变量可引用）"));
    }

    @Override
    public FlowBizActionResult execute(FlowBizActionContext ctx) {
        Map<String, Object> params = ctx.getParams() == null ? Map.of() : ctx.getParams();
        String srckey = SRC_PREFIX + ctx.getInstanceId();
        //幂等：同实例已建过合同行（崩溃重入/重复执行）→ 跳过并回带已有行 ID
        HrContract exist = hrContractService.getContractBySrckey(srckey);
        if (exist != null) {
            return FlowBizActionResult.ok("合同已存在（流程实例重复执行，幂等跳过）：" + exist.getCtno(),
                    Map.of(OUT_CONTRACT_ID, exist.getId()));
        }
        HrContract contract = new HrContract();
        contract.setUserkey(text(params, "userkey"));
        contract.setCttype(text(params, "cttype"));
        contract.setCtno(text(params, "ctno"));
        contract.setCtstart(text(params, "ctstart"));
        contract.setCtend(text(params, "ctend"));
        contract.setCtnote(text(params, "ctnote"));
        //附件多值参数（引擎已解码为 List<String>）：序列化为 CTFILES JSON，随 insertContractEntity 注册到合同行
        Object files = params.get("ctfiles");
        if (files instanceof List<?> list && !list.isEmpty()) {
            try {
                contract.setCtfiles(MAPPER.writeValueAsString(list));
            } catch (Exception e) {
                throw new IllegalStateException("合同附件参数序列化失败", e);
            }
        }
        contract.setSrckey(srckey);
        HrContract saved = hrContractService.insertContractEntity(contract);
        Map<String, Object> outputs = new LinkedHashMap<>();
        outputs.put(OUT_CONTRACT_ID, saved.getId());
        return FlowBizActionResult.ok("劳动合同创建完成：" + contract.getCtno(), outputs);
    }

    /** 参数取值：null（选填未映射）保持 null，交由 Service 归一（如到期日→NONE）；禁止 String.valueOf(null) */
    private String text(Map<String, Object> params, String key) {
        Object value = params.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
