# Đồng bộ FE: thông báo, hồ sơ, chuyển chuồng và phiên tập

Chỉ BE được sửa. Các đường dẫn API bên dưới bao gồm `/api/v1`; client FE `be` đang có prefix này thì bỏ prefix khi gọi. Các response dùng `ApiResponse`, dữ liệu trong `data`.

## 1. Chuông thông báo và hồ sơ mới

BE gửi purpose `HORSE_REGISTRATION` cho các Club Manager đang hoạt động khi nộp mới/nộp lại thành công. Link đi đến `/manager/registrations/REG-xxxx` theo horseId, không dùng registrationId thay vào route.

Trong `src/components/layout/NotificationBell.tsx`:
- Nhấn thông báo mở modal, không chuyển trang ngay. Gọi `GET /api/v1/notifications/{id}` để lấy bản đầy đủ: id, purpose, title, message, link, read, createdAt.
- Chỉ người nhận xem được; ID không tồn tại hoặc thuộc người khác trả 404.
- Render message như text với `white-space: pre-wrap`, không render HTML, không cắt bằng line-clamp trong modal; có cuộn, nút đóng, hỗ trợ bàn phím. Có thể giữ preview ngắn ở danh sách.
- Gọi `PUT /api/v1/notifications/{id}/read` khi đã mở, cập nhật badge qua API unread-count hiện có. Nút “Xem trang liên quan” mới điều hướng tới link.
- BE đã bỏ cắt message 1.000 ký tự; dữ liệu cũ đã bị cắt không phục hồi tự động.

## 2. Nộp lại hồ sơ: giữ hai tệp

API nộp lại hiện có không đổi payload. BE tạo hồ sơ PENDING_REVIEW mới, sao chép các tệp `OWNERSHIP` và `OTHER` (giấy sức khỏe) cùng bytes sang hồ sơ mới, giữ hồ sơ cũ nguyên vẹn. Các attachmentId/fileUrl của bản mới khác bản cũ.

Trong OwnerRegistrations, OwnerRegistrationCreate, `features/registration-attachments/OwnerAttachments.tsx`, `api/hybridAdapter.ts`:
- Sau nộp lại, tải lại lịch sử hồ sơ/danh sách tệp thay vì xóa state rồi bắt chọn tệp mới.
- Hiển thị tệp theo registrationId mới nhất; không gộp bản mới và bản lịch sử thành tệp trùng trên form.
- Hiển thị fileName, nút xem/tải theo fileUrl với token. Không thể đặt `value` cho input file của trình duyệt; trạng thái “đã có tệp lưu” phải hiển thị riêng.
- Chỉ upload khi người dùng chủ động bổ sung/thay thế. Khi thay tệp, xóa đúng attachmentId thuộc hồ sơ PENDING mới sau khi upload thành công.
- Nếu BE báo tệp gốc không có nội dung, lần nộp lại rollback, hồ sơ cũ còn nguyên; báo lỗi cho người dùng, không giả vờ đã giữ tệp.

## 3. Quản lý chuyển chuồng

Thêm thao tác quản lý tại chi tiết ngựa hoặc sơ đồ chuồng. Endpoint chỉ Club Manager:

```http
PUT /api/v1/horses/21/stall
Content-Type: application/json

{"stallId":12,"groomId":8,"note":"Bàn giao sang khu B"}
```

`stallId` bắt buộc >0, `groomId` tùy chọn >0, `note` tối đa 500 ký tự. Nếu khu mới có nhiều Groom đủ điều kiện thì phải chọn người; chỉ có một người thì BE tự chọn. Khu không có Groom hoạt động/đã xác nhận sẽ bị từ chối.

Response `data`: horseId, oldStallId, oldStallCode, newStallId, newStallCode, groomId, transferredTaskCount. Chuồng đích phải khác, trống và CLEAN. Chỉ chuyển ngựa đã duyệt/có chuồng. BE đổi chuồng cũ thành NEEDS_CLEANING, bàn giao TODO/IN_PROGRESS, giữ nguyên DONE/SKIPPED và toàn bộ chỉ dẫn/khẩu phần/thuốc/ghi chú. Không tự đổi người thực hiện phiên tập.

BE gửi `HORSE_STALL_TRANSFERRED` cho nhân viên khu cũ và mới, không gửi trùng một người. Sau thành công refresh sơ đồ chuồng, chi tiết ngựa và danh sách việc.

Groom mới đọc lịch sử chăm sóc:
`GET /api/v1/care-tasks/horses/{horseId}/history?page=0&size=20`
trả Page<CareTaskDTO> các việc DONE/SKIPPED, size 1..50, chỉ Groom thuộc khu hiện tại được đọc. Quyền hoàn thành việc vẫn theo người được giao, không theo lịch sử.

## 4. Ba đoạn đường thay cho nhập giờ

Trong GroomSessionRun/ReadingForm.tsx và `api/hybridAdapter.ts`, thay input thời gian bằng ba đoạn do BE trả về. DTO lịch tập/chi tiết phiên/giáo án bổ sung:

```json
{
  "totalDistanceM": 1000,
  "targetSpeedKmh": 25,
  "segments": [
    {"segmentNo":1,"fromM":0,"toM":333.33,"recorded":false},
    {"segmentNo":2,"fromM":333.33,"toM":666.67,"recorded":false},
    {"segmentNo":3,"fromM":666.67,"toM":1000,"recorded":false}
  ],
  "monitoringStatus":"NO_READINGS"
}
```

Vẫn gọi `PUT /api/v1/training-sessions/{id}/start` trước khi nhập. Gửi chỉ số lần lượt:

```http
POST /api/v1/training-sessions/7/readings

{"segmentNo":1,"heartRate":135,"speedKmh":25.5}
```

Không gửi time cho phiên theo đoạn; BE tự ghi thời điểm. Readings trả thêm segmentNo, segmentStartM, segmentEndM, thresholdExceeded. Không tự tính lại các đoạn ở FE: sau chỉnh quãng đường phải refresh response vì các đoạn đã đo được giữ nguyên, phần còn lại chia lại.

Không cho nhập lặp/bỏ đoạn/thêm đoạn thứ tư. Khi đang chờ HLV thì khóa nhập đoạn tiếp theo. Hoàn thành phiên mới chỉ khi đủ ba đoạn và trạng thái IN_PROGRESS. Các số đo hồi phục dùng endpoint `/recovery` riêng và không tính thành đoạn.

`totalDistanceM == null` là phiên cũ: giữ chế độ nhập/đọc theo giờ, không tự biến readings cũ thành đoạn. Phiên mới được tạo/bắt đầu với quãng đường theo giáo án; giáo án thiếu quãng đường cần được bổ sung trước.

## 5. Vượt ngưỡng, hồi phục và HLV quyết định

`monitoringStatus`: NO_READINGS, NORMAL, EXCEEDED, RECOVERED. Dùng giá trị BE này để hiển thị “Vượt ngưỡng”/“Hồi phục”, cùng status/pausedReason để hiển thị quyết định đang chờ. Không suy ra hồi phục chỉ vì mảng recovery có dữ liệu: đó có thể là dữ liệu của lần tạm dừng trước.

BE xác định trạng thái hiện tại theo thứ tự ghi nhận readingId. Phiên cũ có giờ đo do người dùng nhập vẫn đọc được lịch sử theo giờ đo, nhưng giờ nhập lùi không thể ghi đè trạng thái cảnh báo mới.

Trong TrainerSessionDetail/DecisionForm.tsx, bỏ điều kiện bắt phải có recovery trước khi hiện/chạy hành động sửa và tập tiếp. Vẫn gọi:

```http
PUT /api/v1/training-sessions/7/resume

{"distanceM":1200,"targetSpeedKmh":20,"intensity":"LOW","maxHeartRate":170,"note":"Giảm cường độ, tiếp tục theo chỉ dẫn mới"}
```

Chỉ note là bắt buộc ở service; các thông số khác tùy chọn. Ngưỡng nhịp tim không được cao hơn ngưỡng cũ. BE áp dụng thay đổi lên phần còn lại và các phiên chưa bắt đầu trong cùng giai đoạn; không sửa các số đo/phiên đã kết thúc. Đã đủ ba đoạn thì không đổi quãng đường phiên đó nữa. Không cho tập tiếp khi đang có VetLock. BE gửi TRAINING_RESUMED cho Groom.

Nút dừng vẫn gọi `PUT /api/v1/training-sessions/{id}/stop` theo contract hiện tại; không cần nhập recovery trước. Không dùng endpoint execute để bỏ qua quyết định HLV.

## 6. Hướng dẫn có thể chỉnh sửa

BE đã bỏ thời lượng phút cố định trong hướng dẫn mặc định. FE hiển thị staffGuide/steps từ BE, loại bỏ bản hướng dẫn hard-code còn số phút trong TrainerPlanCreate/templates.ts hoặc các trang buổi tập nếu có.

Cho HLV phụ trách chỉnh hướng dẫn mọi loại giáo án, cả khi giáo án đang thực hiện:

```http
PUT /api/v1/training-plans/5/guide

{"customSummary":"Giữ nhịp chạy đều và theo dõi ngựa.","customSteps":["Khởi động nhẹ.","Đo chỉ số ở từng đoạn đường.","Thả lỏng và đưa ngựa về chuồng."]}
```

Response data={summary,steps}. Giới hạn summary 1.000 ký tự, 1..15 bước khi có nội dung, mỗi bước 300 ký tự. Với loại chuẩn, trường trống/không gửi khôi phục mặc định tương ứng; loại Khác cần cả mô tả và các bước. Đây là cập nhật toàn bộ hướng dẫn, không phải merge từng trường. Groom nhận TRAINING_PLAN_GUIDE_UPDATED.

## 7. Kết quả và ghi chú HLV cho chủ ngựa

Chủ ngựa nhận TRAINING_SESSION_COMPLETED khi hoàn thành và TRAINING_SESSION_EVALUATED khi HLV đánh giá (kể cả phiên STOPPED). Link `/owner/horses/{horseId}`.

API tiến độ hiện có đã trả `sessions[].evaluationScore`, `evaluationComment`, `evaluatedBy`, `evaluatedAt`; không chỉ dùng notes vì đánh giá được tách riêng. OwnerHorseDetail cần hiển thị đủ nhận xét, tên HLV và thời điểm. Nếu đã có điểm/nhận xét trên tab Thông tin, thêm đường dẫn/tab rõ ràng từ chuông để chủ ngựa tìm thấy.

## Migration và triển khai

Chưa chạy production trong thay đổi này. Trước khi deploy: sao lưu và xác minh backup, chạy `src/main/resources/db/app_notifications.sql` và `src/main/resources/db/training_distance_segments.sql` trên đúng SQL Server DB. Script có GO, cần client hỗ trợ GO hoặc chia batch. Các cột segment/snapshot nullable để giữ dữ liệu cũ. Dùng code BE và FE cùng contract mới trước khi mở các màn nhập theo đoạn.
