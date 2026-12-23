package org.farm2.skc.enums;

import lombok.Data;

public enum FarmKnowFileMarkEnum {
    viewImg("[IMGVIEW]");

    public String getKey() {
        return key;
    }
    private String key;

    FarmKnowFileMarkEnum(String s) {
        this.key = s;
    }
}
