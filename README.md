# HorseTrack – SWP391 B3W

HorseTrack (EquineCare) là hệ thống quản lý câu lạc bộ ngựa đua: huấn luyện, chăm sóc hằng ngày, y tế, dinh dưỡng, kho vật tư, giải đấu và tài chính. Mỗi vai trò đăng nhập vào trang riêng và chỉ thấy đúng phần việc của mình.

| Thư mục / file | Nội dung |
| --- | --- |
| [`BACKEND`](BACKEND) | API REST bằng Spring Boot (Java 21) |
| [`DATABASE`](DATABASE) | Script SQL Server (EquineCareDB): `DATABASE` tạo bảng, các file `DATABASE_*.sql` cập nhật hoặc dọn dữ liệu |
| [`FRONTEND`](FRONTEND) | Web React + Vite + TypeScript |
| [`SRS_SWP391.docx`](SRS_SWP391.docx) | Tài liệu đặc tả yêu cầu (SRS) |

> **Repo hiện mới có khung, chưa có code.** Khi đưa code vào: code Frontend đặt ở nhánh [`test-fe`](../../tree/test-fe) (thư mục `FRONTEND`), code Backend và script SQL đặt ở nhánh [`test-be`](../../tree/test-be) (thư mục `BACKEND`, `DATABASE`). Không đưa code vào `main`. Xem mục [Nhánh](#nhánh).

## Chức năng chính

- **Tài khoản:** đăng nhập JWT, chủ ngựa tự đăng ký bằng OTP email, quên / đổi mật khẩu bằng OTP, nhân viên xác nhận tài khoản qua email.
- **Ngựa:** đăng ký ngựa kèm giấy tờ, duyệt hồ sơ, cấp chuồng, lịch sử thi đấu.
- **Huấn luyện:** giáo án theo loại đường tập, phân công buổi tập, nhập chỉ số; buổi tập tự tạm dừng khi vượt ngưỡng nhịp tim hoặc tốc độ.
- **Chăm sóc:** việc chăm sóc theo ngày có hạn hoàn thành; trễ quá 45 phút thì báo Quản lý CLB.
- **Y tế:** ca bệnh, khóa / mở khóa huấn luyện, phác đồ nhiều giai đoạn, tiêm phòng, tẩy giun, khám trước thi đấu.
- **Dinh dưỡng:** thực đơn theo bữa, tự giao việc cho ăn, đề nghị đổi khẩu phần.
- **Kho:** tồn kho theo lô, cấp phát thuốc theo phác đồ, cấp thức ăn, yêu cầu vật tư, đơn nhập hàng, kiểm kê tháng.
- **Giải đấu:** đề xuất ngựa thi đấu, chủ ngựa đồng ý, khám trước giải, lệ phí, nhập kết quả.
- **Tài chính:** hóa đơn và phí lưu chuồng, thanh toán VNPay (sandbox), hoàn tiền, phí trễ hạn, báo cáo tài chính.
- **Hệ thống:** thông báo trong ứng dụng, nhật ký email, nhật ký hệ thống (audit log).

Một số luật nghiệp vụ hệ thống tự kiểm tra: ngựa bị khóa y tế thì không lên giáo án hay thi đấu được; mỗi HLV phụ trách tối đa 5 ngựa; phác đồ chỉ cấp thuốc khi giai đoạn đã được thanh toán (trừ ca cấp cứu).

## Vai trò và công việc chính

| Vai trò | Công việc chính |
| --- | --- |
| **Quản lý CLB** | Bảng điều khiển trong ngày; duyệt hồ sơ đăng ký ngựa và cấp chuồng; quản lý người dùng; phân công HLV theo ngựa và Mã phu theo khu chuồng; phát hành, hủy hóa đơn và xử lý hoàn tiền; theo dõi y tế; báo cáo tài chính; xem nhật ký hệ thống và nhật ký email |
| **HLV trưởng** | Lập giáo án và phân công buổi tập cho Mã phu; xử lý buổi tập vượt ngưỡng (cho tập tiếp hoặc dừng và gửi bác sĩ); đánh giá phong độ; giao và theo dõi việc chăm sóc; lên thực đơn dinh dưỡng; đề xuất ngựa thi đấu |
| **Bác sĩ thú y** | Nhận ca bệnh, khám, khóa / mở khóa huấn luyện; lập phác đồ nhiều giai đoạn và gửi kho kiểm tồn; lịch tiêm phòng và tẩy giun; khám trước thi đấu; duyệt đề nghị đổi khẩu phần |
| **Mã phu (Groom)** | Làm việc chăm sóc theo ngày; thực hiện buổi tập và nhập chỉ số; báo sự cố sức khỏe; yêu cầu vật tư; xác nhận phân công khu chuồng |
| **Quản lý kho** | Quản lý tồn kho và lô hàng; kiểm tồn, giữ hàng và cấp phát thuốc theo phác đồ; cấp thức ăn theo thực đơn; duyệt yêu cầu vật tư; đơn nhập hàng và nhà cung cấp; kiểm kê tháng |
| **Chủ ngựa** | Đăng ký tài khoản và đăng ký ngựa; theo dõi tình trạng, tập luyện, điều trị của ngựa; đồng ý / từ chối cho ngựa thi đấu; xem hóa đơn và thanh toán qua VNPay |

## Công nghệ

| Phần | Công nghệ |
| --- | --- |
| Backend | Java 21, Spring Boot 3.3 (Web, Data JPA / Hibernate, Validation, Security, Mail, Scheduling), JWT (jjwt) có refresh token, springdoc OpenAPI (Swagger UI), Lombok, Maven, Docker |
| Database | Microsoft SQL Server, driver `mssql-jdbc`; cấu trúc bảng quản lý bằng script SQL (Hibernate không tự tạo bảng) |
| Frontend | React 18, TypeScript 5, Vite 5, React Router 6, Redux Toolkit, Axios, Bootstrap 5 / React-Bootstrap, Formik + Yup |
| Kiểm thử & chất lượng | Playwright (kịch bản giao diện cho 6 vai trò), ESLint + Prettier, GitHub Actions |
| Tích hợp & deploy | VNPay sandbox, Gmail SMTP, Vercel (FE), Docker trên server (BE) |

## Cấu trúc Backend

Khoảng 200 API dưới `/api/v1`, xem và thử trên Swagger UI tại `/swagger-ui.html`. Danh sách API theo vai trò: [`BACKEND/API_BY_ROLE.md`](BACKEND/API_BY_ROLE.md).

```
BACKEND/
├── src/main/java/com/horsetrack/equinecare/
│   ├── EquineCareApplication.java   Điểm khởi động ứng dụng
│   ├── config/                      Security (JWT, CORS), Swagger, lịch chạy job
│   ├── common/                      Response chung, enum, xử lý lỗi, validation
│   └── modules/                     Mỗi module gồm controller / dto / entity / repository / service
│       ├── auth/            Đăng nhập, tài khoản, người dùng, phân công nhân viên
│       ├── horse/           Hồ sơ ngựa, giấy tờ đăng ký
│       ├── training/        Giáo án, buổi tập, chỉ số
│       ├── care/            Việc chăm sóc hằng ngày
│       ├── medical/         Ca bệnh, phác đồ, tiêm phòng, khám trước thi đấu
│       ├── nutrition/       Thực đơn, đổi khẩu phần, cấp thức ăn, chuồng
│       ├── inventory/       Kho, cấp phát, yêu cầu vật tư, đơn nhập, kiểm kê
│       ├── tournament/      Giải đấu, đề xuất thi đấu
│       ├── finance/         Hóa đơn, VNPay, hoàn tiền, báo cáo tài chính
│       ├── assignment/      Yêu cầu phân công
│       ├── notification/    Thông báo trong ứng dụng, nhật ký email
│       └── audit/           Nhật ký hệ thống
├── src/main/resources/application.properties   Cấu hình (đọc bí mật từ biến môi trường)
├── config/secrets.example.properties           Mẫu file bí mật để chạy ở máy
├── Dockerfile
└── pom.xml
```

## Cấu trúc Frontend

```
FRONTEND/
├── src/
│   ├── api/          Gọi API theo từng vai trò, chuyển đổi dữ liệu backend, dữ liệu mẫu
│   ├── auth/         Đăng nhập, phiên làm việc, phân quyền
│   ├── components/   Khung trang, menu, thành phần giao diện dùng chung
│   ├── features/     Tính năng độc lập (thực đơn, hóa đơn, giao việc chăm sóc…)
│   ├── hooks/        Hàm React dùng chung
│   ├── pages/        Màn hình theo vai trò: manager, trainer, vet, groom, warehouse, owner, auth, public
│   ├── routers/      Định tuyến và chặn truy cập theo vai trò
│   ├── store/        Redux store
│   ├── styles/       CSS theo từng vai trò
│   └── utils/        Hàm tiện ích
├── scenarios/        Kịch bản kiểm thử Playwright
├── lint-rules/       Luật lint riêng của nhóm
├── db.json           Dữ liệu mẫu để chạy không cần backend
├── vercel.json       Cấu hình deploy Vercel
└── package.json
```

## Chạy trên máy

**Backend** (cần JDK 21): sao chép `BACKEND/config/secrets.example.properties` thành `BACKEND/config/secrets.properties`, điền `DB_PASSWORD` và `JWT_SECRET`, rồi chạy `mvnw spring-boot:run` trong thư mục `BACKEND`. API chạy ở http://localhost:8080. Mật khẩu DB và JWT secret không có trong repo.

**Frontend** (cần Node.js 20 trở lên), trong thư mục `FRONTEND`:

- `npm install`
- `npm run dev`: chạy với dữ liệu mẫu, không cần backend
- `npm run dev:be`: gọi backend chạy ở máy (cổng 8080)
- `npm run dev:remote`: gọi backend trên server của nhóm

Mở http://localhost:5173.

## Nhánh

| Nhánh | Dùng cho |
| --- | --- |
| `main` | Nhánh mặc định: chỉ có bố cục thư mục, README và SRS, không có code |
| `test-fe` | Nơi đặt code Frontend (thư mục `FRONTEND`) để test |
| `test-be` | Nơi đặt code Backend (thư mục `BACKEND`) và script SQL (thư mục `DATABASE`) để test |
| `deploy-fe` | Deploy Frontend: đưa code từ `test-fe` sang khi đã test xong |
| `deploy-be` | Deploy Backend: đưa code từ `test-be` sang khi đã test xong |
