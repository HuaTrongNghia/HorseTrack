# Thông báo, hồ sơ ngựa, chuyển chuồng và phiên tập theo quãng đường

Trạng thái: đã được chủ dự án duyệt ngày 03/12/2026; triển khai BE trong workspace.

## Phạm vi và lựa chọn đã xác nhận

Chỉ sửa Backend HorseTrack; đọc FE để xác định hợp đồng API và ghi chú đồng bộ, không sửa FE. Không tự đưa thay đổi này lên production hoặc chạy migration trên production.

Người dùng đã chọn: khi vượt ngưỡng, HLV sửa giáo án xong được cho tập tiếp ngay, không bắt buộc có số đo hồi phục. Khóa huấn luyện do bác sĩ vẫn có hiệu lực.

## Cách thực hiện

Đề xuất mở rộng các service, DTO và API Spring hiện tại. Giữ lịch sử hồ sơ, lần đo và chăm sóc. Không tạo hệ thống thông báo hay công việc chăm sóc thứ hai. Lợi ích: dùng chung quyền truy cập và các luồng hiện có; FE cần cập nhật hợp đồng API cho ba đoạn đường và các thao tác mới.

Một cách khác là sửa phần hiển thị FE và tiếp tục lưu mọi thứ trong ghi chú cũ. Cách đó không xử lý được chuyển giao công việc, bảo toàn tệp khi nộp lại hoặc thứ tự các lần vượt ngưỡng; vì vậy không đáp ứng đủ yêu cầu. Viết lại toàn bộ các module cũng không cần thiết.

## 1. Hồ sơ đăng ký và tệp đính kèm

- Mỗi lần chủ ngựa nộp hồ sơ mới hoặc nộp lại thành công, gửi thông báo chuông cho các Club Manager đang hoạt động. Có mã hồ sơ, ngựa, chủ ngựa và đường dẫn phù hợp với route FE hiện có.
- Khi nộp lại, tạo hồ sơ mới như hiện tại, đồng thời sao chép hai loại tệp OWNERSHIP (sở hữu) và OTHER (giấy sức khỏe) từ hồ sơ bị từ chối, gồm metadata và nội dung nhị phân. Không di chuyển hoặc xóa tệp ở hồ sơ cũ.
- Hồ sơ mới có ID tệp và URL riêng; chủ ngựa có thể thay tệp khi hồ sơ đang chờ duyệt. Không tự mang kết luận kiểm tra/từ chối của quản lý từ hồ sơ cũ sang hồ sơ mới.
- Nếu có nhiều tệp cùng loại, giữ tất cả trong giới hạn hiện có. Tệp thiếu nội dung phải báo lỗi rõ ràng và rollback lần nộp lại, không tạo bản kế thừa rỗng.

## 2. Đọc đầy đủ thông báo

- API danh sách và API chi tiết thông báo trả đầy đủ title, message, purpose, link, thời gian và trạng thái đã đọc. API chi tiết chỉ cho người nhận đọc, trả 404 cho thông báo của người khác.
- Không cắt message xuống 1.000 ký tự khi lưu mới; đổi cột message sang NVARCHAR(MAX) qua migration có thể chạy lại an toàn. Nội dung từng bị cắt trước đây không khôi phục được.
- FE cần mở modal khi nhấn chuông, hiển thị toàn bộ nội dung bằng text, giữ xuống dòng, có cuộn và nút đóng. Đánh dấu đã đọc và nút đi đến trang liên quan là hai thao tác rõ ràng. BE không thể tự tạo modal trong FE.

## 3. Chuyển chuồng và bàn giao chăm sóc

- Thêm thao tác chỉ Club Manager thực hiện: chọn chuồng đích, nhân viên Groom tiếp nhận và ghi chú tùy chọn.
- Chỉ chuyển ngựa đã được duyệt và có chuồng; chuồng đích phải khác chuồng hiện tại, trống, CLEAN, có Groom hoạt động đã xác nhận thuộc khu mới. Khi khu mới có đúng một Groom, có thể tự chọn; nhiều Groom thì yêu cầu chọn người tiếp nhận.
- Trong cùng transaction, khóa và kiểm tra lại chuồng/ngựa để tránh hai quản lý chuyển vào cùng chuồng. Cập nhật chuồng của ngựa; chuyển các Daily_Tasks TODO/IN_PROGRESS của ngựa sang Groom mới và chuồng mới, giữ nguyên chỉ dẫn, định lượng, thuốc, cảnh báo, lịch hẹn và ghi chú. DONE/SKIPPED giữ nguyên người thực hiện và chuồng lịch sử.
- Khẩu phần và thông tin sức khỏe vốn gắn horse_id nên tiếp tục đi cùng ngựa; các bữa ăn chưa xong cũng được bàn giao, không tạo bản trùng hoặc trừ kho lần nữa.
- Chuồng cũ chuyển sang NEEDS_CLEANING (trạng thái đã có trong constraint CHK_Stall_Status); không tự xóa việc hay lịch sử ở chuồng cũ. Không đổi người phụ trách phiên tập khi đổi chuồng.
- Thông báo cho Groom khu cũ và khu mới, tránh gửi trùng nếu cùng người; ghi audit gồm chuồng cũ/mới, người tiếp nhận và số việc đã chuyển.
- Groom mới xem được hướng dẫn, khẩu phần và lịch sử chăm sóc cần thiết của ngựa trong khu mới; quyền sửa/hoàn thành chỉ theo công việc được giao. Groom cũ không còn quyền hoàn thành việc đã bàn giao.

## 4. Nhập chỉ số theo ba đoạn đường

- Lúc bắt đầu phiên, lấy tổng quãng đường từ giai đoạn giáo án áp dụng và lưu mốc quãng đường của phiên. Chia thành ba đoạn bằng nhau; xử lý làm tròn ở mốc cuối để tổng đúng với quãng đường.
- Nhập segmentNo 1, 2, 3 với heartRate và speedKmh. BE tự xác định mốc đầu/cuối, lưu thời điểm đo tự động. Không yêu cầu nhân viên nhập giờ. Các số đo hồi phục vẫn tách riêng, không chiếm một trong ba đoạn.
- Kiểm tra thứ tự đoạn, không nhận trùng hoặc đoạn ngoài 1–3; không nhận khi đang tạm dừng. Hoàn thành phiên mới yêu cầu đủ ba đoạn và phiên không đang chờ quyết định.
- Nếu đổi quãng đường khi tạm dừng, giữ nguyên các đoạn đã ghi và phân bổ phần quãng đường còn lại vào số đoạn chưa ghi; tổng mới phải lớn hơn quãng đường đã hoàn tất. Nếu đủ ba đoạn thì không kéo dài/chỉnh quãng đường của phiên đó.
- Dữ liệu phiên cũ được giữ nguyên, không tự gán các lần đo theo giờ thành đoạn giả. Phân biệt dữ liệu cũ và phiên mới để tiếp tục đọc lịch sử.

## 5. Vượt ngưỡng và quyết định của HLV

- Một lần vượt ngưỡng mới tạo chu kỳ tạm dừng mới. DTO trả trạng thái hiện tại và lý do; số đo hồi phục từ chu kỳ trước không làm chu kỳ mới thành “hồi phục”. So sánh thứ tự lần đo ổn định khi cùng giây.
- HLV phụ trách được dừng phiên và gửi bác sĩ ngay, hoặc sửa thông số/hướng dẫn ngay khi tạm dừng rồi cho tập tiếp theo lựa chọn người dùng đã xác nhận. Không bắt buộc đọc số đo hồi phục trước khi tiếp tục.
- Giữ validation giá trị và kiểm tra ngựa bị khóa y tế. Không cho nâng ngưỡng nhịp tim để bỏ qua cảnh báo; nếu cần nới quy tắc này thì phải là yêu cầu riêng.
- Ghi audit, giữ lịch sử các lần cảnh báo/quyết định, thông báo thay đổi cho Groom đang thực hiện. Dữ liệu đo cũ không bị sửa khi sửa giáo án.
- Phạm vi điều chỉnh đã được duyệt: áp dụng lên giai đoạn giáo án hiện tại và các phiên chưa bắt đầu thuộc giai đoạn đó; phiên đang tạm dừng áp dụng thông số mới cho phần chưa thực hiện. Không cập nhật ngược phiên đã hoàn thành hoặc dữ liệu đo đã lưu.

## 6. Hướng dẫn buổi tập

- Hướng dẫn mặc định chỉ mô tả công việc, bỏ “5 phút”, “8–10 phút” và các thời lượng cố định tương tự; bước nhập chỉ số nhắc ba đoạn quãng đường.
- Cho HLV phụ trách chỉnh mô tả/bước hướng dẫn cho mọi loại giáo án, dùng các trường customSummary/customSteps đang có. Hướng dẫn tùy chỉnh được ưu tiên khi hiển thị; vẫn có validation độ dài và số bước.
- Có thao tác cập nhật hướng dẫn cho giáo án đang thực hiện mà không bị ràng buộc bởi API sửa toàn bộ giáo án chỉ chấp nhận PENDING. Ghi audit và báo Groom về hướng dẫn mới.

## 7. Chủ ngựa xem kết quả

- API tiến độ hiện đã trả evaluationScore, evaluationComment, evaluatedBy, evaluatedAt; bổ sung kiểm thử để bảo đảm chủ ngựa thấy ghi chú HLV và không đọc ngựa của người khác.
- Gửi thông báo chuông cho chủ ngựa khi phiên chuyển sang COMPLETED, và khi HLV lưu đánh giá (bao gồm trường hợp STOPPED được đánh giá). Nội dung có tên ngựa, phiên, điểm/nhận xét nếu có và đường dẫn đến tiến độ huấn luyện.
- Không gửi lặp chỉ vì đọc lại API. FE cần hiển thị các trường đánh giá đang được BE trả về.

## Kiểm thử và bàn giao

Kiểm thử hồi quy: thông báo nộp mới/nộp lại đúng người; nộp lại giữ cả bytes và lịch sử tệp; người khác không đọc được thông báo/tệp; chuyển chuồng hợp lệ và các trường hợp chuồng bẩn/đã có ngựa/sai Groom/tranh chấp; bàn giao việc mở và giữ việc đã xong; ba đoạn đúng thứ tự và quãng đường; vượt ngưỡng–tiếp tục–vượt lại; sửa và tiếp tục ngay không có recovery nhưng vẫn chặn VetLock; tùy chỉnh hướng dẫn mọi loại; chủ ngựa nhận thông báo và đọc được đánh giá.

Chạy Maven test/package bằng cache local hiện có. Bàn giao script SQL và ghi chú FE với endpoint, payload, response, route và các vị trí FE đã đọc. Không thay đổi production trong giai đoạn triển khai local này.

## Rà soát trước triển khai

Đã có lượt đọc độc lập từ kỹ sư lập kế hoạch. Chủ dự án đã duyệt phạm vi ở mục 5. Các lựa chọn kỹ thuật nhỏ còn lại do người triển khai quyết định theo cấu trúc hiện có.
