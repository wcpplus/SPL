package org.farm2.perf.dto.publicity;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 公示跨周期查询的服务端内部记录。
 * cycleid 只用于批量读取冻结快照和翻译等次，不出服务端；公开行另用 PerfPublicRowView 白名单装配。
 */
@Data
public class PerfPublicSearchRecord {
    private String cycleid;
    private String cyclename;
    private String objname;
    private String orgname;
    /** 考核表当前最终等次 key */
    private String grade;
    /** 考核表综合得分（4 位小数）；仅不定档项目会被装配进对外白名单行 */
    private BigDecimal totalScore;
    private String publishbegin;
    private String publishend;
}
