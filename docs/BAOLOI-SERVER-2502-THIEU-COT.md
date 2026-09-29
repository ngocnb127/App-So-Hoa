# Báo lỗi server — 25.02 trả 500: CSDL thiếu 3 cột

**Ngày lập:** 29-09-2026
**Gửi:** đội WebAPI / CSDL
**Mức độ:** 🔴 khẩn — đang ảnh hưởng production
**Trạng thái:** ✅ **đã sửa** — server chạy `FMS_Migration_BM2502_TruckFuel_DeliverySession.sql`; kiểm lại 29-09-2026 09:39: `GET api/trucks/fuels` trả 200 trên xe 89 (34 phiếu) và xe 34 (2 phiếu); `truckId=abc` trả 400 không còn stack trace. Mục 4.4 (giờ deploy, `UniqueId`/`Creator*`) vẫn chờ.
**Liên quan:** đợt deploy theo phản hồi server "Đồng bộ biểu mẫu và người tạo phiếu" (trả lời hai tài liệu 28-09 và 29-09-2026)

---

## 1. Tóm tắt

Sau đợt deploy mới, `GET api/trucks/fuels?truckId=` (danh sách biểu mẫu 25.02) trả
**HTTP 500 cho mọi xe**. Nguyên nhân: **DLL mới đã lên nhưng CSDL production chưa có 3 cột**
mà entity của bảng nhiên liệu xe đang truy vấn:

- `DeliverySessionId`
- `ShkClockEnd`
- `TruckMeterEnd`

Ba cột này **không nằm trong** hai yêu cầu phía app (`YEUCAU-SERVER-API-DONG-BO-BIEU-MAU.md`,
`YEUCAU-SERVER-NGUOI-TAO-PHIEU.md`), cũng không có trong 3 script đã báo
(`FMS_Migration_Form_UniqueId.sql`, `FMS_Migration_Receipt_Creator.sql`,
`Check_Form_NChar_Columns.sql`). Nhiều khả năng là thay đổi của một tính năng khác bị build
kèm vào DLL mà thiếu script migration.

---

## 2. Bằng chứng

Gọi lúc **29-09-2026 09:22:48** (giờ VN; header `date: Tue, 29 Sep 2026 02:22:39 GMT`), có token hợp lệ:

| Request | Kết quả |
|---|---|
| `GET api/trucks/fuels?truckId=89` (HAN3-20-7002) | **500** |
| `GET api/trucks/fuels?truckId=34` (DEMO-03) | **500** |

Lần gọi trước đó cùng ngày cho kết quả y hệt.

Thân phản hồi (rút gọn):

```
ExceptionType : System.Data.Entity.Core.EntityCommandExecutionException
ExceptionMessage: An error occurred while executing the command definition.
  InnerException:
    ExceptionType : System.Data.SqlClient.SqlException
    ExceptionMessage:
      Invalid column name 'DeliverySessionId'.
      Invalid column name 'ShkClockEnd'.
      Invalid column name 'TruckMeterEnd'.

StackTrace:
  at Megatech.FMS.WebAPI.Controllers.TrucksController.GetFuels(Int32 truckId)
     in D:\Sourch So Hoa\api\Megatech.FMS.WebAPI\Controllers\TrucksController.cs:line 515
```

Cùng lúc đó, các API biểu mẫu khác vẫn trả **200**: `api/checktrucks`, `api/bm2503`,
`api/bm2504`, `api/bm2505`, `api/bm2508`, `api/bm2508/get2`. Tức lỗi chỉ ở bảng của 25.02.

---

## 3. Ảnh hưởng

**Đã xác nhận:**

- Tablet **không tải được** danh sách 25.02 từ server. Phiếu 25.02 nhập trên web hoặc từ
  máy khác không về tablet.
- Số phiếu hoá nghiệm (QC No.) cho các chuyến kế tiếp được app tính từ các phiếu 25.02 có
  trong máy, nên có thể dùng số cũ nếu phiếu mới được nhập ở nơi khác.

**Rất có thể, chưa thử** (phía app không gửi POST thử lên production):

- `POST api/trucks/fuel` (lưu 25.02) cũng lỗi, vì cùng entity. Nếu đúng vậy thì phiếu 25.02
  mới **không lên server**.
- Các truy vấn khác chạm bảng này (báo cáo web, tồn kho…) cũng lỗi, nếu Web deploy cùng
  `Megatech.FMS.Data.dll`.

**Phía app không mất dữ liệu:** phiếu 25.02 gửi lỗi được giữ trong hàng đợi và tự gửi lại
khi server sửa xong; tải danh sách lỗi thì app giữ nguyên danh sách trong máy.

---

## 4. Việc cần làm

1. **Ngay:** chọn một trong hai:
   - chạy script migration thêm 3 cột `DeliverySessionId`, `ShkClockEnd`, `TruckMeterEnd`
     (đúng kiểu và cho phép `NULL` như entity), **hoặc**
   - rollback DLL về bản trước nếu tính năng mang 3 cột này chưa sẵn sàng.
2. Rà lại **toàn bộ** thay đổi entity trong DLL vừa deploy, đối chiếu với các script đã chạy,
   để không còn cột nào thiếu ở bảng khác.
3. **Không trả chi tiết ngoại lệ ra response.** Lỗi này đang lộ tên lớp, câu SQL lỗi, stack
   trace và đường dẫn mã nguồn (`D:\Sourch So Hoa\...`), trái với cam kết ở phản hồi trước
   ("không còn stack trace hay đường dẫn mã nguồn trong response"). Cam kết đó mới áp cho
   POST biểu mẫu; cần áp cho **mọi** endpoint, kể cả GET. Có thể đặt
   `IncludeErrorDetailPolicy = Never` cho WebAPI trên production.
4. Báo lại **giờ deploy** và cho biết đã chạy `FMS_Migration_Form_UniqueId.sql` và
   `FMS_Migration_Receipt_Creator.sql` chưa. Phía app đang thấy:
   - phiếu 23.07A tạo lúc **09:15 hôm nay** trên xe 89 vẫn chưa có `UniqueId`;
   - 6 phiếu tra nạp mới nhất của xe 89 (02:59 → 08:59 hôm nay) chưa có `Creator*`.

   Cần giờ deploy để biết đây là phiếu tạo trước deploy hay migration chưa chạy.

---

## 5. Cách kiểm tra sau khi sửa

1. `GET api/trucks/fuels?truckId=89` → **200**, trả mảng phiếu 25.02 (có kèm `IsDeleted`
   như mô tả ở phản hồi trước).
2. Tạo một phiếu 25.02 trên xe DEMO-03 từ app → phiếu lên server, có `Id`, xuất hiện trong
   `GET api/trucks/fuels?truckId=34`.
3. Cố ý gây lỗi (vd. gọi `GET api/trucks/fuels?truckId=abc`) → thân lỗi chỉ còn
   `{"Success": false, "Message": "..."}`, không có `StackTrace` / `ExceptionMessage`.
