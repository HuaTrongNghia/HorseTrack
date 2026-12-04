# Đồng bộ FE: tự giao dọn chuồng

## BE

- Chuyển chuồng tự tạo một việc `CLEAN`, `TODO` cho nhân viên khu chuồng cũ (active, confirmed; userId nhỏ nhất nếu nhiều người) và gửi chuông `STALL_CLEANING_ASSIGNED`.
- Nếu khu cũ chưa có nhân viên hợp lệ: HTTP 400, không chuyển ngựa. Quản lý cần phân công nhân viên trước.
- CLEAN gắn chuồng, `horseId`/`horseName` có thể null. Không chuyển việc CLEAN theo ngựa. CLEAN cũ gắn ngựa đang mở sẽ SKIPPED khi chuyển và thay bằng việc tự động.
- `GET /api/v1/care-tasks/my-tasks`: hôm nay gồm CLEAN chuồng chưa xong từ ngày trước. Xem ngày khác vẫn theo ngày đó.
- `PUT /api/v1/care-tasks/{taskId}/complete`: người được giao hoàn thành, BE đổi chuồng thành CLEAN. Không phụ thuộc ngựa đang tập ở nơi khác. Chặn hoàn thành lặp/người khác làm thay.
- `POST /api/v1/care-tasks` không nhận CLEAN nữa (400). Các loại khác giữ nguyên.
- PATCH trạng thái chuồng sang CLEAN khi có việc tự động đang mở sẽ bị chặn: phải hoàn thành việc được giao, tránh giao diện tự đánh sạch từ lịch sử cũ.

## FE cần sửa (chưa sửa code FE)

1. `src/features/care-task-assign/careTaskApi.ts`: xóa lựa chọn `['CLEAN', 'Dọn chuồng']`; đổi `emptyDraft().taskType` từ CLEAN sang GROOM. Giữ nhãn CLEAN ở màn nhân viên để hiển thị việc tự động.
2. `src/api/hybridAdapter.ts` / `GroomTodayTasks`: giữ việc không có horseId; hiển thị “Chuồng A-9” thay tên ngựa, không yêu cầu chọn ngựa. Dùng `canComplete` BE trả về. Việc cũ chưa xong xuất hiện hôm nay: không lọc lại theo ngày tạo trên FE.
3. `src/api/groomApi/tasksApi.ts`: khi dùng BE, hoàn thành gọi PUT care-task rồi tải lại task/chuồng; bỏ PATCH chuồng lần thứ hai. Trong `getStable`, bỏ tự đánh CLEAN từ việc DONE cũ vì chuồng có thể vừa có ngựa chuyển đi lần nữa. Không suy trạng thái chuồng từ lịch sử task, lấy `cleanStatus` BE.
4. Chuông `STALL_CLEANING_ASSIGNED`: hiển thị nội dung đầy đủ; mở trang Việc hôm nay của Groom (dùng route thực tế FE; link BE hiện `/groom`).

## Cài đặt

Sao lưu DB, dừng BE, chạy `src/main/resources/db/automatic_stall_cleaning.sql` trên SQL Server rồi deploy code tương ứng. Script giữ lịch sử, chuyển việc CLEAN đang mở thành việc theo chuồng, gom trùng và bù việc cho chuồng trống NEEDS_CLEANING đã có nhân viên hợp lệ; có thông báo cho các việc bù mới. Chạy lại không tạo trùng. Kết quả cuối liệt kê chuồng thiếu người/việc để quản lý xử lý và chạy lại script.

Chưa chạy migration trên database thật, chưa push/deploy bản sửa này.
