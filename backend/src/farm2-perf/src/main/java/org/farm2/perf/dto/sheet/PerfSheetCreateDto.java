package org.farm2.perf.dto.sheet;

import lombok.Data;

import java.util.List;

/**
 * 花名册补建（P4-F1-5，详设 §5.3）：启动后补人——画像现算快照，
 * 360 名单仅同步未关窗组（WSTATE=3 跳过），默认特殊处理 EXEMPTTYPE=1 可改。
 *
 * @author farm2-perf
 */
@Data
public class PerfSheetCreateDto {

    private String cycleid;
    /** 补建对象登录名（启用账号，去重） */
    private List<String> logins;
    /** 默认 1（试用期不定档）；0=正常全程参与 */
    private String exempttype;
}
