package org.farm2.hr.dto;

import lombok.Data;

import java.util.List;

/**
 * 员工管理动态档案字段元数据（GET /api/hremproster/profilefields 返回）：
 * 当前发布档案模板中可作为名册动态列/筛选条件的标量字段清单，前端据此渲染动态列与高级筛选。
 *
 * @author SPL
 */
@Data
public class RosterProfileFieldsDto {

    /** 发布模板版本号（前端按版本缓存，模板变更后自动刷新） */
    private String version;

    /** 可成列/可筛选的标量字段（明细组列与附件/人员/岗位/静态/用户详情不在内） */
    private List<Item> fields;

    /** 单个档案字段元数据 */
    @Data
    public static class Item {
        private String fieldkey;
        private String name;
        /** 1文本 2多行 3数字 4日期 5字典单选 6字典多选 11选项单选 12选项多选 15机构选择
         *  17身份证号 18性别 19学历（18/19 的 options 为内禀选项，结构同 11/12） */
        private String fieldtype;
        /** 是否必填（1 必填；导入模板批注与预检使用） */
        private boolean required;
        /** 最大长度（可空） */
        private Integer validLen;
        /** 校验正则（可空） */
        private String validReg;
        /** 选项清单（11/12 来自字段配置；18/19 为类型内禀选项）：label/value 已解析 */
        private List<Option> options;
        /** 字典项（fieldtype=5/6）：keyid/name 清单（同 getDicItemKeys 数据源，另带名称） */
        private List<DicItem> dicItems;
    }

    /** 内置选项项 */
    @Data
    public static class Option {
        private String label;
        private String value;
    }

    /** 字典项 */
    @Data
    public static class DicItem {
        private String keyid;
        private String name;
    }
}
