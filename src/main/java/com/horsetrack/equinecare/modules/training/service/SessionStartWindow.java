package com.horsetrack.equinecare.modules.training.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Quy tắc dùng chung cho bắt đầu và đường hoàn thành phiên cũ còn chờ bắt đầu. */
public final class SessionStartWindow {
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private SessionStartWindow() {}

    public static void assertCanStart(LocalDateTime scheduledAt, LocalDateTime now) {
        // BR_F2.2_09: Chỉ bắt đầu đúng ngày được giao và sớm nhất 30 phút trước giờ hẹn.
        if (scheduledAt == null) {
            throw new IllegalArgumentException("Buổi tập chưa có ngày giờ bắt đầu hợp lệ.");
        }
        if (!scheduledAt.toLocalDate().equals(now.toLocalDate())) {
            throw new IllegalArgumentException("Buổi tập xếp ngày " + scheduledAt.toLocalDate()
                    + ", chỉ bắt đầu được đúng ngày tập.");
        }
        LocalDateTime earliest = scheduledAt.minusMinutes(30);
        if (now.isBefore(earliest)) {
            throw new IllegalArgumentException("Chưa tới giờ thực hiện. Buổi tập bắt đầu lúc "
                    + scheduledAt.format(DISPLAY) + "; chỉ được bắt đầu từ " + earliest.format(DISPLAY)
                    + " (sớm tối đa 30 phút).");
        }
    }
}
