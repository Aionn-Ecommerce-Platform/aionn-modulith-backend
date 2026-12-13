# Demo: đánh dấu đơn đã giao bằng webhook GHN

Tài liệu này dùng cho **demo/báo cáo local**. Production phải để GHN tự gọi webhook khi giao hàng thật.

## 1. Điều kiện

- Đơn đã được merchant bấm **Xác nhận** → trạng thái `PREPARING` và đã có vận đơn GHN.
- Backend đang chạy tại `http://localhost:8080`.
- Trong `envs/shipping.env` đã set một secret, ví dụ:

```env
GHN_WEBHOOK_SECRET=dev-webhook-secret
```

Sau khi sửa file, restart backend để nhận biến môi trường mới.

## 2. Lấy mã vận đơn

Mở **Chi tiết đơn hàng** của merchant, lấy **Mã vận đơn** (ví dụ `LYP3GE`).

Hoặc gọi API (cần token của buyer hoặc merchant sở hữu đơn):

```http
GET /api/v1/shipping/shipments/by-order/{orderId}
Authorization: Bearer <access-token>
```

Trong response, lấy `trackingCode` của shipment có `status` khác `CANCELLED`.

## 3. Gọi webhook để đánh dấu đã giao

Endpoint webhook là public, không cần Bearer token, nhưng phải gửi đúng secret.

```http
POST http://localhost:8080/api/v1/shipping/webhooks/carrier
Content-Type: application/json
X-Webhook-Secret: dev-webhook-secret
X-Event-Id: demo-delivered-{orderId}

{
  "trackingCode": "LYP3GE",
  "type": "DELIVERED",
  "statusDesc": "Delivered (demo)"
}
```

Ví dụ PowerShell:

```powershell
$body = @{
  trackingCode = "LYP3GE"
  type         = "DELIVERED"
  statusDesc   = "Delivered (demo)"
} | ConvertTo-Json -Compress

Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/shipping/webhooks/carrier" `
  -Headers @{
    "X-Webhook-Secret" = "dev-webhook-secret"
    "X-Event-Id"       = "demo-delivered-01M9..."
  } `
  -ContentType "application/json" `
  -Body $body
```

Kết quả:

- Shipment chuyển `DELIVERED`.
- Đơn `PREPARING` → `SHIPPED` → `COMPLETED` (nếu tất cả shipment của đơn đã giao).
- Có thể kiểm tra lại ở trang merchant hoặc API đơn hàng.

## 4. Muốn thấy trạng thái “Đang giao” trước

Gửi 2 webhook:

1. `PICKED_UP` → đơn chuyển `SHIPPED`.
2. `DELIVERED` → đơn chuyển `COMPLETED`.

Body giống trên, nhưng dùng `X-Event-Id` khác nhau cho từng trạng thái
(ví dụ `demo-picked-up-{orderId}` rồi `demo-delivered-{orderId}`), nếu không
webhook thứ hai sẽ bị coi là trùng và bị bỏ qua.

## 5. Giao thất bại / hoàn hàng

- `DELIVERY_FAILED` lần 1–2: chỉ cập nhật shipment, gửi thông báo, chờ carrier giao lại.
- `DELIVERY_FAILED` lần thứ 3 hoặc `RETURNED`:
  - Đơn chuyển `CANCELLED` với lý do `RETURNED_TO_SENDER`.
  - Đơn đã thanh toán online (Stripe/VNPay): **tự động hoàn tiền hàng** (không hoàn phí ship).
  - Đơn COD: chỉ hủy, không refund vì chưa thu tiền.
  - Refund chạy qua compensation task; nếu gateway lỗi, task còn pending để retry.
  - Hoàn kho hiện cần xử lý thủ công.

> Sandbox có thể không hỗ trợ refund thật; khi đó đơn vẫn bị hủy và task refund nằm pending để retry.

## 6. GHN gọi webhook vào hệ thống thế nào?

Khi trạng thái vận chuyển thay đổi, GHN gọi:

```http
POST /api/v1/shipping/webhooks/carrier
```

với các header:

| Header | Ý nghĩa |
|---|---|
| `X-Webhook-Secret` | Secret tĩnh (cách đơn giản, dùng cho demo) |
| `X-Webhook-Signature` + `X-Webhook-Timestamp` | Chữ ký HMAC-SHA256 của `timestamp + "." + rawBody` (cách production) |
| `X-Event-Id` | ID sự kiện để chống xử lý trùng; nếu không gửi, backend tự hash body |

Payload:

```json
{
  "trackingCode": "LYP3GE",
  "type": "PICKED_UP | IN_TRANSIT | OUT_FOR_DELIVERY | DELIVERED | DELIVERY_FAILED | RETURNED",
  "currentLocation": "...",
  "statusDesc": "...",
  "shipperName": "...",
  "shipperPhone": "...",
  "signatureUrl": "...",
  "reason": "...",
  "warehouseId": "..."
}
```

Backend sẽ:

1. Xác thực secret/chữ ký.
2. Chống trùng bằng `X-Event-Id`.
3. Tìm shipment theo `trackingCode`.
4. Cập nhật trạng thái shipment.
5. Phát event để module ordering cập nhật trạng thái đơn:
   - `PICKED_UP` → đơn `SHIPPED`
   - `DELIVERED` → đơn `COMPLETED`

Nếu `GHN_WEBHOOK_SECRET` để trống, webhook sẽ bị từ chối.

> Chỉ dùng webhook `DELIVERED` thủ công cho demo/báo cáo. Trên production, để GHN gọi webhook thật.
