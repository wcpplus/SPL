package org.farm2.perf.dto;

import lombok.Data;

/**
 * 等次清单项（GRADEJSON.grades 元素，P3-F5 换代=**档字典**）：
 * key/名/颜色/排序——档本身无分数线，分界全部在分档树（gradeTree）的 split/rank 节点上。
 *
 * @author farm2-perf
 */
@Data
public class PerfGradeItem {
    /** 等次 key：大写字母开头 A-Z0-9_，1~16 位，项目内唯一，可改名（保存期查 rrule 引用） */
    private String key;
    /** 等次名称（如 优秀/合格） */
    private String name;
    /** 展示色（#rrggbb，可空=默认色） */
    private String color;
    /** 排序号（1 起连续；1=最高档，表格自上而下高→低阅读习惯） */
    private Integer sort;
}
