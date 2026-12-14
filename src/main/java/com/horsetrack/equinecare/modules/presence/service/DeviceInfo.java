package com.horsetrack.equinecare.modules.presence.service;

import java.util.Locale;

/** Loại thiết bị, trình duyệt, hệ điều hành đọc từ header User-Agent */
public record DeviceInfo(String type, String browser, String os) {

    public static DeviceInfo of(String userAgent) {
        String ua = userAgent == null ? "" : userAgent.toLowerCase(Locale.ROOT);
        return new DeviceInfo(typeOf(ua), browserOf(ua), osOf(ua));
    }

    private static String typeOf(String ua) {
        if (ua.contains("ipad") || ua.contains("tablet") || (ua.contains("android") && !ua.contains("mobile"))) {
            return "TABLET";
        }
        if (ua.contains("mobi") || ua.contains("iphone")) {
            return "MOBILE";
        }
        return ua.contains("windows") || ua.contains("macintosh") || ua.contains("linux") || ua.contains("cros") ? "DESKTOP" : "UNKNOWN";
    }

    // Nhiều trình duyệt tự ghi cả "Chrome" và "Safari" nên phải xét tên riêng trước
    private static String browserOf(String ua) {
        if (ua.contains("edg/") || ua.contains("edga/") || ua.contains("edgios/")) return "Edge";
        if (ua.contains("coc_coc")) return "Cốc Cốc";
        if (ua.contains("opr/") || ua.contains("opera")) return "Opera";
        if (ua.contains("samsungbrowser")) return "Samsung Internet";
        if (ua.contains("firefox") || ua.contains("fxios")) return "Firefox";
        if (ua.contains("chrome") || ua.contains("crios")) return "Chrome";
        if (ua.contains("safari")) return "Safari";
        return "Khác";
    }

    private static String osOf(String ua) {
        if (ua.contains("iphone")) return "iOS";
        if (ua.contains("ipad")) return "iPadOS";
        if (ua.contains("android")) return "Android";
        if (ua.contains("windows")) return "Windows";
        if (ua.contains("mac os")) return "macOS";
        if (ua.contains("cros")) return "ChromeOS";
        if (ua.contains("linux")) return "Linux";
        return "Khác";
    }
}
