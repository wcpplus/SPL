package org.farm2.demo.domain;

import lombok.Data;

/**
 * 演示任务（单表维护规范验证样例）
 * 对应表 spl_demo_task；字段名小驼峰转大写即为列名（框架不做驼峰转下划线），
 * 故 PLANDATE 列对应字段 plandate。
 *
 * @author farm2-demo
 */
@Data
public class DemoTask {
    private String id;
    private String ctime;
    private String etime;
    private String euserkey;
    private String cuserkey;
    private String state;
    private String note;
    private String title;
    private String type;
    private String content;
    private String plandate;
}
