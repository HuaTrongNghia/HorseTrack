# Nhân viên dừng phiên khi HLV chưa phản hồi

## API

`PUT /api/v1/training-sessions/{sessionId}/groom-stop` yêu cầu tài khoản Groom đúng người được giao phiên.

```json
{
  "description": "Ngựa vẫn thở mạnh và nhịp tim chưa ổn định",
  "severity": "HIGH"
}
```

`description` sau khi bỏ khoảng trắng đầu cuối dài từ 5 đến 1000 ký tự. `severity` bắt buộc, nhận LOW, MEDIUM, HIGH, CRITICAL.

Thành công trả HTTP 200 và `ApiResponse.data` có dạng

```json
{
  "status": "STOPPED",
  "caseCode": "C-0042"
}
```

Điều kiện dừng gồm phiên PAUSED_PENDING_TRAINER, có cảnh báo UNSEEN, thời điểm hiện tại đã qua pausedAt cộng thời hạn phản hồi của HLV và ngựa chưa bị VetLock. Thời hạn lấy từ `app.training.trainer-response-minutes`, mặc định 10 phút. Thời điểm bằng đúng hạn vẫn chưa được tính quá hạn.

Sai nhân viên trả HTTP 403. Sai trạng thái, chưa quá hạn, HLV đã xác nhận hoặc ngựa bị khóa trả HTTP 409 cùng lý do trong message. Dữ liệu mô tả/mức độ không hợp lệ trả HTTP 400. Không tìm thấy phiên trả HTTP 404.

## Trạng thái và số đo

Ngựa tự tạm dừng ở cảnh báo sau 5 số đo vượt ngưỡng liên tiếp theo luồng hiện có. Khi tạm dừng, FE tiếp tục gửi số đo để biểu đồ nhịp tim chạy. BE ghi tốc độ bằng 0 và giữ quãng đường. Xác nhận cảnh báo của HLV chuyển UNSEEN sang ACKNOWLEDGED. Khi hết UNSEEN, trainerOverdue và canGroomStop đều false.

TrainingSessionDTO bổ sung các thuộc tính sau, đồng thời các bản lịch tập và lịch sử kết quả cũng có cùng thuộc tính

| Thuộc tính | Giá trị |
| --- | --- |
| canGroomStop | Boolean, đủ điều kiện nghiệp vụ để nhân viên được giao dừng |
| stoppedBy | GROOM, TRAINER hoặc null khi chưa có thông tin người dừng |
| stopCaseCode | Mã ca bác sĩ tạo lúc dừng, null khi không có |

Chỉ hiển thị nút dừng trong màn hình Groom của người được giao, kết hợp `canGroomStop`. Thời hạn có thể qua sau khi tải màn hình, nên tải lại dữ liệu hoặc thăm dò định kỳ. BE kiểm tra lại khi nhận yêu cầu, FE cần hiển thị message của HTTP 409 rồi cập nhật phiên.

Sau dừng thành công, dừng gửi /readings và /recovery, hiển thị trạng thái STOPPED cùng mã ca. Những API nhập số đo vào phiên đã kết thúc trả HTTP 400. Các cảnh báo mở chuyển RESOLVED và có resolvedAt, trạng thái hồi phục được xóa, bộ đếm vượt ngưỡng trở về 0.

HLV gọi /acknowledge-alert, /resume hoặc /stop sau khi Groom đã dừng nhận HTTP 409 với nội dung phiên đã được Mã phu dừng và mã ca. HLV tiếp tục được dùng /evaluate cho phiên STOPPED theo quy tắc đánh giá hiện có.

## Chuông thông báo

Loại mới `TRAINING_STOPPED_BY_GROOM` gửi đến bác sĩ đang hoạt động với link `/vet/cases`, HLV phụ trách với link `/trainer/sessions/{id}`, quản lý CLB đang hoạt động với link `/manager/training`. Tiếp tục dùng cửa sổ đọc đầy đủ nội dung thông báo.

Ca được lưu với source GROOM_REPORT, trainingDayId bằng sessionId và loại “Vượt ngưỡng khi tập”. Nội dung gồm mô tả của Groom cùng nhịp tim, tốc độ và ngưỡng của cảnh báo. Audit dùng GROOM_STOP_SESSION. BE cũng kiểm tra các ca này khi bắt đầu phiên tiếp theo của cùng ngựa để chờ bác sĩ xử lý.

## Database

Áp dụng `src/main/resources/db/training_groom_stop.sql` sau khi có bản sao lưu đã kiểm tra, trước khi triển khai BE. Script thêm stopped_by và stop_case_code vào Training_Sessions. Hai cột cho phép null để hỗ trợ dữ liệu cũ. Các phiên cũ chưa lưu người dừng có thể trả stoppedBy=null. Các schema mô phỏng, cảnh báo và chín đoạn trước đó cần được cài sẵn.
