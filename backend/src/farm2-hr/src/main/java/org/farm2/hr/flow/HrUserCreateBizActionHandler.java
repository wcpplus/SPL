package org.farm2.hr.flow;

import org.farm2.flow.enums.FlowVariableType;
import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionOutput;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 创建用户业务动作（HR_USER_CREATE）：流程审批通过后自动建账号，供与 HR_ONBOARD 串联实现
 * "审批通过即入册"（无需先在用户管理手工建号、再办入职两步走）。
 *
 * <p><b>职责边界</b>：只建账号。定岗/入职事件/账号启用一律交后续 HR_ONBOARD
 * （onboard 收尾对非启用账号自动 enable）。建号固定为<strong>禁用态(STATE=0，
 * 用户字典显示"禁用"=从未启用的待入职号；注意平台手工停用写的是 8)</strong>、
 * 密码留空走系统默认参数（farm2.config.password.default），不暴露状态/密码参数
 * （避免审批通过但入职日前账号已可登录；明文密码不入流程变量快照）。
 *
 * <p><b>幂等（驳回重提同名场景）</b>：local_user 无 SRCKEY 列，无法像合同动作按实例锚定，
 * 改用业务特征判定——同名账号仅当"禁用态(0) 且无有效入职事件"时才认定为本流程此前的
 * 预建号，幂等复用并回带输出（复用时不更新预建号既有姓名/备注，需改名请在用户管理处理）；
 * 启用态/已入职=他人或已在册占用，硬失败走 error 边。
 * 并发同名由 farm2_local_user.LOGINNAME 唯一索引兜底，撞键后重查赢家再按本策略判定。
 *
 * <p>loginname 是新人尚不存在的账号，故用 S 型文本参数（不能用 U 型用户选择器）。
 *
 * @author SPL
 */
@Component
public class HrUserCreateBizActionHandler implements FlowBizActionHandler {

    public static final String ACTION_KEY = "HR_USER_CREATE";
    /** 输出 key（actionKey 命名空间） */
    public static final String OUT_LOGINNAME = ACTION_KEY + ".loginname";
    public static final String OUT_USERID = ACTION_KEY + ".userid";
    /** 新建账号固定禁用（用户字典 0=禁用；平台手工停用是 8），HR_ONBOARD 成功后自动启用 */
    public static final String STATE_DISABLED = "0";

    /** 登录名：2~64 位字母/数字/下划线/点/@/横杠（64=列长上限，超长在动作侧拦，不透到 DB 报错） */
    private static final Pattern LOGINNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_.@-]{2,64}$");
    /** 姓名列长 32、备注列长 512 */
    private static final int NAME_MAX = 32;
    private static final int NOTE_MAX = 512;

    private final LocalUserServiceInter localUserService;
    private final HrEmpLifecycleServiceInter lifecycleService;

    public HrUserCreateBizActionHandler(LocalUserServiceInter localUserService,
                                        HrEmpLifecycleServiceInter lifecycleService) {
        this.localUserService = localUserService;
        this.lifecycleService = lifecycleService;
    }

    @Override
    public String getActionKey() {
        return ACTION_KEY;
    }

    @Override
    public String getGroup() {
        return "人员管理";
    }

    @Override
    public String getTitle() {
        return "创建用户";
    }

    @Override
    public String getDescription() {
        return "按登录名/姓名创建禁用状态（待入职）账号与默认密码，输出登录名与用户ID供下游 HR_ONBOARD 绑定；"
                + "登录名已存在时仅当为禁用且未入职的预建号才幂等复用（复用不改既有姓名/备注），否则失败。"
                + "需串联入职动作后账号才启用";
    }

    @Override
    public List<FlowBizActionParam> getParams() {
        return List.of(
                new FlowBizActionParam("loginname", true, FlowVariableType.STRING,
                        "登录名（S型文本，新人尚不存在不能用人员选择；字母/数字/_ . @ -，2位以上）"),
                new FlowBizActionParam("name", true, FlowVariableType.STRING, "员工姓名"),
                new FlowBizActionParam("orgid", false, FlowVariableType.ORG,
                        "所属机构（选填；串联入职时会被入职机构覆盖）"),
                new FlowBizActionParam("note", false, FlowVariableType.STRING, "备注"));
    }

    @Override
    public List<FlowBizActionOutput> getOutputs() {
        //注：loginname 声明 U 型是为了设计器变量树/发布校验把它当"人员"供下游 userkey 参数绑定；
        //当前引擎回写 flow_variable 时按 Java 值推断 vtype（String→S），不看此处声明，属引擎层已知口径
        //（设计/发布/运行期装配均不看运行值 vtype，绑定可用；若将来按运行 vtype 过滤 U 变量需引擎统一）
        return List.of(
                new FlowBizActionOutput(OUT_LOGINNAME, FlowVariableType.USER,
                        "新建/复用账号的登录名（下游入职动作的员工参数绑此输出）"),
                new FlowBizActionOutput(OUT_USERID, FlowVariableType.STRING, "新建/复用账号的用户ID"));
    }

    @Override
    public FlowBizActionResult execute(FlowBizActionContext ctx) {
        Map<String, Object> params = ctx.getParams() == null ? Map.of() : ctx.getParams();
        String loginname = text(params, "loginname");
        String name = text(params, "name");
        String orgid = text(params, "orgid");
        String note = text(params, "note");

        if (loginname == null || !LOGINNAME_PATTERN.matcher(loginname).matches()) {
            throw new RuntimeException("登录名非法（须2位以上字母/数字/下划线/点/@/横杠）:" + loginname);
        }
        if (name == null || name.isBlank()) {
            throw new RuntimeException("员工姓名不能为空（登录名:" + loginname + "）");
        }
        if (name.length() > NAME_MAX) {
            throw new RuntimeException("员工姓名超长（上限" + NAME_MAX + "字）:" + loginname);
        }
        if (note != null && note.length() > NOTE_MAX) {
            throw new RuntimeException("备注超长（上限" + NOTE_MAX + "字）:" + loginname);
        }

        LocalUser exist = localUserService.getLocalUserByLoginName(loginname);
        if (exist != null) {
            return reuseOrThrow(exist);
        }

        LocalUser user = new LocalUser();
        user.setLoginname(loginname);
        user.setName(name);
        user.setType("1");
        //固定禁用（0），HR_ONBOARD 执行时自动启用
        user.setState(STATE_DISABLED);
        //密码留空→insertLocalUserEntity 自动取系统默认密码
        user.setOrgid(orgid);
        user.setNote(note);
        LocalUser saved;
        try {
            saved = localUserService.insertLocalUserEntity(user);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            //并发兜底：两个流程实例同时建同名号，库级唯一索引挡住败者；重查赢家按策略A判定
            LocalUser winner = localUserService.getLocalUserByLoginName(loginname);
            if (winner != null) {
                return reuseOrThrow(winner);
            }
            throw new RuntimeException("登录名并发创建冲突，请重试:" + loginname, e);
        }
        Map<String, Object> outputs = new LinkedHashMap<>();
        outputs.put(OUT_LOGINNAME, saved.getLoginname());
        outputs.put(OUT_USERID, saved.getId());
        return FlowBizActionResult.ok(
                "用户账号创建完成（禁用待入职，入职动作执行后启用）：" + name + "(" + loginname + ")", outputs);
    }

    /** 策略A：仅"禁用且从未入职"的预建号可幂等复用；可用态/已入职=占用，硬失败走 error 边 */
    private FlowBizActionResult reuseOrThrow(LocalUser exist) {
        String loginname = exist.getLoginname();
        HrEmpLifecycle onboardEvent = lifecycleService.findActiveEvent(loginname, "1");
        boolean preCreated = STATE_DISABLED.equals(exist.getState()) && onboardEvent == null;
        if (!preCreated) {
            throw new RuntimeException("登录名已被现有账号占用（可用中或已办过入职），不能自动建号:" + loginname);
        }
        Map<String, Object> outputs = new LinkedHashMap<>();
        outputs.put(OUT_LOGINNAME, exist.getLoginname());
        outputs.put(OUT_USERID, exist.getId());
        return FlowBizActionResult.ok("登录名已存在禁用且未入职的预建账号，幂等复用：" + loginname, outputs);
    }

    /** 参数取值：null（选填未映射）保持 null；字符串 trim 后空白归一为 null；禁止 String.valueOf(null) */
    private String text(Map<String, Object> params, String key) {
        Object value = params.get(key);
        if (value == null) {
            return null;
        }
        String s = String.valueOf(value).trim();
        return s.isEmpty() ? null : s;
    }
}
