# Đặc tả cho server FMS: phiếu 25.02 tạo phiếu xuất Số hoá kho, trả số phiếu, lưu số liệu phiếu giao nhận 78.08

**Ngày lập:** 08-12-2026
**Gửi:** đội WebAPI FMS (`Megatech.FMS.WebAPI`), đội CSDL
**Từ:** đội App tablet
**Hiện trạng:** server FMS **chưa sửa gì**. Tài liệu này là toàn bộ việc server cần làm.
**Gộp và thay cho:** `DE-NGHI-SERVER-SO-PHIEU-XUAT-SHK.md`, `DE-NGHI-SERVER-BM2502-PHIEU-GIAO-NHAN-7808.md`
**Tài liệu SHK gốc:** "Hướng dẫn gửi dữ liệu phiếu xuất từ FMS (số hóa xe) sang SHK" (bên SHK gửi, kèm khoá `fms_api`)

---

## 0. Tóm tắt việc phải làm

| # | Việc | Ở đâu |
|---|---|---|
| 1 | Thêm 10 cột vào bảng phiếu 25.02 (chạy SQL **trước** khi deploy DLL) | CSDL |
| 2 | Thêm trường vào entity/DTO phiếu 25.02, đọc–ghi theo bảng ở mục 2 | `TruckFuel` entity, DTO |
| 3 | Lớp gọi API SHK (Basic auth, khoá để trong cấu hình) | mới: `ShkNoteClient` |
| 4 | `POST api/trucks/fuel(s)`: lưu xong, phiếu có mẻ thì tạo/sửa phiếu xuất SHK | `TrucksController` |
| 5 | `GET api/trucks/fuels`: trả thêm các trường mới | `TrucksController.GetFuels` |
| 6 | `GET api/bm2502/prefill`: trả thêm `Form.SealNumber` (số niêm chì gợi ý) | controller BM2502 |
| 7 | Chạy các ca kiểm thử ở mục 9 trên kho DEMO | |

Nguyên tắc: **lỗi phía SHK không được làm hỏng lần lưu phiếu 25.02.** Phiếu 25.02 vẫn lưu, HTTP
vẫn 200, lỗi ghi vào `ShkNoteError`. Tablet đọc trường này và báo cho người dùng.

---

## 1. Script CSDL (chạy trước khi deploy DLL)

Lần 29-09-2026 DLL lên trước khi có cột, làm `GET api/trucks/fuels` trả 500 cho mọi xe
(`BAOLOI-SERVER-2502-THIEU-COT.md`). Script dưới chạy lại nhiều lần vẫn an toàn.

> Thay `[dbo].[TruckFuels]` bằng tên bảng thật của entity phiếu 25.02 (bảng đã thêm
> `DeliverySessionId`, `ShkClockEnd`, `TruckMeterEnd` trong `FMS_Migration_BM2502_TruckFuel_DeliverySession.sql`).

```sql
-- FMS_Migration_BM2502_ShkNote_7808.sql
DECLARE @t sysname = N'dbo.TruckFuels';

IF COL_LENGTH(@t, 'SealNo')            IS NULL ALTER TABLE dbo.TruckFuels ADD SealNo            NVARCHAR(100)  NULL;
IF COL_LENGTH(@t, 'ActualTemperature') IS NULL ALTER TABLE dbo.TruckFuels ADD ActualTemperature DECIMAL(6,2)   NULL;
IF COL_LENGTH(@t, 'ActualDensity')     IS NULL ALTER TABLE dbo.TruckFuels ADD ActualDensity     DECIMAL(8,4)   NULL;
IF COL_LENGTH(@t, 'ShkClockStart')     IS NULL ALTER TABLE dbo.TruckFuels ADD ShkClockStart     DECIMAL(18,2)  NULL;
IF COL_LENGTH(@t, 'ShkClockUnit')      IS NULL ALTER TABLE dbo.TruckFuels ADD ShkClockUnit      NVARCHAR(10)   NULL;
IF COL_LENGTH(@t, 'ShkWarehouseName')  IS NULL ALTER TABLE dbo.TruckFuels ADD ShkWarehouseName  NVARCHAR(200)  NULL;
IF COL_LENGTH(@t, 'ShkReportId')       IS NULL ALTER TABLE dbo.TruckFuels ADD ShkReportId       INT            NULL;
IF COL_LENGTH(@t, 'ShkNoteId')         IS NULL ALTER TABLE dbo.TruckFuels ADD ShkNoteId         INT            NULL;
IF COL_LENGTH(@t, 'ShkDeliveryNoteNo') IS NULL ALTER TABLE dbo.TruckFuels ADD ShkDeliveryNoteNo NVARCHAR(50)   NULL;
IF COL_LENGTH(@t, 'ShkNoteEditVersion')IS NULL ALTER TABLE dbo.TruckFuels ADD ShkNoteEditVersion NVARCHAR(100) NULL;
IF COL_LENGTH(@t, 'ShkNoteError')      IS NULL ALTER TABLE dbo.TruckFuels ADD ShkNoteError      NVARCHAR(500)  NULL;
IF COL_LENGTH(@t, 'DocumentKey')       IS NULL ALTER TABLE dbo.TruckFuels ADD DocumentKey       NVARCHAR(64)   NULL;
GO
-- Một phiếu SHK chỉ gắn một phiếu 25.02
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UX_TruckFuels_ShkNoteId')
    CREATE UNIQUE INDEX UX_TruckFuels_ShkNoteId ON dbo.TruckFuels(ShkNoteId) WHERE ShkNoteId IS NOT NULL;
```

(`EditVersion` của SHK chưa rõ kiểu nên để `NVARCHAR`. Nếu SHK trả số thì đổi sang `INT`/`BIGINT`.)

## 2. Trường JSON của phiếu 25.02 (`POST api/trucks/fuel(s)`, `GET api/trucks/fuels`)

JSON dùng `UpperCamelCase` như các trường hiện có.

| Trường JSON | Kiểu | Ai ghi | Ý nghĩa |
|---|---|---|---|
| `SealNo` | string null | tablet | Số niêm chì |
| `ActualTemperature` | number null | tablet | Nhiệt độ thực tế (°C) |
| `ActualDensity` | number null | tablet | Tỷ trọng thực tế |
| `ShkClockStart` | number null | tablet | Số đồng hồ họng xuất lúc bắt đầu mẻ (tablet tự điền từ mẻ, cho sửa tay) |
| `ShkClockUnit` | string null | tablet | Đơn vị đồng hồ họng: `LIT` / `USG` |
| `ShkWarehouseName` | string null | tablet | Tên kho, in dòng "Đội kho" trên phiếu 78.08 |
| `ShkReportId` | int null | tablet | Id phiếu hoá nghiệm SHK của bể đã chọn. `null` khi người dùng gõ tay số CNXH |
| `DocumentKey` | string null | tablet | Khoá thư mục ảnh/chữ ký trên máy (UUID); server chỉ cần lưu và trả lại |
| `ShkNoteId` | int null | **server** | Id phiếu xuất SHK đã tạo |
| `ShkDeliveryNoteNo` | string null | **server** | `DeliveryNoteNo` SHK trả về (hiện bằng Id phiếu, ví dụ `"18617"`); `null` khi kho tắt "Trả số phiếu xuất về BM2502" |
| `ShkNoteError` | string null | **server** | Lỗi lần tạo/sửa phiếu SHK gần nhất; tạo/sửa được thì đặt về `null` |

Quy tắc:
- **Trường "server ghi"**: tablet có gửi lên thì bỏ qua, không ghi đè.
- **Trường "tablet ghi"**: lưu đúng giá trị tablet gửi, kể cả `null` (người dùng xoá ô). Đây là
  quy tắc đang áp dụng cho các cột hiện có.
- **GET và response POST** phải trả đủ mọi trường trên. Tablet thấy `null` thì hiểu "server chưa
  có" và giữ giá trị trên máy, nên trả thiếu trường sẽ làm dữ liệu giữa các máy lệch nhau.
- **`TicketNo`**: khi tạo phiếu SHK thành công mà `TicketNo` đang trống thì gán
  `TicketNo = ShkDeliveryNoteNo`. `TicketNo` đã có giá trị (người dùng gõ) thì **không** ghi đè.

## 3. Cấu hình và lớp gọi SHK

### 3.1. Cấu hình (không ghi vào mã nguồn, không ghi log)

```xml
<!-- Web.config / appSettings (hoặc kho bí mật của server) -->
<add key="Shk.BaseUrl"   value="https://.../" />   <!-- bên SHK cung cấp; đường dẫn API nằm sau api/v1/ -->
<add key="Shk.PublicKey" value="..." />
<add key="Shk.SecretKey" value="..." />
<add key="Shk.TimeoutSeconds" value="15" />
<add key="Shk.Enabled" value="true" />             <!-- tắt nhanh khi SHK sự cố -->
```

Kiểm tra khoá: `GET api/v1/dischargeports` → 200 (đúng) hoặc 401 (sai khoá hoặc tài khoản bị tắt).

### 3.2. Lớp gọi (khung C#)

```csharp
public class ShkNoteClient
{
    // Authorization: Basic base64(PublicKey:SecretKey), Content-Type: application/json
    public ShkResult<ShkNote> Create(ShkNoteBody body);                 // POST  api/v1/goodsdeliverynotes
    public ShkResult<ShkNote> Update(int id, ShkNoteBody body);         // PATCH api/v1/goodsdeliverynotes/{id}  (body kèm EditVersion)
    public ShkResult<ShkNote> Get(int id);                              // GET   api/v1/goodsdeliverynotes/{id}
    public ShkResult<ShkFmsNote> GetByFmsNoteId(string fmsNoteId);      // GET   api/v1/goodsdeliverynotes/fms/{fmsNoteId}  (404 = chưa có)
    public ShkResult<ShkSealNext> NextSeal(int dischargePortId);        // GET   api/v1/sealnumbers/next?dischargePortId=
}
// ShkNote: Id, EditVersion, DeliverySessionIds, DeliveryNoteNo
// ShkFmsNote: Id, FmsNoteId, DeliveryNoteNo, ReturnNoteNoEnabled, StatusId, DeliverySessionIds
// ShkSealNext: WarehouseId, LastSealNumber, SealNumber
// Lỗi SHK: { "status": 400, "message": "..." } → ShkResult.Status, ShkResult.Message
```

Timeout 15 giây. Log URL, mã HTTP, `message`, `FmsNoteId`. **Không log header Authorization.**

## 4. Ánh xạ phiếu 25.02 → body `goodsdeliverynotes`

| SHK | Lấy từ | Ghi chú |
|---|---|---|
| `Time` | `EndTime` của phiếu 25.02 | |
| `StartTime`, `EndTime` | `StartTime`, `EndTime` | SHK yêu cầu `EndTime ≥ StartTime` |
| `TankId` | `ShkTankId` | |
| `DischargePortId` | `ShkDischargePortId` | |
| `TruckId` | **server tra** xe SHK (`GET api/v1/trucks-customer`) theo mã xe FMS | DEMO-03 → 353 |
| `DeliveryPersonId` | `ShkDeliveryPersonId` | |
| `ConsigneeId` | **server tra** người SHK (`GET api/v1/customers`) theo tên đăng nhập của `OperatorId` | `demonv` → 179831 |
| `ChemicalAnalysisReportId` | `ShkReportId`; `null` thì **server tra** `chemicalanalysisreports?tankId=` theo `QCNo` | |
| `DeliverySessionIds` | `[DeliverySessionId]` | đúng một mẻ |
| `ActualLiters` | tính theo mẻ, gửi số > 0 | SHK tự tính lại theo sản lượng mẻ |
| `ClockBefore`, `ClockLatter` | `ShkClockStart`, `ShkClockEnd` | SHK lấy lại theo mẻ |
| `Density` | `ActualDensity` | **bắt buộc** > 0 |
| `ActualTemperature`, `SensorTemperature` | `ActualTemperature` | **bắt buộc** |
| `SealNumber` | `SealNo` | sửa phiếu mà `SealNo` null thì gửi `null` (giữ số cũ bên SHK) |
| `FmsNoteId` | `Id` phiếu 25.02 (chuỗi) | chống trùng |
| `Note` | `"Số hóa xe BM2502#" + Id` | |
| `DensityType`, `StatusId` | bỏ trống | theo cấu hình kho / mặc định Kế hoạch (xem câu hỏi 4) |

Danh mục xe và người (`trucks-customer`, `customers`) nên cache 1 giờ, như hướng dẫn của SHK.

## 5. Luồng xử lý trong `POST api/trucks/fuel(s)`

```
1. Kiểm tra và lưu phiếu 25.02 như hiện nay (giữ nguyên mọi mã lỗi 400/409 hiện có).
2. Shk.Enabled = false, hoặc DeliverySessionId null/0  → bỏ qua, trả 200.
3. Thiếu ActualDensity hoặc ActualTemperature
       → ShkNoteError = "Chưa tạo phiếu xuất SHK: thiếu tỷ trọng hoặc nhiệt độ thực tế."
       → lưu, trả 200 (không gọi SHK).
4. Tra TruckId, ConsigneeId, ChemicalAnalysisReportId. Không tra được
       → ShkNoteError = "Chưa tạo phiếu xuất SHK: <thiếu gì>", trả 200.
5. ShkNoteId == null  → TẠO:
       r = Create(body)
       200 → ShkNoteId = r.Id; ShkNoteEditVersion = r.EditVersion;
             ShkDeliveryNoteNo = r.DeliveryNoteNo; ShkNoteError = null;
             TicketNo trống → TicketNo = r.DeliveryNoteNo
       409 → x = GetByFmsNoteId(Id)
             x có → phiếu đã tạo ở lần trước (timeout): lưu như 200
             404  → mẻ đã gắn phiếu SHK khác: ShkNoteError = message của SHK
       timeout / 5xx → ShkNoteError = "SHK không phản hồi, lưu lại để thử lại."
       400/403 → ShkNoteError = message của SHK
   ShkNoteId có → SỬA (chỉ khi phiếu 25.02 có thay đổi trường ở mục 4):
       r = Update(ShkNoteId, body + EditVersion = ShkNoteEditVersion)
       200 → cập nhật EditVersion, DeliveryNoteNo; ShkNoteError = null
       409 → Get(ShkNoteId) lấy EditVersion mới, thử lại 1 lần; vẫn 409 → ShkNoteError = message
             (phiếu đang gửi/đối soát OMEGA, hoặc bị sửa trên SHK)
6. Lưu các trường Shk* và trả 200 kèm toàn bộ phiếu (mục 2).
```

Lưu ý:
- **Gọi SHK sau khi phiếu 25.02 đã lưu** (đã có `Id` làm `FmsNoteId`). Gọi SHK xong thì cập nhật
  lại phiếu. Lỗi ở bước này không được rollback phiếu 25.02.
- **Gọi trùng song song**: hai lần POST cùng phiếu cùng lúc thì SHK chặn bằng `FmsNoteId` (409),
  bước 5 xử lý được. Không cần khoá thêm.
- **Đổi mẻ** (người dùng bỏ liên kết, chọn mẻ khác) trên phiếu đã có `ShkNoteId`: SHK có cho đổi
  mẻ qua PATCH không là câu hỏi 6. Chưa rõ thì ghi `ShkNoteError = "Đã đổi mẻ: cần xử lý phiếu SHK #<Id> trên SHK."`.
- **Bỏ liên kết mẻ** (`DeliverySessionId = 0`) khi đã có `ShkNoteId`: không xoá phiếu SHK, ghi `ShkNoteError` như trên.
- **Xoá phiếu 25.02** (`IsDeleted`) khi đã có `ShkNoteId`: không xoá phiếu SHK, ghi log (câu hỏi 5).
- Tablet gửi lại phiếu mỗi lần người dùng bấm Lưu, nên phiếu có `ShkNoteError` sẽ được thử lại
  khi người dùng sửa và lưu. Không bắt buộc làm job chạy lại; nếu làm thì chỉ chạy lại lỗi
  timeout/5xx.

## 6. `GET api/bm2502/prefill`: số niêm chì gợi ý

Thêm vào `Form`:

| Trường | Kiểu | Lấy từ |
|---|---|---|
| `SealNumber` | string null | `GET api/v1/sealnumbers/next?dischargePortId={ShkDischargePortId của mẻ}` → `SealNumber` |

SHK lỗi hoặc trả `null` thì `Form.SealNumber = null`, prefill vẫn trả 200 như cũ. Số chỉ là gợi
ý, không giữ chỗ.

Đồng thời trả trong `Form` (nếu chưa có): `ShkReportId` = Id phiếu hoá nghiệm khớp `QCNo` của mẻ.

## 7. `GET api/trucks/fuels`

Trả thêm đủ các trường ở mục 2. Không cần tham số mới.

## 8. Thứ tự triển khai

1. Chạy `FMS_Migration_BM2502_ShkNote_7808.sql`. Kiểm tra `GET api/trucks/fuels?truckId=` vẫn trả 200.
2. Deploy DLL với `Shk.Enabled = false`. Kiểm tra lưu, đọc các trường mới (mục 9, ca 1–2).
3. Bật `Shk.Enabled = true` trên kho DEMO. Chạy ca 3–10.
4. Báo bên SHK gán thêm kho cho `fms_api` và bật tuỳ chọn "Cho phép tạo phiếu từ BM2502" ở từng kho thật.

## 9. Ca kiểm thử (kho DEMO, xe DEMO-03, người nhận `demonv`)

| # | Thao tác | Kết quả đúng |
|---|---|---|
| 1 | POST phiếu nhập tay (không mẻ) có `SealNo`, nhiệt độ, tỷ trọng | 200; GET trả lại đúng 3 số; `ShkNoteId` null; không gọi SHK |
| 2 | POST phiếu cũ không có trường mới (tablet bản cũ) | 200; các trường mới giữ `null`, không lỗi |
| 3 | POST phiếu có mẻ, đủ tỷ trọng và nhiệt độ | 200; `ShkNoteId`, `ShkDeliveryNoteNo` có giá trị; `TicketNo` = `ShkDeliveryNoteNo`; phiếu hiện trên SHK |
| 4 | Như ca 3 nhưng `TicketNo` đã gõ `K3X.1` | `TicketNo` giữ `K3X.1`; `ShkDeliveryNoteNo` vẫn có |
| 5 | Phiếu có mẻ, thiếu tỷ trọng | 200; `ShkNoteError` báo thiếu; không có phiếu SHK |
| 6 | Bổ sung tỷ trọng ở ca 5, POST lại | tạo được phiếu SHK; `ShkNoteError` về null |
| 7 | POST lại y nguyên ca 3 | không tạo phiếu SHK thứ hai; trả cùng `ShkNoteId` |
| 8 | Giả lập timeout sau khi SHK đã tạo phiếu, POST lại | 409 từ SHK → tra theo `FmsNoteId`; lưu đúng `ShkNoteId` |
| 9 | Sửa nhiệt độ phiếu ca 3, POST | PATCH thành công; `EditVersion` mới |
| 10 | Tắt "Trả số phiếu xuất về BM2502" ở kho DEMO, làm lại ca 3 | `ShkNoteId` có, `ShkDeliveryNoteNo` null, `TicketNo` không bị gán |
| 11 | `GET api/bm2502/prefill` cho một mẻ DEMO | `Form.SealNumber` = số niêm gần nhất của kho + 1 |

## 10. Phía tablet (đã làm, chạy được khi server có các trường trên)

- Gửi `SealNo`, `ActualTemperature`, `ActualDensity`, `ShkClockStart`, `ShkClockUnit`,
  `ShkWarehouseName`, `ShkReportId`, `DocumentKey` khi lưu phiếu.
- Đọc `ShkNoteId`, `ShkDeliveryNoteNo`, `ShkNoteError` ở response POST và lượt kéo GET:
  - ô "Số phiếu" trống thì điền `ShkDeliveryNoteNo`;
  - phiếu hiện "Phiếu xuất SHK số …", hoặc lỗi màu đỏ.
- Đọc `Form.SealNumber` để điền "Số niêm chì" khi ô đang trống.
- Lưu phiếu có mẻ mà thiếu tỷ trọng hoặc nhiệt độ thì hỏi lại trước khi lưu.
- Server chưa có cột thì tablet giữ các ô mới trên máy (trả `null` không làm mất dữ liệu).

## 11. Câu hỏi server cần trả lời (hoặc hỏi bên SHK)

1. **Id kho/bể/họng/nhân viên/mẻ**: `api/shk/*` của FMS trả kho DEMO **Id 118**, tài liệu SHK ghi
   kho DEMO **Id 31**. `ShkTankId`, `ShkDischargePortId`, `ShkDeliveryPersonId`, `DeliverySessionId`
   tablet gửi có dùng thẳng cho API SHK v1 được không, hay server phải đổi?
2. Ánh xạ xe FMS → `TruckId` SHK, người dùng FMS → `ConsigneeId` SHK: theo mã xe và tên đăng nhập
   được không? Người nhận chưa có chức danh tra nạp trên SHK thì báo lỗi nào?
3. `FmsNoteId` dùng `Id` (số) hay `UniqueId` của phiếu 25.02? Tài liệu này đề nghị `Id`.
4. Tạo phiếu SHK với `StatusId` 1 (Kế hoạch, mặc định) hay 2 (Đã xuất)?
5. Xoá phiếu 25.02 đã có phiếu SHK: giữ nguyên phiếu SHK (đề nghị), hay gọi xoá bên SHK?
6. Đổi mẻ trên phiếu đã có phiếu SHK: PATCH đổi `DeliverySessionIds` có được không?
7. Ngày dự kiến chạy SQL và deploy?
