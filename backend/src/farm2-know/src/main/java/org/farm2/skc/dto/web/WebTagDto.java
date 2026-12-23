package org.farm2.skc.dto.web;

import lombok.Data;
import lombok.NoArgsConstructor;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.SkcTagCategoryDto;

import java.util.List;

/**
 * 系统标签
 *
 * @author cbtg自动生成  2025-2-11 15:32:01
 */
@Data
public class WebTagDto {
    //1系统绑定，2系统可选，3自定义,0特殊标签，4我的常用标签
    private String type;
    private String name;
    private String tagkey;
    private String id;
    /**
     * 标签分级：DOMAIN(领域)/ENTITY(实体)/SCENE(场景)/MANAGE(管理)；
     * null 表示未分级（未分级）或自定义标签(type=3)。
     * 由 SkcTagServiceInter#resolveTagLevel 判定（与标签分级判定配色同一来源），仅在选标签/回显场景填充。
     */
    private String taglevel;
//只是知識
    private int knowNum;
    private List<SkcTagCategoryDto> categorys;
    private int sortcode;

    //通用统计属性
    private int num;//通用统计数量
    private int pct;//通用统计百分比



    public WebTagDto(String type, String name, String tagKey, int num) {
        this.type = type;
        this.name = name;
        this.tagkey = tagKey;
        this.knowNum = num;
    }

    public WebTagDto(String type, String name, String tagKey) {
        this.type = type;
        this.name = name;
        this.tagkey = tagKey;
    }

    public WebTagDto() {

    }

    public void init(SkcTag tagByNameOrKey) {
        SkcTag sysTag = tagByNameOrKey;
        if (sysTag != null) {
            setTagkey(sysTag.getTagkey());
            setName(sysTag.getName());
            setType("2");
        } else {
            setType("3");
        }
    }
}