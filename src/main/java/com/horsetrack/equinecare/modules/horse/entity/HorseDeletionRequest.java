package com.horsetrack.equinecare.modules.horse.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "Horse_Deletion_Requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HorseDeletionRequest {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "request_id")
    private Integer requestId;
    @Column(name = "horse_id", nullable = false)
    private Integer horseId;
    @Column(name = "owner_id", nullable = false)
    private Integer ownerId;
    @Column(name = "horse_name", nullable = false, length = 100)
    private String horseName;
    @Column(name = "reason", nullable = false, length = 1000)
    private String reason;
    @Column(name = "status", nullable = false, length = 20)
    private String status;
    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;
    @Column(name = "decided_by")
    private Integer decidedBy;
    @Column(name = "decided_at")
    private LocalDateTime decidedAt;
    @Column(name = "decision_note", length = 1000)
    private String decisionNote;
}
