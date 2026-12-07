# Đồng bộ FE theo Need Fix

## Thông tin người phụ trách ngựa

Các API danh sách và chi tiết ngựa trả về `assignedTrainerId`, `assignedTrainerName` và bổ sung `assignedGrooms`.

```json
{
  "assignedTrainerId": 12,
  "assignedTrainerName": "Nguyễn Văn An",
  "assignedGrooms": [
    { "userId": 21, "fullName": "Trần Văn Bình" }
  ]
}
```

Hiển thị HLV ở thẻ ngựa và phần thông tin chi tiết. Khi `assignedTrainerName` trống, hiển thị “Chưa có”. Hiển thị tên các phần tử của `assignedGrooms` dưới nhãn “Người chăm ngựa”. Mảng rỗng hiển thị “Chưa có”.

BE xác định người chăm ngựa theo khu chuồng hiện tại, tài khoản Groom đang hoạt động và đã xác nhận email. Có thể có nhiều người cùng phụ trách một khu. Sau chuyển chuồng hoặc thay đổi phân công khu, tải lại hồ sơ để cập nhật danh sách.

## Hoàn thành dọn chuồng

Các API công việc chăm sóc bổ sung `completionBlockedReason`. Khi người được giao việc CLEAN đang có phiên `IN_PROGRESS` hoặc `PAUSED_PENDING_TRAINER`, `canComplete=false` và `completionBlockedReason` chứa hướng dẫn kết thúc phiên tập trước khi xác nhận dọn chuồng.

FE vô hiệu hóa nút hoàn thành theo `canComplete`, hiển thị `completionBlockedReason` khi có và tải lại danh sách sau khi kết thúc phiên tập. BE cũng kiểm tra lại khi nhận yêu cầu hoàn thành, kể cả công việc dọn chuồng trống có `horseId=null`. Hiển thị thông báo lỗi của API nếu trạng thái thay đổi sau lần tải danh sách.

## Chín đoạn quãng đường và biểu đồ tốc độ

Phiên mới khi bắt đầu dùng chín đoạn nhỏ. API giữ `segmentNo` là số nguyên 1 đến 9, đồng thời trả `label` trong `segments[]` và `segmentLabel` trong `readings[]`, `recovery[]` để hiển thị 1.1 đến 3.3. Có thêm `stageNo` và `subsegmentNo`. FE lấy bố cục từ mảng `segments` vì phiên cũ đang thực hiện hoặc đã kết thúc vẫn giữ ba đoạn và số liệu đã lưu.

Ví dụ tổng quãng đường 1000 m, các mốc là 0, 111.11, 222.22, 333.33, 444.44, 555.56, 666.67, 777.78, 888.89 và 1000.00. Dùng `fromM`, `toM` do BE trả về để tránh sai lệch làm tròn.

Các endpoint hiện có tiếp tục sử dụng

- `PUT /api/v1/training-sessions/{sessionId}/start` bắt đầu phiên.
- `POST /api/v1/training-sessions/{sessionId}/readings` nhận mẫu thủ công như `{"segmentNo":1,"heartRate":120,"speedKmh":20}`. Nhập lần lượt đủ chín đoạn cho phiên mới.
- Khi mô phỏng, gửi `{"simulated":true,"heartRate":120,"speedKmh":20}` và BE xác định đoạn theo quãng đường đã chạy.
- `POST /api/v1/training-sessions/{sessionId}/recovery` nhận nhịp tim hồi phục, thêm `simulated:true` nếu đang mô phỏng.
- Các API trên trả phiên tập cập nhật trong `ApiResponse.data`. API chi tiết giáo án và lịch phiên tập cũng có `segments`, `readings`, `recovery`.

Vẽ hai đường khác màu từ `heartRate` (bpm) và `speedKmh` (km/h), có chú giải và trục đơn vị riêng. Gộp mẫu chạy/hồi phục theo `recordedAt`, dùng `readingId` khi trùng giây. Thời gian `time` chỉ dùng nhãn vì độ chính xác có thể thấp hơn.

Khi `status=PAUSED_PENDING_TRAINER`, các mẫu mô phỏng tiếp theo được BE lưu với `speedKmh=0` và giữ nguyên `distanceCoveredM`. Mẫu làm phát sinh cảnh báo vẫn giữ tốc độ của thời điểm chạy đó. Mẫu hồi phục có tốc độ 0. FE dừng bộ đếm quãng đường và hoạt ảnh chạy theo trạng thái BE, chuyển sang endpoint hồi phục khi đang hồi phục. Sau quyết định cho tập tiếp, dùng các endpoint resume hiện có.

Việc hoàn thành phiên mô phỏng giữ quy tắc hiện có. Phiên nhập thủ công mới cần đủ chín đoạn, phiên thủ công cũ cần đủ ba đoạn.

## Giáo án chỉ nhập ngày bắt đầu

Khi tạo hoặc cập nhật giáo án, bỏ `endDate` khỏi payload hoặc gửi `null`. BE giữ hỗ trợ ngày kết thúc hữu hạn cho dữ liệu cũ. Ngày bắt đầu vẫn bắt buộc và các ràng buộc sức khỏe, lịch tập, đường tập, cường độ và thi đấu tiếp tục được kiểm tra.

Trong `src/api/trainerApi/plansApi.ts`, bỏ thuộc tính `endDate: iso(planEnd(...))` ở `bePlanBody` để FE ngừng tự suy ra ngày kết thúc từ số tuần. Các màn hình `TrainerPlanCreate/index.tsx`, `PhaseRow.tsx`, `templates.ts`, `PlanSummary.tsx` cần bỏ trường ngày kết thúc và các nội dung tổng tuần/tổng buổi phụ thuộc ngày hết hạn trong luồng mới.

Trong `src/api/hybridAdapter.ts`, kiểu `endDate` của giáo án và `weeks/endDate` của thông số giai đoạn phải cho phép `null`. Kiểm tra null trước khi tạo `Date` hoặc tính số tuần. Dùng `phase.current` từ API để xác định giai đoạn hiện hành. Cập nhật kiểu dữ liệu tương ứng trong `src/features/training-admin/trainingAdminApi.ts`.

Thông số cuối của giáo án có `endDate=null` áp dụng từ ngày bắt đầu trở đi. Giáo án vẫn tự hoàn thành theo quy tắc hiện có sau khi các phiên được kết thúc. Đây là bỏ hạn theo ngày, không phải giữ giáo án hoạt động vĩnh viễn. Giáo án cũ giữ các ngày đã lưu.

## Tạo tài khoản nhân viên

Trong `src/pages/manager/ManagerUsers/CreateStaffDialog.tsx`, bỏ hai ô “Số chứng chỉ hành nghề” và “Nơi công tác / phòng khám”. Trong `src/api/managerApi.ts`, payload tạo nhân viên mới bỏ `licenseNumber` và thông tin nơi công tác của bác sĩ. Phần phân công khu chuồng cho Groom vẫn cần dùng vì đây là dữ liệu vận hành.

BE chấp nhận thiếu hai trường này. Hồ sơ cũ và API cập nhật hồ sơ vẫn đọc được dữ liệu đã lưu. Với cột chứng chỉ bắt buộc trong database cũ, BE dùng giá trị lưu trữ tương thích sẵn có khi không cung cấp hoặc gửi chuỗi trắng.

## Yêu cầu xóa ngựa

Thêm nút “Yêu cầu xóa ngựa” cho chủ ngựa. Khi gửi, yêu cầu nhập lý do từ 5 đến 1000 ký tự. Luồng dùng các API sau

| Thao tác | API | Payload |
| --- | --- | --- |
| Chủ ngựa gửi yêu cầu | POST /api/v1/horses/{horseId}/deletion-requests | `{"reason":"Lý do yêu cầu xóa"}` |
| Xem yêu cầu | GET /api/v1/horses/deletion-requests?status=PENDING&page=0&size=10 | Chủ ngựa thấy yêu cầu của mình, quản lý thấy tất cả |
| Quản lý duyệt | PUT /api/v1/horses/deletion-requests/{requestId}/approve | `{"reason":"Lý do chấp thuận"}` |
| Quản lý từ chối | PUT /api/v1/horses/deletion-requests/{requestId}/reject | `{"reason":"Lý do từ chối"}` |

API danh sách trả Spring Page trong `ApiResponse.data`, gồm `content`, `number`, `size`, `totalElements`, `totalPages`. Bỏ `status` để xem tất cả, hoặc lọc `PENDING`, `APPROVED`, `REJECTED`.

Kết quả tạo và duyệt trả `requestId`, `horseId`, `horseName`, `ownerId`, `reason`, `status`, `requestedAt`, `decidedBy`, `decidedAt`, `decisionNote`. `reason` lưu lý do của chủ ngựa, `decisionNote` lưu lý do xử lý của quản lý. Các thao tác thành công trả HTTP 200.

Mỗi ngựa có tối đa một yêu cầu chờ duyệt. Yêu cầu bị từ chối có thể gửi lại sau khi giải quyết các điều kiện. Hiển thị thông báo lỗi của BE khi ngựa còn hoạt động hoặc hóa đơn chưa thanh toán. BE kiểm tra lại tại thời điểm duyệt vì hoạt động có thể phát sinh sau khi gửi yêu cầu.

Các điều kiện chặn gồm giáo án/buổi tập chưa kết thúc, ca khám/phác đồ đang mở, công việc chăm sóc, khẩu phần đang hiệu lực, yêu cầu đổi khẩu phần/phân công đang chờ, lịch tiêm, hồ sơ thi đấu hoặc khiếu nại đang xử lý và hóa đơn UNPAID/OVERDUE/PARTIALLY_PAID.

Sau duyệt, làm mới danh sách ngựa và yêu cầu. Ngựa được đánh dấu đã xóa, rời danh sách vận hành và phần chi tiết ngựa. BE giữ lịch sử đã phát sinh cho hóa đơn, y tế và nhật ký. Danh sách yêu cầu vẫn có tên ngựa để tra cứu. Sau từ chối, ngựa tiếp tục xuất hiện trong danh sách.

Thông báo chuông dùng các loại `HORSE_DELETION_REQUESTED`, `HORSE_DELETED`, `HORSE_DELETION_APPROVED`, `HORSE_DELETION_REJECTED`. Quản lý nhận yêu cầu mới. Chủ ngựa nhận kết quả. HLV phụ trách, bác sĩ có liên quan và nhân viên khu chuồng nhận thông báo khi xóa. FE có thể mở danh sách yêu cầu ở `/manager` và `/owner`, đồng thời tiếp tục hỗ trợ cửa sổ đọc toàn bộ thông báo.

Chuồng được trả lại chuyển NEEDS_CLEANING, tự sinh việc CLEAN cho nhân viên khu đó. Nếu chưa có nhân viên đủ điều kiện phụ trách khu, quản lý cần phân công trước khi duyệt xóa ngựa.

## Cập nhật database trước khi triển khai BE

Sao lưu database và kiểm tra bản sao lưu trước khi chạy migration. Với database đã có các bản cập nhật quãng đường và mô phỏng trước đó, chạy lần lượt

1. `src/main/resources/db/training_nine_segments.sql`.
2. `src/main/resources/db/training_plan_optional_end_date.sql`.
3. `src/main/resources/db/horse_deletion_requests.sql`.

Nếu database chưa có bản quãng đường hoặc mô phỏng trước đó, cài `training_distance_segments.sql` rồi `training_heart_rate_simulation.sql` trước ba file trên. Script chín đoạn thêm `Training_Sessions.segment_count`. Giá trị null của phiên cũ có nghĩa bố cục ba đoạn, vì vậy giữ nguyên dữ liệu này. Script giáo án cho phép `Training_Plans.end_date` null. Script xóa thêm `Horses.deleted_at` và bảng `Horse_Deletion_Requests`.

Ngày 07/12/2026, ba migration đã được áp dụng lên EquineCareDB trước khi deploy. Đã tạo bản sao lưu COPY_ONLY CHECKSUM và kiểm tra RESTORE VERIFYONLY thành công tại `/var/opt/mssql/data/EquineCareDB_pre_needfix_20261207_c4ae8c12e84e.bak`. Đã xác nhận các cột mới, bảng yêu cầu xóa và end_date cho phép null.

## Kết quả kiểm tra BE

Đã chạy Maven package sau khi biên dịch lại toàn bộ. Có 225 test thuộc 41 lớp, tất cả đều thành công. Các migration cần được áp dụng trước khi chạy phiên bản BE mới. Việc hiển thị biểu đồ, form và danh sách yêu cầu cần được FE triển khai theo các mục ở trên.
