# Báo lỗi server — 25.04 không xoá được từ app

**Ngày lập:** 29-09-2026
**Gửi:** đội WebAPI
**Mức độ:** 🟠 cao — phiếu xoá trên máy tự hiện lại, người dùng không xoá được
**Trạng thái:** ✅ **đã sửa** — kiểm lại 29-09-2026 13:47: app gửi xoá phiếu 2645 (`IsDeleted: true`)
→ `GET api/bm2504/34` không còn phiếu; qua thêm một lượt đồng bộ, phiếu không hiện lại trên app.
**Liên quan:** phản hồi server "Đồng bộ biểu mẫu và người tạo phiếu", mục 9 — server đã tự ghi nhận
*"25.04: POST bỏ qua `IsDeleted`, nên app không xoá được phiếu 25.04 trên server"*. Tài liệu
này là bằng chứng đo trên production và yêu cầu sửa.

---

## 1. Tóm tắt

Người dùng xoá phiếu 25.04 trên tablet → app gửi `POST api/bm2504` với `IsDeleted: true` →
server trả 200 nhưng **không đánh dấu xoá**. Lượt đồng bộ kế tiếp app tải lại danh sách và
phiếu **hiện lại** trên máy.

Cùng thao tác trên 25.03 (`POST api/bm2503`) hoạt động đúng: phiếu biến mất khỏi GET.

---

## 2. Bằng chứng

Xe DEMO-03 (TruckId 34), tài khoản `demonv`, emulator chạy app 11.7.1 (versionCode 119).

**Gói app gửi** — trích log `BM2504_POST_JSON` (phần `model` của request multipart):

| Giờ (29-09-2026) | Thao tác | `Id` | `UniqueId` | `IsDeleted` |
|---|---|---|---|---|
| 10:27:25 | Tạo phiếu | 0 | `42a97323-c385-4d00-b45a-04ad9f2f3b7d` | `false` |
| 10:28:14 | **Xoá phiếu** | **2645** | `42a97323-c385-4d00-b45a-04ad9f2f3b7d` | **`true`** |

**Server sau khi xoá** — `GET api/bm2504/34` lúc 10:56:36 (header `date: 03:56:26 GMT`):

```json
{ "Id": 2645, "TruckId": 34, "FlightNo": "VN 9999", "ACReg": "VN-TEST", "Packing": "B37",
  "Date": "2026-09-29T10:25:13", "IsDeleted": false,
  "UniqueId": "42a97323-c385-4d00-b45a-04ad9f2f3b7d" }
```

Phiếu vẫn còn, `IsDeleted: false`, dù gói xoá đã tới đúng `Id` và đúng `UniqueId`.

**Đối chứng 25.03** (cùng máy, cùng lúc): xoá phiếu Id 41 → `GET api/bm2503/34` không còn
phiếu 41; bản trong máy giữ `IsDeleted = 1`.

---

## 3. Vì sao phía app không sửa được

- App xoá mềm: đặt `isDeleted = 1`, đánh dấu chờ gửi, rồi POST — cùng một cách với mọi biểu
  mẫu khác. Đã đo xoá được trên 25.03 (phiếu 41, hôm nay) và 25.02 (phiếu 796462 trả về kèm
  `IsDeleted: true`).
- POST trả 200 ⇒ app coi là đã đồng bộ. Lượt kéo về sau đó nhận bản server
  (`IsDeleted: false`) và ghi đè bản trong máy — đúng thiết kế, vì server là nơi chốt.
- Nếu app cố giữ trạng thái "đã xoá" trái với server thì hai bên lệch nhau vĩnh viễn, và
  phiếu vẫn nằm trên web.

---

## 4. Việc cần sửa

Ở `POST api/bm2504` (cả phần JSON `model` của multipart), xử lý `IsDeleted` như `api/bm2503`:

1. `Id > 0` (hoặc `Id = 0` kèm `UniqueId` đã có) và `IsDeleted = true` → đánh dấu phiếu đã
   xoá (`IsDeleted`, `DateDeleted`, người xoá), trả **200** kèm phiếu có `IsDeleted: true`.
2. `GET api/bm2504/{truckId}` **không trả** phiếu đã xoá, thống nhất với 25.03/25.05/25.08.
3. Xoá lại một phiếu đã xoá → **200** kèm phiếu, để hàng đợi offline dừng (như mục 5 phản
   hồi server).
4. Sửa (không phải xoá) một phiếu đã xoá trên web → **410**, thống nhất với các biểu mẫu khác.

---

## 5. Cách kiểm tra sau khi sửa

1. Trên app, tạo một phiếu 25.04 cho xe DEMO-03 → có `Id` trên server.
2. Xoá phiếu đó trên app, chờ đồng bộ.
3. `GET api/bm2504/34` → không còn phiếu đó.
4. Mở lại màn 25.04 trên app (hoặc bấm đồng bộ) → phiếu **không** hiện lại.
5. Phiếu thử `2645` ở trên có thể dùng luôn để kiểm: gửi lại gói xoá của nó phải ra
   `IsDeleted: true`.
