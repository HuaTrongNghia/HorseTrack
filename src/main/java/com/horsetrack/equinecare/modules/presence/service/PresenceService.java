package com.horsetrack.equinecare.modules.presence.service;

import com.horsetrack.equinecare.modules.auth.entity.User;
import com.horsetrack.equinecare.modules.auth.repository.RefreshTokenRepository;
import com.horsetrack.equinecare.modules.auth.repository.UserRepository;
import com.horsetrack.equinecare.modules.presence.dto.PresenceDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PresenceService {

    private final PresenceTracker tracker;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;

    @Transactional(readOnly = true)
    public PresenceDTO current() {
        List<User> users = userRepository.findAllByOrderByUserIdDesc();
        Map<String, User> byUsername = users.stream().collect(Collectors.toMap(User::getUsername, Function.identity(), (a, b) -> a));
        Map<String, List<PresenceTracker.Device>> onlineByUser = tracker.online().stream()
                .filter(d -> byUsername.containsKey(d.username()))
                .collect(Collectors.groupingBy(PresenceTracker.Device::username));

        Map<Integer, LocalDateTime> lastSession = new HashMap<>();
        refreshTokenRepository.findLastSessionPerUser().forEach(r -> lastSession.put(r.getUserId(), r.getLastSessionAt()));

        List<PresenceDTO.OnlineDevice> devices = onlineByUser.values().stream().flatMap(List::stream)
                .sorted(Comparator.comparing(PresenceTracker.Device::lastSeenAt).reversed())
                .map(d -> {
                    User u = byUsername.get(d.username());
                    return new PresenceDTO.OnlineDevice(u.getUsername(), u.getFullName(), u.getRoleName(),
                            d.info().type(), d.info().browser(), d.info().os(), d.connectedAt(), d.lastSeenAt());
                }).toList();

        List<PresenceDTO.UserActivity> activity = users.stream()
                .map(u -> {
                    List<PresenceTracker.Device> mine = onlineByUser.getOrDefault(u.getUsername(), List.of());
                    LocalDateTime seen = mine.stream().map(PresenceTracker.Device::lastSeenAt).max(Comparator.naturalOrder())
                            .orElse(lastSession.get(u.getUserId()));
                    return new PresenceDTO.UserActivity(u.getUserId(), u.getUsername(), u.getFullName(), u.getRoleName(), mine.size(), seen);
                })
                .sorted(Comparator.comparing(PresenceDTO.UserActivity::lastActiveAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        return new PresenceDTO(onlineByUser.size(), devices.size(), users.size(),
                PresenceTracker.ONLINE_WINDOW.toMinutes(), tracker.startedAt(), devices, activity);
    }
}
