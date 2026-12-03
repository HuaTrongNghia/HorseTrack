package com.horsetrack.equinecare.modules.horse.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;

@Entity
@Table(name = "Horse_Photos")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class HorsePhoto {
    @Id
    @Column(name = "horse_id")
    private Integer horseId;

    @Column(name = "mime_type", nullable = false, length = 30)
    private String mimeType;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "photo_content", nullable = false, length = 2097152)
    private byte[] content;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
