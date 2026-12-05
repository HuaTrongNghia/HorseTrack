# Đồng bộ FE: Quản lý tạo thêm chuồng — 05/12/2026

Thêm nút “Tạo chuồng” tại sơ đồ chuồng của Quản lí CLB. Chỉ role BE `Club Manager` được gọi API; các vai trò khác không được cấp quyền tạo.

```http
POST /api/v1/stalls
Authorization: Bearer <access-token>
Content-Type: application/json

{"stallCode":"A-05","barnZone":"A","monthlyBaseFee":1000000}
```

- `stallCode`: bắt buộc, tối đa 20 ký tự; BE trim, chuẩn hóa NFC và chuyển hoa. Không nhận mã trùng, so không phân biệt hoa/thường và khoảng trắng đầu/cuối. Không nhận ký tự điều khiển hoặc ký tự ẩn.
- `barnZone`: bắt buộc, tối đa 50 ký tự, trim và chuẩn hóa NFC. Có thể chọn khu hiện có hoặc nhập khu mới. Nếu trùng tên khu cũ không phân biệt hoa/thường, BE dùng cách viết của khu hiện có. Không nhận ký tự điều khiển hoặc ký tự ẩn.
- `monthlyBaseFee`: tùy chọn, bỏ trống hoặc null thì 0 VND/tháng; không âm, tối đa 9999999999.99, tối đa 2 chữ số thập phân. Dùng trường phí sẵn có để tính lưu chuồng.
- Không gửi ngựa, sức chứa hoặc trạng thái lúc tạo. Chuồng mới luôn trống, `cleanStatus=CLEAN`, `capacity=1`.

Thành công HTTP 201 với `ApiResponse`, dữ liệu chuồng trong `data` gồm `stallId`, `stallCode`, `barnZone`, `cleanStatus`, `monthlyBaseFee`, `capacity`, `currentHorseId=null`. Danh sách GET `/api/v1/stalls` cũng bổ sung `monthlyBaseFee`.

FE: dùng mã ID BE trả về, tải lại danh sách chuồng và danh sách khu sau khi tạo; đóng form sau khi thành công. Hiển thị lỗi 400 khi mã trùng hoặc dữ liệu không hợp lệ; 403 nếu thiếu quyền. Không chỉ thêm chuồng vào dữ liệu giả hoặc tạo mã ID trên FE. Khu mới chưa có nhân viên thì quản lý cần phân công Groom trước khi sử dụng luồng bàn giao/chăm sóc.

Phần tạo chuồng dùng bảng/cột và unique constraint hiện có, không cần migration mới. Các migration của những tính năng trước được theo dõi riêng trong tài liệu tổng hợp ngày 04/12; không cần chạy lại nếu đã áp dụng. Lượt này chỉ chỉnh BE, không thay đổi code FE. Hướng dẫn tạo chuồng giữ riêng trong file này, không thêm vào tài liệu tổng hợp.

Xác minh 05/12: Maven package toàn workspace hiện tại thành công, 174 kiểm thử trong 32 lớp đều qua, không bỏ qua; có kiểm tra quyền theo method security thật, validate payload, chuồng trống/sạch, phí mặc định, mã trùng và lỗi unique SQL Server mô phỏng, chuẩn hóa tên khu Unicode. Đã kiểm tra chỉ đọc database thật: bảng Stalls có đủ cột cần dùng, quyền INSERT hợp lệ và A-06 chưa tồn tại. Không tự tạo chuồng thật để thử; chưa kiểm tra hai kết nối SQL Server đồng thời.

## Lỗi FE có form nhưng Backend chưa triển khai

Nếu FE gọi POST trước khi API mới được đưa lên deploy, BE cũ không có mapping POST /api/v1/stalls. Exception handler cũ có thể hiển thị lỗi máy chủ thay cho lỗi không hỗ trợ phương thức. Cần triển khai cùng bộ controller/service/DTO/repository mới; thêm giao diện FE hoặc chạy SQL không tự bổ sung API này.
