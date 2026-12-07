# Ngày dự kiến và ETA đơn nhập hàng

## Tạo đơn

Trong `src/pages/warehouse/WarehouseShipments/ShipmentDialogs.tsx`, chỉ hiển thị “Ngày dự kiến về” sau khi nhà cung cấp hợp lệ đã được nhập/chọn và danh sách đặt hàng có ít nhất một mặt hàng hợp lệ với số lượng lớn hơn 0. Nếu bỏ nhà cung cấp hoặc xóa hết mặt hàng, ẩn ngày này lại.

Đổi mặc định `addDays(DEMO_NOW.date, 5)` thành ngày hiện tại tại Việt Nam cộng 3 ngày lịch, bao gồm cuối tuần. Hiển thị dạng chỉ đọc. Với các dòng hàng tự điền từ nhu cầu thiếu, vẫn cần nhà cung cấp trước khi hiển thị ngày. Sau khi thêm mặt hàng vào danh sách, ngày dự kiến xuất hiện. Mặt hàng mới chỉ chọn ở ô thêm dòng chưa được đưa vào đơn thì chưa được tính là dòng đặt hàng.

BE tự ghi `orderedAt` và tính `expectedDeliveryDate = orderedAt.toLocalDate() + 3 ngày` theo múi giờ Asia/Ho_Chi_Minh. Ngày hiển thị trước khi gửi chỉ là bản xem trước. Khi tạo xong, dùng ngày từ response để xử lý trường hợp qua nửa đêm.

`POST /api/v1/inventory/purchase-orders` nhận payload hiện có, có thể bỏ `expectedDeliveryDate`.

```json
{
  "supplierId": 2,
  "purpose": "RESTOCK",
  "lines": [{ "itemId": 4, "quantity": 10 }]
}
```

Trong `src/api/beActions.ts`, hàm `createShipment` bỏ `expectedDeliveryDate: iso(input.eta)` khi tạo đơn mới. BE vẫn chấp nhận thuộc tính này từ FE cũ và dùng ngày tự tính. Giữ quy tắc liên kết requisition/protocol, requiredBy và các trường khác theo mục đích đặt hàng hiện có.

Trong `src/api/warehouseApi/shipmentsApi.ts`, luồng dữ liệu demo nếu còn dùng cần áp dụng cùng quy tắc cộng 3 ngày và điều kiện hiện ngày. Dùng ngày hiện tại để tính cho luồng thật. Bỏ kiểm tra bắt buộc người dùng phải tự nhập ETA ở bước tạo.

## Nhận hàng

`PUT /api/v1/inventory/purchase-orders/{orderId}/receive` giữ payload nhận hàng hiện có. Sau khi nhận thành công, BE cập nhật `expectedDeliveryDate` thành ngày thực hiện nhận hàng tại Việt Nam. FE lấy response trong `ApiResponse.data` để thay trạng thái và ETA trên thẻ đơn, đồng thời tải lại danh sách nếu cần.

```json
{
  "lines": [{ "poLineId": 11, "quantityReceived": 10 }]
}
```

Trong `src/api/beDomain.ts`, `mapPo` hiện ánh xạ `expectedDeliveryDate` sang `ShipmentOrder.eta`, có thể tiếp tục dùng ánh xạ này. ETA khi mới tạo là ngày dự kiến. Sau nhận hàng thành công, ETA là ngày nhận thực tế. Ngày đặt `orderedAt` giữ nguyên.

Nếu ETA thay đổi khi nhận, `previousEta` lưu giá trị ETA trước lần nhận đó. Với nhận đủ, `status=RECEIVED` và `receivedAt` là thời điểm nhận đủ. Với nhận một phần, `status=PARTIALLY_RECEIVED`, ETA là ngày của lần nhận thành công gần nhất và `receivedAt` vẫn để trống đến khi nhận đủ. Nhận hàng lỗi giữ nguyên ETA và tồn kho trong transaction.

Ví dụ đặt ngày 07/12/2026, ngày dự kiến và ETA ban đầu là 10/12/2026. Nếu nhận hàng ngày 08/12/2026, ETA sau nhận là 08/12/2026 và previousEta là 10/12/2026.

Chức năng cập nhật ETA riêng cho đơn đang chờ vẫn dùng API hiện có. Khi nhận hàng thành công, ngày thực nhận sẽ được ưu tiên hiển thị.

## Phạm vi triển khai

Thay đổi dùng các cột hiện có, không cần migration. Quy tắc cộng 3 ngày áp dụng lúc tạo đơn mới. Đơn cũ giữ ETA đã lưu cho tới khi được cập nhật hoặc nhận hàng. Phần ẩn/hiện trường, màu sắc và nội dung giao diện cần FE triển khai theo hướng dẫn này.
