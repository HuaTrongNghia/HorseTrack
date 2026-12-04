# Auto stall cleaning implementation plan

**Goal:** Tự giao việc dọn chuồng cũ, không cần ngựa.

**Architecture:** Tận dụng Daily_Tasks và notification; CLEAN theo chuồng, chăm sóc theo ngựa.

**Tech Stack:** Spring Boot, JPA, SQL Server, JUnit/Mockito.

**Spec:** ../specs/2026-12-04-auto-stall-cleaning-design.md

- [x] Viết và chạy test tái hiện thiếu việc dọn sau chuyển chuồng.
- [x] Sửa transfer, nullable horse cho CLEAN, quyền/khóa hoàn thành và việc hôm nay.
- [x] Migration SQL Server và hướng dẫn FE chỉ đọc.
- [x] Chạy test liên quan rồi package toàn bộ; rà diff và báo giới hạn triển khai.

Xác minh: Maven package thành công; 151 tests / 29 classes, 0 failures/errors/skipped. Review độc lập không phát hiện blocker. SQL được rà soát nhưng chưa thực thi trên SQL Server; chưa push/deploy; FE không sửa. Ruling: giữ chính sách đổi khu nhân viên hiện tại vì việc dọn cũ vẫn hiển thị và hoàn thành theo groomId, không bị mắc do thay khu.
