package org.farm2.perf.engine.model.grade;

import lombok.Data;

/**
 * 等次字典项（GRADEJSON.grades 一项的强类型形态；档本身无分数线，分界全在树分支上）。
 *
 * @author farm2-perf
 */
@Data
public class GradeDef {
    private String key;
    private String name;
    private String color;
    /** 从 1 起连续 */
    private int sort;
}
