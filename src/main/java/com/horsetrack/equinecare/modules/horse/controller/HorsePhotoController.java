package com.horsetrack.equinecare.modules.horse.controller;

import com.horsetrack.equinecare.common.base.ApiResponse;
import com.horsetrack.equinecare.modules.horse.service.HorsePhotoService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/horses/{id}/photo")
@RequiredArgsConstructor
public class HorsePhotoController {
    private final HorsePhotoService photos;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('Horse Owner', 'Club Manager')")
    @Operation(summary = "Tải ảnh ngựa tùy chọn", description = "Part file: JPG/PNG thực, tối đa 2 MB và 4096 × 4096 pixel. Chủ ngựa chỉ cập nhật ảnh ngựa của mình.")
    public ResponseEntity<ApiResponse<HorsePhotoService.PhotoInfo>> upload(@PathVariable Integer id, @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(ApiResponse.ok("Đã lưu ảnh ngựa", photos.upload(id, file)));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('Horse Owner', 'Club Manager', 'Trainer', 'Groom', 'Veterinarian')")
    @Operation(summary = "Xem ảnh ngựa", description = "Cần Bearer JWT và phạm vi dữ liệu ngựa. FE tải blob có Authorization rồi tạo object URL.")
    public ResponseEntity<byte[]> download(@PathVariable Integer id) {
        var photo = photos.download(id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(photo.mimeType()))
                .cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff").body(photo.content());
    }
}
