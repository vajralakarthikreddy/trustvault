package com.trustvault.common;

/**
 * The signed-in user making the current request. Built fresh for every request from the
 * server-side session (see web/ActorArgumentResolver). Never taken from request input.
 */
public record Actor(String userId, String email, String displayName, Role role, String ip) {

    public boolean admin() {
        return role == Role.ADMIN;
    }
}
