package org.farm2.files.dto;

import lombok.Data;

import java.util.List;

@Data
public class FileQueryDto {
    private List<String> exnames;
    private Long filesize;
    private String title;
}
