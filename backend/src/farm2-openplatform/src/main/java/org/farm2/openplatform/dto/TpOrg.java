package org.farm2.openplatform.dto;

import lombok.Data;
import org.farm2.openplatform.enums.TpOpType;

/**
 * 机构（部门）快照
 *
 * @author farm2-openplatform
 */
@Data
public class TpOrg {

    /**
     * 第三方部门ID
     */
    private String exId;

    /**
     * 第三方父部门ID（根部门为空）
     */
    private String exParentId;

    /**
     * 部门名称
     */
    private String name;

    /**
     * 排序号（第三方原值，缺省为 0）
     */
    private int orderNum;

    /**
     * 第三方原始报文（参数可关，为空表示未保留）
     */
    private String rawJson;

    /**
     * 变更语义（UPSERT/DELETE）
     */
    private TpOpType opType = TpOpType.UPSERT;
}
