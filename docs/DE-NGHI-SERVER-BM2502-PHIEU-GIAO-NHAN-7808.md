# Đề nghị server: thêm cột cho phiếu 25.02 để in phiếu giao nhận BM 78.08

> ⚠️ **Đã gộp vào `SPEC-SERVER-BM2502-TAO-PHIEU-XUAT-SHK.md` (08-12-2026).** Gửi server tài liệu đó; file này chỉ giữ để tham khảo.

**Ngày lập:** 08-12-2026
**Gửi:** đội WebAPI / CSDL
**Từ:** đội App tablet
**Mức độ:** 🟡 cần trước khi dùng rộng. App đã chạy được, nhưng dữ liệu mới chỉ nằm trên từng máy.
**Trạng thái:** ⏳ chờ server xem và trả lời

---

## 1. Bối cảnh

Từ phiếu 25.02 (`api/trucks/fuels`), tablet in thêm **Phiếu giao nhận nhiên liệu nội bộ
BM78.08/CNMN**, theo mẫu giấy của đội kho. Phiếu này cần 6 ô mà bảng nhiên liệu xe **chưa có**.

Tablet đã gửi kèm 6 ô này trong JSON POST phiếu 25.02. Server hiện bỏ qua chúng, và lượt
`GET api/trucks/fuels` trả về `null`. Để không mất số liệu, tablet đang **giữ giá trị trên máy
khi server trả null**. Hệ quả:

- Máy khác mở cùng phiếu, hoặc cài lại app, thì **không thấy** số niêm chì, nhiệt độ, tỷ trọng, đồng hồ Trước.
- Web và báo cáo không có các số này.
- Sau 3 ngày phiếu bị dọn khỏi máy thì số liệu mất hẳn.

## 2. Đề nghị thêm cột (bảng nhiên liệu xe, entity của `api/trucks/fuels`)

| Trường JSON (app gửi) | Kiểu đề nghị | Ý nghĩa | Nguồn |
|---|---|---|---|
| `SealNo` | nvarchar(50) null | Số niêm chì | nhập tay |
| `ActualTemperature` | decimal(6,2) null | Nhiệt độ thực tế (°C) | nhập tay |
| `ActualDensity` | decimal(8,4) null | Tỷ trọng thực tế | nhập tay |
| `ShkClockStart` | decimal(18,2) null | Số đồng hồ họng xuất kho lúc bắt đầu mẻ | `ClockStart` của mẻ SHK, sửa tay được |
| `ShkClockUnit` | nvarchar(10) null | Đơn vị đồng hồ họng (`LIT` / `USG`) | `Unit` của mẻ SHK |
| `ShkWarehouseName` | nvarchar(200) null | Tên kho, in ở dòng "Đội kho" | `WarehouseName` của kho SHK |
| `DocumentKey` | nvarchar(64) null | Khoá ảnh/chữ ký của phiếu trên máy (UUID) | app sinh |

`ShkClockEnd` đã có cột (xem `BAOLOI-SERVER-2502-THIEU-COT.md`), không cần thêm.

Yêu cầu:

1. **GET trả lại đúng giá trị đã lưu.** Riêng `null` thì tablet hiểu là "server chưa có" và giữ giá trị của máy.
2. **POST ghi theo đúng quy tắc các cột hiện có.**
3. **Chạy script migration CSDL TRƯỚC khi deploy DLL.** Lần 29-09-2026, DLL lên trước khi có cột,
   làm `GET api/trucks/fuels` trả 500 cho mọi xe.

## 3. Ảnh chữ ký và ảnh phiếu (chưa cần gấp)

Phiếu 78.08 có ba chữ ký: Đội trưởng, Người giao hàng, Người nhận hàng. Tablet lưu ảnh tại
`files/bm2502/<DocumentKey>/` (`doi-truong.jpg`, `nguoi-giao.jpg`, `nguoi-nhan.jpg`,
`phieu-7808.jpg`) và **chưa gửi lên server**, vì chưa có API.

Câu hỏi: server có cần lưu các ảnh này không? Nếu có, đề nghị một API giống phần ảnh của BM 25.08:
multipart, khoá theo `Id` phiếu 25.02, và theo `DocumentKey` khi phiếu chưa có `Id`.

## 4. Câu hỏi cần trả lời

1. Server đồng ý tên trường và kiểu ở mục 2 không? Nếu đổi tên thì báo để app sửa theo.
2. Ngày dự kiến chạy migration và deploy?
3. Mục 3: có làm API nhận ảnh không?
