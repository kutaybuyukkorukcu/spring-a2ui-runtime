package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

/**
 * Which compose {@code ChatClient.call} an {@code a2ui.dynamic.hop} sample belongs to.
 */
public enum A2UiComposeHop {
    PRIMARY("primary"),
    PLANNER("planner");

    private final String tag;

    A2UiComposeHop(String tag) {
        this.tag = tag;
    }

    public String tag() {
        return tag;
    }
}
