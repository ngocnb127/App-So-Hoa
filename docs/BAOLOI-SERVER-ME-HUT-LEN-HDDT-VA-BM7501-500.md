# Báo lỗi server — mẻ hút NAPKYTHUAT lên HĐĐT AITS, và `api/bm7501/post2` trả 500

**Ngày lập:** 23-10-2026
**Gửi:** đội WebAPI
**Mức độ:** 🔴 nghiêm trọng — một mẻ **hút** bị phát hành **hoá đơn điện tử** như mẻ bán ra,
trong khi phiếu hút BM 75.01 của chính mẻ đó **không lên được server** nên Omega không nhận.
**Trạng thái:** ⏳ chờ server kiểm tra
**Nguồn bằng chứng:** log tablet xe **SGN 32016** (TruckId 152), ngày 06-10-2026, app
versionCode 120 (`App-Version:120-1`), file `SGN 32016.fms.log` (đội app giữ, gửi kèm khi cần).

---

## 1. Tóm tắt

| # | Lỗi | Đối tượng |
|---|---|---|
| A | Mẻ hút bị đưa sang HĐĐT AITS | mẻ Id **2160275**, UniqueId `39d30b5f-35b1-488f-b46c-218f96f7e27f`, chuyến **NAPKYTHUAT** |
| B | `POST api/bm7501/post2` trả `500` liên tục | phiếu BM 75.01 UniqueId `9b3dcc10-67d4-47d8-94fc-1a6cf1af481e` (của mẻ 2160275) |

Theo nghiệp vụ đã chốt: **phiếu hút chỉ đi Omega qua BM 75.01, không qua HĐĐT AITS.** Ngày
06-10 xảy ra điều ngược lại: phía AITS có hoá đơn, phía Omega không có phiếu.

---

## 2. Lỗi A — mẻ hút 2160275 bị lên HĐĐT

### 2.1 Mẻ này là mẻ hút

Trích log (giờ máy tablet, 06-10-2026):

```
16:49:14  START com.megatech.fms.ExtractActivity                 ← mở từ màn "Hút nhiên liệu"
16:49:16  [RFW] Start loading Item : 2160275 - 1173
16:49:16  [RFW] Flight Code: NAPKYTHUAT
16:49:49  [RFW] Post item chốt mẻ, EndNumber=49781848 RealAmount=123
16:49:49  [RFW] Cập nhật tồn xe +123 sau khi mẻ đã ghi, uid=39d30b5f-…   ← chỉ mẻ hút mới CỘNG tồn xe
16:49:49  [SYNC] REFRESH_OTHERS uid=39d30b5f-… total=0                  ← chuyến không có mẻ nào khác
16:51:14  [POST_EXCHANGE] … id=2160275 … res status=DONE seq=11 rev=4 amount=123
          start=49781725 end=49781848 | result=ACK
```

Mẻ đã được server nhận đầy đủ (`ACK`, rev 4), với `RefuelItemType = 1` (EXTRACT).

### 2.2 App trên xe này không xuất hoá đơn cho mẻ đó

- Mẻ 2160275 được mở 10 lần trong ngày, **lần nào cũng ở màn xem mẻ hút**
  (`preview_extract`). Màn này **không có** nút In hoá đơn / Xuất HĐĐT — chỉ có Quay lại và
  mở BM 75.01.
- Chuyến NAPKYTHUAT chỉ có một mẻ (`REFRESH_OTHERS total=0`), nên mẻ này cũng không thể bị
  gộp vào hoá đơn của mẻ nạp nào cùng chuyến.
- Toàn bộ hoá đơn xe này gửi lên ngày 06-10 (`[ReceiptAPI4] Post Receipt … OK`):
  `261AACL, 261AAL8, 261AAHG, 261AALN, 261AAHN, 261AAP9, 261AAPG, 261AAV4, 261AAUY, 261AAVB,
  261AB0Q, 261AB0S` — đều thuộc các chuyến khác (VN977, 3S621, CZ8318…), **không có mẻ 2160275**.

⇒ Hoá đơn AITS của mẻ này **không do tablet SGN 32016 tạo ra**.

### 2.3 Đề nghị server kiểm tra

1. Hoá đơn AITS gắn với mẻ 2160275 / chuyến NAPKYTHUAT: **số hoá đơn, thời điểm tạo, người
   hoặc tiến trình tạo** (web, job tự động, thiết bị khác, API nào).
2. Logic chọn mẻ để xuất HĐĐT trên server (web và job, nếu có) có **loại `RefuelItemType = 1`
   (EXTRACT)** hay không. Nếu chưa có thì cần thêm: mẻ hút không bao giờ được lên HĐĐT AITS.
3. Rà các ngày khác: có mẻ `RefuelItemType = 1` nào khác đã có HĐĐT không.
4. Hướng xử lý hoá đơn đã phát hành nhầm (huỷ/điều chỉnh bên AITS) — app không can thiệp được.

---

## 3. Lỗi B — `api/bm7501/post2` trả 500 cho phiếu 9b3dcc10

### 3.1 Bằng chứng

```
16:49:58  Click: btnOpen7501                     ← mở phiếu BM 75.01 của mẻ 2160275
16:51:37  [BM7501_POST] code=500 body={"Message":"An error has occurred."}
16:51:37  [BM7501_SYNC] hoan 9b3dcc10-67d4-47d8-94fc-1a6cf1af481e code=500
…
23:43:49  [BM7501_POST] code=500 body={"Message":"An error has occurred."}
23:43:49  [BM7501_SYNC] hoan 9b3dcc10-67d4-47d8-94fc-1a6cf1af481e code=500
```

- **63 lần** gửi, từ 16:51:37 đến 23:43:49, lần nào cũng `500` với thân lỗi chung chung
  (`An error has occurred.`). Ngay lần đầu đã lỗi.
- Đây là phiếu BM 75.01 duy nhất xe này gửi trong ngày, nên chưa có đối chứng "phiếu khác thì
  được".
- App coi `500` là lỗi tạm và **hoãn để gửi lại** (`hoan`), không bỏ phiếu — nên phiếu vẫn
  nằm chờ trên máy và **chưa tới Omega**.

### 3.2 Đề nghị server kiểm tra

1. Log lỗi phía server (exception, stack trace) cho các request `POST api/bm7501/post2` có
   `UniqueId = 9b3dcc10-67d4-47d8-94fc-1a6cf1af481e`, từ 06-10-2026 16:51 (giờ VN).
2. Nếu lỗi do dữ liệu (trường thiếu, sai kiểu, vượt độ dài, khoá ngoại tới mẻ 2160275…), xin
   trả **4xx kèm tên trường** thay vì 500, để app hiện được cho nhân viên sửa.
3. Sau khi sửa, báo lại để đội app kiểm tra phiếu này đã lên server và đã sang Omega.

---

## 4. Liên quan giữa hai lỗi

Nếu server **suy ra** HĐĐT từ dữ liệu mẻ (lỗi A) trong khi phiếu BM 75.01 chưa tới (lỗi B),
thì cùng một lượng nhiên liệu đã đi **sai kênh**: có trên AITS, không có trên Omega. Xin kiểm
tra xem việc thiếu phiếu BM 75.01 có làm mẻ hút rơi vào nhánh xử lý như mẻ nạp thường hay không.

---

## 5. Ghi chú phía app

Khi rà mã nguồn, đội app phát hiện thêm một lỗ hổng **độc lập** với sự cố này: trên màn mẻ
**nạp**, danh sách xe cùng chuyến không lọc mẻ hút, nên nếu một chuyến có cả mẻ nạp và mẻ hút
thì mẻ hút có thể bị tích vào chứng từ gộp. Đội app đang xem xét sửa phần này; đề nghị server vẫn chặn ở
phía mình (mục 2.3.2) để có hai lớp bảo vệ.
