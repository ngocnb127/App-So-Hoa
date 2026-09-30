# BM2502 – Nhúng API "lấy mẻ xuất Số Hóa Kho" vào app Android

Tài liệu cho team Android: nhúng vào màn hình BM2502 chức năng chọn mẻ xuất từ Số Hóa Kho (SHK) để tự điền phiếu.
Nghiệp vụ và lý do thiết kế: `DANH-GIA-NGHIEP-VU-BM2502-SHK.md`, `PHUONG-AN-BM2502-SHK.md`.
Code mẫu viết theo khung app hiện có (`HttpClient`, `DataHelper`, Gson `UPPER_CAMEL_CASE`, `TruckFuelModel`), đối chiếu
với bản `fms4-master`. Bản app đang phát triển có thể khác tên lớp/hàm, nên sửa lại cho khớp.

## 0. Môi trường

| | |
|---|---|
| **API production** | `https://fmsapi.skypec.com.vn/`, chính là `API_BASE_URL` của app. Không dùng `apitranap.thgdx.vn` |
| Bản server | commit `f55300d` (nhánh `bm7501`). **Đã publish và kiểm tra 30/09/2026**: route mới trả 401 khi thiếu token; `api/trucks/fuels` trả đủ trường mới |
| Xác thực | `Authorization: bearer <token>` như các API hiện có (`createConnection` đã gắn sẵn) |
| JSON | PascalCase (`DeliverySessionId`). Gson `UPPER_CAMEL_CASE`: đặt trường Java camelCase (`deliverySessionId`) là khớp |
| Ngày giờ | `yyyy-MM-ddTHH:mm:ss`, đôi khi kèm phần lẻ giây (`…:59.29`). `setDateFormat("yyyy-MM-dd'T'HH:mm:ss")` của app đọc được (bỏ qua phần lẻ) |
| Test API không cần app | `Test_BM2502_API.ps1` trong repo server |
| **Phiếu hóa nghiệm theo bể** (mục 6.3) | Có trong bản mới nhất nhánh `bm7501` (sau `f55300d`), **cần publish lại DLL** (không đổi DB). Kiểm tra: `GET api/shk/tanks/99/reports` không token trả **401** là đã có, **404** là chưa |

**Đây là hệ thống production.** Phiếu tạo thử phải dùng xe test do nghiệp vụ chỉ định và **xóa ngay** để trả mẻ lại.

## 1. Chức năng cần làm trên app

Trên màn hình tạo/sửa BM2502, thêm nút **"Lấy từ kho"**:

1. Chọn **kho** → **họng** → **mẻ xuất** (danh sách mẻ số hóa xe chưa lấy).
2. Gọi **prefill** và điền phiếu: số GL, số chứng nhận, bể, nhân viên kho xuất (họ tên + mã NV), giờ bắt đầu/kết thúc,
   số đã xuất cho tàu bay.
3. Người dùng **chọn lại bể** (danh sách bể của kho), **chọn lại nhân viên** (tìm theo tên/mã), soát cảnh báo, rồi lưu.

Không bấm "Lấy từ kho" thì màn hình **nhập tay như cũ**: không gửi `DeliverySessionId`, server xử lý như hiện nay.

Số liệu thật tháng 09/2026: chỉ **HAN (84%)** và **DAD (83%)** có phiếu xuất SHK. Ở SGN và các kho địa phương, mẻ **chỉ có
số GL, đồng hồ, giờ**, nên số chứng nhận, bể, người xuất để trống cho người dùng chọn/gõ. Màn hình phải dùng tốt khi các
trường gợi ý trống.

## 2. Luồng gọi API

```
Nút "Lấy từ kho"
  ├─ (1) GET  api/shk/warehouses                               → kho + họng + bể (cache cả phiên)
  ├─ (2) chọn kho, họng (có sẵn trong (1))
  ├─ (3) GET  api/shk/delivery-sessions?warehouseId&dischargePortId&from&to[&truckFuelId]
  ├─ (4) chọn mẻ → GET api/bm2502/prefill?truckId&deliverySessionId[&truckFuelId]
  │        → chép Form vào phiếu, hiện Warnings
  ├─ (5) chọn bể: Tanks của prefill (4) → QCNo = số phiếu hóa nghiệm của bể tại giờ xuất mẻ
  ├─ (6) chọn nhân viên: GET api/shk/warehouses/{warehouseId}/staff?q=
  └─ (7) Lưu: DataHelper.postTruckFuel → đồng bộ → POST api/trucks/fuel (trường mới)
```

Khi **sửa** phiếu đã gắn mẻ, truyền `truckFuelId = Id phiếu` ở (3) và (4) để mẻ của chính phiếu vẫn hiện và không bị báo trùng.

## 3. Sửa `HttpClient`: đọc body lỗi, đặt timeout

`sendGET`/`sendPOST` hiện **bỏ body khi mã khác 200**, nên app không hiện được `Message` của lỗi 400/409. Thêm một hàm
chung, dùng cho các API mới và cho `postTruckFuel`:

```java
// HttpClient.java
/** Gửi request, LUÔN đọc body (kể cả 4xx/5xx). readTimeoutMs: API đọc SHK qua linked server, lần đầu có thể 10–15 s. */
public HttpResponse send(String url, String method, String jsonBody, int readTimeoutMs) {
    HttpURLConnection con = createConnection(url, method, "application/json; charset=utf-8");
    if (con == null) return new HttpResponse(HttpURLConnection.HTTP_BAD_GATEWAY, null);
    try {
        con.setConnectTimeout(10000);
        con.setReadTimeout(readTimeoutMs);
        if (jsonBody != null) {
            con.setDoOutput(true);
            try (OutputStream os = con.getOutputStream()) { os.write(jsonBody.getBytes("UTF-8")); }
        }
        int code = con.getResponseCode();
        InputStream is = code < 400 ? con.getInputStream() : con.getErrorStream();
        String body = null;
        if (is != null) {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
                String line; while ((line = in.readLine()) != null) sb.append(line);
            }
            body = sb.toString();
        }
        return new HttpResponse(code, body);
    } catch (SocketTimeoutException ex) {
        return new HttpResponse(HttpURLConnection.HTTP_GATEWAY_TIMEOUT, null);
    } catch (IOException ex) {
        return new HttpResponse(HttpURLConnection.HTTP_BAD_GATEWAY, null);
    } finally {
        con.disconnect();
    }
}

private static final int SHK_TIMEOUT = 60000;   // api/shk/*, api/bm2502/prefill
```

Lỗi server luôn có dạng `{ "Success": false, "Message": "…" }` (409 có thêm `TruckFuelId`):

```java
public class ApiError { private boolean success; private String message; private Integer truckFuelId; /* getters */ }

/** Message từ body lỗi, hoặc câu mặc định. */
private String errorMessage(HttpResponse r, String fallback) {
    try { ApiError e = gson.fromJson(r.getData(), ApiError.class); if (e != null && e.getMessage() != null) return e.getMessage(); }
    catch (Exception ignored) { }
    return fallback;
}
```

## 4. Model (Gson)

Đặt trong `model/`. Tên trường Java camelCase ↔ JSON PascalCase.

```java
public class ShkWarehouse {
    private int warehouseId; private String warehouseCode; private String warehouseName;
    private List<ShkDischargePort> dischargePorts; private List<ShkTank> tanks;
}
public class ShkDischargePort { private int dischargePortId; private String dischargePortName; private boolean isActive; private String unit; }
public class ShkTank {
    private int tankId; private int warehouseId; private String tankName; private String tankCode; private int tankNumber; private boolean isActive;
    private Integer latestReportId;   // phiếu hóa nghiệm mới nhất của bể (null = bể chưa gán mã nhiên liệu / chưa có phiếu)
    private String  latestReportNo;   // số chứng nhận -> QCNo khi chọn bể
    private Date    latestReportDate;
}
public class ShkReport { private int reportId; private String certificateNo; private Date certificateDate; private Date createdTime; private boolean isLatest; }
public class ShkStaff { private int warehouseId; private int customerId; private String fullName; private String employeeCode; }

public class ShkDeliverySession {
    private int deliverySessionId;
    private Integer warehouseId; private String warehouseCode; private String warehouseName;
    private Integer dischargePortId; private String dischargePortName;
    private Date time; private Date startTime; private Date endTime;
    private String unit; private String unitKind;          // unitKind: GAL | L | DAL | KG
    private Double grossQuality; private Double clockStart; private Double clockEnd; private Double temperature;
    private Double gallon;                                  // số GL cần nhập (null = không quy đổi được)
    private boolean hasDeliveryNote; private Integer goodsDeliveryNoteId; private Double noteActualGallons;
    private String certificateNo;
    private Integer tankId; private String tankName;
    private Integer deliveryPersonId; private String deliveryPersonName; private String deliveryPersonCode;
    private String noteTruckCode;                           // xe nhận ghi trên phiếu xuất SHK
    private Integer usedByTruckFuelId; private String usedByTruckCode;
}

public class Bm2502Prefill {
    private int truckId; private String truckCode; private Date time;
    private Bm2502Form form; private Bm2502Meter meter; private ShkDeliverySession session;
    private Double refillDiff; private List<Bm2502Warning> warnings;
    private List<ShkTank> tanks;      // bể của kho + phiếu hóa nghiệm TẠI GIỜ XUẤT MẺ (dùng khi đổi bể)
}
public class Bm2502Form {
    private Integer deliverySessionId; private Double amount;
    @SerializedName(value = "QCNo", alternate = {"QcNo"}) private String qcNo;
    private String tankNo;
    private Double accumulateRefuelAmount; private Double shkClockEnd; private Double truckMeterEnd;
    private Integer shkWarehouseId; private Integer shkDischargePortId; private Integer shkTankId;
    private Integer shkDeliveryPersonId; private String shkDeliveryPersonName; private String shkDeliveryPersonCode;
    private Date startTime; private Date endTime;
}
public class Bm2502Meter { private String meterUnit; private Double baseline; private Double currentMeter; private Double dispensedByMeter; private String suggestedSource; }
public class Bm2502Warning { private String code; private String message; }
```

> **`QCNo`**: với Gson `UPPER_CAMEL_CASE`, trường `qcNo` được gửi thành `"QcNo"`. Server đọc tên trường không phân
> biệt hoa thường nên gửi lên vẫn được, nhưng **khi đọc response**, JSON `"QCNo"` không khớp `qcNo` (Gson phân biệt
> hoa thường). Vì vậy cần `@SerializedName(value = "QCNo", alternate = {"QcNo"})` ở cả `Bm2502Form` và `TruckFuelModel`.

### Thêm vào `TruckFuelModel`

```java
private Integer deliverySessionId;      // null = không gắn mẻ (nhập tay)
private Integer shkTankId;
private Integer shkDeliveryPersonId;
private String  shkDeliveryPersonName;
private String  shkDeliveryPersonCode;
private Double  truckMeterEnd;
private Double  shkClockEnd;
// server trả về (chỉ đọc, gửi lên bị bỏ qua): hiển thị ở màn hình chi tiết nếu cần
private Integer shkWarehouseId, shkDischargePortId;
private Double  shkGallon, shkGrossQuality;
private String  shkUnit;
private Date    shkStartTime, shkEndTime;

// SỬA LỖI CŨ: Java "accumulatedRefuelAmount" → JSON "AccumulatedRefuelAmount", server không nhận
@SerializedName(value = "AccumulateRefuelAmount", alternate = {"AccumulatedRefuelAmount"})
private double accumulatedRefuelAmount;

@SerializedName(value = "QCNo", alternate = {"QcNo"})
private String qcNo;
```

Entity Room `TruckFuel` lưu model dạng JSON (`setJsonData`) nên không cần đổi schema. Nếu có cột riêng thì cần thêm
cột `deliverySessionId` và migration Room.

## 5. Hàm gọi API (thêm vào `HttpClient`)

```java
public List<ShkWarehouse> getShkWarehouses() throws ApiException {
    HttpResponse r = send(API_BASE_URL + "api/shk/warehouses?activeOnly=true", "GET", null, SHK_TIMEOUT);
    if (r.getResponseCode() == 200) return Arrays.asList(gson.fromJson(r.getData(), ShkWarehouse[].class));
    throw new ApiException(r.getResponseCode(), errorMessage(r, "Không tải được danh sách kho"));
}

public List<ShkStaff> getShkStaff(int warehouseId, String q) throws ApiException {
    String url = API_BASE_URL + "api/shk/warehouses/" + warehouseId + "/staff"
            + (q != null && !q.isEmpty() ? "?q=" + Uri.encode(q) : "");
    HttpResponse r = send(url, "GET", null, SHK_TIMEOUT);
    if (r.getResponseCode() == 200) return Arrays.asList(gson.fromJson(r.getData(), ShkStaff[].class));
    throw new ApiException(r.getResponseCode(), errorMessage(r, "Không tải được danh sách nhân viên"));
}

/** from/to: yyyy-MM-dd. Nên mặc định hôm qua → hôm nay (mẻ ca đêm). truckFuelId: Id phiếu đang sửa, 0 nếu tạo mới. */
public List<ShkDeliverySession> getShkDeliverySessions(int warehouseId, int portId, String from, String to, int truckFuelId) throws ApiException {
    String url = API_BASE_URL + "api/shk/delivery-sessions?warehouseId=" + warehouseId + "&dischargePortId=" + portId
            + "&from=" + from + "&to=" + to + "&truckFuelId=" + truckFuelId;
    HttpResponse r = send(url, "GET", null, SHK_TIMEOUT);
    if (r.getResponseCode() == 200) return Arrays.asList(gson.fromJson(r.getData(), ShkDeliverySession[].class));
    throw new ApiException(r.getResponseCode(), errorMessage(r, "Không tải được danh sách mẻ"));
}

/** deliverySessionId = 0: chỉ lấy phần đồng hồ xe (số đã xuất cho tàu bay) khi nhập tay. */
/** 5 phiếu hóa nghiệm gần nhất của bể (phiếu đầu isLatest = phiếu SHK tự chọn). at = giờ xuất mẻ (EndTime), null = hiện tại. */
public List<ShkReport> getShkTankReports(int tankId, Date at) throws ApiException {
    String url = API_BASE_URL + "api/shk/tanks/" + tankId + "/reports"
            + (at != null ? "?at=" + new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(at) : "");
    HttpResponse r = send(url, "GET", null, SHK_TIMEOUT);
    if (r.getResponseCode() == 200) return Arrays.asList(gson.fromJson(r.getData(), ShkReport[].class));
    throw new ApiException(r.getResponseCode(), errorMessage(r, "Không tải được phiếu hóa nghiệm"));
}

public Bm2502Prefill getBm2502Prefill(int truckId, int deliverySessionId, int truckFuelId) throws ApiException {
    String url = API_BASE_URL + "api/bm2502/prefill?truckId=" + truckId + "&deliverySessionId=" + deliverySessionId
            + "&truckFuelId=" + truckFuelId;
    HttpResponse r = send(url, "GET", null, SHK_TIMEOUT);
    if (r.getResponseCode() == 200) return gson.fromJson(r.getData(), Bm2502Prefill.class);
    throw new ApiException(r.getResponseCode(), errorMessage(r, "Không lấy được dữ liệu điền sẵn"));
}

public class ApiException extends Exception {
    public final int status;
    public ApiException(int status, String message) { super(message); this.status = status; }
}
```

Gọi ngoài UI thread (Thread / AsyncTask / Executor như các màn hình khác), hiện vòng chờ. Riêng **HTTP 503** là "không
kết nối được Số Hóa Kho": báo người dùng và cho nhập tay.

## 6. Hiển thị và điền phiếu

### 6.1 Danh sách mẻ

Mỗi dòng: `giờ bắt đầu–kết thúc · sản lượng + đơn vị = GL · (CN, bể nếu có)`, ví dụ:
`20:26–20:38 · 4.692 USG = 4.692 GL · CN 832 · TK-3`.

```java
String myTruck = normalize(setting.getTruckNo());
Collections.sort(sessions, (a, b) -> {
    boolean ma = myTruck.equals(normalize(a.getNoteTruckCode())), mb = myTruck.equals(normalize(b.getNoteTruckCode()));
    if (ma != mb) return ma ? -1 : 1;                       // mẻ SHK ghi đúng xe này lên đầu
    return b.getTime().compareTo(a.getTime());              // còn lại: mới nhất trước
});
static String normalize(String s) { return s == null ? "" : s.replaceAll("[^A-Za-z0-9]", "").toUpperCase(); }
```

- Tô đậm mẻ đúng xe. Mẻ có `noteTruckCode` là **xe khác** thì tô xám kèm chữ "SHK ghi xe …".
- `gallon == null` hoặc `gallon` lớn bất thường (> 12.000 GL) thì hiện chữ đỏ "Kiểm tra đơn vị". Xem mục 9.
- Danh sách rỗng: "Không có mẻ chưa lấy", kèm nút "Nhập tay".

### 6.2 Chép `Form` vào phiếu

```java
void applyPrefill(TruckFuelModel m, Bm2502Prefill p) {
    Bm2502Form f = p.getForm();
    m.setDeliverySessionId(f.getDeliverySessionId());
    if (f.getAmount() != null) m.setAmount(f.getAmount());          // GL, xem mục 8.1
    if (f.getQcNo() != null) m.setQcNo(f.getQcNo());
    m.setTankNo(f.getTankNo());
    m.setShkTankId(f.getShkTankId());
    m.setShkDeliveryPersonId(f.getShkDeliveryPersonId());
    m.setShkDeliveryPersonName(f.getShkDeliveryPersonName());
    m.setShkDeliveryPersonCode(f.getShkDeliveryPersonCode());
    if (f.getStartTime() != null) m.setStartTime(f.getStartTime());
    if (f.getEndTime() != null) m.setEndTime(f.getEndTime());
    if (f.getAccumulateRefuelAmount() != null) m.setAccumulatedRefuelAmount(f.getAccumulateRefuelAmount());
    m.setTruckMeterEnd(f.getTruckMeterEnd());
    m.setShkClockEnd(f.getShkClockEnd());
}
```

Trường nào null (kho chưa lập phiếu SHK) thì để trống và **tô viền nhắc** người dùng chọn/nhập.

### 6.3 Chọn bể, chọn nhân viên

- **Bể và số phiếu hóa nghiệm (số chứng nhận)**. Trên SHK, phiếu hóa nghiệm gắn theo bể: bể có mã nhiên liệu (`Ma_NC`);
  khi lập phiếu xuất, SHK **tự chọn phiếu hóa nghiệm mới nhất** của bể. App làm giống vậy:
  - Danh sách bể lấy từ **`prefill.tanks`** (mẻ đã chọn). Mỗi bể có `latestReportNo` = phiếu mới nhất **tại giờ xuất
    mẻ**; phiếu tạo sau giờ xuất không được áp. Hiển thị `TK-3 · PHN 832 (29/09)`.
    Nhập tay (không có mẻ) thì dùng `ShkWarehouse.tanks`: phiếu mới nhất hiện tại.
  - Chọn bể thì gán `shkTankId`, `tankNo = tankName`, và **`qcNo = latestReportNo`** (ghi đè số cũ, vì số chứng nhận
    đi theo bể). Bể không có phiếu (`latestReportNo = null`, ví dụ bể chưa gán mã nhiên liệu) thì xóa `qcNo` và
    nhắc người dùng nhập tay.
  - Nút "Chọn phiếu khác" gọi `getShkTankReports(tankId, session.endTime)`: 5 phiếu gần nhất, người dùng chọn lại
    như trên SHK.
  - Mẻ đã có phiếu xuất SHK thì `Form.qcNo` là số kho đã dùng. Chỉ khi người dùng **đổi sang bể khác** mới thay `qcNo`.
  - Server: gửi `ShkTankId` mà `QCNo` trống thì server tự điền phiếu mới nhất của bể tại giờ xuất (`EndTime`, hoặc
    `StartTime`, hoặc `Time` của phiếu). App gửi `QCNo` thì server giữ nguyên.
  - Đối chiếu dữ liệu thật: phiếu mới nhất **tại giờ xuất** trùng số kho đã dùng ở 91% phiếu xuất SHK. Lấy phiếu
    mới nhất **hiện tại** thì chỉ trùng 3%, vì vậy **không** dùng `ShkWarehouse.tanks` khi đã chọn mẻ.
- **Nhân viên kho xuất**: dialog có ô tìm kiếm gọi `getShkStaff(warehouseId, q)`, tối thiểu 2 ký tự hoặc lấy cả danh
  sách một lần rồi lọc tại chỗ; kho HAN có khoảng 120 người. Hiển thị `fullName (employeeCode)`. Chọn xong thì gán
  `shkDeliveryPersonId/Name/Code`.
- Nếu người được gợi ý trong `Form` **không có trong danh sách** (~2% trường hợp): vẫn hiện người đó ở đầu danh sách,
  lấy tên/mã từ `Form`.

### 6.4 Cảnh báo

Hiện **mọi `warnings[].message`** (không tự dịch `code`) trong một dialog trước khi lưu:

| Code | Mức | App |
|---|---|---|
| SESSION_USED | **chặn** | Mẻ đã có phiếu khác, bắt chọn mẻ khác (server cũng trả 409 khi lưu) |
| SESSION_OTHER_TRUCK, SESSION_NOTE_MISMATCH, SESSION_EXCEEDS_CAPACITY | **đỏ, phải tích "Tôi đã kiểm tra"** | Nguy cơ nhầm mẻ / sai đơn vị |
| SESSION_NO_NOTE, SESSION_NO_GALLON | vàng | Nhắc chọn bể, nhân viên, nhập số CN / số GL |
| SESSION_BAD_TIME, SESSION_AFTER_FUEL_TIME | vàng | Nhắc soát giờ |
| NO_PREVIOUS_FUEL, BASELINE_STALE, METER_DECREASED, METER_GAP, EXCEEDS_CAPACITY, REFUEL_IN_PROGRESS, METER_UNIT, BAD_METER_ITEM | thông tin | Hiện nhỏ cạnh ô "Số đã xuất cho tàu bay" |
| SESSION_NOT_FOUND, SHK_UNAVAILABLE | vàng | Chuyển sang nhập tay |

## 7. Lưu phiếu và đồng bộ

### 7.1 Body gửi `POST api/trucks/fuel`

Gửi như hiện nay, cộng thêm các trường ở mục 4. Ví dụ tạo mới từ mẻ:

```json
{ "UniqueId": "7c1e…", "TruckId": 91, "Time": "2026-09-30T10:15:00",
  "DeliverySessionId": 30698, "Amount": 4692.0, "QCNo": "832",
  "ShkTankId": 99, "ShkDeliveryPersonId": 1431, "ShkDeliveryPersonName": "Chu Văn Bài", "ShkDeliveryPersonCode": "200105010",
  "StartTime": "2026-09-29T20:26:23", "EndTime": "2026-09-29T20:38:46",
  "AccumulateRefuelAmount": 0.0, "TruckMeterEnd": 81307232.0, "ShkClockEnd": 53385915.0,
  "TankNo": "TK-3", "OperatorId": 12, "MaintenanceStaff": "…", "Unit": "Gallon" }
```

Server xử lý:
- **Kiểm tra**: mẻ chưa có phiếu khác, bể thuộc kho của mẻ, nhân viên được gán kho.
- **Tự đặt**: `TankNo` = tên bể, tên và mã nhân viên theo SHK, kho/họng theo mẻ.
- **Ghi bản chụp mẻ**: `ShkGallon`, `ShkGrossQuality`, `ShkUnit`, `ShkStartTime`, `ShkEndTime`.
- **Điền khi thiếu**: nếu app không gửi `StartTime`/`EndTime`/`TruckMeterEnd`/`ShkClockEnd` thì server tự điền.

### 7.2 Sửa `postTruckFuel` và vòng đồng bộ – **bắt buộc**

Hiện `postTruckFuel` trả `null` với mọi lỗi, và vòng đồng bộ (`DataHelper`, thread "synchronize truck fuels") để
`LocalModified = true` thì **gửi lại mãi**. Với lỗi 409/400 (dữ liệu sai, gửi lại không bao giờ thành công), việc này
làm treo đồng bộ phiếu đó. Sửa:

```java
// HttpClient
public static class FuelResult { public int status; public TruckFuelModel data; public String message; }

public FuelResult postTruckFuel(TruckFuelModel model) {
    FuelResult res = new FuelResult();
    HttpResponse r = send(API_BASE_URL + "api/trucks/fuel", "POST", gson.toJson(model), 30000);
    res.status = r.getResponseCode();
    if (res.status == 200) res.data = gson.fromJson(r.getData(), TruckFuelModel.class);
    else res.message = errorMessage(r, "Lỗi lưu phiếu (HTTP " + res.status + ")");
    return res;
}

// DataHelper – vòng đồng bộ truck fuel
for (TruckFuel item : modified) {
    HttpClient.FuelResult r = httpClient.postTruckFuel(item.toTruckFuelModel());
    if (r.status == 200) {
        item.setLocalModified(false);
        item.setId(r.data.getId());
        item.setJsonData(r.data.toJson());
        item.setSyncError(null);
        repo.insertTruckFuel(item);
    } else if (r.status == 400 || r.status == 409) {
        // dữ liệu bị từ chối: KHÔNG gửi lại tự động, giữ phiếu trên máy + báo người dùng sửa
        item.setLocalModified(false);
        item.setSyncError(r.message);            // thêm trường/ cột để hiện trên danh sách BM2502
        repo.insertTruckFuel(item);
        notifySyncError("BM2502", r.message);    // broadcast / notification như các lỗi đồng bộ khác
    }
    // 401: đăng nhập lại; 5xx / timeout / mất mạng: giữ LocalModified để lần đồng bộ sau gửi lại (cùng UniqueId, không tạo trùng)
}
```

Phiếu có `syncError` thì hiện biểu tượng lỗi trên danh sách. Người dùng mở ra, chọn mẻ khác hoặc sửa bể/nhân viên,
rồi lưu lại (`LocalModified = true`).

### 7.3 Mã trả về

| HTTP | Khi nào | App |
|---|---|---|
| 200 | Lưu thành công, body là phiếu đầy đủ | Lưu body làm bản trên máy |
| 409 `{Message, TruckFuelId}` | Mẻ đã có phiếu BM2502 khác (kể cả 2 máy lưu cùng lúc) | Không gửi lại; báo chọn mẻ khác |
| 400 `{Message}` | Mẻ không tồn tại / không có sản lượng; bể không thuộc kho; nhân viên không được gán kho | Không gửi lại; báo sửa |
| 401 | Token hết hạn | Như hiện tại |
| 500 / 503 / timeout / mất mạng | Hạ tầng | Gửi lại ở lần đồng bộ sau **với cùng `UniqueId`** |

### 7.4 Sửa, bỏ mẻ, xóa

- **Không gửi** một trường thì server **giữ nguyên** giá trị cũ, tương thích với bản app cũ còn chạy song song.
- **Bỏ liên kết mẻ**: gửi `"DeliverySessionId": 0` (hoặc `null` nếu Gson bật `serializeNulls()`). Mẻ được trả về
  danh sách, bản chụp bị xóa.
- **Đổi mẻ**: gọi lại prefill với mẻ mới và `truckFuelId`, rồi áp dụng lại `Form`.
- **Xóa phiếu** (`IsDeleted = true`): mẻ được giải phóng. Khôi phục phiếu khi mẻ đã thuộc phiếu khác sẽ nhận 409.

## 8. Lỗi trong code app hiện tại cần sửa cùng lúc

1. **Đơn vị `amount`**: `TruckFuelModel.amount` ghi chú `//litter`, và `B2502NewItemFragement.save()` gọi
   `setInventory(amount / GALLON_TO_LITTER)`. Trong khi đó `Form.Amount` là **GL**, và server `TruckFuels.Unit` là
   "Gallon" ở 100% phiếu. Cần xác nhận `amount` trên form là GL và **bỏ phép chia** khi cập nhật tồn xe, nếu không tồn
   xe sẽ nhỏ đi 3,785 lần.
2. **`accumulatedRefuelAmount`** không lên server vì lệch tên trường; **`qcNo`** không đọc được từ response vì Gson
   phân biệt hoa thường. Cách sửa ở mục 4.
3. **`postTruckFuel` và vòng đồng bộ** gửi lại vô hạn khi bị từ chối (mục 7.2).
4. **Timeout**: `createConnection` chỉ đặt connect timeout 1 s và không đặt read timeout. API mới dùng `send(…, SHK_TIMEOUT)`.

## 9. Lưu ý dữ liệu SHK

- **Mẻ ghi sai đơn vị**: ngày 29/09 ở SGN K3 có 13 mẻ ghi DECALIT nhưng đồng hồ đã đếm lít, nên `gallon` bị **dư 10
  lần** (vd mẻ 30650: 59.185 GL, đúng khoảng 5.919 GL). Server mới bắt được khi mẻ có phiếu SHK
  (`SESSION_NOTE_MISMATCH`). App **luôn hiện "sản lượng + đơn vị = GL"**, và cảnh báo đỏ khi `gallon` > 12.000 GL
  hoặc lớn hơn dung tích thực tế của xe.
- Giờ bắt đầu của một số mẻ bị sai (mẻ kéo dài hàng chục giờ): cho người dùng sửa giờ.
- Mã kho SHK = mã sân bay FMS (`SGN1` → SGN). **Chọn sẵn kho** theo sân bay của xe để giảm thao tác.

## 10. Kịch bản kiểm thử trên app

Chỉ dùng tài khoản và xe test do nghiệp vụ chỉ định. Bước 1–4 và 9 chỉ đọc.

| # | Thao tác | Kỳ vọng |
|---|---|---|
| 1 | Kho HAN (10) → họng HX1_Noi_Bai (1) → hôm qua–hôm nay | Có mẻ; đa số có số CN, bể TK-x, nhân viên |
| 2 | Chọn mẻ đã được SHK xuất cho xe khác | Cảnh báo đỏ SESSION_OTHER_TRUCK, phải tích xác nhận |
| 3 | Chọn mẻ SHK ghi đúng xe đang lập phiếu | Mẻ nằm đầu danh sách; không cảnh báo xe |
| 4 | Kho SGN (23) → họng HX1 (18) | Mẻ **không có** số CN/bể/người xuất; chọn bể K3-Tx, chọn nhân viên, gõ số CN |
| 5 | Lưu phiếu từ mẻ (xe test) | 200; mẻ biến mất khỏi danh sách; phiếu trả về có `ShkGallon`, `ShkStartTime`, `TankNo` = tên bể |
| 6 | Máy thứ hai lưu cùng mẻ | 409, phiếu máy 2 hiện lỗi và **không gửi lại liên tục** |
| 7 | Sửa phiếu, chọn bể của kho khác | 400 "Bể … không thuộc kho của mẻ xuất" |
| 8 | Sửa phiếu, bỏ mẻ (`DeliverySessionId = 0`) | 200; mẻ quay lại danh sách |
| 9 | Xe `Unit = L` (vd 196) → prefill không chọn mẻ | `meter.meterUnit = "L"`, số đã xuất là GL |
| 10 | Tắt mạng khi lưu | Phiếu giữ trên máy; có mạng thì gửi lại cùng `UniqueId`, không tạo trùng |
| 11 | App bản cũ sửa phiếu đã gắn mẻ | Không mất liên kết mẻ (server giữ trường app cũ không gửi) |
| 12 | Xóa phiếu test | Mẻ quay lại danh sách |
| 13 | Chọn mẻ HAN hôm qua, đổi bể TK-3 → TK-4 | `qcNo` đổi theo phiếu hóa nghiệm của TK-4 tại giờ xuất mẻ |
| 14 | Kho SGN K3, chọn bể K3-T4 | `qcNo` = số phiếu dạng `…/26/TSN` |
| 15 | "Chọn phiếu khác" cho TK-3 | 5 phiếu, phiếu đầu có `isLatest = true` |

## 11. Việc còn mở phía server (không chặn app)

- Tự nhận diện mẻ ghi sai đơn vị theo thang đồng hồ (mục 9). Khi có sẽ là cảnh báo mới, app hiển thị theo `message`.
- Lọc kho theo sân bay người dùng; lọc nhân viên theo chức danh "Thủ bảo quản".
- "Nhân viên kho xuất" có ghi vào cột "Nhân viên bảo quản" (`MaintenanceStaff`) trên mẫu in không. Chờ nghiệp vụ chốt.
- `api/trucks/fuels` hiện đọc được khi không có token. Server sẽ thêm `[Authorize]`; app **luôn gửi token** như đang làm.
