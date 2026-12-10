package com.trustvault.web;

import org.springframework.core.MethodParameter;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.trustvault.common.Actor;
import com.trustvault.identity.VaultPrincipal;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Lets controllers declare an {@link Actor} parameter. The actor is built ONLY from the
 * server-side session, never from anything the client sends (no user id in forms or JSON).
 */
public class ActorArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return Actor.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof VaultPrincipal principal)) {
            throw new AuthenticationCredentialsNotFoundException("Not signed in");
        }
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        String ip = request == null ? null : request.getRemoteAddr();
        return new Actor(principal.userId(), principal.getUsername(), principal.displayName(), principal.role(), ip);
    }
}
