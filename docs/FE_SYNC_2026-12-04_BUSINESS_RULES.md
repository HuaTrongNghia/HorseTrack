# Đồng bộ FE: quy tắc giải đấu, nhịp tim, phân công và quyết định chủ ngựa

BE được sửa theo thiết kế đã duyệt ngày 04/12/2026. Không sửa FE. Các đường dẫn dưới đây gồm `/api/v1`; client `be` đã có prefix thì dùng phần sau prefix. Response dùng `ApiResponse`, dữ liệu trong `data`.

## 1. Chuẩn tên

Áp dụng ở BE khi tạo/sửa giải đấu (name, organizer, location), công bố giải và tạo/sửa nhà cung cấp (supplierName).

- Chuẩn hóa Unicode NFC, trim và gộp khoảng trắng Unicode.
- Nhận chữ Unicode, số, dấu gạch ngang và các dấu `, . : ; ' ’ & ( ) /`.
- Phải có chữ. Không nhận toàn số, số dính đầu một từ như `00whdf` hoặc `Giải 00whdf`, chuỗi một chữ/số lặp từ 6 lần, ký tự ngoài tập cho phép.
- Nhận `Đi tìm Ánh Sáng`, `Giải đua 2026`, `CLB B3W`, `123 Nguyễn Huệ`.
- Giới hạn: tên giải/ban tổ chức/nhà cung cấp 150 ký tự; địa điểm giải 100 ký tự sau chuẩn hóa.
- Đây là kiểm tra theo quy tắc, không nhận định ý nghĩa ngôn ngữ. FE cần hiển thị lỗi 400 từ BE, không chỉ kiểm tra độ dài.

## 2. Giải đấu: lệ phí, bảng thưởng, số suất

POST/PUT `/api/v1/tournaments` theo endpoint hiện có bổ sung `minSlots`. PUT dùng `/{id}`. Ví dụ phần payload liên quan (các trường ngày, tuổi, cân nặng, giống, cự ly vẫn bắt buộc như trước):

```json
{
  "name":"Đi tìm Ánh Sáng",
  "organizer":"CLB B3W",
  "location":"123 Nguyễn Huệ",
  "entryFee":100000,
  "minSlots":3,
  "slots":10,
  "prizes":[{"rank":1,"amount":1000000},{"rank":2,"amount":750000},{"rank":3,"amount":500000}]
}
```

Quy tắc:
- `minSlots` mặc định 3 khi bỏ trống; minSlots và slots trong 3..500; slots là tối đa và phải >= minSlots.
- Mỗi khoản thưởng >= entryFee × 5.
- Sắp theo rank tăng dần thì amount giảm nghiêm ngặt; không nhận bằng nhau hoặc trùng hạng. Không ép rank phải liên tục.
- Số hạng thưởng <= slots. Phải có ít nhất một khoản dương, kể cả giải miễn phí.
- Tiền phải lưu chính xác theo VND trong cột DECIMAL: tối đa 2 chữ số thập phân hiệu dụng; lệ phí tối đa 10 chữ số nguyên, tiền thưởng tối đa 16 chữ số nguyên. Không làm tròn âm thầm để lách thứ tự thưởng.
- Công bố giải cũng kiểm tra các quy tắc này. Giải cũ không đạt chuẩn cần quản lý sửa trước khi công bố lại.
- Giữ kiểm tra lịch thi/hạn đăng ký, điều kiện tuổi/cân nặng/giống, số suất đang giữ hiện có.

Response giải trả `minSlots` và `slots`. Giải cũ có 1–2 suất vẫn đọc/lưu lịch sử bình thường; minSlots kế thừa không vượt sức chứa cũ. Việc tạo/sửa mới theo chuẩn >=3. minSlots chưa gây tự hủy/hoàn tiền nếu số đăng ký thực tế ít hơn minSlots.

FE: cập nhật form giải đấu, validator bảng thưởng, nhãn “Số suất tối thiểu”/“Số suất tối đa” và kiểu dữ liệu DTO; không đổi slots thành tên field khác khi gửi BE.

## 3. Ngưỡng nhịp tim dưới và trên

Thêm `minHeartRate` cạnh `maxHeartRate` trong:
- Bộ thông số giai đoạn giáo án `phases[]`.
- Request tạo phiên tập, request resume/điều chỉnh phiên.
- DTO chi tiết phiên, lịch tập và các response chứa bộ thông số giai đoạn.

Ví dụ phần payload:

```json
{"minHeartRate":60,"maxHeartRate":180}
```

Công thức cảnh báo (đơn vị bpm): thấp khi `heartRate < minHeartRate - 5`; cao khi `heartRate > maxHeartRate`. Với 60/180: 54 cảnh báo, 55 không cảnh báo thấp, 180 không cảnh báo cao, 181 cảnh báo. `minHeartRate` dương và nhỏ hơn ngưỡng trên; ngưỡng trên mới nhập 60..300. Số đo vẫn nhận 1..300 để ghi nhận cả số đo nguy hiểm rồi cảnh báo, không từ chối lưu vì số đo ngoài dải an toàn.

Không bắt nhân viên nhập ±5; BE áp dụng dung sai cho ngưỡng dưới. Thêm hai ô ngưỡng khi lập giáo án/tạo phiên/điều chỉnh, và hiển thị cả hai trên biểu đồ. Không dùng `heartRate >= maxHeartRate` làm cảnh báo.

Mỗi reading/recovery mới trả snapshot `minHeartRate`, `maxHeartRate`, `thresholdExceeded`, `alertReasons` (mảng gồm HEART_RATE_LOW / HEART_RATE_HIGH / SPEED_HIGH hoặc rỗng). Bản ghi lịch sử chưa có snapshot/reasons trả null ở các trường đó; không coi null là số 0. Hiển thị lý do cảnh báo từ BE thay vì tự tính lại bằng ngưỡng giáo án hiện tại.

Giữ theo dõi 3 đoạn đường, monitoringStatus và quyết định resume ngay đã triển khai trước. Khi resume, các trường bỏ trống giữ giá trị phù hợp hiện có; ngưỡng trên không được tăng so với lúc tạm dừng. Thay đổi áp dụng cho phiên đang chỉnh và các phiên chưa bắt đầu trong cùng giai đoạn, không ghi đè phiên đã kết thúc.

Ngưỡng dưới dữ liệu cũ mặc định hiệu dụng là min(60, maxHeartRate−1), vì giai đoạn cũ có thể có max=40. Không tự đổi ngưỡng trên cũ thành 240. Kết luận cảnh báo đã lưu luôn được giữ; số đo cũ không tự xuất hiện cảnh báo thấp mới sau deploy.

## 4. Nhà cung cấp: bỏ email

Request/response nhà cung cấp không còn `contactEmail`. Client cũ gửi trường này được bỏ qua; dữ liệu email cũ trong DB được giữ, không xóa cột.

FE: bỏ ô email, kiểm tra email, trường email trong type/API mapping và dòng email trong cột Liên hệ. Giữ supplierName, contactPhone, address, isActive theo contract hiện có. Ví dụ:

```json
{"supplierName":"Công ty Vật tư B3W","contactPhone":"0901234567","address":"123 Nguyễn Huệ","isActive":true}
```

## 5. Quản lý phân công HLV trực tiếp

Giữ API:
- `PUT /api/v1/horses/{id}/assign-trainer` với `{"trainerId":3}`.
- `DELETE /api/v1/horses/{id}/assign-trainer` để bỏ phân công.

Response trả thông tin ngựa với assignedTrainerId/assignedTrainerName mới ngay. Không hiển thị “chờ HLV xác nhận”. Refresh danh sách/chi tiết ngựa sau thành công.

Giữ tối đa 5 ngựa/HLV và chặn khi ngựa có giáo án mở; HLV phải đang hoạt động và đã xác nhận tài khoản. Chỉ tính ngựa đang thực sự được giao, không tính yêu cầu cũ như chỗ sắp trống. Mọi thay đổi có audit, chuông TRAINER_ASSIGNMENT cho HLV cũ, HLV mới và quản lý thực hiện.

FE bỏ thẻ xác nhận/từ chối phụ trách ngựa của HLV. Các yêu cầu TRAINER_HORSE/TRAINER_RELEASE cũ không được chấp nhận/từ chối lại; migration đóng PENDING cũ. API danh sách pending chỉ còn yêu cầu khu chuồng của Groom. Luồng Groom xác nhận khu chuồng giữ nguyên.

Chức năng quản lý đổi chuồng `PUT /horses/{horseId}/stall` đã có trước vẫn giữ nguyên; không nhầm với phân công HLV.

## 6. Chủ ngựa quyết định sau khi HLV từ chối

HLV tiếp tục gọi `/race-proposals/{id}/trainer-decision`. Đồng ý -> WAITING_VET_EXAM như trước; từ chối -> OWNER_REVIEW, giữ suất và báo chủ ngựa. stageDeadline tối đa 2 ngày từ lúc từ chối, không vượt hạn đăng ký chung.

RaceProposalDTO bổ sung:
- `ownerDecisionActions`: ["KEEP","CHANGE","CANCEL"] khi còn được quyết định, mảng rỗng khi không được thao tác.
- `replacesEntryId`: ID đề xuất trước nếu đây là bản thay thế do đổi ngựa.
- status OWNER_REVIEW / OWNER_EXPIRED; stageDeadline vẫn là hạn hiện tại. HLV vẫn có trainerApproved=false và lý do cũ khi chủ ngựa chọn KEEP.

```http
PUT /api/v1/race-proposals/21/owner-decision
Content-Type: application/json

{"action":"KEEP"}
```

Các lựa chọn:
- KEEP: tiếp tục cùng ngựa, BE kiểm tra lại điều kiện và chuyển thẳng chờ bác sĩ; không cần khiếu nại/quản lý duyệt.
- CHANGE: gửi `{"action":"CHANGE","horseId":12}` với ngựa khác của cùng chủ. BE kiểm tra ngựa/HLV, đóng bản cũ CANCELLED giữ đầy đủ ý kiến, tạo bản mới WAITING_TRAINER nhận lại suất trong cùng transaction. Response data là **đề xuất mới**, dùng proposalId mới cho các thao tác sau. Không xếp lại cuối hàng chờ trong lúc bàn giao suất.
- CANCEL: gửi `{"action":"CANCEL"}` để hủy đề xuất của chủ ngựa, không hủy toàn bộ giải. BE trả suất và đôn hàng chờ. API cancel cũ cũng hỗ trợ OWNER_REVIEW còn hạn.

Chỉ chủ ngựa của hồ sơ được quyết định; quá hạn hoặc thao tác lặp bị từ chối. Job đóng OWNER_REVIEW hết hạn thành OWNER_EXPIRED, giải phóng suất và gửi thông báo. Không tự chuyển TRAINER_REJECTED lịch sử sang OWNER_REVIEW.

FE: thêm ba hành động ở đề xuất của chủ ngựa khi BE trả ownerDecisionActions; chọn ngựa thay thế từ ngựa đủ điều kiện của chủ; cập nhật timeline/lọc trạng thái, badge số suất, nhắc hạn và liên kết lịch sử. Đổi ngựa có thể tạo thêm một dòng lịch sử; không ẩn/xóa ý kiến HLV của dòng cũ.

Khiếu nại lịch sử còn được hỗ trợ nhưng quản lý không thể phục hồi suất nếu giải đã đầy. Từ bác sĩ khám trở đi giữ nguyên luồng thanh toán/đăng ký hiện có.

## 7. Migration và phát hành

Chưa chạy các script này lên production trong phần triển khai local. Trước khi deploy, phải backup và xác minh backup; sau đó chạy:
1. `src/main/resources/db/tournament_rules.sql`
2. `src/main/resources/db/training_heart_rate_ranges.sql`
3. `src/main/resources/db/race_owner_review.sql`
4. `src/main/resources/db/trainer_assignment_immediate.sql`

Giả định database đã có luồng 5 và các migration ảnh ngựa/ba đoạn đường của bản a871122. Script OWNER_REVIEW bổ sung FK lịch sử, trạng thái và các unique indexes active; không tự kích hoạt lại đề xuất bị từ chối cũ. Các script có GO cần client tách batch phù hợp. Triển khai FE cùng contract mới để các nút/chỉ số mới hiển thị đúng.

## 8. Xác minh bản BE local

Ngày 04/12/2026: Maven package từ mã nguồn hiện tại đã thành công; 139 test trong 27 lớp, không lỗi và không bỏ qua. Đã có kiểm thử cho ranh giới nhịp tim, lịch sử cảnh báo, bảng thưởng/số suất, quyền chủ ngựa, giữ/đổi/hủy suất, phân công trực tiếp và khóa y tế đồng thời với đổi ngựa. Migration SQL và kiểm tra tranh chấp trên SQL Server thực tế chưa được chạy trong lượt triển khai local này.
