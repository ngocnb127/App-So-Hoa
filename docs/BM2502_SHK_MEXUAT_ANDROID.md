# BM2502 – App lấy mẻ xuất Số Hóa Kho để điền phiếu (hướng dẫn cho team Android)

Server: commit `f55300d` (nhánh `bm7501`). Nghiệp vụ và lý do thiết kế: `DANH-GIA-NGHIEP-VU-BM2502-SHK.md`,
`PHUONG-AN-BM2502-SHK.md`.

## 0. Trạng thái server – đọc trước

| Môi trường | Trạng thái |
|---|---|
**API bản chính (production): `https://fmsapi.skypec.com.vn/`**. App dùng URL này làm `API_BASE_URL`
(`https://apitranap.thgdx.vn/` là bản khác, không dùng).

| Hạng mục | Trạng thái (kiểm tra 30/09/2026) |
|---|---|
| DB production `fms` @ 192.168.3.13 | ✅ Đủ view/cột, đọc SHK thật qua linked server `[10.9.18.19]` |
| `fmsapi.skypec.com.vn` | ⚠️ **Đang chạy bản cũ `d538466`**: có `api/shk/warehouses`, `api/shk/delivery-sessions`, `api/bm2502/prefill` nhưng **chưa có** `api/shk/warehouses/{id}/staff`, chưa chọn bể/nhân viên, chưa có bản chụp mẻ. Bản cũ không khớp view mới nên `api/shk/delivery-sessions` đang lỗi 500 |
| Bản cần deploy | **`f55300d`** (nhánh `bm7501`). App **bắt đầu test khi server báo đã deploy bản này** |
| Server còn chờ làm | Nhận diện mẻ ghi sai đơn vị (xem mục 9). Chưa có thì app phải hiển thị rõ số GL để người dùng soát |

Kiểm tra nhanh bản đã deploy, không cần token: `GET https://fmsapi.skypec.com.vn/api/shk/warehouses/10/staff`
trả **401** là đã có bản mới, **404** là vẫn bản cũ.

Mọi API cần `Authorization: Bearer <token>`, giống các API hiện có. JSON dùng PascalCase (`DeliverySessionId`).
App dùng Gson `FieldNamingPolicy.UPPER_CAMEL_CASE`, nên đặt trường Java camelCase là khớp (`deliverySessionId`).
Server đọc tên trường không phân biệt hoa thường.

## 1. Mục tiêu trên màn hình BM2502

Thay vì gõ tay, nhân viên tra nạp chọn **kho → họng → mẻ xuất**. Phiếu tự điền, người dùng soát và sửa nếu cần:

| Trên phiếu | Lấy từ | Người dùng sửa? |
|---|---|---|
| Số lượng nhiên liệu nhập (**GL**) | sản lượng mẻ quy đổi GL | có (nên hỏi xác nhận nếu khác số mẻ) |
| Số chứng nhận xuất hàng (`QCNo`) | phiếu xuất SHK (nếu kho đã lập) | có, nhập tay khi trống |
| Bể xuất | gợi ý theo phiếu xuất SHK | **chọn** trong danh sách bể của kho |
| Nhân viên kho xuất (họ tên, mã NV) | gợi ý theo phiếu xuất SHK | **chọn** trong danh sách nhân viên kho |
| Giờ bắt đầu / kết thúc | giờ mẻ | có |
| Số nhiên liệu đã xuất cho tàu bay | đồng hồ xe (server tính) | có |

Thực tế số liệu tháng 09/2026: chỉ **HAN (84%)** và **DAD (83%)** có phiếu xuất SHK. Ở SGN và các kho địa phương, mẻ
**chỉ có số GL, đồng hồ, giờ**, nên người dùng phải tự chọn bể, chọn nhân viên và gõ số chứng nhận.
**Màn hình phải dùng tốt cả khi các trường gợi ý trống.**

BM2502 **không bắt buộc** có mẻ: kho chưa số hóa, SHK mất kết nối… vẫn phải nhập tay được như hiện nay.

## 2. Luồng màn hình

```
[Tạo/Sửa BM2502]
  ├─ Nút "Lấy từ kho" ─► (1) Chọn kho     GET api/shk/warehouses                 (1 lần/phiên, cache được)
  │                      (2) Chọn họng    (có sẵn trong kết quả (1))
  │                      (3) Chọn mẻ      GET api/shk/delivery-sessions          (danh sách mẻ chưa lấy)
  │                      (4) Điền phiếu   GET api/bm2502/prefill                 → chép Form, hiện Warnings
  ├─ Chọn bể           (danh sách Tanks của kho trong (1))
  ├─ Chọn nhân viên    GET api/shk/warehouses/{warehouseId}/staff?q=
  └─ Lưu               POST api/trucks/fuel (như cũ + trường mới)
```

- Không bấm "Lấy từ kho" thì nhập tay như cũ, không gửi `DeliverySessionId`.
- Khi **sửa** phiếu đã gắn mẻ: truyền `truckFuelId` ở bước (3) và (4), để mẻ của chính phiếu vẫn hiện và không bị báo trùng.

## 3. API

Timeout: các API này đọc SHK qua linked server. Lần gọi đầu có lúc mất **9–15 giây**, các lần sau khoảng 0,3–2 giây.
`HttpClient` hiện để `timeout = 5000` ms, nên **tăng lên ≥ 30 giây** cho `api/shk/*` và `api/bm2502/prefill`, và hiện
vòng chờ khi đang tải.

### 3.1 Kho, họng, bể – `GET api/shk/warehouses?activeOnly=true`

```json
[{ "WarehouseId": 23, "WarehouseCode": "SGN", "WarehouseName": "NLHK sân bay Tân Sơn Nhất – K3",
   "DischargePorts": [{ "DischargePortId": 18, "DischargePortName": "HX1 -SGN K3", "IsActive": true, "Unit": "LIT" }],
   "Tanks": [{ "TankId": 161, "WarehouseId": 23, "TankName": "K3-T3", "TankCode": "TK-K3-T3", "TankNumber": 3, "IsActive": true }] }]
```

- `WarehouseCode` = mã sân bay (SGN1 = Tân Sơn Nhất K1 → sân bay SGN). **Nên chọn sẵn kho theo sân bay của xe/người
  dùng**; server hiện chưa lọc.
- Danh sách thay đổi rất ít, nên cache cho cả phiên làm việc.

### 3.2 Nhân viên kho – `GET api/shk/warehouses/{warehouseId}/staff?q=`

```json
[{ "WarehouseId": 10, "CustomerId": 1431, "FullName": "Chu Văn Bài", "EmployeeCode": "200105010" }]
```

- `EmployeeCode` = mã nhân viên (tài khoản SHK). `q` lọc theo họ tên hoặc mã NV. Có ô tìm kiếm: kho HAN có 123 người.
- Nếu `Form.ShkDeliveryPersonId` (gợi ý) **không có trong danh sách** (xảy ra ~2%), vẫn hiện người đó ở đầu danh sách
  với tên/mã lấy từ `Form`.

### 3.3 Mẻ xuất – `GET api/shk/delivery-sessions`

`?warehouseId=23&dischargePortId=18&from=2026-09-29&to=2026-09-30&onlyAvailable=true&truckFuelId=0`

| Tham số | Ghi chú |
|---|---|
| warehouseId, dischargePortId | bắt buộc |
| from, to | mặc định hôm nay; `to` chỉ có ngày → hết ngày đó. **Nên mặc định hôm qua → hôm nay** (mẻ đêm) |
| onlyAvailable | mặc định `true`: chỉ mẻ **số hóa xe chưa lấy** |
| truckFuelId | Id phiếu đang sửa |
| onlyWithNote | `true` = chỉ mẻ kho đã lập phiếu xuất SHK (thường để `false`) |

Mỗi mẻ (các trường app cần hiển thị):

```json
{ "DeliverySessionId": 30698, "WarehouseId": 10, "DischargePortId": 1, "DischargePortName": "HX1_Noi_Bai",
  "Time": "2026-09-29T20:38:59.29", "StartTime": "2026-09-29T20:26:23", "EndTime": "2026-09-29T20:38:46",
  "GrossQuality": 4692.0, "Unit": "USG", "Gallon": 4692.00, "ClockStart": 53381223.0, "ClockEnd": 53385915.0,
  "HasDeliveryNote": true, "CertificateNo": "832", "TankId": 99, "TankName": "TK-3",
  "DeliveryPersonId": 1431, "DeliveryPersonName": "Chu Văn Bài", "DeliveryPersonCode": "200105010",
  "NoteTruckCode": "HAN3-20-7010", "UsedByTruckFuelId": null }
```

Hiển thị mỗi dòng: **giờ bắt đầu–kết thúc · sản lượng + đơn vị · GL · (số CN, bể nếu có)**. Ví dụ:
`20:26–20:38 · 4.692 USG = 4.692 GL · CN 832 · TK-3`.

- **Đưa lên đầu / tô đậm** mẻ có `NoteTruckCode` trùng mã xe đang lập phiếu (so sánh bỏ khoảng trắng, dấu gạch,
  không phân biệt hoa thường).
- Mẻ sản lượng 0 đã bị server loại. Danh sách rỗng thì hiện "Không có mẻ chưa lấy" và cho nhập tay.

### 3.4 Điền sẵn – `GET api/bm2502/prefill?truckId=91&deliverySessionId=30698&truckFuelId=0`

`time` (tùy chọn) mặc định là bây giờ, hoặc Time của phiếu đang sửa. Không truyền `deliverySessionId` thì vẫn nhận phần
đồng hồ xe (dùng khi nhập tay).

```json
{ "TruckId": 91, "TruckCode": "HAN3-20-7004", "Time": "2026-09-29T23:10:00",
  "Form": { "DeliverySessionId": 30698, "Amount": 4692.00, "QCNo": "832", "TankNo": "TK-3",
            "ShkWarehouseId": 10, "ShkDischargePortId": 1, "ShkTankId": 99,
            "ShkDeliveryPersonId": 1431, "ShkDeliveryPersonName": "Chu Văn Bài", "ShkDeliveryPersonCode": "200105010",
            "StartTime": "2026-09-29T20:26:23", "EndTime": "2026-09-29T20:38:46",
            "AccumulateRefuelAmount": 0.00, "TruckMeterEnd": 81307232.00, "ShkClockEnd": 53385915.0 },
  "Meter": { "MeterUnit": "GAL", "Baseline": 81307232.00, "CurrentMeter": 81307232.00, "SuggestedSource": "METER" },
  "Session": { "...": "như 3.3" },
  "Warnings": [{ "Code": "SESSION_OTHER_TRUCK", "Message": "Phiếu xuất SHK của mẻ này ghi xe nhận HAN3-20-7010, không phải xe HAN3-20-7004." }] }
```

Chép **toàn bộ `Form`** vào phiếu (tên trường trùng `TruckFuelViewModel`). Trường null thì để trống cho người dùng nhập.

## 4. Cảnh báo (`Warnings`)

Hiện **tất cả `Message`** trong một hộp trước khi cho lưu. Chỉ `SESSION_USED` bị server chặn (409); còn lại người dùng
xác nhận rồi lưu được.

| Nhóm | Code | App nên |
|---|---|---|
| **Phải xác nhận rõ** (nút "Tôi đã kiểm tra") | SESSION_OTHER_TRUCK, SESSION_NOTE_MISMATCH, SESSION_EXCEEDS_CAPACITY, SESSION_USED | Tô đỏ. SESSION_USED: bắt chọn mẻ khác |
| Thiếu dữ liệu kho | SESSION_NO_NOTE, SESSION_NO_GALLON | Nhắc chọn bể, nhân viên, nhập số CN / số GL |
| Giờ | SESSION_BAD_TIME, SESSION_AFTER_FUEL_TIME | Nhắc soát giờ bắt đầu/kết thúc |
| Đồng hồ xe | NO_PREVIOUS_FUEL, BASELINE_STALE, METER_DECREASED, METER_GAP, EXCEEDS_CAPACITY, REFUEL_IN_PROGRESS, METER_UNIT, BAD_METER_ITEM | Chỉ thông tin, cạnh ô "Số đã xuất cho tàu bay" |
| Kết nối | SESSION_NOT_FOUND, SHK_UNAVAILABLE | Chuyển sang nhập tay |

App **không tự dịch** Code sang câu khác, mà dùng `Message` của server. Code chỉ để chọn màu và mức độ.

## 5. Lưu – `POST api/trucks/fuel` (endpoint cũ, thêm trường)

Thêm vào `TruckFuelModel` (Java, Gson UPPER_CAMEL_CASE):

```java
private Integer deliverySessionId;     // mẻ đã chọn; null = không gắn mẻ
private Integer shkTankId;             // bể đã chọn
private Integer shkDeliveryPersonId;   // nhân viên kho xuất đã chọn
private String  shkDeliveryPersonName; // hiển thị; server ghi đè theo SHK khi tra được
private String  shkDeliveryPersonCode; // mã NV
private Double  truckMeterEnd;         // từ Form
private Double  shkClockEnd;           // từ Form
// chỉ đọc (server trả về, KHÔNG cần gửi): shkWarehouseId, shkDischargePortId,
// shkGallon, shkGrossQuality, shkUnit, shkStartTime, shkEndTime
```

Ví dụ body khi tạo mới từ mẻ:

```json
{ "UniqueId": "7c1e…", "TruckId": 91, "Time": "2026-09-29T23:10:00",
  "DeliverySessionId": 30698, "Amount": 4692.00, "QCNo": "832",
  "ShkTankId": 99, "ShkDeliveryPersonId": 1431,
  "StartTime": "2026-09-29T20:26:23", "EndTime": "2026-09-29T20:38:46",
  "AccumulateRefuelAmount": 0.00, "TruckMeterEnd": 81307232.00, "ShkClockEnd": 53385915.0,
  "OperatorId": 12, "MaintenanceStaff": "…", "Unit": "Gallon" }
```

Server xử lý:
- `TankNo` = tên bể đã chọn.
- Tên và mã nhân viên lấy theo SHK.
- Kho/họng lấy theo mẻ.
- Ghi **bản chụp mẻ** (`ShkGallon`, `ShkGrossQuality`, `ShkUnit`, `ShkStartTime`, `ShkEndTime`).
- Nếu app không gửi `StartTime`/`EndTime`/`ShkClockEnd`/`TruckMeterEnd` thì server tự điền.

Mã trả về, **`postTruckFuel` hiện trả `null` với mọi mã khác 200, cần sửa để đọc `Message`**:

| HTTP | Khi nào | App |
|---|---|---|
| 200 | Lưu thành công; body là phiếu đầy đủ (có `Id`, `UniqueId`, các trường Shk*) | Lưu body làm bản trên máy |
| 409 `{Success:false, Message, TruckFuelId}` | Mẻ đã có phiếu BM2502 khác (kể cả 2 máy lưu cùng lúc) | Báo `Message`, **không retry**, cho chọn mẻ khác |
| 400 `{Success:false, Message}` | Mẻ không tồn tại / không có sản lượng; bể không thuộc kho; nhân viên không được gán kho; dữ liệu sai | Báo `Message`, **không retry** |
| 401 | Token hết hạn | Như hiện tại |
| 500/503/timeout | Lỗi hạ tầng | Giữ phiếu trên máy, gửi lại sau **với cùng `UniqueId`** (server không tạo trùng) |

Quy tắc khi sửa phiếu:
- **Không gửi** một trường thì server giữ nguyên giá trị cũ (tương thích app cũ).
- Muốn **bỏ liên kết mẻ** thì gửi `"DeliverySessionId": null`. Server xóa bản chụp và mẻ được trả lại danh sách.
- **Đổi sang mẻ khác**: gọi lại prefill, rồi gửi `Amount`/`QCNo`/giờ mới. Server không ghi đè giá trị app gửi, trừ
  `TankNo` theo bể chọn.
- **Xóa phiếu** (`IsDeleted = true`) thì mẻ được giải phóng. Khôi phục phiếu khi mẻ đã thuộc phiếu khác sẽ nhận 409.

## 6. App cần kiểm tra lại trong code hiện có

1. **Đơn vị `amount`**: `TruckFuelModel.amount` trong bản app cũ ghi chú `//litter`, và `save()` gọi
   `setInventory(amount / GALLON_TO_LITTER)`. Trong khi đó `Form.Amount` và `AccumulateRefuelAmount` là **GL**, và dữ
   liệu server `TruckFuels.Unit` = "Gallon" ở 100% phiếu. Nếu app hiện coi `amount` là lít thì phải sửa, nếu không tồn
   xe sẽ bị chia 3,785 thêm một lần.
2. **Tên trường lệch**: Java `accumulatedRefuelAmount` được gửi thành `"AccumulatedRefuelAmount"`, nhưng server nhận
   `"AccumulateRefuelAmount"`. Đổi tên trường Java thành `accumulateRefuelAmount` hoặc thêm
   `@SerializedName("AccumulateRefuelAmount")`, nếu không số "đã xuất cho tàu bay" không bao giờ lên server.
3. **Timeout** 5 s → ≥ 30 s cho API mới (mục 3).
4. **`postTruckFuel`** trả `null` với mọi lỗi → đọc body 400/409 để hiện `Message` (mục 5).
5. **Ngày giờ**: server trả `yyyy-MM-ddTHH:mm:ss` (có khi kèm phần lẻ giây `.123`), khớp `setDateFormat` hiện có.
   Cần kiểm tra Gson parse được chuỗi có phần lẻ giây.

## 7. Offline và SHK mất kết nối

- Mất mạng, hoặc `api/shk/*` trả **503** / prefill có `SHK_UNAVAILABLE`: ẩn nút "Lấy từ kho", nhập tay như cũ.
- Phiếu tạo offline có thể **gắn mẻ sau** khi có mạng: mở sửa phiếu → "Lấy từ kho" với `truckFuelId` → lưu.
- Chống trùng khi gửi lại dựa vào `UniqueId` (đã có) và `DeliverySessionId` (unique ở server).

## 8. Kịch bản test cho app (trên `fmsapi.skypec.com.vn` sau khi deploy `f55300d`, dữ liệu thật)

**Đây là hệ thống production**: dùng xe/tài khoản test do nghiệp vụ chỉ định; phiếu tạo thử phải **xóa ngay**
(`IsDeleted = true`) để trả mẻ về cho nhân viên thật. Các bước 1–4 và 9 chỉ đọc, làm thoải mái.

| # | Thao tác | Kỳ vọng |
|---|---|---|
| 1 | Kho HAN (10) → họng HX1_Noi_Bai (1) → hôm qua–hôm nay | Có mẻ, đa số có số CN + bể TK-x + nhân viên |
| 2 | Chọn mẻ 30698 cho xe 91 (HAN3-20-7004) | Cảnh báo SESSION_OTHER_TRUCK (SHK xuất cho HAN3-20-7010) |
| 3 | Chọn mẻ 30623 cho xe 91 | Không cảnh báo xe |
| 4 | Kho SGN (23) → họng HX1 (18) | Mẻ **không có** số CN/bể/người xuất → chọn bể K3-Tx, chọn nhân viên (5 người), gõ số CN |
| 5 | Lưu phiếu từ mẻ | 200. Mẻ biến mất khỏi danh sách (3). `ShkGallon`/`ShkStartTime` có giá trị |
| 6 | Máy thứ hai lưu cùng mẻ đó | 409 + Message có Id phiếu kia |
| 7 | Sửa phiếu ở bước 5, chọn bể của kho khác | 400 "Bể … không thuộc kho của mẻ xuất" |
| 8 | Sửa phiếu, gửi `DeliverySessionId: null` | 200. Mẻ quay lại danh sách |
| 9 | Xe `Unit = L` (vd 196 VCL-32001) → prefill | `Meter.MeterUnit = "L"`, `AccumulateRefuelAmount` là GL |
| 10 | Tắt mạng / sai URL | Nhập tay được, lưu offline, gửi lại cùng `UniqueId` không tạo trùng |

## 9. Việc còn mở phía server (app nên biết)

- **Mẻ ghi sai đơn vị**: ngày 29/09, 13 mẻ ở SGN K3 ghi DECALIT nhưng đồng hồ đã đếm lít, nên số GL bị dư 10 lần
  (vd mẻ 30650: 59.185 GL, đúng là khoảng 5.919 GL). Server **chưa** tự nhận diện; chỉ bắt được khi mẻ có phiếu SHK
  (`SESSION_NOTE_MISMATCH`). Trước khi có kiểm tra phía server, **app nên cảnh báo khi `Gallon` lớn hơn dung tích
  thực tế của xe** (ví dụ > 12.000 GL) và luôn hiện dòng "sản lượng + đơn vị = GL" để người dùng soát.
- Deploy bản `f55300d` lên `fmsapi.skypec.com.vn`. DB production đã sẵn sàng (linked server, view, cột), chỉ cần thay DLL
  WebAPI, và Web quản trị vì entity `TruckFuel` có cột mới.
- Lọc kho theo sân bay người dùng; lọc nhân viên theo chức danh "Thủ bảo quản". Chờ nghiệp vụ chốt.
- "Nhân viên kho xuất" có ghi vào cột "Nhân viên bảo quản" (`MaintenanceStaff`) trên mẫu in không. Chờ nghiệp vụ
  chốt; hiện là trường riêng `ShkDeliveryPerson*`.
