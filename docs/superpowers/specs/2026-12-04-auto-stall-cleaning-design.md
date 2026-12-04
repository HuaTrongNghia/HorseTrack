# Tự giao dọn chuồng sau khi chuyển ngựa

Yêu cầu: chỉ sửa BE; bỏ dọn chuồng trong giao việc của HLV và tự giao cho nhân viên khu chuồng cũ. Người dùng đã chọn tự giao, không dùng hàng đợi nhận việc chung.

- Dùng Daily_Tasks hiện có, CLEAN gắn stall_id, horse_id được để NULL chỉ cho CLEAN có stall_id. Các việc chăm sóc khác vẫn bắt buộc ngựa.
- Khi chuyển chuồng: kiểm tra nhân viên khu cũ đang hoạt động, đã xác nhận; chọn user_id nhỏ nhất nếu có nhiều người. Thiếu người thì từ chối trước khi chuyển, thông báo quản lý cần phân công nhân viên khu cũ.
- Trong cùng giao dịch: hủy việc CLEAN cũ đang mở gắn ngựa, chuyển các việc chăm sóc khác sang người/khu mới, đánh dấu chuồng cũ NEEDS_CLEANING, tạo một CLEAN hôm nay cho người khu cũ và gửi chuông STALL_CLEANING_ASSIGNED.
- Việc CLEAN tự động không di chuyển theo ngựa. Hoàn thành chỉ người được giao, khóa chuồng trước task, chuyển CLEAN và giữ lịch sử. Việc quá ngày chưa xong tiếp tục hiển thị trong Việc hôm nay.
- Chặn CLEAN qua POST giao việc; các việc khác giữ nguyên.
- Migration SQL Server cho phép horse_id NULL có kiểm tra, chuyển việc CLEAN đang mở thành việc gắn chuồng và gom trùng; bổ sung việc cho chuồng trống NEEDS_CLEANING đã tồn tại có nhân viên khu hợp lệ.
- FE chỉ ghi chú: bỏ lựa chọn/default CLEAN trong giao việc HLV, hiển thị chuồng với horseId NULL, hoàn thành qua API care-task, không tự ghi đè trạng thái chuồng từ lịch sử cũ.

Kiểm chứng: test chuyển chuồng, quyền hoàn thành, nhiệm vụ không có ngựa, hủy CLEAN cũ, thiếu nhân viên, chống hoàn thành lặp, việc hôm nay; build toàn bộ. Không tự chạy SQL trên DB thật hoặc deploy.
