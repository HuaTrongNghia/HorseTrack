# Kiểm tra và phát hành mô phỏng nhịp tim — 07/12/2026

So sánh bản mới 25ad494/89c1e84 với deploy d7a5823. Không sửa FE.

## Các lỗi đã sửa trước phát hành

1. Hồi phục xong rồi đo lại vượt ngưỡng vẫn giữ RECOVERED: chuyển lại RECOVERING, bắt đầu lại thời gian hồi phục, xóa duration cũ; Groom chưa được tự tiếp tục đến khi số đo an toàn lại.
2. Index/check của luồng ba đoạn cũ không chấp nhận số đo mô phỏng lặp hay RECOVERY có segment: migration sửa filter unique để chỉ áp dụng cho simulated=0, cho phép RECOVERY có segment ở mô phỏng; số đo thủ công vẫn không được trùng đoạn.
3. Cờ Session_Readings.simulated được backfill 0 và có NOT NULL/default 0; builder entity mặc định false để các lần đo thủ công tiếp tục ghi hợp lệ.
4. Hai script xóa toàn bộ ngựa/ngựa và người dùng phải xóa Training_Alerts và Training_Plan_Adjustments trước Training_Sessions. Chỉ sửa thứ tự, KHÔNG chạy các script xóa khi phát hành.

## Kiểm chứng

- Maven package: 197 tests / 34 classes, 0 failures/errors/skipped.
- Hai regression mới đã thất bại trước sửa, sau sửa đều qua: số đo hồi phục lại nguy hiểm và cờ mặc định của số đo thủ công.
- Bảng tạm trên SQL Server tái hiện lỗi index 2601 và check 547 của schema cũ. Predicate mới nhận nhiều số đo SESSION/RECOVERY mô phỏng cùng đoạn, vẫn từ chối trùng đoạn thủ công, RECOVERY thủ công có segment và segment ngoài 1..3. Không dùng bảng dữ liệu thật cho thử nghiệm này.
- Kiểm tra thứ tự các script xóa bằng assert; không thực thi thao tác xóa.
- Review độc lập đã xác nhận sửa trạng thái hồi phục và migration/index/default; chưa kiểm thử UI FE hoặc tải nhiều người đồng thời.

## Database production

Đã sao lưu COPY_ONLY, CHECKSUM và RESTORE VERIFYONLY trước khi áp dụng `src/main/resources/db/training_heart_rate_simulation.sql`.

Backup trên SQL Server:

```text
/var/opt/mssql/data/EquineCareDB_pre_simulation_20261207_be255f5e10a0.bak
```

Đã bổ sung 6 cột Training_Sessions, 1 cột Session_Readings, hai bảng Training_Alerts/Training_Plan_Adjustments và điều chỉnh index/check. Giữ nguyên bản ghi đo cũ, chỉ gán cờ mô phỏng false cho dữ liệu lịch sử chưa có cờ. Đã kiểm tra metadata sau áp dụng. Không cần chạy lại script nếu dùng cùng database đã được cập nhật trong lần phát hành này.

## Hành vi giữ theo code mới

Mô phỏng bật khi request có simulated=true hoặc phiên đã là mô phỏng. Sau 5 lần vượt ngưỡng liên tiếp mới tạm dừng/tạo cảnh báo; mỗi 5 lần tiếp theo thêm cảnh báo. Nhịp gửi FE 1,8 giây, mỗi tick tương ứng app.training.simulation-tick-seconds (mặc định 10 giây mô phỏng). Thời hạn HLV mặc định 10 phút.

Giữ nguyên quy tắc của nhánh mới: mô phỏng được kết thúc sau khi có số đo nếu không đang chờ HLV/hồi phục; chưa bắt buộc chạy đủ quãng đường. Không tự bổ sung yêu cầu sản phẩm khác trong lượt kiểm tra này. Luồng thủ công vẫn có kiểm tra đủ ba đoạn và ràng buộc bắt đầu sớm tối đa 30 phút vẫn giữ.
