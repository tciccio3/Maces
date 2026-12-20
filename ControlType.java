package com.example.mythicmaces;

public enum ControlType {
    RIGHT_CLICK("Right-click"),
    SNEAK_RIGHT_CLICK("Sneak + Right-click"),
    SWAP_HAND("Swap-hand key (F)");

    public final String label;

    ControlType(String label) {
        this.label = label;
    }
}
