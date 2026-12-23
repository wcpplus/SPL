package org.farm2.auth.dto;

import lombok.Data;

import java.util.List;

@Data
public class FqaQueryDto {
    private List<String> categorys;
    private List<String> tags;
    private String word;
    private Integer page;
}
