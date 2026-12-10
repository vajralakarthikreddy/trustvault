package com.trustvault.web.ui;

/** A one-time message shown at the top of the next page (after a redirect). */
public record Flash(String kind, String message) {

    public static Flash ok(String message) {
        return new Flash("ok", message);
    }

    public static Flash error(String message) {
        return new Flash("error", message);
    }
}
