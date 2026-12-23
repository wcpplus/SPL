package org.farm2.hr.dto.profile;

import lombok.Data;

import java.util.List;

/**
 * 档案分组视图
 *
 * @author SPL
 */
@Data
public class ProfileGroupViewDto {
    private String id;
    private String name;
    /** 1普通分组（缺省）、2明细分组（可重复行表格） */
    private String gtype;
    /** 明细分组标识（值以 FIELDKEY=GROUPKEY 的档案值行存 JSON 数组文本） */
    private String groupkey;
    /** 分组只读（1只读：运行时整组只展示，明细组不可增删行；0或缺省可编辑） */
    private String greadonly;
    /** 明细分组的行数据（JSON 数组文本；普通分组恒 null） */
    private String detailJson;
    private List<ProfileFieldViewDto> fields;
}
