package org.farm2.luser.dto.api;

import lombok.Data;

/**
 * 开放接口机构查询体（/api/v1/org/query）。
 *
 * <p>code 可选：传 code=精确匹配（同 code 存在多行时全部返回，不做随机取一）；
 * 不传 code=全量分页，供集成方自建 code→内部 ID 映射表。
 * 全局只读口径：不按接口账号隔离（机构为基础主数据），逻辑删除（STATE=9）不外露。
 *
 * @author farm2-auth
 */
@Data
public class ApiOrgQueryDto {

    /** 机构编码精确匹配（可选，自动去首尾空白） */
    private String code;

    /** 页码，默认 1，小于 1 兜底为 1 */
    private Integer page;

    /** 每页条数，默认 20，上限 200（与 type/tag 开放查询同尺） */
    private Integer pagesize;
}
