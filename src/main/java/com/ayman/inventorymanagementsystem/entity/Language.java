package com.ayman.inventorymanagementsystem.entity;

public enum Language {
    EN("ltr"),
    TR("ltr"),
    FR("ltr"),
    AR("rtl");

    private final String direction;

    Language(String direction) {
        this.direction = direction;
    }

    public String getDirection() {
        return direction;
    }
}
