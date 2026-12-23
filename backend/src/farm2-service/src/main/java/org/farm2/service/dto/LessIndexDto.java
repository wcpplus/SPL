package org.farm2.service.dto;

import lombok.Data;
import org.farm2.service.lucene.doc.enums.IndexModelEnum;

import java.util.List;

/**
 * 封装重建索引参数
 */
@Data
public class LessIndexDto {
    private List<String> ids;//知识id
    private String type;//索引类型
    private IndexModelEnum model;
}
