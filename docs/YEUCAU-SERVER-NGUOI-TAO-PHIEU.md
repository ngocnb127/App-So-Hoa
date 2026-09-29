# Yêu cầu sửa API — trả người tạo phiếu để in lại đúng người bán

**Ngày lập:** 29-09-2026
**Gửi:** đội WebAPI
**Nguồn dữ liệu:** xe HAN3-20-7002 (TruckId 89), phiếu `261A4VQ` (ReceiptId 1821396, chuyến VU 1283, 28-09-2026 16:44:13); xe DEMO-03 (TruckId 34), 8 phiếu từ 14-06 đến 06-09-2026.

---

## 1. Tóm tắt

Phiếu in nhiệt đã được đổi: dưới ảnh chữ ký SKYPEC (ô **Seller**) sẽ in **họ tên** và
**mã nhân viên** của tài khoản đã tạo phiếu, căn giữa:

```
         Seller
     [ảnh chữ ký]
    Nguyễn Bá Ngọc
       201401001
```

Menu **Hoá đơn** trên app cho phép in lại phiếu của **xe khác / máy khác** (in hộ). Phiếu đó
không có trong máy nên app tải từ server — nhưng **server không trả người tạo phiếu**, nên
app không biết in tên ai. App hiện **để trống** hai dòng này thay vì in sai người (trước đó app
lấy nhầm người đang đăng nhập, tức người in hộ).

**Cần server:** lưu người tạo phiếu và trả về trong hai API đọc phiếu (mục 4).

---

## 2. Bằng chứng

`GET api/receipts/1821396` (phiếu `261A4VQ`) trả về — chỉ liệt kê trường có giá trị:

```
Number=261A4VQ  Date=2026-09-28T16:44:13  FlightCode=VU 1283  AircraftCode=VNA136
Gallon=1427  Volume=5402  Weight=4262  SignType=1  Id=1821396
Items[0]: TruckId=89  TruckNo=HAN3-20-7002  StartNumber=50487621  EndNumber=50489048 ...
```

Toàn bộ khoá cấp phiếu: **không có** trường nào về người tạo (`UserCreatedId`, `CreatedBy`,
`User`…). `Items[].DriverId` / `OperatorId` đều `null`.

8/8 phiếu của xe DEMO-03 cho kết quả giống hệt.

`GET api/refuels?truckId=89…` (115 mẻ) cũng **không có** `UserId`; chỉ có
`DriverId/DriverName` và `OperatorId/OperatorName`. Hai trường này **không dùng thay được**:
đó là nhân viên người dùng **chọn tay** trong danh sách ở màn xác nhận, không phải tài khoản
đã đăng nhập và tạo phiếu.

---

## 3. App đang gửi gì

`POST api/receipts` — thân yêu cầu là toàn bộ `ReceiptModel` (Gson, PascalCase). Trong đó
**đã có sẵn** khối `User` = tài khoản đăng nhập lúc tạo phiếu:

```json
"User": {
  "UserId": 288,
  "UserName": "noibai.han",
  "AirportId": 118,
  "Airport": "...", "Address": "...", "TaxCode": "...", "InvoiceName": "...",
  "Permission": 1,
  "LastLogin": "2026-09-28T16:29:00",
  "Token": "..."
}
```

Server hiện **bỏ qua** khối này.

> **Lưu ý bảo mật:** khối `User` đang mang cả `Token` (access token). Server **không được**
> ghi log hay lưu trường này. Phía app sẽ bỏ `Token` khỏi payload ở một bản sau.

**Không nên** lấy người tạo từ token của request POST: phiếu được đưa vào hàng đợi và đẩy
lên **khi có mạng** — nếu đã đổi ca, token lúc đẩy là của **người ca sau**, không phải người
tạo phiếu. Khối `User` trong thân yêu cầu mới là người tạo đúng.

---

## 4. Việc cần sửa

### 4.1. Lưu người tạo khi nhận phiếu

Ở `POST api/receipts`, đọc `User.UserId` (và `User.UserName`) trong thân yêu cầu, lưu vào
phiếu, ví dụ cột `UserCreatedId`.

- Chỉ ghi khi **tạo mới** phiếu. Bản gửi lại (cùng `UniqueId`/`Number`) **không** được ghi đè
  người tạo đã lưu.
- Thiếu `User` hoặc `UserId <= 0` (app cũ) → để `null`, **không** lấy từ token.

### 4.2. Trả người tạo trong API đọc phiếu

Thêm vào phản hồi của **cả hai** API:

- `GET api/receipts/{id}`
- `GET api/receipts/by-number?number=...`

| Trường | Kiểu | Ý nghĩa | Ví dụ |
|---|---|---|---|
| `CreatorUserId` | int? | Id tài khoản tạo phiếu | `288` |
| `CreatorUserName` | string | Tên đăng nhập = **mã nhân viên** | `201401001` |
| `CreatorFullName` | string | Họ tên đầy đủ | `Nguyễn Bá Ngọc` |

Phiếu cũ chưa có người tạo → ba trường `null`. App đã xử lý được: để trống, không in sai.

`CreatorFullName` nên do server trả (join bảng người dùng), vì máy in hộ có thể không có
người tạo trong danh sách người dùng đã lưu (khác sân bay, tài khoản đã nghỉ…).

### 4.3. (Tuỳ chọn) Lấy lại người tạo cho phiếu cũ

Nếu bảng phiếu hoặc bảng log API đã có dấu vết người gửi (vd. `UserCreatedId` điền từ token),
có thể dùng tạm cho phiếu cũ — chấp nhận sai ở ca đẩy sau đổi ca. Đội server quyết.

---

## 5. Phía app sẽ làm khi server xong

- Phiếu tải từ server: đọc `CreatorUserId / CreatorUserName / CreatorFullName`, in dưới chữ ký.
  Chưa có trường → để trống như hiện nay.
- Đã làm sẵn: tra họ tên theo Id trong danh sách người dùng trong máy (chạy offline), in căn
  giữa, và giữ người tạo phiếu trong bản lưu trong máy khi đẩy phiếu (bản trả về của server
  không còn ghi đè người tạo bằng người đang đăng nhập).

---

## 6. Cách kiểm tra

1. Tài khoản A tạo và xuất một phiếu trên xe X.
2. `GET api/receipts/{id}` của phiếu đó → `CreatorUserName` = tên đăng nhập của A.
3. Tạo phiếu khi **mất mạng**, đổi sang tài khoản B, bật mạng cho phiếu đẩy lên → người tạo
   vẫn là **A**, không phải B.
4. Trên xe Y, tài khoản C vào menu **Hoá đơn** → in lại phiếu trên → dưới chữ ký in họ tên
   và mã nhân viên của **A**.
