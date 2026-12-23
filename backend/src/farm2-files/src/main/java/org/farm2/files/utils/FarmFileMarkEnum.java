package org.farm2.files.utils;

public enum FarmFileMarkEnum {
    viewImg("[IMGVIEW]");

    public String getKey() {
        return key;
    }
    private String key;

    FarmFileMarkEnum(String s) {
        this.key = s;
    }
}
