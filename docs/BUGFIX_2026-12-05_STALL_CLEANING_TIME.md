# Dọn chuồng có chuông nhưng Công việc hôm nay hiện 0 việc

## Bằng chứng

Database thật có Daily_Tasks task_id=177, CLEAN, TODO, stall B-03, groom NVchuong2, horse_id=NULL, task_date=2026-12-05, scheduled_time=06:29:30.7549895. Có chuông STALL_CLEANING_ASSIGNED tương ứng.

Đã chạy đúng repository/service getMyTasks bằng JPA với dữ liệu này trong transaction chỉ đọc rồi rollback, không bật scheduler. BE lỗi khi Hibernate chuyển SQL Server TIME có phần thập phân qua java.sql.Time:

```text
DateTimeException: Invalid value for NanoOfSecond: -245000000
LocalTimeJavaType.wrap -> TimeJdbcType -> CareTaskServiceImpl.getMyTasks
```

FE hiện có orEmpty(...).catch(() => []) và loader catch trả []; vì vậy lỗi API bị hiển thị thành danh sách trống.

## Sửa BE

CareTask.scheduledTime dùng Hibernate JdbcTypeCode(SqlTypes.LOCAL_TIME): JDBC đọc trực tiếp LocalTime, không đi qua giá trị thời gian trước epoch gây phần nano âm. Giữ nguyên phần thập phân, thông tin việc và người được giao. Không cần tạo lại việc hoặc chỉnh giờ của task trong DB.

Regression kiểm tra mapping Hibernate thật của CareTask với SQL Server dialect và ResultSet mô phỏng kiểu TIME trước epoch; trước sửa tái hiện cùng DateTimeException. Kiểm tra lại đường service đọc task177 trên database thật sau khi build.

## Đồng bộ FE (chỉ ghi chú, chưa sửa FE)

- Không đổi lỗi GET /api/v1/care-tasks/my-tasks thành []; hiển thị lỗi để người dùng thử lại.
- CLEAN của chuồng trống được phép horseId/horseName=NULL; hiển thị theo stallCode.
- Hoàn thành qua PUT /api/v1/care-tasks/{taskId}/complete rồi tải lại việc và chuồng; BE tự cập nhật CLEAN, không PATCH chuồng thêm lần nữa.
- Nếu còn 0 việc sau khi cập nhật BE: tải lại trang và kiểm tra response API, không tạo trùng việc từ nội dung thông báo.

Không có migration mới cho bản sửa lỗi này. Không gọi API hoàn thành hay sửa dữ liệu thay người dùng khi chẩn đoán.

## Tương thích thao tác hoàn thành trên FE hiện tại

FE còn gọi PUT clean-status=CLEAN sau khi care-task complete đã tự đánh sạch. BE trước đây từ chối vì chuồng đã CLEAN, khiến UI báo lỗi sau một lần hoàn thành thực sự thành công. PUT trạng thái lặp giờ trả lại trạng thái hiện tại, không ghi lần nữa; quyền khu chuồng và chặn đánh CLEAN khi còn việc dọn mở vẫn kiểm tra trước. Regression tái hiện lỗi trước sửa và kiểm tra không save thêm sau sửa. FE vẫn nên bỏ yêu cầu dư như ghi chú ở trên.

Sau bổ sung tương thích này, Maven package toàn workspace thành công: 174 tests / 32 classes, 0 lỗi, 0 bỏ qua.

## Xác minh

- Regression trước sửa lỗi cùng NanoOfSecond; sau sửa kiểm tra cả JDBC extractor và binder của mapping Hibernate thật.
- SQL Server thật đọc lại TIME(7) chính xác; bind LocalTime tương thích driver đang dùng (driver mặc định có làm tròn phần thập phân khoảng 1/300 giây khi gửi như DATETIME, không đổi cấu hình kết nối toàn hệ thống).
- Service thực tế sau sửa trả MY_TASKS_COUNT=1; task177 CLEAN, TODO, B-03, horse=null, canComplete=true. Transaction chỉ đọc và rollback.
- Maven package toàn workspace: 173 tests / 32 classes, 0 lỗi, 0 bỏ qua. Các thay đổi tạo chuồng chưa commit thuộc công việc trước, không nằm trong commit sửa lỗi này.
