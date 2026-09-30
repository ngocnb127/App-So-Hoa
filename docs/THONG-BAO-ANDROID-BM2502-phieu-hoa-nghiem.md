# [BM2502] Cập nhật API: số phiếu hóa nghiệm theo bể

Gửi team Android. Tài liệu đầy đủ: `BM2502_SHK_MEXUAT_ANDROID.md` gửi kèm (bản mới, thay bản cũ), xem mục **6.3**.

## Nghiệp vụ

Số chứng nhận xuất hàng (`QCNo`) chính là **số phiếu hóa nghiệm**, gắn theo **bể** trong Số Hóa Kho. Khi lập phiếu xuất,
SHK tự chọn **phiếu hóa nghiệm mới nhất của bể**. BM2502 làm giống vậy: **chọn bể thì tự điền `QCNo`**.

## API thay đổi

| API | Thay đổi |
|---|---|
| `GET api/bm2502/prefill` | Thêm `Tanks`: bể của kho (theo mẻ đã chọn), mỗi bể có `LatestReportId`, `LatestReportNo`, `LatestReportDate` = phiếu mới nhất **tại giờ xuất mẻ** |
| `GET api/shk/warehouses` | Mỗi bể trong `Tanks` thêm 3 trường trên, là phiếu mới nhất **hiện tại** (dùng khi nhập tay, không chọn mẻ) |
| **Mới** `GET api/shk/tanks/{tankId}/reports?at=yyyy-MM-ddTHH:mm:ss` | 5 phiếu gần nhất của bể; phiếu đầu có `IsLatest = true`. `at` = giờ kết thúc mẻ |
| `POST api/trucks/fuel` | Gửi `ShkTankId` mà `QCNo` trống thì server tự điền phiếu của bể tại giờ xuất. Gửi `QCNo` thì server giữ nguyên |

Tương thích ngược: chỉ **thêm** trường và thêm API, không đổi/xóa trường cũ.

## App cần làm

1. **Model** `ShkTank`: thêm `latestReportId`, `latestReportNo`, `latestReportDate`. Model mới `ShkReport`. `Bm2502Prefill` thêm `tanks`.
2. **Danh sách bể** khi đã chọn mẻ: lấy từ **`prefill.tanks`**, **không** lấy từ `api/shk/warehouses`. Phiếu "mới
   nhất hiện tại" chỉ trùng số kho đã dùng 3%, phiếu "tại giờ xuất" trùng 91%. Hiển thị ví dụ `TK-3 · PHN 832 (29/09)`.
3. **Chọn / đổi bể** → `shkTankId`, `tankNo = tankName`, **`qcNo = latestReportNo`**. Bể không có phiếu (null) thì xóa
   `qcNo` và nhắc nhập tay. Khoảng 1/3 bể chưa được SHK gán mã nhiên liệu nên không có phiếu.
4. Mẻ đã có phiếu xuất SHK: giữ `Form.qcNo` (số kho đã dùng); chỉ thay khi người dùng **đổi sang bể khác**.
5. Nút **"Chọn phiếu khác"** (tùy chọn): gọi `api/shk/tanks/{tankId}/reports?at=<endTime của mẻ>`, cho chọn 1 trong 5 phiếu.

## Trạng thái server

- Các API đã có trước đó (`api/shk/warehouses`, `staff`, `delivery-sessions`, `prefill`, lưu phiếu): **đang chạy** trên
  `https://fmsapi.skypec.com.vn/`.
- Phần phiếu hóa nghiệm: **đã code và test xong, chờ publish**. App code được ngay theo tài liệu. Cách kiểm tra đã lên
  production chưa: `GET https://fmsapi.skypec.com.vn/api/shk/tanks/99/reports` không kèm token, trả **401** là đã có,
  **404** là chưa.

## Kiểm thử sau khi server publish

| Thao tác | Kỳ vọng |
|---|---|
| Kho HAN → mẻ hôm qua → đổi bể TK-3 ↔ TK-4 | `qcNo` đổi theo phiếu của từng bể tại giờ xuất mẻ |
| Kho SGN K3 → chọn bể K3-T4 | `qcNo` dạng `…/26/TSN` |
| "Chọn phiếu khác" cho TK-3 | 5 phiếu, phiếu đầu `IsLatest = true` |
| Chọn bể chưa có phiếu | `qcNo` trống, app nhắc nhập tay |
