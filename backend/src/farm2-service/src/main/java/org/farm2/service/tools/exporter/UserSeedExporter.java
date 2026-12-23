package org.farm2.service.tools.exporter;

import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.model.SeedRef;
import org.farm2.service.tools.model.SeedWarning;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户导出：用户行 + 角色绑定行（farm2_auth_userrole，按 USERKEY=登录名关联）
 * + 人员数据级联（hr_emp_position 任职 / hr_emp_manager 汇报关系 / hr_emp_lifecycle 生命周期 /
 * hr_emp_profile_value 档案值，同按 USERKEY=登录名关联，只带 STATE='1' 有效行——开箱迁移当前态，
 * 纠错旧行/历史作废不搬；不级联则目标库员工管理全员"未入职"）。
 * 密码口径：不导出源环境密文，统一重置为系统默认密码（farm2.config.password.default，
 * 与"用户管理-重置密码"同口径），ENCODE 同步置为加密器型号。
 * 引用声明：挂靠机构（包内含则满足，否则 preview 警示）+ 角色（走级联角色开关）
 * + 任职岗位（包内含岗位行则满足，否则警示可勾选岗位导出项）+ 汇报对象（USER_LOGIN，可勾选用户导出项）。
 * 档案值 TEMPLATEID 锚定源环境发布版本（跨库必悬挂，不登记；读取按 FIELDKEY 同名匹配 HR_EMP_PROFILE 表单）。
 */
@Component
public class UserSeedExporter implements SeedExporter {

    private static final String TABLE = "farm2_local_user";
    private static final String USERROLE = "farm2_auth_userrole";
    private static final String EMP_POSITION = "hr_emp_position";
    private static final String EMP_MANAGER = "hr_emp_manager";
    private static final String EMP_LIFECYCLE = "hr_emp_lifecycle";
    private static final String PROFILE_VALUE = "hr_emp_profile_value";
    /** 系统默认密码参数 key（与 LocalUserController.defaultpassword 同口径） */
    private static final String DEFAULT_PASSWORD_KEY = "farm2.config.password.default";

    private final SeedTableReader reader;
    private final FarmParameterInter farmParameter;

    public UserSeedExporter(SeedTableReader reader, FarmParameterInter farmParameter) {
        this.reader = reader;
        this.farmParameter = farmParameter;
    }

    @Override
    public String getKey() {
        return "user";
    }

    @Override
    public String getTitle() {
        return "用户";
    }

    @Override
    public int getOrder() {
        return 32;
    }

    @Override
    public List<SeedOption> options() {
        return reader.all(TABLE).stream()
                .filter(row -> !"9".equals(String.valueOf(row.get("STATE"))))
                .map(row -> new SeedOption(String.valueOf(row.get("ID")),
                        String.valueOf(row.get("NAME")), String.valueOf(row.get("LOGINNAME"))))
                .toList();
    }

    @Override
    public SeedCollectResult collect(Set<String> selectedIds) {
        SeedCollectResult result = new SeedCollectResult();
        List<Map<String, Object>> users = reader.byIds(TABLE, selectedIds);
        if (users.isEmpty()) {
            return result;
        }
        FarmPasswordEncoder encoder = new FarmPasswordEncoder();
        String defaultPassword = farmParameter.getStringParameter(DEFAULT_PASSWORD_KEY);
        for (Map<String, Object> user : users) {
            // 密码统一重置为系统默认密码（不导出源环境密文哈希）
            user.put("PASSWORD", encoder.encodeDbPassword(defaultPassword));
            user.put("ENCODE", encoder.getEncodeModelName());
            result.addRow(TABLE, user);
            String name = String.valueOf(user.get("NAME"));
            addRef(result, "ORG", user.get("ORGID"), "用户「" + name + "」挂靠机构");
            Object loginName = user.get("LOGINNAME");
            if (loginName == null || String.valueOf(loginName).isBlank()) {
                continue;
            }
            for (Map<String, Object> roleRel : reader.whereEq(USERROLE, "USERKEY", loginName)) {
                result.addRow(USERROLE, roleRel);
                addRef(result, "ROLE_ID", roleRel.get("ROLEID"), "用户「" + name + "」角色绑定");
            }
            // 人员数据级联：任职（岗位引用）/ 汇报关系（上级=登录名引用）/ 生命周期 / 档案值
            for (Map<String, Object> row : activeRows(reader.whereEq(EMP_POSITION, "USERKEY", loginName))) {
                result.addRow(EMP_POSITION, row);
                addRef(result, "POSITION", row.get("POSITIONID"), "用户「" + name + "」任职岗位");
            }
            for (Map<String, Object> row : activeRows(reader.whereEq(EMP_MANAGER, "USERKEY", loginName))) {
                result.addRow(EMP_MANAGER, row);
                addRef(result, "USER_LOGIN", row.get("MANAGERKEY"), "用户「" + name + "」汇报对象");
            }
            for (Map<String, Object> row : activeRows(reader.whereEq(EMP_LIFECYCLE, "USERKEY", loginName))) {
                result.addRow(EMP_LIFECYCLE, row);
            }
            for (Map<String, Object> row : activeRows(reader.whereEq(PROFILE_VALUE, "USERKEY", loginName))) {
                result.addRow(PROFILE_VALUE, row);
            }
        }
        result.getWarnings().add(new SeedWarning("INFO", "USER_PASSWORD", "",
                "导出用户密码已统一重置为系统默认密码（" + DEFAULT_PASSWORD_KEY + "），共 " + users.size() + " 个账号"));
        return result;
    }

    private void addRef(SeedCollectResult result, String kind, Object refId, String label) {
        if (refId != null && !String.valueOf(refId).isBlank()
                && !"NONE".equals(String.valueOf(refId))) {
            result.getRefs().add(new SeedRef(kind, String.valueOf(refId), label));
        }
    }

    /** 只带 STATE='1' 有效行（开箱迁移=当前态；纠错旧行/作废历史不搬） */
    private static List<Map<String, Object>> activeRows(List<Map<String, Object>> rows) {
        return rows.stream().filter(r -> "1".equals(String.valueOf(r.get("STATE")))).toList();
    }
}
