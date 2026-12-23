package org.farm2.service.tools.support;

import org.farm2.service.tools.model.SeedCollectResult;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

/**
 * 级联收集器：按引用键把字典实体（含字典项）与角色（含权限行/类别行）收入包中。
 * 字典锚点=dicentity.KEYID（form_field.DICID 存 KEYID）；角色引用有两种口径：
 * ROLE_ID=farm2_auth_role.ID（hr_position_role.ROLEID）、ROLE_KEY=角色 KEYID
 * （SCOPEKEYS/办理人 assigneeKeys/emsg RECEIVERKEY），两种都要能命中。
 */
@Component
public class CascadeSeedCollectors {

    private final SeedTableReader reader;

    public CascadeSeedCollectors(SeedTableReader reader) {
        this.reader = reader;
    }

    /** 按实体 KEYID 收集字典实体+字典项 */
    public SeedCollectResult dictByEntityKeys(Set<String> entityKeys) {
        SeedCollectResult result = new SeedCollectResult();
        for (String key : entityKeys) {
            for (Map<String, Object> entity : reader.whereEq("farm2_auth_dicentity", "KEYID", key)) {
                result.addRow("farm2_auth_dicentity", entity);
                result.addRows("farm2_auth_dictype",
                        reader.whereEq("farm2_auth_dictype", "ENTITYID", entity.get("ID")));
            }
        }
        return result;
    }

    /**
     * 按 TYPEKEY 集收集业务分组行（流程"业务类型"引用的级联，与字典同形态）。
     * 系统种子三组（onboard/regular/leave）各库禁删+启动自愈恒有，引用方不会传入，无需在此排除。
     */
    public SeedCollectResult biztypeByKeys(Set<String> typeKeys) {
        SeedCollectResult result = new SeedCollectResult();
        for (String key : typeKeys) {
            for (Map<String, Object> row : reader.whereEq("flow_biztype", "TYPEKEY", key)) {
                result.addRow("flow_biztype", row);
            }
        }
        return result;
    }

    /** 按角色表 ID 集与 KEYID 集收集角色+权限行+类别行 */
    public SeedCollectResult rolesByIdsAndKeys(Set<String> roleIds, Set<String> roleKeys) {
        SeedCollectResult result = new SeedCollectResult();
        for (String id : roleIds) {
            collectOneRole(result, reader.byId("farm2_auth_role", id));
        }
        for (String key : roleKeys) {
            for (Map<String, Object> role : reader.whereEq("farm2_auth_role", "KEYID", key)) {
                collectOneRole(result, role);
            }
        }
        return result;
    }

    private void collectOneRole(SeedCollectResult result, Map<String, Object> role) {
        if (role == null) {
            return;
        }
        result.addRow("farm2_auth_role", role);
        Object roleId = role.get("ID");
        result.addRows("farm2_auth_roleaction", reader.whereEq("farm2_auth_roleaction", "ROLEID", roleId));
        // 角色类别行（权限解析不依赖，保完整）
        for (Map<String, Object> rel : reader.whereEq("farm2_auth_role_rtype", "ROLEID", roleId)) {
            result.addRow("farm2_auth_role_rtype", rel);
            Object rtypeId = rel.get("RTYPEID");
            if (rtypeId != null) {
                result.addRow("farm2_auth_rtype", reader.byId("farm2_auth_rtype", String.valueOf(rtypeId)));
            }
        }
    }
}
