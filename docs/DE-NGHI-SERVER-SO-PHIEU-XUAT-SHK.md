# Đề nghị server: lưu phiếu 25.02 có mẻ thì tạo phiếu xuất bên Số hoá kho và trả số phiếu về tablet

> ⚠️ **Đã gộp vào `SPEC-SERVER-BM2502-TAO-PHIEU-XUAT-SHK.md` (08-12-2026).** Gửi server tài liệu đó; file này chỉ giữ để tham khảo.

**Ngày lập:** 08-12-2026 (viết lại theo tài liệu "Hướng dẫn gửi dữ liệu phiếu xuất từ FMS sang SHK" của bên SHK)
**Gửi:** đội WebAPI FMS (fmsapi)
**Từ:** đội App tablet
**Mức độ:** 🟡 tính năng mới
**Trạng thái:** ⏳ chờ server xem và trả lời. Phía app đã làm sẵn phần đọc kết quả (mục 5).
**Liên quan:** `BM2502_SHK_MEXUAT_ANDROID.md`, `DE-NGHI-SERVER-BM2502-PHIEU-GIAO-NHAN-7808.md`

---

## 1. Chủ dự án đã chốt (08-12-2026)

1. **Server FMS gọi API SHK**, tablet không gọi. Khoá `PublicKey/SecretKey` của tài khoản
   `fms_api` là thông tin mật, không được đóng vào APK.
2. **Tự động khi Lưu**: phiếu 25.02 **có gắn mẻ SHK** (`DeliverySessionId > 0`) thì server tạo
   phiếu xuất bên SHK. Phiếu nhập tay (không mẻ) không tạo.
3. Tablet nhận lại **số phiếu xuất SHK** (`DeliveryNoteNo`) và điền vào ô "Số phiếu" của 25.02.
   Số này cũng in ở dòng "Số:" của phiếu giao nhận BM78.08.

## 2. Luồng đề nghị

```
Tablet  POST api/trucks/fuels (như hiện nay, kèm các trường mới ở mục 3)
  └─ Server lưu phiếu 25.02 như cũ
     └─ DeliverySessionId > 0 và chưa có phiếu SHK:
          POST {SHK}/api/v1/goodsdeliverynotes   (FmsNoteId = Id phiếu 25.02)
          ├─ 200 → lưu ShkNoteId, ShkDeliveryNoteNo; TicketNo trống thì gán = DeliveryNoteNo
          ├─ 409 có Id phiếu đã có (gửi lại sau timeout) → GET {SHK}/api/v1/goodsdeliverynotes/fms/{FmsNoteId}, lưu như 200
          └─ lỗi khác → lưu ShkNoteError = message của SHK, KHÔNG làm hỏng lần lưu 25.02
     └─ Phiếu đã có ShkNoteId mà người dùng sửa → PATCH {SHK}/api/v1/goodsdeliverynotes/{id} kèm EditVersion
  └─ Trả JSON phiếu 25.02 (200) kèm ShkNoteId, ShkDeliveryNoteNo, ShkNoteError, TicketNo
```

**Không chặn tablet khi SHK lỗi.** Phiếu 25.02 vẫn lưu, HTTP vẫn 200, chỉ điền `ShkNoteError`.
Tablet hiện câu báo trên phiếu. Người dùng sửa (thêm tỷ trọng, nhiệt độ…) rồi Lưu lại thì server
thử tạo lại. Nếu trả 400/409 cho cả phiếu 25.02 thì tablet sẽ dừng gửi phiếu đó: đó là cơ chế
hiện có cho lỗi nội dung 25.02, không dành cho lỗi phía SHK.

## 3. Ánh xạ trường 25.02 → phiếu xuất SHK

| SHK (`goodsdeliverynotes`) | Lấy từ phiếu 25.02 (JSON tablet gửi) | Ghi chú |
|---|---|---|
| `Time`, `StartTime`, `EndTime` | `EndTime`, `StartTime`, `EndTime` | |
| `TankId` | `ShkTankId` | |
| `DischargePortId` | `ShkDischargePortId` | |
| `TruckId` | server tra xe SHK theo `TruckId`/mã xe FMS | DEMO-03 → 353 |
| `DeliveryPersonId` | `ShkDeliveryPersonId` | |
| `ConsigneeId` | server tra người nhận SHK theo `OperatorId` (tên đăng nhập FMS) | test: `demonv` → 179831 |
| `ChemicalAnalysisReportId` | **`ShkReportId`** (mới, app gửi) | Phiếu nhập tay số CNXH thì `null`: server tra theo bể + `QCNo` |
| `DeliverySessionIds` | `[DeliverySessionId]` | |
| `ActualLiters`, `ClockBefore`, `ClockLatter` | SHK tự lấy theo mẻ | App vẫn gửi `ShkClockStart`/`ShkClockEnd` |
| `Density` | **`ActualDensity`** (mới) | SHK bắt buộc |
| `ActualTemperature`, `SensorTemperature` | **`ActualTemperature`** (mới) | SHK bắt buộc |
| `SealNumber` | **`SealNo`** (mới) | |
| `FmsNoteId` | `Id` phiếu 25.02 trên server | Chống trùng: một mã chỉ tạo một phiếu |
| `Note` | `"Số hóa xe BM2502#<Id>"` | |

Các trường mới **`ActualDensity`, `ActualTemperature`, `SealNo`, `ShkClockStart`** trùng đề nghị cột
trong `DE-NGHI-SERVER-BM2502-PHIEU-GIAO-NHAN-7808.md`. Hai tài liệu nên làm cùng một đợt.

### Trường mới trên phiếu 25.02 (bảng nhiên liệu xe)

| Trường | Kiểu | Ai ghi | Ý nghĩa |
|---|---|---|---|
| `ShkReportId` | int null | tablet | Id phiếu hoá nghiệm SHK của bể đã chọn |
| `ShkNoteId` | int null | server | Id phiếu xuất SHK đã tạo |
| `ShkDeliveryNoteNo` | nvarchar(50) null | server | `DeliveryNoteNo` SHK trả về (hiện là Id phiếu, ví dụ `18617`) |
| `ShkNoteError` | nvarchar(500) null | server | Lỗi lần tạo/sửa phiếu SHK gần nhất; tạo được thì xoá về null |

`ShkNoteId`, `ShkDeliveryNoteNo`, `ShkNoteError` chỉ đọc: tablet gửi lên thì server bỏ qua.
Cả ba phải có trong **response POST** và **GET `api/trucks/fuels`**.

## 4. Số niêm chì gợi ý

Thêm `SealNumber` vào `Form` của `GET api/bm2502/prefill`, lấy từ
`GET {SHK}/api/v1/sealnumbers/next?dischargePortId=…` (số niêm gần nhất của kho + 1). Không gợi ý
được thì `null`. Tablet điền vào ô "Số niêm chì" khi ô đang trống, và người dùng được sửa.

## 5. Phía app đã làm sẵn (chạy được khi server trả các trường trên)

- Gửi `ShkReportId` khi chọn bể hoặc chọn phiếu hoá nghiệm từ SHK. Gõ tay số CNXH thì xoá về null.
- Đọc `ShkNoteId`, `ShkDeliveryNoteNo`, `ShkNoteError` ở response POST và ở lượt kéo `GET api/trucks/fuels`:
  - ô "Số phiếu" trống thì điền `ShkDeliveryNoteNo`; người dùng đã gõ thì giữ nguyên;
  - phiếu hiện "Phiếu xuất SHK số …", hoặc câu báo lỗi màu đỏ khi có `ShkNoteError`.
- Đọc `Form.SealNumber` của prefill để điền "Số niêm chì".
- Lưu phiếu có mẻ mà thiếu tỷ trọng hoặc nhiệt độ thì tablet hỏi lại trước khi lưu (SHK bắt buộc hai số này).

## 6. Câu hỏi cần trả lời

1. **Id kho/bể/họng/nhân viên**: `api/shk/*` của FMS trả kho DEMO là **118**, tài liệu SHK ghi kho
   DEMO **Id 31**. Các Id tablet gửi (`ShkTankId`, `ShkDischargePortId`, `ShkDeliveryPersonId`,
   `DeliverySessionId`) có dùng thẳng cho API SHK v1 được không, hay server phải đổi?
2. Ánh xạ xe FMS → `TruckId` SHK và người dùng FMS → `ConsigneeId` SHK: server làm theo mã xe và
   tên đăng nhập được không? Người nhận không có chức danh tra nạp trên SHK thì xử lý thế nào?
3. `FmsNoteId` dùng `Id` phiếu 25.02 (số) hay `UniqueId`?
4. Tạo phiếu SHK với `StatusId` nào: 1 (Kế hoạch, mặc định) hay 2 (Đã xuất)?
5. Xoá phiếu 25.02 có mẻ thì phiếu SHK xử lý ra sao?
6. Đồng ý tên trường ở mục 3 và 4 không? Ngày dự kiến deploy?
