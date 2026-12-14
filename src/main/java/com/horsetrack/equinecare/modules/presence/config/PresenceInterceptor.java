package com.horsetrack.equinecare.modules.presence.config;

import com.horsetrack.equinecare.modules.presence.service.PresenceTracker;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** Mỗi yêu cầu của người đã đăng nhập làm mới trạng thái online của thiết bị; đăng xuất thì bỏ ngay */
@Component
@RequiredArgsConstructor
public class PresenceInterceptor implements HandlerInterceptor {

    static final String DEVICE_HEADER = "X-Device-Id";

    private final PresenceTracker tracker;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return true;
        }
        String deviceId = request.getHeader(DEVICE_HEADER);
        String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        if (request.getRequestURI().endsWith("/auth/logout")) {
            tracker.leave(auth.getName(), deviceId, userAgent);
        } else {
            tracker.touch(auth.getName(), deviceId, userAgent);
        }
        return true;
    }
}
