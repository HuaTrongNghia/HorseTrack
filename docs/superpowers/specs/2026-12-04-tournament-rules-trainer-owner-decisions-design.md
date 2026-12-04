# Quy tắc giải đấu, nhịp tim, phân công và quyết định của chủ ngựa

Trạng thái: đã được chủ dự án duyệt và yêu cầu triển khai ngày 04/12/2026, gồm thời hạn quyết định của chủ ngựa tối đa 2 ngày.

## Phạm vi

Sửa BE HorseTrack theo yêu cầu mới; FE chỉ đọc và có tài liệu đồng bộ. Không thay đổi bước khám, thanh toán và đăng ký thi đấu sau khi hồ sơ vào WAITING_VET_EXAM. Không sửa dữ liệu lịch sử hoặc tự triển khai production trong phần triển khai local này.

## Cách thực hiện

Mở rộng các DTO/service/API hiện có, bổ sung trạng thái và cột cần thiết qua migration SQL Server có thể chạy lại. Dùng cùng một bộ quy tắc tên cho giải đấu, ban tổ chức, địa điểm và tên nhà cung cấp. Đây là cách đề xuất vì vẫn dùng chung lịch sử hồ sơ, quyền truy cập và cơ chế giữ suất.

Không dùng mô hình AI để chấm ý nghĩa tên: kết quả khó giải thích, không ổn định và không cần cho các ví dụ đã nêu. Không dùng danh mục đóng vì chủ dự án đã chọn cho nhập tên theo chuẩn ký tự.

## 1. Chuẩn tên

Đã được chủ dự án chọn áp dụng:
- Chuẩn hóa Unicode NFC, trim và gộp khoảng trắng; giữ nguyên cách viết hoa/thường của tên.
- Tên phải có chữ, không toàn số; không nhận chuỗi số dính đầu chữ như `00whdf`, ký tự lạ hoặc chuỗi lặp bất thường.
- Nhận các tên như `Đi tìm Ánh Sáng`, `Giải đua 2026`, `CLB B3W`; địa điểm có thể có số nhà như `123 Nguyễn Huệ`.
- Cho phép chữ Unicode, số và dấu câu thông dụng trong tên/địa điểm; giữ giới hạn độ dài theo từng trường hiện tại.
- Kiểm tra này chặn rác theo quy tắc, không bảo đảm mọi tên đều có ý nghĩa ngôn ngữ.
- Tên nhà cung cấp cũng phải có chữ và qua cùng chuẩn; xử lý ở BE, không chỉ dựa vào form FE.
- Dữ liệu cũ không tự sửa tên; quy tắc áp dụng khi tạo/sửa thông tin liên quan.

Người triển khai chốt chi tiết regex và tập dấu câu theo ví dụ trên, tránh biến kiểm tra tên thành danh mục ngôn ngữ.

## 2. Lệ phí, bảng thưởng và số suất

- Mỗi hạng thưởng đã khai báo có tiền thưởng >= `entryFee * 5`.
- Theo thứ hạng tăng dần, tiền thưởng phải giảm nghiêm ngặt: hạng 1 > hạng 2 > hạng 3 > ...; không được bằng nhau.
- Không trùng hạng; so sánh tiền thưởng theo thứ hạng tăng dần, không ép các hạng khai báo phải liên tục. Tổng số hạng thưởng không vượt số suất tối đa theo yêu cầu của chủ dự án.
- Giữ lệ phí không âm và quy tắc bảng thưởng có ít nhất một khoản dương. Giải miễn phí có ngưỡng theo công thức bằng 0 nhưng vẫn phải có ít nhất một khoản dương.
- Thêm `minSlots`, mặc định 3 khi client cũ bỏ trống; quản lý có thể nhập cao hơn, trong khoảng 3..500.
- Giữ `slots` hiện tại làm số suất tối đa, 3..500; yêu cầu `slots >= minSlots`.
- Trả cả minSlots và slots trong DTO giải đấu. Cơ chế xếp hàng/giữ suất hiện tại tiếp tục dùng slots làm trần.
- minSlots là điều kiện cấu hình trong thay đổi này; không tự hủy giải/hoàn tiền nếu số người đăng ký thực tế chưa đạt mức này, vì chưa có yêu cầu cho hành động đó.
- Áp dụng validation nhất quán khi tạo, cập nhật và công bố giải. Giữ ràng buộc không hạ số suất xuống dưới số suất đang được giữ.
- Không tự sửa bảng thưởng hoặc số suất của giải cũ; giải cũ không đạt chuẩn cần quản lý sửa trước thao tác yêu cầu kiểm tra lại.

## 3. Nhịp tim có ngưỡng dưới và trên

Đơn vị đã được chủ dự án xác nhận là bpm:
- HLV nhập `minHeartRate` và `maxHeartRate` cho phiên tập; thêm ngưỡng dưới tương ứng ở giai đoạn giáo án.
- Cảnh báo thấp chỉ khi `heartRate < minHeartRate - 5`.
- Cảnh báo cao ngay khi `heartRate > maxHeartRate`.
- Các giá trị đúng bằng hai ranh giới trên không bị coi là vượt theo công thức này.
- Yêu cầu ngưỡng dưới dương và nhỏ hơn ngưỡng trên; giữ biên đo 1..300 bpm của DTO hiện tại, ngưỡng trên 60..300 như hiện tại. Giá trị mặc định ngưỡng dưới cho dữ liệu cũ là 60, ngưỡng trên giữ giá trị cũ/mặc định 180; không đổi tất cả phiên cũ sang 240.
- Trả cả ngưỡng dưới/trên và lý do cảnh báo thấp/cao; lưu kết luận cảnh báo tại thời điểm ghi để sửa ngưỡng sau này không đổi lịch sử.
- Áp dụng cùng công thức cho số đo trong phiên và số đo hồi phục được nhập từ phiên bản mới. monitoringStatus của các lần đo cũ giữ kết luận đã lưu; bản ghi lịch sử chưa có kết luận chỉ dùng ngưỡng trên/tốc độ cũ nếu không có snapshot ngưỡng dưới tại thời điểm đo, không tính ngược cảnh báo thấp bằng ngưỡng mới.
- Khi vi phạm, tạm dừng, báo HLV như luồng hiện có; giữ quy tắc đã duyệt là HLV có thể điều chỉnh và cho tập tiếp ngay, không bắt buộc chờ số đo hồi phục.
- Đồng bộ ngưỡng dưới khi tạo phiên, xem lịch, xem chi tiết, điều chỉnh phiên/giai đoạn và cập nhật các phiên chưa bắt đầu cùng giai đoạn; không ghi đè thông số của phiên đã kết thúc.
- Giữ ràng buộc hiện có về ngưỡng trên trong thao tác resume. Việc điều chỉnh ngưỡng dưới tuân theo cặp ngưỡng hợp lệ; không sửa ngược kết luận cảnh báo đã lưu. HLV vẫn có quyền dừng hoặc tiếp tục theo quyết định đã ghi nhận.

## 4. Bỏ email nhà cung cấp

- Bỏ contactEmail khỏi request và response API nhà cung cấp và luồng tạo/sửa trong service.
- Không xóa vật lý cột email hoặc dữ liệu lịch sử trong DB; không cần migration phá dữ liệu để bỏ một ô nhập.
- Client cũ gửi trường email không làm cập nhật lại email. FE cần bỏ ô nhập, kiểm tra email và phần hiển thị email trong danh sách.

## 5. Phân công ngựa cho HLV có hiệu lực ngay

- Club Manager phân công/chuyển/bỏ phân công HLV thì áp dụng ngay trong transaction, không tạo yêu cầu PENDING cho loại TRAINER_HORSE.
- Giữ kiểm tra tài khoản HLV hợp lệ/đang hoạt động/đã xác nhận, tối đa 5 ngựa và chặn chuyển/bỏ khi ngựa đang có giáo án mở.
- Khóa ngựa và HLV theo thứ tự nhất quán, đếm lại số ngựa khi đang giữ khóa để không vượt 5 do hai quản lý phân công đồng thời.
- Phác đồ điều trị, thực đơn và lịch sử gắn horse_id tiếp tục đi cùng ngựa.
- Gửi chuông cho HLV cũ phải giao ngựa và HLV mới nhận ngựa; thêm thông báo xác nhận cho quản lý thực hiện để cả hai phía thao tác nắm kết quả. Bỏ phân công chỉ báo những bên tồn tại.
- Ghi audit; không cần HLV nhập lý do/chấp nhận/từ chối.
- Giải quyết các yêu cầu phân công HLV cũ đang PENDING bằng cách đóng/cancel chúng, không âm thầm tự chấp nhận hàng loạt dữ liệu cũ. API chấp nhận/từ chối cũ không được thực thi lại phân công đã bị thay thế.
- Không thay đổi cơ chế xác nhận các loại phân công khác ngoài việc phụ trách ngựa của HLV.

## 6. Luồng 5: HLV cho ý kiến, chủ ngựa quyết định cuối sau từ chối

### Chủ ngựa đề xuất, HLV cho ý kiến

Giữ quyền tạo đề xuất cho chủ ngựa, kiểm tra ngựa thuộc chủ và đủ điều kiện. Khi có suất, giữ chỗ và chuyển WAITING_TRAINER như hiện tại; hết suất vẫn xếp hàng chờ.

- HLV đồng ý: chuyển WAITING_VET_EXAM và báo bác sĩ, như hiện tại.
- HLV từ chối: bắt buộc lý do như hiện tại, lưu đầy đủ ý kiến và chuyển trạng thái mới `OWNER_REVIEW` để chờ chủ ngựa quyết định, chưa tự đóng hồ sơ hoặc trả suất ngay.
- OWNER_REVIEW vẫn tính là đề xuất đang hoạt động/đang giữ suất, có hạn quyết định. Đề xuất của người triển khai: 2 ngày, cắt theo hạn đăng ký chung, tương tự các chặng hiện có. Quá hạn thì đóng hồ sơ, báo chủ ngựa và đôn hàng chờ.
- Không chuyển các TRAINER_REJECTED trong lịch sử thành đang hoạt động và không tự phục hồi suất đã trả trước đó.

### API quyết định của chủ ngựa

Thêm `PUT /api/v1/race-proposals/{id}/owner-decision` với action KEEP / CHANGE / CANCEL; CHANGE cần horseId mới.

- KEEP: kiểm tra lại quyền sở hữu, điều kiện ngựa, thời hạn và trạng thái, chuyển thẳng WAITING_VET_EXAM. Giữ ý kiến từ chối của HLV trong hồ sơ; thông báo cho HLV và bác sĩ. Không cần quản lý duyệt khiếu nại.
- CHANGE: ngựa mới phải khác ngựa cũ, thuộc cùng chủ, có HLV phụ trách và đủ điều kiện giải. Đóng bản cũ thành CANCELLED với lý do chủ ngựa đổi ngựa, giữ đầy đủ ý kiến HLV; flush trạng thái cũ để nhả ràng buộc duy nhất trước khi tạo bản mới. Bản mới lưu replacesEntryId trỏ về bản cũ, nhận lại suất trong cùng transaction và gửi HLV mới cho ý kiến. Không dùng helper close hiện tại vốn tự đôn hàng chờ giữa lúc bàn giao; không tạo hai đề xuất đang hoạt động của cùng chủ/giải.
- CANCEL: hủy đề xuất tham gia của chủ ngựa, không xóa/hủy toàn bộ giải đấu; trả suất và đôn hàng chờ.
- Chỉ chủ ngựa của đề xuất được quyết định; chặn thao tác lặp hoặc quyết định sau hạn. FE nhận các hành động được phép để hiển thị đúng trạng thái mới.
- Giữ API khiếu nại cho các hồ sơ lịch sử nếu còn hợp lệ; không buộc luồng mới phải qua khiếu nại quản lý. Khi quản lý chấp nhận khiếu nại cũ, kiểm tra sức chứa đang khóa và từ chối phục hồi nếu đã đủ suất, không cho vượt slots như ngoại lệ cũ.
- Số suất, lịch nhắc/quá hạn, unique indexes, đóng giải, lịch sử hồ sơ và nhãn trạng thái đều phải hiểu OWNER_REVIEW. Ràng buộc ngựa đã chuẩn bị thi không bị bỏ qua chỉ vì owner KEEP dù trainerApproved là false.
- Từ bước bác sĩ khám trở đi giữ logic hiện tại: khám đạt -> lệ phí/đăng ký, khám không đạt -> đóng theo quy tắc cũ.

## Migration và kiểm thử

Migration SQL Server bổ sung min_slots, ngưỡng nhịp tim dưới ở giai đoạn/phiên và replaces_entry_id; cập nhật CHECK/index liên quan trạng thái mới, giữ toàn bộ dữ liệu cũ. Các giải cũ đang có slots=1 hoặc 2 phải giữ nguyên sức chứa và trạng thái; min_slots kế thừa không vượt slots, còn create/update theo chuẩn mới yêu cầu >=3. Không sửa hàng loạt số suất hay bảng thưởng cũ để lách validation. Các cột ngưỡng dưới cũ để nullable; fallback cho các lần nhập mới là min(60, ngưỡng trên - 1), không thay đổi ngưỡng trên cũ (giai đoạn cũ có thể có ngưỡng 40, phiên cũ có thể có ngưỡng 60). Không thêm CHECK toàn cục buộc lịch sử cũ thỏa các giới hạn mới. Khi triển khai production phải backup và verify trước migration như lần trước; bước đó chưa thuộc triển khai local này.

Kiểm thử phải bao phủ: tên Việt/Unicode/brand/địa chỉ hợp lệ và tên rác; phí x5, thứ tự thưởng nghiêm ngặt, số hạng và min/max suất; từng ranh giới nhịp tim thấp ±5/cao, lịch sử sau sửa ngưỡng; bỏ email khỏi API; phân công có hiệu lực ngay/giới hạn 5/giáo án đang mở/thông báo hai HLV/yêu cầu cũ; luồng OWNER_REVIEW giữ/đổi/hủy và quyền truy cập, hết hạn, giữ suất khi đổi, không thay đổi giai đoạn khám/thanh toán.

Bàn giao: code BE, tests, script SQL và tài liệu FE với payload/response/trạng thái mới. Không sửa FE trong workspace.

## Kết quả rà soát thiết kế

Đã có lượt builder-check độc lập. Các điểm migration dữ liệu cũ, giữ nguyên kết luận nhịp tim lịch sử, liên kết đề xuất khi đổi ngựa và kiểm tra sức chứa khi nhận khiếu nại cũ đã được đưa vào tài liệu. Giới hạn số lượng hạng thưởng theo số suất tối đa là yêu cầu trực tiếp của chủ dự án; không thêm quy tắc hạng phải liên tục. Không còn câu hỏi nghiệp vụ bắt buộc ngoài việc duyệt toàn bộ bản thiết kế và thời hạn chủ ngựa quyết định 2 ngày được đề xuất ở mục 6.
