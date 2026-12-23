package org.farm2.skc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.web.WebTagDto;

import java.util.List;

/**标签类别
 * @author cbtg自动生成  2025-9-4 19:15:40
 */
@Data
@NoArgsConstructor
public class SkcTagCategoryDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法

    private String id;

    private String ctime;

    private String etime;

    private String euserkey;

    private String cuserkey;

    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String name;

    private Integer sortcode;
    private List<String> appmodel;
    /**
     * 标签分级：DOMAIN(领域)/ENTITY(实体)/SCENE(场景)/MANAGE(管理)，为空表示不设分级
     */
    private String taglevel;
    private List<SkcTag> tags;
    private List<WebTagDto> tagdtos;
}