package org.farm2.perf.domain;

import lombok.Data;

/**
 * 目标标签（平铺字典）：目标的功能性标识与筛选维度
 * 对应表 perf_ttag；字段名小驼峰转大写即为列名（框架不做驼峰转下划线）。
 * 目标上打标签=perf_target.TAGS 存 TAGKEY 逗号串（FIND_IN_SET 匹配）。
 *
 * @author farm2-perf
 */
@Data
public class PerfTtag {
    private String id;
    private String ctime;
    private String etime;
    private String euserkey;
    private String cuserkey;
    private String state;
    private String note;
    /** 标签key（小写字母开头，字母/数字/下划线2~64位），全局唯一，创建后不可改 */
    private String tagkey;
    /** 标签名 */
    private String name;
    /** 色板标识：BLUE/GREEN/PURPLE/CYAN/YELLOW/ORANGE/RED/GRAY（空=默认色；对齐系统主题色，标识语义红橙黄入板系用户拍板 2026-10-23） */
    private String color;
    /** 位次（作用域=全表） */
    private Integer sortcode;
}
