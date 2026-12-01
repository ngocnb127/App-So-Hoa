# Báo lỗi server — 25.08: chữ ký Hãng / SKYPEC bị đảo khi xem và trích xuất trên web

**Ngày lập:** 20-11-2026
**Gửi:** đội WebAPI / Web
**Mức độ:** 🟠 cao: sai người ký trên chứng từ, ảnh hưởng tới mọi phiếu 25.08 đã ký trên tablet
**Trạng thái:** ⏳ chờ server kiểm tra

---

## 1. Tóm tắt

Biểu mẫu **25.08** có hai ô ký:

- **Đại diện hãng hàng không**: thợ máy của hãng ký.
- **Nhân viên SKYPEC**: nhân viên tra nạp ký.

Trên tablet, người dùng ký đúng ô. Nhưng khi **xem hoặc trích xuất trên web**, hai chữ ký
**bị đảo chỗ**: chữ ký của nhân viên SKYPEC hiện dưới "Đại diện hãng hàng không", còn chữ ký
thợ máy hiện dưới "Nhân viên SKYPEC".

Phía app đã kiểm tra toàn bộ lịch sử mã nguồn (mọi bản từ 03-2025 đến bản hiện tại) và **không
thấy chỗ nào đảo**: ô nào, trường nào, part upload nào cũng khớp đúng vai trò (xem mục 2). Vì vậy
đề nghị server kiểm tra ba điểm ở mục 3.

---

## 2. Phía app gửi gì: hợp đồng hiện tại

### 2.1. Ánh xạ trên tablet (đúng ở mọi phiên bản)

| Vị trí trên tablet | Nhãn | Trường trong model | Part multipart gửi lên |
|---|---|---|---|
| Cột **trái** | ĐẠI DIỆN HÃNG HÀNG KHÔNG | `AirlineSignaturePath` | **`signAirline`** |
| Cột **phải** | NHÂN VIÊN SKYPEC | `UserSkypecSignaturePath` | **`signSkypec`** |

### 2.2. Request

`POST api/bm2508/post2`, kiểu `multipart/form-data`:

| Part | Nội dung |
|---|---|
| `model` | JSON của `BM2508Model` |
| `signSkypec` | file ảnh chữ ký **nhân viên SKYPEC** (nếu có) |
| `signAirline` | file ảnh chữ ký **đại diện hãng** (nếu có) |

Lưu ý: trong JSON `model` có hai trường `AirlineSignaturePath` và `UserSkypecSignaturePath`.
Đây là **đường dẫn file trên tablet** (`/data/user/0/...`), **không** phải ảnh. Server không
nên dùng hai trường này để quyết định ảnh nào là của ai. Ảnh chỉ được lấy từ hai part
`signSkypec` / `signAirline`.

### 2.3. Khi app đọc lại ảnh

App hiển thị ảnh do server trả về theo đúng vai trò:

- `UrlImageAirline` → ô **Đại diện hãng**
- `UrlImageSkypec` → ô **Nhân viên SKYPEC**

App cũng biết hai endpoint:

- `GET api/bm2508/{id}/signature/airline`
- `GET api/bm2508/{id}/signature/skypec`

---

## 3. Đề nghị server kiểm tra

Chỉ cần **một** trong ba điểm dưới đây bị đảo là sẽ ra đúng hiện tượng như trên.

### 3.1. Handler `api/bm2508/post2`: lưu file vào đúng cột chưa?

- Part **`signSkypec`** phải được lưu vào cột hoặc đường dẫn ảnh **SKYPEC**.
- Part **`signAirline`** phải được lưu vào cột hoặc đường dẫn ảnh **Hãng**.
- Kiểm tra cả **tên file sinh ra** (ví dụ `..._skypec.png` / `..._airline.png`) có khớp với cột không.

### 3.2. Response và hai endpoint GET chữ ký

- `UrlImageAirline` có trỏ tới ảnh **Hãng** không, và `UrlImageSkypec` có trỏ tới ảnh **SKYPEC** không?
- `GET .../signature/airline` có trả ảnh **Hãng** không, và `GET .../signature/skypec` có trả ảnh **SKYPEC** không?

### 3.3. Trang xem / mẫu trích xuất (PDF/in) 25.08 trên web

- Ô "ĐẠI DIỆN HÃNG HÀNG KHÔNG" phải lấy ảnh từ cột **Hãng**.
- Ô "NHÂN VIÊN CỦA SKYPEC" phải lấy ảnh từ cột **SKYPEC**.

### 3.4. Cách kiểm tra nhanh

Lấy một phiếu 25.08 mà mình biết rõ ai ký ô nào, rồi so ba nguồn:

1. Ảnh lưu trên đĩa hoặc trong cột DB.
2. Ảnh trả về từ `UrlImageAirline` / `UrlImageSkypec`.
3. Bản trích xuất web.

Nguồn nào bắt đầu lệch so với thực tế thì lỗi nằm ở bước đó.

---

## 4. Sửa dữ liệu cũ: chỉ làm khi lỗi nằm ở bước LƯU (mục 3.1)

| Lỗi ở đâu | Sửa code | Sửa DB |
|---|---|---|
| 3.1: handler lưu ngược | sửa handler | **có**: đổi chỗ hai cột ảnh cho các phiếu bị ảnh hưởng |
| 3.2 hoặc 3.3: chỉ hiển thị/trích xuất ngược | sửa endpoint/template | **không**: DB đang đúng, nếu đổi sẽ thành sai |

Nếu cần sửa DB, đề nghị làm theo các bước sau:

1. **Backup** bảng 25.08 (hoặc ít nhất là các cột ảnh chữ ký) trước khi chạy.
2. Xác định **khoảng thời gian** bị lỗi, tính từ lần deploy handler lỗi đến lần deploy bản sửa.
   Chỉ đổi những phiếu tạo hoặc cập nhật trong khoảng này.
3. **Deploy bản sửa handler trước**, sau đó mới chạy script. Nếu làm ngược lại, các phiếu
   tạo ra trong khoảng giữa hai bước sẽ bị lệch.
4. Đánh dấu những dòng đã đổi (cột cờ hoặc bảng log Id) để **không đổi lần hai**.
   Đổi hai lần thì dữ liệu sẽ quay lại sai.
5. Nếu ảnh được lưu thành file theo tên vai trò, cũng cần đổi tên file hoặc đường dẫn,
   không chỉ đổi giá trị cột.

Khung script tham khảo (SQL Server). **Tên bảng và tên cột là giả định, cần thay bằng tên thật:**

```sql
BEGIN TRAN;

-- 0. Backup
SELECT Id, <CotAnhHang>, <CotAnhSkypec>, GETDATE() AS BackupAt
INTO   BM2508_Signature_Backup_20261120
FROM   <BangBM2508>
WHERE  <NgayTaoHoacSua> >= @TuNgay AND <NgayTaoHoacSua> < @DenNgay;

-- 1. Đổi chỗ hai cột (chỉ các dòng đã backup, chưa từng đổi)
UPDATE t
SET    t.<CotAnhHang>   = b.<CotAnhSkypec>,
       t.<CotAnhSkypec> = b.<CotAnhHang>
FROM   <BangBM2508> t
JOIN   BM2508_Signature_Backup_20261120 b ON b.Id = t.Id;

-- 2. Kiểm tra số dòng và vài phiếu mẫu, rồi mới COMMIT
-- COMMIT;  /  ROLLBACK;
```

---

## 5. Câu hỏi cần backend trả lời

1. Lỗi nằm ở bước nào: **lưu** (3.1), **trả về** (3.2) hay **trích xuất** (3.3)?
2. Tên bảng và tên hai cột ảnh chữ ký 25.08 trong CSDL là gì?
3. Nếu là lỗi lưu: bắt đầu từ lần deploy nào? Có bao nhiêu phiếu bị ảnh hưởng?
4. Các phiếu 25.08 tạo trên **web** (không qua tablet) có bị đảo không? Nếu không, khả năng cao
   là handler `post2` đang ánh xạ ngược hai part `signSkypec` / `signAirline`.
