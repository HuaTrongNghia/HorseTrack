package com.horsetrack.equinecare.modules.presence.service;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Ghi nhớ thiết bị nào đang dùng hệ thống (trong bộ nhớ, không ghi DB).
 * Khởi động lại backend thì danh sách trống và tự đầy lại khi người dùng gửi yêu cầu tiếp theo.
 */
@Component
public class PresenceTracker {

    /** Không gửi yêu cầu nào quá thời gian này thì coi như đã rời hệ thống (web tự hỏi thông báo định kỳ) */
    public static final Duration ONLINE_WINDOW = Duration.ofMinutes(3);
    static final int MAX_DEVICES_PER_USER = 20;
    private static final Pattern DEVICE_ID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    public record Device(String username, DeviceInfo info, LocalDateTime connectedAt, LocalDateTime lastSeenAt) {
    }

    private record Key(String username, String deviceId) {
    }

    private final Supplier<LocalDateTime> clock;
    private final LocalDateTime startedAt;
    private final Map<Key, Device> devices = new HashMap<>();

    public PresenceTracker() {
        this(LocalDateTime::now);
    }

    PresenceTracker(Supplier<LocalDateTime> clock) {
        this.clock = clock;
        this.startedAt = clock.get();
    }

    public synchronized void touch(String username, String deviceId, String userAgent) {
        LocalDateTime now = clock.get();
        dropExpired(now);
        Key key = keyOf(username, deviceId, userAgent);
        Device known = devices.get(key);
        if (known == null) {
            dropOldestIfFull(username);
        }
        devices.put(key, new Device(username, DeviceInfo.of(userAgent), known == null ? now : known.connectedAt(), now));
    }

    public synchronized void leave(String username, String deviceId, String userAgent) {
        devices.remove(keyOf(username, deviceId, userAgent));
    }

    public synchronized List<Device> online() {
        dropExpired(clock.get());
        return devices.values().stream().sorted(Comparator.comparing(Device::lastSeenAt).reversed()).toList();
    }

    public LocalDateTime startedAt() {
        return startedAt;
    }

    private void dropExpired(LocalDateTime now) {
        devices.values().removeIf(d -> d.lastSeenAt().isBefore(now.minus(ONLINE_WINDOW)));
    }

    private void dropOldestIfFull(String username) {
        List<Map.Entry<Key, Device>> mine = devices.entrySet().stream().filter(e -> e.getKey().username().equals(username)).toList();
        if (mine.size() >= MAX_DEVICES_PER_USER) {
            mine.stream().min(Comparator.comparing(e -> e.getValue().lastSeenAt())).ifPresent(e -> devices.remove(e.getKey()));
        }
    }

    // FE cũ chưa gửi mã thiết bị thì tạm phân biệt theo trình duyệt
    private static Key keyOf(String username, String deviceId, String userAgent) {
        boolean valid = deviceId != null && DEVICE_ID.matcher(deviceId).matches();
        return new Key(username, valid ? deviceId : "ua:" + (userAgent == null ? "" : userAgent).hashCode());
    }
}
