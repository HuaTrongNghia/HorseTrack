package com.horsetrack.equinecare.modules.nutrition.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record StallCreateRequestDTO(
        @NotBlank(message = "Mã chuồng là bắt buộc")
        @Size(max = 20, message = "Mã chuồng tối đa 20 ký tự")
        @Pattern(regexp = "[^\\p{Cc}\\p{Cf}]*", message = "Mã chuồng không được chứa ký tự điều khiển hoặc ký tự ẩn")
        String stallCode,
        @NotBlank(message = "Khu chuồng là bắt buộc")
        @Size(max = 50, message = "Khu chuồng tối đa 50 ký tự")
        @Pattern(regexp = "[^\\p{Cc}\\p{Cf}]*", message = "Khu chuồng không được chứa ký tự điều khiển hoặc ký tự ẩn")
        String barnZone,
        @DecimalMin(value = "0", message = "Phí lưu chuồng không được âm")
        @Digits(integer = 10, fraction = 2, message = "Phí lưu chuồng tối đa 10 chữ số nguyên và 2 chữ số thập phân")
        BigDecimal monthlyBaseFee) {
}
