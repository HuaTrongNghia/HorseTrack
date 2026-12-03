# Đổi tên miền FE và triển khai deploy-be — 03/12/2026

## Đã thực hiện trên SQL Server

- Máy chủ: `103.245.237.252:1433`, database `EquineCareDB`.
- Backup COPY_ONLY có CHECKSUM đã hoàn thành và `RESTORE VERIFYONLY ... WITH CHECKSUM` thành công trước khi tạo bảng.
- File backup nằm trên máy chủ SQL Server: `/var/opt/mssql/data/EquineCareDB_pre_horse_photos_20261203_9a4d9f9a.bak`.
- Đã chạy `src/main/resources/db/horse_photos.sql`. Bảng `dbo.Horse_Photos` được tạo, có các cột `horse_id`, `mime_type`, `photo_content`, `updated_at`; kiểm tra ngay sau migration có 0 bản ghi.
- Không chép backup về máy local, không thay đổi/xóa bản ghi ngựa hiện có.

## Cấu hình chuẩn bị trong mã nguồn

- Domain FE: `https://horsetrack-b3w.vercel.app`, không có slash cuối.
- `.github/scripts/configure-frontend-env.sh` chạy trước khi ghi env file cho Docker.
- Giữ nguyên mọi origin từ `CORS_ALLOWED_ORIGINS` hiện có và bổ sung domain mới một lần nếu chưa có.
- Luôn đặt `VNPAY_FRONTEND_RESULT_URL=https://horsetrack-b3w.vercel.app/owner/invoices`.
- `STAFF_CONFIRM_URL` và `STAFF_LOGIN_URL`: chỉ thay origin, giữ path/query/fragment của giá trị trong Secrets. Nếu chưa cấu hình, mặc định lần lượt là `/confirm-account` và `/login` theo FE hiện có.
- `VNPAY_RETURN_URL`: thay origin nếu host là Vercel; URL trỏ thẳng BE được giữ nguyên. Không đổi callback BE mặc định trong application.properties.
- Default trong application.properties được cập nhật cho môi trường không ghi đè bằng biến môi trường.
- Thêm `deploy-be` vào trigger push để có thể triển khai đúng nhánh ngay cả khi workflow chưa được đăng ký trên default branch. Giữ hai trigger `main`, `deploy` và `workflow_dispatch` hiện có.
- Không sửa trực tiếp GitHub Secrets (không thể đọc lại giá trị Secrets); cấu hình hiệu lực được chuẩn hóa khi deploy, giữ các phần URL và danh sách origin cũ.

## Kiểm chứng trước triển khai

- `.github/scripts/test-frontend-env.sh`: pass, bao gồm giữ CORS cũ, không thêm trùng, giữ suffix URL nhân viên, giữ callback BE, đổi callback Vercel và dừng khi URL nhân viên không hợp lệ.
- `bash -n` cho cả hai script: pass.
- `mvn -Dmaven.repo.local=D:\SWP391\Backend\target\maven-repository -o -q package`: pass, 16 test không lỗi.
- `git diff --check`: pass.
- HEAD nguồn ban đầu: `0244388f8cef14dbdfbe2108b239b08b8713098f`, đã đối chiếu trùng HEAD `deploy-be` tại repo yêu cầu.
- CORS production trước deploy: OPTIONS từ origin mới trả 403, chưa có `Access-Control-Allow-Origin`.

## Trạng thái triển khai

Đã push cấu hình lên `HuaTrongNghia/SWP391_B3W_3/deploy-be`, commit `47af3cba12906ca8a23f63557d78af54b957580c`.

Repo mới chưa có runner/Secrets. Sau khi người dùng cho phép dùng hạ tầng repo cũ, đã tạo nhánh orchestration riêng `codex/deploy-be-domain-20261203-b343c675` trong `HuaTrongNghia/HorseTrack`, commit workflow `602956a54984757d53c62cc0d766940879677d84`. Checkout trong workflow khóa vào đúng repo mới và commit nguồn `47af3cb`; đã kiểm tra SHA trước khi build. Không đổi main/deploy của repo cũ, không sao chép giá trị Secrets ra repo mới.

Workflow triển khai đã kết thúc **success**:
https://github.com/HuaTrongNghia/HorseTrack/actions/runs/47090335487

Run bị chờ runner trong repo mới (`47089754014`) đã được hủy để tránh triển khai trùng về sau.

## Kiểm chứng production sau triển khai

- API: `http://103.245.237.252:8080`.
- OPTIONS `/api/v1/auth/login` từ `https://horsetrack-b3w.vercel.app`: HTTP 200, `Access-Control-Allow-Origin` đúng origin mới, không có slash cuối.
- Cùng preflight từ `http://localhost:5173` và `https://horse-track-fe.vercel.app`: HTTP 200, giữ origin cũ.
- OpenAPI production có cả `/api/v1/horses/{id}/photo` và `/api/v1/medical/incident-routing/{horseId}` của BE mới.
- GET `/api/v1/payments/vnpay/return` không có dữ liệu giao dịch: HTTP 302 về `https://horsetrack-b3w.vercel.app/owner/invoices?status=INVALID`.
- GET `/api/v1/auth/confirm-account` không có token: HTTP 302 về `https://horsetrack-b3w.vercel.app/login?confirmed=false&message=...`.
- Các phép thử redirect trên dùng yêu cầu thiếu token/thông tin giao dịch; không xác nhận tài khoản thực, không thực hiện thanh toán thực hoặc gửi email thử.
- `STAFF_CONFIRM_URL` được chuẩn hóa trong bước cấp env cho container bằng script đã kiểm tra, giữ nguyên suffix của giá trị Secrets. Không tạo tài khoản/email thật chỉ để đọc lại đường dẫn đó.

Token GitHub người dùng cấp chỉ dùng cho đợt triển khai; file credential tạm mã hóa trên máy được xóa sau khi hoàn tất. Người dùng nên thu hồi token đã gửi trong chat.
