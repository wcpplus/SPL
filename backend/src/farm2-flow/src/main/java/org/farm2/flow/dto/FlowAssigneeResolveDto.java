package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 执行人规则测试结果（最终解析出的执行人：登录名 + 姓名；空列表=无执行人）。
 *
 * @author SPL
 */
@Data
public class FlowAssigneeResolveDto {

    /** 执行人明细（保序、去重，与运行时候选人一致） */
    private List<Item> assignees;
    /** 推导路径轨迹（锚点选择→规则解析→候选汇总→可用性过滤，行序即解析顺序） */
    private List<String> trace = List.of();

    public FlowAssigneeResolveDto(List<Item> assignees) {
        this.assignees = assignees;
    }

    @Data
    public static class Item {
        /** 登录名 */
        private String loginname;
        /** 姓名（取不到时为 null，前端回退显示登录名） */
        private String name;

        public static Item of(String loginname, String name) {
            Item item = new Item();
            item.setLoginname(loginname);
            item.setName(name);
            return item;
        }
    }
}
