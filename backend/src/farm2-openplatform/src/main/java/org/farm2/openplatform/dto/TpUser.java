package org.farm2.openplatform.dto;

import lombok.Data;
import org.farm2.openplatform.enums.TpOpType;

import java.util.ArrayList;
import java.util.List;

/**
 * 人员快照
 *
 * @author farm2-openplatform
 */
@Data
public class TpUser {

    /**
     * 第三方用户ID（幂等键组成部分）
     */
    private String exId;

    /**
     * 主部门ID
     */
    private String exDeptId;

    /**
     * 所属部门ID列表（含兼任部门）
     */
    private List<String> exDeptIds = new ArrayList<>();

    /**
     * 姓名
     */
    private String name;

    /**
     * 手机号
     */
    private String mobile;

    /**
     * 邮箱
     */
    private String email;

    /**
     * 职位
     */
    private String position;

    /**
     * 在职状态：1 已激活、2 已禁用、4 未激活、5 退出（离职）
     */
    private String status;

    /**
     * 第三方原始报文（参数可关）
     */
    private String rawJson;

    /**
     * 变更语义（UPSERT/DELETE）
     */
    private TpOpType opType = TpOpType.UPSERT;

    /**
     * 是否已离职/退出（远端状态非激活）
     *
     * @return 是否离职
     */
    public boolean isLeft() {
        return status != null && !"1".equals(status);
    }
}
