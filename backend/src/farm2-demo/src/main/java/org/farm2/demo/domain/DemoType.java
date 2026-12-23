package org.farm2.demo.domain;

import lombok.Data;

/**
 * 演示分类（单表维护规范树形样例）
 * 对应表 spl_demo_type；字段名小驼峰转大写即为列名（框架不做驼峰转下划线），
 * 树形三件套：parentid（根节点填 'NONE'）/treecode/sortcode。
 *
 * @author farm2-demo
 */
@Data
public class DemoType {
    private String id;
    private String ctime;
    private String etime;
    private String euserkey;
    private String cuserkey;
    private String state;
    private String note;
    private String parentid;
    private String treecode;
    private Integer sortcode;
    private String name;
    private String code;
}
