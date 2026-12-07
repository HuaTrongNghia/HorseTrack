package com.horsetrack.equinecare.modules.training.dto;

import jakarta.validation.constraints.*;
import lombok.Data;

import java.math.BigDecimal;

/** Groom nhập một lần đo trong buổi tập */
@Data
public class SessionReadingRequestDTO {

    // "HH:mm", "HH:mm:ss" (tính theo ngày của buổi tập) hoặc ISO "yyyy-MM-ddTHH:mm"; bỏ trống = bây giờ
    private String time;

    @Min(value = 1, message = "Đoạn đường từ 1 đến 3")
    @Max(value = 3, message = "Đoạn đường từ 1 đến 3")
    private Integer segmentNo;

    @NotNull(message = "Nhịp tim là bắt buộc")
    @Min(value = 1, message = "Nhịp tim phải lớn hơn 0") @Max(value = 300, message = "Nhịp tim tối đa 300 bpm")
    private Integer heartRate;

    @NotNull(message = "Tốc độ là bắt buộc")
    @DecimalMin(value = "0.0", message = "Tốc độ không được âm") @DecimalMax(value = "100.0", message = "Tốc độ tối đa 100 km/h")
    private BigDecimal speedKmh;

    // true: số đo do FE mô phỏng mỗi 1,8 giây (đếm 5 lần vượt ngưỡng liên tiếp mới tạm dừng)
    private Boolean simulated;
}
