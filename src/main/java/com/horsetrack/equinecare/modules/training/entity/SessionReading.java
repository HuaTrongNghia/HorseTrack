package com.horsetrack.equinecare.modules.training.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Một lần đo trong buổi tập (SESSION) hoặc nhịp tim hồi phục khi buổi tập tạm dừng (RECOVERY) */
@Entity
@Table(name = "Session_Readings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SessionReading {

    public static final String PHASE_SESSION = "SESSION";
    public static final String PHASE_RECOVERY = "RECOVERY";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "reading_id")
    private Long readingId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id")
    private TrainingSession session;

    @Column(name = "reading_phase", nullable = false, length = 10)
    private String readingPhase;

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;

    @Column(name = "heart_rate_bpm", nullable = false)
    private Integer heartRateBpm;

    @Column(name = "speed_kmh", nullable = false, precision = 5, scale = 2)
    private BigDecimal speedKmh;

    @Column(name = "segment_no")
    private Integer segmentNo;

    @Column(name = "segment_start_m", precision = 10, scale = 2)
    private BigDecimal segmentStartM;

    @Column(name = "segment_end_m", precision = 10, scale = 2)
    private BigDecimal segmentEndM;

    @Column(name = "min_heart_rate")
    private Integer minHeartRate;

    @Column(name = "max_heart_rate")
    private Integer maxHeartRate;

    @Column(name = "alert_reason_codes", length = 64)
    private String alertReasonCodes;

    @Column(name = "threshold_exceeded")
    private Boolean thresholdExceeded;

    @Column(name = "simulated", nullable = false)
    @Builder.Default
    private Boolean simulated = false;
}
