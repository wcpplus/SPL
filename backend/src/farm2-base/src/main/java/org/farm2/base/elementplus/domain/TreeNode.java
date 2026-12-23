package org.farm2.base.elementplus.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public class TreeNode {
    String id;
    String label;
    List<TreeNode> children;
    boolean disabled = false;
    String icon;
    //节点业务类型（如菜单权限树：1=菜单 2=权限）；源数据无 TYPE 时为空，不输出
    @JsonInclude(JsonInclude.Include.NON_NULL)
    String type;

    public String getIcon() {
        return icon;
    }

    public void setIcon(String icon) {
        this.icon = icon;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public boolean isDisabled() {
        return disabled;
    }

    public void setDisabled(boolean disabled) {
        this.disabled = disabled;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public List<TreeNode> getChildren() {
        return children;
    }

    public void setChildren(List<TreeNode> children) {
        this.children = children;
    }
}
