package org.farm2.base.domain;

import lombok.Data;

import java.io.Serializable;

@Data
public class FarmRole implements Serializable {
    private String key;
    private String name;
    private String id;

    public FarmRole(String key, String name, String id) {
        this.key = key;
        this.name = name;
        this.id = id;
    }
}
