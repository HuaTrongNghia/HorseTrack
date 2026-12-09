# Đồng bộ flow y tế theo sơ đồ đã duyệt

## Trình tự nghiệp vụ

| Bước | Người thực hiện | Kết quả BE |
| --- | --- | --- |
| Tiếp nhận sự cố | HLV hoặc Groom theo luồng báo sự cố/phiên tập hiện có | Ca bác sĩ được tạo khi sự cố đã được chuyển sang bác sĩ, có thông báo chuông. |
| Khám và kết luận | Bác sĩ | Chọn cần điều trị hoặc tiếp tục theo dõi. |
| Tiếp tục theo dõi | Bác sĩ | Đóng ca và thông báo kết luận cho chủ ngựa, người báo sự cố. |
| Cần điều trị | Bác sĩ | Bật VetLock, thông báo ngừng tập, lập phác đồ theo giai đoạn. |
| Thẩm định toàn bộ thuốc | Quản lý kho | Kiểm tra nhu cầu cộng dồn mọi giai đoạn, tồn thực và đơn nhập có thể về kịp ngày bắt đầu phác đồ. |
| Thiếu hoặc về trễ | Quản lý kho | Trả REQUIRES_VET_REVIEW và thông báo bác sĩ điều chỉnh đơn. |
| Đáp ứng kế hoạch | Quản lý kho | STOCK_AVAILABLE, lập/thông báo hóa đơn giai đoạn hiện tại. |
| Trước điều trị | Chủ ngựa, kho, bác sĩ | Thanh toán giai đoạn rồi cấp thuốc thực tế và điều trị. Ca cấp cứu được bỏ qua chờ thanh toán. |
| Hoàn thành giai đoạn | Bác sĩ | Mở hóa đơn giai đoạn tiếp theo, tiếp tục theo thứ tự. |
| Chưa trả đúng hạn | Hệ thống | paymentGate phân biệt chờ thanh toán và Medical Freeze. VetLock vẫn có hiệu lực. |
| Hoàn tất điều trị | Bác sĩ | Hoàn thành phác đồ rồi xác nhận hồi phục của ca. |
| Hồi phục và thanh toán đủ | Hệ thống | Mở VetLock, thông báo HLV và gửi tổng kết cho chủ ngựa. |

## Kết luận khám

`POST /api/v1/medical/cases/action` bổ sung `requiresTreatment`.

```json
{
  "caseId": "C-0007",
  "vetNotes": "Kết quả khám lâm sàng",
  "treatmentDirection": "Hướng xử lý của bác sĩ",
  "requiresTreatment": true
}
```

Gửi `true` khi cần điều trị và khóa tập. Gửi `false` khi kết luận tiếp tục theo dõi và đóng ca. FE cần gửi lựa chọn rõ ràng. FE cũ bỏ thuộc tính vẫn dùng hành vi ghi kết quả và chuyển MONITORING.

Tạo phác đồ điều trị cũng bảo đảm ngựa đã được khóa tập. Một chỉ định y tế mới làm mất hiệu lực xác nhận hồi phục cũ. Thay đổi sức khỏe sang HEALTHY tự nó chưa đáp ứng điều kiện mở VetLock.

## Thẩm định kho và cấp thuốc

`PUT /api/v1/inventory/protocols/{protocolId}/stock-check` dùng DTO hiện có. Với thuốc thiếu, gửi `shortages` gồm `itemId` và `purchaseOrderId` để liên kết đơn nhập thực tế. ETA do FE gửi có thể được giữ để tương thích, nhưng kết quả thẩm định dùng ETA lưu trên đơn nhập.

BE kiểm tra số lượng chưa nhận của đơn, trạng thái đơn và lượng đã được cam kết cho phác đồ khác. Hợp đồng hiện có hỗ trợ một đơn nhập được chọn cho mỗi mặt hàng thiếu. Đơn được chọn cần đủ bù phần thiếu và về chậm nhất vào ngày bắt đầu sớm nhất trong các giai đoạn.

`STOCK_AVAILABLE` biểu thị đã duyệt khả năng đáp ứng toàn bộ kế hoạch. Các dòng thuốc chưa nhập thực tế vẫn có `status=SHORT` và `qtyHeld` chỉ phản ánh hàng đã giữ thực tế. FE cần hiển thị cả trạng thái kế hoạch và tình trạng hàng thực tế từng dòng.

Sau kho duyệt, FE có thể chuyển sang thanh toán/cấp phát theo dữ liệu trả về. Bước bác sĩ `/confirm` cũ vẫn tương thích, giao diện mới có thể bỏ yêu cầu phải bấm thêm bước này.

Khi cấp thuốc, gửi `phaseNos` rõ ràng trong API `/dispense` hiện có, nhất là khi đã đang điều trị. BE chặn cấp giai đoạn chưa đến lượt, chưa thanh toán hoặc chưa có thuốc thực tế. Ca cấp cứu bỏ qua điều kiện thanh toán, vẫn kiểm tra thứ tự và thuốc thực tế. Khi đang IN_TREATMENT, bỏ `phaseNos` tiếp tục mang nghĩa cấp thuốc bổ sung của API cũ.

Nhận hàng từ đơn có liên kết sẽ đánh giá lại phần hàng còn thiếu. Đổi ETA hoặc hủy đơn làm mất khả năng đáp ứng sẽ được thông báo cho bác sĩ. Phác đồ chưa bắt đầu được trả về xem xét. Phác đồ đã cấp thuốc giữ tiến trình lâm sàng cùng cờ trễ và ghi chú để bác sĩ xử lý.

## Thanh toán theo giai đoạn

BE phát hành hóa đơn cho giai đoạn đầu sau khi kho duyệt. Sau khi bác sĩ hoàn thành giai đoạn trước, BE phát hành hoặc thông báo hóa đơn của giai đoạn kế tiếp. Hóa đơn tương lai đã có trong dữ liệu cũ được giữ và chỉ thanh toán theo thứ tự.

Hạn thanh toán là ngày bắt đầu giai đoạn. Hoàn thành giai đoạn trước sớm không tự kéo hạn hóa đơn của giai đoạn tiếp theo về hôm nay. Nếu bác sĩ chủ động bắt đầu sớm, ngày bắt đầu và hạn tương ứng được cập nhật theo thao tác đó.

TreatmentProtocolDTO có thêm các trường sau

| Trường | Giá trị |
| --- | --- |
| paymentGate | CLEAR, WAITING_PAYMENT, MEDICAL_FREEZE hoặc EMERGENCY |
| medicalFrozen | true khi paymentGate là MEDICAL_FREEZE |
| trainingLocked | Trạng thái khóa tập hiện tại của ngựa |

WAITING_PAYMENT là giai đoạn đã đến lượt nhưng còn khoản phải thanh toán. Ngày đến hạn vẫn thuộc chờ thanh toán. MEDICAL_FREEZE áp dụng khi ngày hiện tại đã qua hạn. Có thể giữ mã state ON_HOLD_PAYMENT trong luồng cũ, FE dùng paymentGate để phân biệt nội dung hiển thị.

EMERGENCY cho phép điều trị dù chưa trả tiền. Chi phí vẫn được ghi nhận và phải hoàn tất để mở khóa sau khi xác nhận hồi phục. Thuốc bổ sung có hóa đơn riêng và được tính vào công nợ cuối ca.

`phaseProgress` bổ sung PENDING cho giai đoạn chưa đến lượt, WAITING_DISPENSING cho giai đoạn đã thanh toán nhưng còn chờ cấp thuốc. Sử dụng canStart, canFinish và finishBlockedReason để điều khiển nút. API bắt đầu điều trị yêu cầu kho đã cấp thuốc của giai đoạn.

## Xác nhận hồi phục và mở khóa

Sau khi các phác đồ đã được hoàn thành/kết thúc, bác sĩ gọi

`PUT /api/v1/medical/cases/{caseRef}/recover`

```json
{
  "outcome": "Ngựa đã hồi phục theo đánh giá lâm sàng của bác sĩ"
}
```

`caseRef` nhận mã ca hoặc ID. Kết luận sau khi bỏ khoảng trắng đầu cuối cần từ 5 đến 1000 ký tự. Bác sĩ xác nhận ca hiện tại, ca lịch sử không được dùng thay thế để mở khóa ca đang chờ chi phí.

BE ghi nhận thời điểm hồi phục, kết luận và bác sĩ, đóng ca rồi kiểm tra điều kiện mở khóa. Nếu còn công nợ của ca, thao tác vẫn ghi nhận hồi phục và trả `trainingLocked=true`. Các hóa đơn thuộc mọi phiên bản phác đồ của ca đó, bao gồm thuốc bổ sung, được kiểm tra. Nợ từ ca lịch sử khác không được gộp vào khoản phải thu của ca hiện tại.

Sau thanh toán đã được xác minh, BE kiểm tra lại xác nhận hồi phục và các điều kiện y tế trước khi mở khóa. Thanh toán khi chưa được bác sĩ xác nhận hồi phục sẽ tiếp tục giữ khóa. Các ca khám hoặc điều trị khác còn mở cũng ngăn mở khóa. Xử lý mở khóa chạy sau khi giao dịch thanh toán đã commit, có cơ chế thử lại định kỳ khi lỗi tạm thời. FE nên tải lại hồ sơ khi nhận thông báo kết quả.

API mở khóa cũ và cập nhật `isLocked=false` trên hồ sơ ngựa đều đi qua kiểm tra chung, vì vậy FE cần hiển thị message BE khi thao tác bị từ chối.

## Tổng kết cho chủ ngựa

`GET /api/v1/medical/cases/{caseRef}/summary` trả tổng kết của ca. Bác sĩ và quản lý CLB có quyền đọc. Chủ ngựa chỉ đọc ca của mình, HLV chỉ đọc ngựa được phân công.

Response trong `ApiResponse.data` gồm `horseId`, `caseId`, `caseCode`, `clinicallyRecoveredAt`, `trainingLocked`, `clearanceStatus`, `outcome`, `totalBilled`, `totalPaid`, `totalOutstanding`, `protocols`, `invoices`. Protocols chứa chi tiết phác đồ, các giai đoạn, thuốc, kết quả kiểm kho và ghi chú lâm sàng. Invoices chứa mã, trạng thái và số tiền từng hóa đơn. Tổng chi phí/thanh toán loại các hóa đơn đã hoàn hoặc đang xử lý hoàn tiền khỏi phần chi phí điều trị ròng, vẫn trả từng hóa đơn để tra cứu.

clearanceStatus gồm CLEARED, AWAITING_RECOVERY, WAITING_PAYMENT, MEDICAL_FREEZE, WAITING_MEDICAL_CLEARANCE. Khóa y tế thực tế lấy theo trainingLocked. Trường hợp ca đã hồi phục nhưng ngựa còn ca khác chưa đóng có WAITING_MEDICAL_CLEARANCE.

Khi mở khóa thành công, chủ ngựa nhận MEDICAL_CASE_SUMMARY và HLV nhận MEDICAL_CLEARED. Kết luận không điều trị dùng MEDICAL_CASE_CONCLUDED. Hồi phục nhưng còn chờ điều kiện mở khóa dùng MEDICAL_RECOVERED_AWAITING_CLEARANCE. Kết quả kho dùng PROTOCOL_STOCK. Tiếp tục hiển thị đầy đủ nội dung thông báo trong cửa sổ chi tiết.

## Database và triển khai

Áp dụng `src/main/resources/db/medical_recovery_clearance.sql` sau khi có bản sao lưu đã kiểm tra, trước khi triển khai BE. Script thêm `Horses.medical_recovered_at` và `Horses.medical_recovery_case_id`, cùng khóa ngoại tới Vet_Cases. Các cột mới cho phép null cho dữ liệu cũ. BE không tự suy ra rằng ngựa đã hồi phục từ một hồ sơ cũ chưa có xác nhận theo luồng mới.

Trong lần sửa code này, migration được chuẩn bị trong source. Database đang chạy và FE chưa được cập nhật.

## Kiểm chứng BE

Maven package offline hoàn tất: 281 test, không lỗi, không thất bại, không bỏ qua. Các test bao phủ thẩm định kho toàn phác đồ, hóa đơn theo thứ tự giai đoạn, cấp cứu, nợ ca hiện tại, xác nhận hồi phục, chống mở khóa qua API cũ và thử lại sau thanh toán. Chưa kiểm thử tích hợp trên database triển khai với migration mới.
