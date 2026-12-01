# Báo lỗi server: `api/refuels/modified` trả về trùng UniqueId, tablet không tải được kế hoạch

**Ngày lập:** 01-12-2026
**Gửi:** đội WebAPI
**Mức độ:** 🔴 khẩn: xe bị ảnh hưởng không thấy kế hoạch tra nạp nào trên tablet
**Trạng thái:** ⏳ chờ server kiểm tra

---

## 1. Tóm tắt

Lúc 16:00 ngày 01-12-2026, tablet của xe **SKP-20-902** (Truck-Id = 10) bấm "Cập nhật K.hoạch"
nhưng **danh sách kế hoạch vẫn trống**.

Log trên tablet:

```
15:59:38.624 SYNC: REMOTE_PULL INVALID_BATCH: trùng uid=1db22324-b3de-463e-8422-05ff3428add8
15:59:38.626 SYNC: REMOTE_PULL BATCH_INCOMPLETE - giữ nguyên cursor để tải lại
```

Response của `GET api/refuels/modified` có **hai phần tử mang cùng UniqueId**:

```
1db22324-b3de-463e-8422-05ff3428add8
```

Lúc kiểm tra, bảng tra nạp trên tablet có **0 dòng**. Như vậy bản trùng đến từ response của
server chứ không phải từ dữ liệu cũ trên máy.

---

## 2. Request app gửi

```
GET api/refuels/modified?type=0[&lastModified=yyyy-MM-ddTHH:mm:ss.SSS]
Authorization: bearer <token>
Truck-Id: 10
Truck-Code: SKP-20-902
App-Version: 11.7.1
```

Lần này tablet chưa có cursor nên **không gửi `lastModified`** (tải toàn bộ).

App mặc định mỗi `UniqueId` chỉ xuất hiện **một lần** trong một response. Mỗi `Id` (> 0) cũng
chỉ xuất hiện một lần. Nếu response vi phạm điều này, app coi cả lô là không hợp lệ và không
ghi chuyến nào. App sẽ sửa phía mình để chịu được bản trùng (xem mục 4), nhưng dữ liệu trùng
vẫn cần được xử lý trên server.

---

## 3. Đề nghị server kiểm tra

### 3.1. Tìm các bản ghi mang UniqueId này

```sql
SELECT Id, UniqueId, FlightId, FlightCode, TruckId, Status, IsDeleted,
       DateCreated, DateUpdated, CreatedBy, UpdatedBy
FROM   RefuelItems            -- tên bảng thực tế phía server
WHERE  UniqueId = '1db22324-b3de-463e-8422-05ff3428add8';
```

Kết quả sẽ thuộc một trong hai trường hợp:

| Kết quả | Ý nghĩa | Hướng xử lý |
|---|---|---|
| **Chỉ 1 dòng** | Query của `refuels/modified` nhân dòng (JOIN sang bảng con hoặc bảng phân công làm một chuyến ra nhiều dòng) | Sửa query (`DISTINCT` hoặc group theo `Id`) |
| **≥ 2 dòng, khác `Id`** | Hai bản ghi thật cùng UniqueId. Có thể có tablet đã POST 2 lần với cùng uid và server tạo thêm bản ghi mới thay vì cập nhật | Gộp hoặc xoá bản thừa; đặt **unique index trên `UniqueId`**; khi POST, nếu uid đã tồn tại thì cập nhật bản ghi cũ |

### 3.2. Kiểm tra các uid trùng khác trên toàn hệ thống

```sql
SELECT UniqueId, COUNT(*) AS SoDong, MIN(Id) AS IdNhoNhat, MAX(Id) AS IdLonNhat
FROM   RefuelItems
WHERE  UniqueId IS NOT NULL AND UniqueId <> ''
GROUP  BY UniqueId
HAVING COUNT(*) > 1
ORDER  BY MAX(DateUpdated) DESC;
```

Mọi xe nhận được một uid trùng trong response đều sẽ gặp lỗi này, chứ không riêng SKP-20-902.

### 3.3. Nếu là trường hợp hai bản ghi thật

Vui lòng gửi lại cho phía app các thông tin sau để truy xem tablet nào đã gửi:

- `Id`, `DateCreated`, `CreatedBy` của từng dòng
- Header `Tablet-Id` / `App-Version` của các lần POST tạo ra hai dòng đó, nếu server có log

---

## 4. Việc phía app sẽ làm

- Khi response có uid trùng, app sẽ **giữ bản mới nhất** (theo `ServerRevision`, rồi
  `DateUpdated`), ghi log cảnh báo và vẫn tải các chuyến còn lại, không bỏ cả lô nữa.
- Việc sửa này chỉ để tablet không bị trống kế hoạch. Dữ liệu trùng vẫn phải được dọn trên
  server, vì app không biết bản nào là bản đúng.

---

## 5. Cách xác nhận đã xử lý xong

Sau khi server dọn dữ liệu hoặc sửa query, trên tablet SKP-20-902 bấm **Cập nhật K.hoạch**.
Kế hoạch phải hiện lên, và log không còn dòng `REMOTE_PULL INVALID_BATCH`.
