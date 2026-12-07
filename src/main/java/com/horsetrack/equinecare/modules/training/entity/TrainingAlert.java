package com.horsetrack.equinecare.modules.training.entity;

import com.horsetrack.equinecare.modules.auth.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Cảnh báo gửi HLV khi số đo mô phỏng vượt ngưỡng 5, 10, 15… lần liên tiếp: UNSEEN, ACKNOWLEDGED, RESOLVED */
@Entity
@Table(name = "Training_Alerts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TrainingAlert {
    public static final String UNSEEN = "UNSEEN";
    public static final String ACKNOWLEDGED = "ACKNOWLEDGED";
    public static final String RESOLVED = "RESOLVED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "alert_id")
    private Long alertId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = false)
    private TrainingSession session;

    @Column(name = "exceed_count", nullable = false)
    private Integer exceedCount;

    @Column(name = "heart_rate_bpm", nullable = false)
    private Integer heartRateBpm;

    @Column(name = "speed_kmh", nullable = false, precision = 5, scale = 2)
    private BigDecimal speedKmh;

    @Column(name = "min_heart_rate")
    private Integer minHeartRate;

    @Column(name = "max_heart_rate")
    private Integer maxHeartRate;

    @Column(name = "alert_reason", length = 500)
    private String alertReason;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "acknowledged_at")
    private LocalDateTime acknowledgedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "acknowledged_by")
    private User acknowledgedBy;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;
}
