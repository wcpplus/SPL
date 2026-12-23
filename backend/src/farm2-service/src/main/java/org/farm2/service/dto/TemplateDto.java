package org.farm2.service.dto;

import lombok.Data;
import org.farm2.skc.dto.web.TagMinDto;

import java.util.List;

/**
 * 封装检索视图
 * id: '',
 * name: '',
 * imgid: '',
 * note: '',
 * types: [] as Array<TypeInfoMin>,//分类信息
 * tags: [] as Array<TagInfoMin>,//分类信息
 * title: '',//知识标题
 */
@Data
public class TemplateDto {
    private String id;
    private String name;
    private String imgid;
    private String html;
    private String note;
    private List<TagMinDto> tags;
    private List<TypeMinDto> types;
    private String title;
}
