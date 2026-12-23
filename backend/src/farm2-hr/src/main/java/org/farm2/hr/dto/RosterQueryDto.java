package org.farm2.hr.dto;

import org.farm2.tools.db.DataQueryDto;

import java.util.List;

/**
 * 员工管理查询入参：DataQueryDto 标准 rules/sorts/page/pageSize +
 * profileFields（动态档案列，v0.14.1：声明要富化的档案字段 fieldkey，行内以 fieldkey 原值为键返回）。
 *
 * @author SPL
 */
public class RosterQueryDto extends DataQueryDto {

    /** 要作为动态列返回的档案标量字段 fieldkey 清单（不在发布模板/类型不允许的字段被忽略） */
    private List<String> profileFields;

    public List<String> getProfileFields() {
        return profileFields;
    }

    public void setProfileFields(List<String> profileFields) {
        this.profileFields = profileFields;
    }
}
