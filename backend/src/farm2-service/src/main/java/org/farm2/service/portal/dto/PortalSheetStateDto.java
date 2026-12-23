package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 驾驶舱考核表状态分布一行（summary 内 sheetStates 元素）。
 * sstate 为表态码（1~9），中文名由前端 SSTATE_DICT 翻译；零值档不返回、前端补齐。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalSheetStateDto {

    /** 考核表态码 1~9 */
    private String sstate;
    private int count;
}
