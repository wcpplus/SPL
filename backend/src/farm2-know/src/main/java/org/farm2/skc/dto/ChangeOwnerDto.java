package org.farm2.skc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 批量设置知识归属人入参 DTO。
 *
 * <p>对应接口：{@code POST /api/skcknow/changeOwner}。权限点 {@code skcKnow.edit}。
 *
 * <p>设计要点：
 * <ul>
 *   <li>仅接收 {@code loginname}（LOGINNAME），不收 {@code cusername}。
 *       服务端按 LOGINNAME 反查 LocalUser.name 写入 CUSERNAME，避免前端串改姓名。</li>
 *   <li>{@code changeAuthor} 默认 false——AUTHOR 是业务字段（与创建人不同，可自由填写），
 *       默认不改；勾选时同步改 AUTHOR 为新归属人姓名。</li>
 *   <li>EUSERKEY/EUSERNAME（最后修改人）<b>不</b>动，保留为"最近真实编辑过这条知识的人"，避免归属人变更污染操作审计链。</li>
 * </ul>
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@Data
@NoArgsConstructor
public class ChangeOwnerDto {
    /** 知识 ID 集合（必填，至少一条） */
    @NotEmpty(message = "{farm2.validate.template.notnull}")
    private List<String> ids;

    /** 新归属人登录名（LOGINNAME），后端按此反查姓名 */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    private String loginname;

    /** 是否同步修改 AUTHOR 字段；默认 false */
    private boolean changeAuthor = false;
}
