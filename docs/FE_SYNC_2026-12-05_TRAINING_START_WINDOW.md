# Đồng bộ FE: bắt đầu phiên tập sớm tối đa 30 phút

## BE

`PUT /api/v1/training-sessions/{sessionId}/start` chỉ cho bắt đầu từ `sessionDate - 30 phút`, gồm đúng thời điểm mở. Vẫn phải đúng ngày tập, đúng Groom được giao, CONFIRMED, giáo án ACTIVE/đủ điều kiện kích hoạt, ngựa không bị khóa và không còn ca dừng phiên đang chờ bác sĩ.

Ví dụ lịch 15:00 ngày 05/12/2026:

| Giờ bắt đầu thực tế | Kết quả |
| --- | --- |
| 14:29:59 | HTTP 400, giữ nguyên phiên |
| 14:30:00 | Được phép nếu đủ các điều kiện khác |
| 15:00 hoặc muộn hơn cùng ngày | Giữ cách xử lý hiện tại, được phép nếu đủ điều kiện |
| Khác ngày tập | Bị chặn |

Phiên 00:15 không được bắt đầu vào 23:50 hôm trước dù nằm trong 30 phút; điều kiện đúng ngày được giữ. Có thể bắt đầu từ 00:00 nếu đủ điều kiện.

BE dùng giờ server theo APP_TIMEZONE (mặc định Asia/Ho_Chi_Minh), không nhận giờ startedAt từ FE làm căn cứ. Lỗi 400 trả thông báo kèm giờ lịch và giờ mở bắt đầu. Phiên chưa có ngày giờ hợp lệ bị chặn.

Đường cũ `PUT /api/v1/training-sessions/{sessionId}/execute` khi COMPLETED cho phiên còn CONFIRMED cũng kiểm tra cửa sổ này, tránh bỏ qua ràng buộc qua phiên cũ không theo dõi đoạn đường. Phiên đã IN_PROGRESS được hoàn thành qua nửa đêm theo luồng hiện tại, kể cả dữ liệu cũ chưa có startedAt; cửa sổ bắt đầu không áp dụng lại cho phiên đang chạy. Hủy lịch vẫn được trước cửa sổ; xác nhận nhận lịch và HLV cho tập tiếp giữ luồng đã có.

## FE cần đồng bộ (chưa sửa code FE)

- Tại GroomSessions/GroomSessionRun, dùng ngày giờ lịch hiện có để hiển thị “Được bắt đầu từ 14:30”, khóa nút trước mốc này và khi khác ngày.
- Vẫn gọi API start; BE là nơi quyết định cuối cùng, kể cả khi FE bị sửa giờ hoặc gọi API trực tiếp.
- Hiển thị nguyên thông báo 400 từ BE, không chuyển lỗi thành thành công hoặc đổi trạng thái phiên trên FE trước khi API thành công.
- Mở nút xác nhận nhận phiên độc lập với nút bắt đầu; không bắt nhân viên chờ đến cửa sổ chỉ để nhận phân công.
- Đồng bộ cách hiển thị giờ Việt Nam với APP_TIMEZONE. Tính theo lịch bắt đầu của từng phiên, không theo ngày lập giáo án hoặc ngày xác nhận nhận lịch.

Không thay đổi database, không cần migration. Tài liệu này để riêng, không thêm vào bản tổng hợp cũ.

## Kiểm chứng

Maven package toàn bộ: 187 kiểm thử / 33 lớp, 0 lỗi, 0 bỏ qua. Kiểm thử dùng giờ cố định để kiểm tra trước/đúng/sau mốc 30 phút, giữ nguyên lịch và trạng thái khi bị từ chối, đường hoàn thành cũ, thiếu lịch, khóa y tế, khác ngày, hủy sớm và phiên đang chạy hoàn thành qua nửa đêm có/không có startedAt cũ. Không gọi API bắt đầu hay hoàn thành phiên thật để thử.
