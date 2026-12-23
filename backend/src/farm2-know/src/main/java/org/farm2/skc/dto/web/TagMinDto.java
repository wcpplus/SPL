package org.farm2.skc.dto.web;

import lombok.Data;

@Data
public class TagMinDto {
    private String title;
    private String key;
    private String id;
    private String name;


    public TagMinDto() {
    }

    public TagMinDto(String id, String title) {
        this.id = id;
        this.title = title;
        this.name = title;
    }

    public TagMinDto(String id, String key, String title) {
        this.id = id;
        this.key = key;
        this.title = title;
        this.name = title;
    }
}
