package com.horsetrack.equinecare.modules.presence.dto;

import java.time.LocalDateTime;
import java.util.List;

public record PresenceDTO(
        int onlineUsers,
        int onlineDevices,
        int totalUsers,
        long onlineWindowMinutes,
        LocalDateTime trackingSince,
        List<OnlineDevice> devices,
        List<UserActivity> users) {

    public record OnlineDevice(String username, String fullName, String roleName, String deviceType, String browser, String os,
                               LocalDateTime connectedAt, LocalDateTime lastSeenAt) {
    }

    /** lastActiveAt = null: chưa đăng nhập lần nào */
    public record UserActivity(Integer userId, String username, String fullName, String roleName, int onlineDevices, LocalDateTime lastActiveAt) {
    }
}
