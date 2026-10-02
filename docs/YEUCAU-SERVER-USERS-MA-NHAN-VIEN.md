# Yêu cầu sửa API — `api/users` trả thêm mã nhân viên

**Ngày lập:** 30-09-2026
**Gửi:** đội WebAPI
**Mức độ:** 🟡 trung bình — chỉ ảnh hưởng dòng "(mã nhân viên)" in dưới chữ ký người bán

---

## 1. Bối cảnh

Phiếu in nhiệt in dưới chữ ký SKYPEC: **họ tên** và **(mã nhân viên)** của người ký bán.
Mã nhân viên chính là **tên đăng nhập** (`UserName`, ví dụ `199507003`).

Từ bản 120, khi tài khoản đang đăng nhập **không phải** lái xe hay thợ bơm được phân công cho
mẻ, app cảnh báo và cho chọn người ký thật trong: tài khoản đăng nhập, lái xe, thợ bơm. (Phát
sinh từ phiếu `261A6B5` ngày 30-09: tablet còn đăng nhập tài khoản ca trước nên in sai người.)

Chọn lái xe hoặc thợ bơm thì app chỉ có **Id + họ tên** của người đó — lấy từ `GET api/users`,
danh sách app lưu trong máy để chạy được khi mất mạng. Danh sách này **không có tên đăng
nhập**, nên phiếu chỉ in được họ tên, thiếu dòng mã nhân viên.

## 2. Hiện trạng

`GET api/users` trả mỗi phần tử (đo trên máy thử):

```json
{ "Name": "Lê Xuân Lâm", "Id": 435, "IsDeleted": false, "LocalId": 0, "UniqueId": "..." }
```

## 3. Việc cần sửa

Thêm trường **`UserName`** (tên đăng nhập = mã nhân viên) vào mỗi phần tử của `GET api/users`:

```json
{ "Name": "Lê Xuân Lâm", "UserName": "200601012", "Id": 435, ... }
```

- Chỉ thêm trường, **không đổi** trường cũ — app cũ bỏ qua trường lạ, không ảnh hưởng.
- **Không** trả mật khẩu, token hay thông tin nhạy cảm khác.

### 3.1. (Nên có) Trả `Creator*` trong phản hồi `POST api/receipts`

Sau khi xuất phiếu, app lưu phản hồi của `POST api/receipts` làm bản trong máy. Phản hồi hiện
**không có** `CreatorUserId / CreatorUserName / CreatorFullName` (đo phiếu `261A5NC`), nên in lại
phiếu từ bản trong máy vẫn thiếu mã nhân viên của người ký nếu người đó không phải tài khoản đăng
nhập. Trả thêm ba trường này (như `GET api/receipts/{id}`) là đủ.

### Đo trên production (30-09-2026, tablet xe DEMO-03)

- `GET api/users`, `api/users/611`, `api/users?id=611`: đều chỉ có `Id`, `Name`.
- Phiếu `261A6FC`: tài khoản đăng nhập 416, người ký chọn là 611 (Đào Thanh Giang) → phiếu in họ
  tên, **thiếu dòng mã nhân viên**. Log: `SELLER_MISMATCH num=261A6FC login=416
  assigned=611,614, chosen=611` rồi `PRINT_OK`.

## 4. Phía app

Đã sẵn sàng: `UserModel.userName` đọc trường `UserName`. Server trả là phiếu in đủ
"(mã nhân viên)" cho lái xe/thợ bơm ngay ở lượt đồng bộ danh sách người dùng kế tiếp, không cần
phát hành bản mới.

In lại từ menu Hoá đơn **không phụ thuộc** yêu cầu này: server đã trả `CreatorUserName` lấy từ
bảng `Users`.

## 5. Cách kiểm tra

1. `GET api/users` → mỗi người có `UserName`.
2. Trên app, tạo mẻ có lái xe/thợ bơm khác tài khoản đăng nhập → chọn thợ bơm làm người ký → in
   phiếu: dưới chữ ký có họ tên và "(mã nhân viên)" của thợ bơm.
