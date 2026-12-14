package com.horsetrack.equinecare.modules.horse.service;

import com.horsetrack.equinecare.common.exception.ResourceNotFoundException;
import com.horsetrack.equinecare.modules.audit.service.AuditTrail;
import com.horsetrack.equinecare.modules.horse.entity.*;
import com.horsetrack.equinecare.modules.horse.repository.*;
import com.horsetrack.equinecare.modules.nutrition.service.NutritionScope;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class HorsePhotoService {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    private final HorseRepository horses;
    private final HorsePhotoRepository photos;
    private final NutritionScope scope;
    private final AuditTrail audit;

    public record PhotoInfo(String photoUrl, String photoInitial) {}
    public record PhotoContent(String mimeType, byte[] content) {}

    @Transactional
    public PhotoInfo upload(Integer horseId, MultipartFile file) {
        Horse horse = findHorse(horseId);
        var user = scope.currentUser();
        // BR_F1_09: Chỉ chủ ngựa hoặc Quản lý CLB được thay ảnh, tối đa 2 MiB.
        boolean manager = "Club Manager".equals(user.getRoleName());
        if (!manager && !("Horse Owner".equals(user.getRoleName()) && horse.getOwner().getUserId().equals(user.getUserId()))) {
            throw new AccessDeniedException("Chỉ chủ ngựa hoặc Quản lý CLB được cập nhật ảnh ngựa.");
        }
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Chưa chọn ảnh ngựa.");
        if (file.getSize() > MAX_BYTES) throw new IllegalArgumentException("Ảnh ngựa tối đa 2 MB.");
        try {
            byte[] bytes = file.getBytes();
            String mime = detectImage(bytes);
            photos.save(HorsePhoto.builder().horseId(horseId).mimeType(mime).content(bytes).updatedAt(LocalDateTime.now()).build());
        } catch (IOException ex) {
            throw new IllegalArgumentException("Không đọc được ảnh ngựa.");
        }
        audit.record("UPLOAD_HORSE_PHOTO", "Horse_Photos", null, "horse_id=" + horseId);
        return new PhotoInfo(photoUrl(horseId), initial(horse.getHorseName()));
    }

    @Transactional(readOnly = true)
    public PhotoContent download(Integer horseId) {
        Horse horse = findHorse(horseId);
        scope.checkView(scope.currentUser(), horse);
        HorsePhoto photo = photos.findById(horseId)
                .orElseThrow(() -> new ResourceNotFoundException("Ngựa chưa có ảnh."));
        return new PhotoContent(photo.getMimeType(), photo.getContent());
    }

    @Transactional(readOnly = true)
    public String urlIfPresent(Integer horseId) {
        return photos.existsById(horseId) ? photoUrl(horseId) : null;
    }

    public static String initial(String name) {
        if (name == null || name.isBlank()) return "?";
        return new String(Character.toChars(name.strip().codePointAt(0))).toUpperCase(Locale.forLanguageTag("vi"));
    }

    private static String photoUrl(Integer horseId) {
        return "/api/v1/horses/" + horseId + "/photo";
    }

    private Horse findHorse(Integer id) {
        return horses.findById(id).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ngựa #" + id));
    }

    private static String detectImage(byte[] bytes) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IllegalArgumentException("Ảnh ngựa phải là ảnh JPG hoặc PNG hợp lệ.");
            var reader = readers.next();
            try {
                // BR_F1_09: Chỉ nhận JPG hoặc PNG, mỗi chiều tối đa 4096 pixel.
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("png") && !format.equals("jpeg")) {
                    throw new IllegalArgumentException("Chỉ nhận ảnh JPG hoặc PNG.");
                }
                reader.setInput(input);
                if (reader.getWidth(0) > 4096 || reader.getHeight(0) > 4096) {
                    throw new IllegalArgumentException("Ảnh ngựa tối đa 4096 × 4096 pixel.");
                }
                if (reader.read(0) == null) throw new IllegalArgumentException("Ảnh ngựa không hợp lệ.");
                return format.equals("png") ? "image/png" : "image/jpeg";
            } finally {
                reader.dispose();
            }
        }
    }
}
