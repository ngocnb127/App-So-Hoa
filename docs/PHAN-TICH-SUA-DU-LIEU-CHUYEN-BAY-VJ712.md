# PHÂN TÍCH — Sửa dữ liệu chuyến bay giữa nhiều xe (sự cố VJ712, 30/11/2026)

**Trạng thái:** ghi nhận để phân tích thêm — CHƯA sửa code.
**Nguồn:** phản hồi lái xe DLI, log `SKP-20-710.fms.log` + `SKP-20-710.refuel-anomaly.log` (app 120-1).

---

## 1. Phản hồi

> "Trước khi in hoá đơn thì thông tin đều đúng, nhưng khi bấm in thì loại tàu bay lại thay đổi."

Ảnh chụp lúc 10:32: màn **Preview** hiện loại tàu **A320**, màn **phiếu in** (PrintReceiptActivity) hiện **A321**.
Chuyến VJ712, số hiệu A669, bãi DLI-VII, phiếu **261BEBW**, mẻ 1.176 GL, số hoá đơn 834.

## 2. Diễn biến theo log

| Giờ | Sự kiện |
|---|---|
| 07:49:10 | Xe 710 mở VJ712 — chuyến phân cho **SKP-20-711**, trên máy là bản sao xe 711. `REFUEL_TAKEOVER_UNASSIGNED_FLIGHT reason=REMOTE_REPLICA`. |
| 07:49–07:51 | Lái xe sửa **loại tàu A320, số hiệu A669, bãi 5** trên màn chi tiết. Chỉ `DETAIL_PATCH APPLIED` vào Room; lưu thường bị `REFUEL_WRITE_REJECTED INVALID_OWNERSHIP` → **không POST nào**. |
| 07:51–08:04 | `storedTruck` nhảy 710↔711: lượt REMOTE_PULL thay nguyên row bằng bản của xe 711 → mất 3 ô đã sửa. Hàng trăm `REBASE_SCREEN_REFUSED` / `CONFLICT`. |
| 08:04:58 | POST đầu tiên của mẻ (`seq=2`) — mang **A321**, số hiệu rỗng, bãi 2. `END_PATCH`/`CONFIRM_PATCH` chỉ mang số đồng hồ. `VERSION_CONFLICT … serverDiff=[AircraftCode AircraftType … ParkingLot]`. |
| 08:05 | Preview: `Old value:` rỗng (số hiệu), `Old value: 2` (bãi) → lái xe sửa lại hai ô này, **không thấy loại tàu sai**. |
| 08:06–08:08 | In phiếu **261BEBW với A321** (2 lần), ký, lưu server. |
| 09:35, 09:47 | Bấm ô loại tàu trên Preview → không có thay đổi (mẻ đã có số hoá đơn 834 → `blockEditIfLocked`). |
| 09:37 | Bấm **T.NẠP THÊM** → tạo mẻ rỗng `7ae72040` (0 GL) trên VJ712, đặt A320 trên mẻ đó ở màn chi tiết (không lan sang mẻ khác). |
| 10:30–10:32 | Preview hiện A320 (mẻ mới), phiếu dựng từ mẻ 1.176 GL đã chọn → A321. |

## 3. Nguyên nhân

1. **Lượt đồng bộ ghi đè mẻ tiếp quản.** `DataHelper.applyRemotePullItem` (~1730) và `refreshCachedOthers` (~942)
   phân loại theo **xe trong payload server** (711) ⇒ FOREIGN ⇒ `replaceRemoteReplica` thay nguyên row, dù row
   trên máy đã đóng dấu xe 710 và gỡ cờ replica. Sửa đổi chưa POST mất theo.
2. **Mẻ tiếp quản không được đẩy lên server sớm** — POST đầu tiên chỉ ở bước chốt mẻ.
3. **Màn chi tiết tra nạp không lan trường chuyến bay** sang các mẻ khác (chỉ Preview có `propagateFlightHeader`,
   và chỉ khi mẻ đang mở là của xe này; `setAll` lặng lẽ bỏ qua mẻ không phải của xe).
4. **Log thiếu:** sửa loại tàu trên Preview không ghi old/new; không ghi ai sửa; máy nhận không ghi đã nhận gì.

**Không phải thiếu chặn.** Luật NT1 (skill `fms-refuel-flow`) và mục tiêu 2 của
`RA-SOAT-LUONG-TRA-NAP-25-VAN-DE.md` bắt buộc cho tra nạp mọi chuyến, kể cả chuyến phân cho xe khác.
Liên quan: vấn đề #15 "Đường tiếp quản quá rộng" (CHỜ ĐÁNH GIÁ).

## 4. Yêu cầu của chủ dự án (30/11/2026)

- Mẻ nạp thêm / tiếp quản **được phép sửa dữ liệu chuyến bay**.
- **Mọi thao tác sửa chủ động của người dùng đều được công nhận; lần sửa mới nhất thắng**, và áp cho mọi mẻ của chuyến.
  Ví dụ: chuyến phân xe 1 + xe 2. Xe 1 sửa tàu bay → áp cho xe 2. Xe 2 sửa bãi đỗ → áp cho các xe. Xe 3 (nạp thêm)
  sửa số hiệu + tàu bay → vẫn công nhận và ghi lại cho xe 1.
- **Lưu lại tài khoản sửa**, đủ log để tra lại.
- **Cảnh báo khi dữ liệu chưa được áp dụng**, kèm hướng dẫn người dùng.

## 5. Phương án đề xuất

**Nguyên tắc:** trường chuyến bay chỉ đổi do (a) người dùng bấm OK trong hộp sửa, hoặc (b) server. Lần sửa chủ động
gửi server ngay và áp cho mọi mẻ của chuyến; máy khác nhận qua trộn ba chiều SHARED sẵn có ⇒ lần sửa sau cùng thắng.

| # | Việc | Nơi sửa |
|---|---|---|
| 1 | Row đã tiếp quản (không replica, mang xe hiện tại) **không bị thay nguyên** khi server còn trả xe gốc — trộn như mẻ của mình, log `TAKEOVER_PULL_KEPT_LOCAL`. Đánh dấu chờ gửi ngay khi tiếp quản. | `DataHelper.applyRemotePullItem`, `refreshCachedOthers`, nhánh takeover trong `postRefuel` |
| 2 | Đường dùng chung `FlightHeaderEditor.applyUserEdit(...)`: ghi mẻ của xe này (`patchRefuel`) + mẻ xe khác (`patchRefuelFlightHeader`, nền bản server). Bỏ `NOT_DONE` khỏi `FlightHeaderFields.skipReason`. | file mới `helpers/FlightHeaderEditor.java`, `FlightHeaderFields.java` |
| 3 | Preview: bỏ điều kiện "mẻ đang mở phải của xe này" (`headerKey` ~3341), `setAll` không bỏ qua im lặng, log old/new đủ 4 trường. | `RefuelPreviewActivity.java` |
| 4 | Màn chi tiết: sau khi lưu số hiệu / loại tàu / bãi đỗ thì gọi editor. | `RefuelDetailActivity.updateDialogResult` (~1174–1198) |
| 5 | Danh sách "chờ áp" lưu file/SharedPreferences (KHÔNG đổi Room — version 15), tự thử lại mỗi lượt đồng bộ. | helper mới |
| 6 | Test: pull không ghi đè mẻ tiếp quản; kịch bản xe 1→2→3; mẻ đang bơm; mất mạng; log đủ trường. | `RefuelRemoteReplicaIntegrationTest`, `FlightHeaderEditorTest` (mới), `FlightHeaderFieldsTest` |

### Log

- `event=FLIGHT_HEADER_EDIT editId=… flight=VJ712 flightId=… key=AircraftType old=A321 new=A320 screen=DETAIL|PREVIEW sourceUid=… truck=SKP-20-710(190) user=<id>/<tên>`
- `event=FLIGHT_HEADER_APPLY editId=… uid=… truck=… result=APPLIED|SKIPPED|FAILED reason=…`
- Máy nhận: `FLIGHT_HEADER_ADOPT uid=… key=… old→new` / `FLIGHT_HEADER_KEPT_LOCAL`
- `event=FLIGHT_HEADER_NOTICE editId=… code=A3 uid=… truck=… shown=DIALOG choice=RETRY|LATER|KEEP_MINE|KEEP_SERVER|PRINT_ANYWAY`

Server không có cột "người sửa" ⇒ tài khoản sửa chỉ nằm trong log (đã upload lên server). Muốn tra trên web cần backend bổ sung.

## 6. Danh mục cảnh báo / thông báo đề xuất

Nguyên tắc: **chỉ cảnh báo, không chặn**; lần sửa luôn được lưu. Hình thức: Toast (kết quả), hộp thoại (cần đọc/hành động),
dải cảnh báo cố định trên Preview + màn chi tiết (tắt khi danh sách "chờ áp" rỗng).

### A. Khi người dùng sửa

| Mã | Khi nào | Hình thức | Nội dung | Nút |
|---|---|---|---|---|
| A1 | Áp đủ mọi mẻ | Toast | "Đã cập nhật **loại tàu bay A321 → A320** cho 3 mẻ của chuyến VJ712 (SKP-20-710, SKP-20-711)." | – |
| A2 | Mất mạng, chỉ cập nhật mẻ của xe này | Toast + dải vàng | "Đã lưu trên máy. **Chưa gửi server và chưa áp cho xe khác.** Tự gửi khi có mạng. Không in hoá đơn gộp trước khi dải này mất." | Thử lại ngay |
| A3 | Chưa áp được mẻ xe khác | Hộp thoại + dải vàng | "Đã sửa trên xe này nhưng **chưa áp được** cho: • SKP-20-711 (không kết nối được server). Tự thử lại. In ngay có thể ra **giá trị cũ (A321)**." | Thử lại · Để sau |
| A4 | Mẻ đích đã có số hoá đơn / đã xuất HĐĐT | Hộp thoại đỏ | "**Không đổi được** trên mẻ đã xuất hoá đơn: • SKP-20-710 – HĐ 834 (A321). Các mẻ khác đã cập nhật. Báo **bộ phận hoá đơn/điều độ** lập hoá đơn điều chỉnh/thay thế. **Không tạo mẻ \"Nạp thêm\" để sửa thông tin.**" | Đã hiểu |
| A5 | Server vừa bị xe khác/điều độ đổi sau khi mở màn | Hộp thoại 2 nút | "Server vừa đổi thành **A321**. Bạn đang sửa thành **A320**. Chọn giá trị đúng cho chuyến:" | Dùng A320 (của tôi) · Giữ A321 |

### B. Máy nhận thay đổi

| Mã | Khi nào | Hình thức | Nội dung |
|---|---|---|---|
| B1 | Đồng bộ đổi trường chuyến bay của mẻ đang mở | Toast + chấm vàng cạnh ô | "**Loại tàu bay** đã cập nhật từ server: **A321 → A320** (xe khác hoặc điều độ). Kiểm tra trước khi in." |
| B2 | Server đổi đúng ô người dùng đang sửa dở | Dải vàng | "Server có **A321** khác giá trị bạn đang sửa **(A320)**. Bấm lưu để dùng giá trị của bạn, hoặc **Lấy giá trị server**." |

### C. Tiếp quản chuyến xe khác

| Mã | Khi nào | Hình thức | Nội dung |
|---|---|---|---|
| C1 | Mẻ tiếp quản chưa được server xác nhận | Dải vàng màn tra nạp | "Chuyến đang phân cho **SKP-20-711**. Dữ liệu bạn sửa **đang lưu trên máy, chưa lên server**." → xanh, tự tắt khi server xác nhận. |
| C2 | Đồng bộ trả xe gốc nhưng máy giữ bản tiếp quản | Chỉ log `TAKEOVER_PULL_KEPT_LOCAL` | – |

### D. Trước khi in / xuất (nhắc, không chặn)

| Mã | Khi nào | Nội dung | Nút |
|---|---|---|---|
| D1 | Các mẻ được chọn lệch số hiệu / loại tàu / bãi / chặng | "Các mẻ VJ712 đang **khác nhau**: • Loại tàu bay: SKP-20-710 = A321, SKP-20-711 = A320. Phiếu in theo mẻ của xe này (A321)." | Sửa lại · Vẫn in |
| D2 | Còn lần áp chờ gửi | "Còn **1 lần sửa** (loại tàu bay A320) chưa gửi được cho SKP-20-711. In bây giờ có thể ra giá trị cũ." | Thử gửi lại · Vẫn in |
| D3 | Có mẻ 0 GL do "Nạp thêm" | "Chuyến có **mẻ 0 GL** (tạo lúc 09:37). Mẻ này không vào phiếu. Nếu tạo nhầm, báo điều độ xoá." | Đã hiểu · Xem mẻ |

### E. Bấm sửa trên mẻ đã khoá

| Mã | Nội dung (thay câu "không được sửa" chung chung) |
|---|---|
| E1 | "Mẻ này đã có **hoá đơn 834**, không sửa trực tiếp được. Để đổi số hiệu / loại tàu: báo **bộ phận hoá đơn/điều độ** lập hoá đơn điều chỉnh. **Không tạo mẻ \"Nạp thêm\"** — sẽ sinh mẻ rỗng." |

## 7. Câu hỏi còn mở

1. Mẻ **đã có số hoá đơn / đã xuất HĐĐT** có được áp trường chuyến bay mới không? Đề xuất: **không áp**, log + cảnh báo A4.
2. Mẻ rỗng `7ae72040` (0 GL) trên VJ712: dọn tay trên web, hay app tự ẩn mẻ 0 GL khỏi phiếu gộp?
3. Mẻ xe khác **đang bơm**: áp ngay (đề xuất) — rủi ro máy kia POST bản cũ đè lại trong khe trước lượt pull kế tiếp; cần đo thêm.
4. Có cần backend lưu "người sửa / thời điểm sửa" cho trường chuyến bay để tra trên web không?
5. Dọn hiện trường: phiếu **261BEBW** đã in/lưu với A321 — xác nhận A669 thực tế là A320 rồi điều chỉnh.
