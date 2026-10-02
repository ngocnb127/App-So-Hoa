package com.megatech.fms;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.megatech.fms.helpers.DataHelper;
import com.megatech.fms.helpers.DateUtils;
import com.megatech.fms.helpers.Logger;
import com.megatech.fms.helpers.ShkCache;
import com.megatech.fms.helpers.ShkImport;
import com.megatech.fms.model.TruckFuelModel;
import com.megatech.fms.model.AirportsModel;
import com.megatech.fms.model.TruckModel;
import com.megatech.fms.model.UserInfo;
import com.megatech.fms.model.shk.ShkDeliverySession;
import com.megatech.fms.model.shk.ShkPrefill;
import com.megatech.fms.model.shk.ShkReport;
import com.megatech.fms.model.shk.ShkStaff;
import com.megatech.fms.model.shk.ShkWarehouse;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * "Nhập từ Số hoá kho" trên phiếu BM2502: chọn kho → họng → mẻ xuất, lấy {@code prefill} rồi
 * trả về cho phiếu; kèm hai hộp chọn bể và nhân viên kho của mẻ.
 *
 * <p>Đặc tả: {@code BM2502_SHK_MEXUAT_ANDROID.md}. Phần quyết định nằm ở {@link ShkImport}.
 */
public class ShkImportDialog {

    public interface Listener {
        /** Người dùng đã chọn mẻ và đồng ý các cảnh báo (nếu có). */
        void onPrefill(ShkPrefill prefill);
    }

    private static final ExecutorService IO = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    // Kho/họng/bể ít thay đổi: giữ cho cả phiên làm việc (mục 3.1 của đặc tả).
    private static volatile List<ShkWarehouse> cachedWarehouses;
    private static final Map<Integer, List<ShkStaff>> cachedStaff = new HashMap<>();
    private static Integer lastWarehouseId;
    private static Integer lastPortId;

    private final Context context;
    private final TruckFuelModel model;
    private final Listener listener;

    private AlertDialog dialog;
    private Spinner warehouseSpinner;
    private Spinner portSpinner;
    private TextView fromView;
    private TextView toView;
    private ProgressBar progress;
    private TextView status;
    private ListView sessionList;

    private Date from;
    private Date to;
    private ShkWarehouse warehouse;
    private ShkWarehouse.DischargePort port;
    /** Mã sân bay của tài khoản đang đăng nhập; {@code null} = không xác định, khoá mọi kho. */
    private String airport;
    /** Chỉ nhận kết quả của lần tải mới nhất, bỏ kết quả về muộn của lần chọn trước. */
    private int requestSeq;

    public ShkImportDialog(Context context, TruckFuelModel model, Listener listener) {
        this.context = context;
        this.model = model;
        this.listener = listener;
    }

    /** Mất mạng thì ẩn nút, người dùng nhập tay như cũ (mục 7 của đặc tả). */
    public static boolean isOnline(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null)
                return true;
            Network network = cm.getActiveNetwork();
            if (network == null)
                return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception ex) {
            return true;
        }
    }

    /** Id phiếu đang sửa, để mẻ của chính phiếu vẫn hiện và không bị báo trùng. */
    private int truckFuelId() {
        return model.getId() != null ? model.getId() : 0;
    }

    private static TruckModel setting() {
        return FMSApplication.getApplication().getSetting();
    }

    // ------------------------------------------------------------------ hộp chọn mẻ

    public void show() {
        View view = LayoutInflater.from(context).inflate(R.layout.shk_import_dialog, null);
        warehouseSpinner = view.findViewById(R.id.shk_import_warehouse);
        portSpinner = view.findViewById(R.id.shk_import_port);
        fromView = view.findViewById(R.id.shk_import_from);
        toView = view.findViewById(R.id.shk_import_to);
        progress = view.findViewById(R.id.shk_import_progress);
        status = view.findViewById(R.id.shk_import_status);
        sessionList = view.findViewById(R.id.shk_import_sessions);

        to = new Date();
        from = ShkImport.defaultFrom(to);
        showDates();
        fromView.setOnClickListener(v -> pickDate(true));
        toView.setOnClickListener(v -> pickDate(false));
        view.findViewById(R.id.shk_import_reload).setOnClickListener(v -> {
            if (cachedWarehouses == null)
                loadWarehouses();
            else
                loadSessions();
        });

        dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.shk_import_title)
                .setView(view)
                .setNegativeButton(R.string.back, null)
                .create();
        dialog.show();
        if (dialog.getWindow() != null)
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        // Mã sân bay của tài khoản tra trong Room: làm ngoài luồng giao diện rồi mới lọc kho.
        busy(true, context.getString(R.string.shk_loading));
        IO.execute(() -> {
            String code = loginAirportCode();
            MAIN.post(() -> {
                if (!alive()) return;
                airport = code;
                if (cachedWarehouses != null)
                    bindWarehouses(cachedWarehouses);
                else
                    loadWarehouses();
            });
        });
    }

    /**
     * Mã sân bay của tài khoản đang đăng nhập, xem {@link ShkImport#loginAirportCode}. Đọc bảng
     * sân bay trong Room nên chỉ gọi ngoài luồng giao diện; offline vẫn tra được.
     */
    private static String loginAirportCode() {
        List<AirportsModel> airports = null;
        try {
            airports = DataHelper.getAirports();
        } catch (Exception ex) {
            Logger.appendLog("SHK", "Airports lookup failed: " + ex.getMessage());
        }
        UserInfo user = FMSApplication.getApplication().getUser();
        TruckModel truck = setting();
        return ShkImport.loginAirportCode(airports,
                user != null ? user.getAirportId() : 0,
                user != null ? user.getAirport() : null,
                truck != null ? truck.getAirportCode() : null);
    }

    private boolean alive() {
        return dialog != null && dialog.isShowing();
    }

    private void busy(boolean on, String text) {
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
        status.setText(text);
        status.setTextColor(Color.DKGRAY);
    }

    private void fail(String text) {
        progress.setVisibility(View.GONE);
        status.setText(text);
        status.setTextColor(Color.parseColor("#b00020"));
    }

    private void showDates() {
        fromView.setText(DateUtils.formatDate(from, "dd/MM/yyyy"));
        toView.setText(DateUtils.formatDate(to, "dd/MM/yyyy"));
    }

    private void pickDate(boolean isFrom) {
        Calendar c = Calendar.getInstance();
        c.setTime(isFrom ? from : to);
        new DatePickerDialog(context, (picker, y, m, d) -> {
            Calendar picked = Calendar.getInstance();
            picked.set(y, m, d);
            if (isFrom) from = picked.getTime();
            else to = picked.getTime();
            if (from.after(to)) {
                if (isFrom) to = from;
                else from = to;
            }
            showDates();
            loadSessions();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void loadWarehouses() {
        busy(true, context.getString(R.string.shk_loading));
        IO.execute(() -> {
            ShkImport.Result<List<ShkWarehouse>> r = DataHelper.getShkWarehouses();
            MAIN.post(() -> {
                if (!alive()) return;
                if (!r.ok()) {
                    fail(r.error);
                    return;
                }
                cachedWarehouses = r.data;
                bindWarehouses(r.data);
            });
        });
    }

    private void bindWarehouses(List<ShkWarehouse> all) {
        // Chỉ kho của sân bay đang đăng nhập; Tân Sơn Nhất có hai kho K1, K3.
        List<ShkWarehouse> warehouses = ShkImport.warehousesForAirport(all, airport);
        ArrayAdapter<ShkWarehouse> adapter = new ArrayAdapter<>(context,
                android.R.layout.simple_spinner_item, warehouses);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        warehouseSpinner.setAdapter(adapter);

        // Ưu tiên kho của phiếu đang sửa, rồi kho vừa chọn lần trước, rồi kho theo sân bay của xe.
        Integer preferred = model.getShkWarehouseId() != null ? model.getShkWarehouseId() : lastWarehouseId;
        int index = -1;
        for (int i = 0; preferred != null && i < warehouses.size(); i++)
            if (warehouses.get(i).getWarehouseId() == preferred) index = i;
        if (index < 0)
            index = ShkImport.defaultWarehouseIndex(warehouses, airport);
        if (!warehouses.isEmpty())
            warehouseSpinner.setSelection(index);

        warehouseSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                warehouse = (ShkWarehouse) parent.getItemAtPosition(position);
                lastWarehouseId = warehouse.getWarehouseId();
                ShkCache.putLastWarehouseId(lastWarehouseId);
                bindPorts();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        if (warehouses.isEmpty())
            fail(airport == null ? context.getString(R.string.shk_no_airport)
                    : context.getString(R.string.shk_no_warehouse, airport));
    }

    private void bindPorts() {
        List<ShkWarehouse.DischargePort> ports = warehouse.getActivePorts();
        ArrayAdapter<ShkWarehouse.DischargePort> adapter = new ArrayAdapter<>(context,
                android.R.layout.simple_spinner_item, ports);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        portSpinner.setAdapter(adapter);
        sessionList.setAdapter(null);
        port = null;
        if (ports.isEmpty()) {
            fail(context.getString(R.string.shk_no_port));
            return;
        }
        Integer preferred = model.getShkDischargePortId() != null ? model.getShkDischargePortId() : lastPortId;
        for (int i = 0; preferred != null && i < ports.size(); i++)
            if (ports.get(i).getDischargePortId() == preferred) portSpinner.setSelection(i);

        portSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                port = (ShkWarehouse.DischargePort) parent.getItemAtPosition(position);
                lastPortId = port.getDischargePortId();
                loadSessions();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void loadSessions() {
        if (warehouse == null || port == null)
            return;
        final int seq = ++requestSeq;
        final int warehouseId = warehouse.getWarehouseId();
        final int portId = port.getDischargePortId();
        final Date f = from, t = to;
        sessionList.setAdapter(null);
        busy(true, context.getString(R.string.shk_loading));
        IO.execute(() -> {
            ShkImport.Result<List<ShkDeliverySession>> r =
                    DataHelper.getShkDeliverySessions(warehouseId, portId, f, t, truckFuelId());
            MAIN.post(() -> {
                if (!alive() || seq != requestSeq) return;
                if (!r.ok()) {
                    fail(r.error);
                    return;
                }
                List<ShkDeliverySession> sorted =
                        ShkImport.sortSessions(r.data, FMSApplication.getApplication().getTruckNo());
                if (sorted.isEmpty()) {
                    busy(false, context.getString(R.string.shk_no_session));
                    return;
                }
                busy(false, context.getString(R.string.shk_pick_session));
                sessionList.setAdapter(new SessionAdapter(context, sorted));
                sessionList.setOnItemClickListener((parent, v, position, id) ->
                        loadPrefill((ShkDeliverySession) parent.getItemAtPosition(position)));
            });
        });
    }

    private void loadPrefill(ShkDeliverySession session) {
        final int seq = ++requestSeq;
        busy(true, context.getString(R.string.shk_loading));
        sessionList.setEnabled(false);
        final int truckId = model.getTruckId() > 0 ? model.getTruckId() : FMSApplication.getApplication().getTruckId();
        IO.execute(() -> {
            ShkImport.Result<ShkPrefill> r =
                    DataHelper.getBm2502Prefill(truckId, session.getDeliverySessionId(), truckFuelId());
            if (r.ok()) {
                // Phiếu trước có thể còn chờ đồng bộ: server chưa biết số đồng hồ của nó.
                try {
                    r.data.setLocalBaseline(DataHelper.previousTruckMeterEnd(truckId, model));
                } catch (Exception ex) {
                    Logger.appendLog("SHK", "Local baseline failed: " + ex.getMessage());
                }
            }
            MAIN.post(() -> {
                if (!alive() || seq != requestSeq) return;
                sessionList.setEnabled(true);
                if (!r.ok() || r.data.getForm() == null) {
                    fail(r.ok() ? context.getString(R.string.shk_no_session) : r.error);
                    return;
                }
                busy(false, context.getString(R.string.shk_pick_session));
                handleWarnings(r.data);
            });
        });
    }

    /** Hiện mọi {@code Message} của server; mức độ lấy theo {@code Code} (mục 4 của đặc tả). */
    private void handleWarnings(ShkPrefill prefill) {
        List<ShkPrefill.Warning> warnings = prefill.getWarnings();
        ShkImport.WarningLevel worst = ShkImport.worstLevel(warnings);
        String text = ShkImport.warningText(warnings);
        if (worst == null) {
            accept(prefill);
            return;
        }
        Logger.appendLog("SHK", "Prefill warnings (" + worst + "): " + text.replace('\n', ' '));
        AlertDialog.Builder b = new AlertDialog.Builder(context).setMessage(text);
        switch (worst) {
            case UNAVAILABLE:
                // Kết nối SHK hỏng: đóng hộp chọn, người dùng nhập tay.
                b.setTitle(R.string.shk_unavailable_title)
                        .setPositiveButton(android.R.string.ok, (d, w) -> dialog.dismiss());
                break;
            case BLOCKING:
                b.setTitle(R.string.shk_session_used_title)
                        .setPositiveButton(R.string.shk_choose_other, (d, w) -> loadSessions());
                break;
            case MUST_CONFIRM:
                b.setTitle(redTitle(context.getString(R.string.shk_warnings_title)))
                        .setPositiveButton(R.string.shk_confirm_checked, (d, w) -> accept(prefill))
                        .setNegativeButton(R.string.shk_choose_other, null);
                break;
            default:
                b.setTitle(R.string.shk_warnings_title)
                        .setPositiveButton(android.R.string.ok, (d, w) -> accept(prefill));
                break;
        }
        b.setCancelable(false).show();
    }

    private void accept(ShkPrefill prefill) {
        dialog.dismiss();
        listener.onPrefill(prefill);
    }

    private static CharSequence redTitle(String text) {
        android.text.SpannableString s = new android.text.SpannableString(text);
        s.setSpan(new android.text.style.ForegroundColorSpan(Color.parseColor("#b00020")),
                0, text.length(), 0);
        return s;
    }

    private static class SessionAdapter extends ArrayAdapter<ShkDeliverySession> {
        private final String truckNo = FMSApplication.getApplication().getTruckNo();
        private final double capacity = setting().getCapacity();

        SessionAdapter(Context context, List<ShkDeliverySession> items) {
            super(context, 0, items);
        }

        @NonNull
        @Override
        public View getView(int position, View convertView, @NonNull ViewGroup parent) {
            if (convertView == null)
                convertView = LayoutInflater.from(getContext()).inflate(R.layout.shk_session_item, parent, false);
            ShkDeliverySession s = getItem(position);
            TextView title = convertView.findViewById(R.id.shk_session_title);
            TextView detail = convertView.findViewById(R.id.shk_session_detail);
            TextView warning = convertView.findViewById(R.id.shk_session_warning);

            // Đặc tả mục 6.1: mẻ đúng xe tô đậm, mẻ SHK đã ghi cho xe khác tô xám.
            boolean own = ShkImport.isForTruck(s, truckNo);
            boolean other = ShkImport.isForOtherTruck(s, truckNo);
            title.setText(ShkImport.describe(s));
            title.setTypeface(null, own ? Typeface.BOLD : Typeface.NORMAL);
            convertView.setAlpha(other ? 0.55f : 1f);
            convertView.setBackgroundColor(own ? Color.parseColor("#e8f5e9") : Color.TRANSPARENT);

            StringBuilder sb = new StringBuilder("Mẻ #").append(s.getDeliverySessionId());
            if (other)
                sb.append(" · SHK ghi xe ").append(s.getNoteTruckCode().trim());
            if (s.getDeliveryPersonName() != null)
                sb.append(" · ").append(s.getDeliveryPersonName());
            detail.setText(sb);
            String unitCheck = ShkImport.unitCheckMessage(s, capacity);
            warning.setText(unitCheck);
            warning.setVisibility(unitCheck != null ? View.VISIBLE : View.GONE);
            return convertView;
        }
    }

    // ------------------------------------------------------------------ chọn bể / nhân viên

    public interface Picked<T> {
        void onPicked(T item);
    }

    /** Bể đã chọn, kèm cho biết danh sách có phải phiếu hoá nghiệm TẠI GIỜ XUẤT MẺ không. */
    public interface TankPicked {
        void onPicked(ShkWarehouse.Tank tank, boolean atBatchTime);
    }

    /**
     * Chọn bể của phiếu đã gắn mẻ. Danh sách lấy theo thứ tự (đặc tả mục 6.3):
     * <ol>
     *   <li>{@code batchTanks} — {@code prefill.Tanks} vừa lấy khi nhập mẻ;</li>
     *   <li>gọi lại {@code prefill} của chính mẻ đó (phiếu mở lại để sửa);</li>
     *   <li>server chưa trả {@code Tanks} hoặc lỗi mạng: danh sách bể của kho — chỉ đổi bể,
     *       không đụng số phiếu hoá nghiệm vì phiếu "hiện tại" hầu như không trùng số kho đã
     *       dùng.</li>
     * </ol>
     */
    public static void chooseTank(Context context, TruckFuelModel model,
                                  List<ShkWarehouse.Tank> batchTanks, TankPicked picked, Runnable manual) {
        if (batchTanks != null && !batchTanks.isEmpty()) {
            showTanks(context, batchTanks, true, picked, manual);
            return;
        }
        Integer sessionId = model.getDeliverySessionId();
        if (sessionId == null || sessionId <= 0 || !hasValidatedInternet(context)) {
            chooseWarehouseTank(context, model.getShkWarehouseId(), picked, manual);
            return;
        }
        IO.execute(() -> {
            ShkImport.Result<ShkPrefill> r = DataHelper.getBm2502Prefill(
                    model.getTruckId(), sessionId, model.getId() != null ? Math.max(0, model.getId()) : 0);
            List<ShkWarehouse.Tank> tanks = r.ok() ? r.data.getTanks() : null;
            MAIN.post(() -> {
                if (tanks != null && !tanks.isEmpty())
                    showTanks(context, tanks, true, picked, manual);
                else
                    chooseWarehouseTank(context, model.getShkWarehouseId(), picked, manual);
            });
        });
    }

    /** Bể trong danh sách của kho của mẻ; tải danh sách kho nếu phiên này chưa có. */
    private static void chooseWarehouseTank(Context context, Integer warehouseId, TankPicked picked,
                                            Runnable manual) {
        if (cachedWarehouses != null) {
            showWarehouseTanks(context, ShkImport.findWarehouse(cachedWarehouses, warehouseId), picked, manual);
            return;
        }
        final boolean online = hasValidatedInternet(context);
        IO.execute(() -> {
            ShkImport.Result<List<ShkWarehouse>> r = online
                    ? DataHelper.getShkWarehouses() : ShkImport.Result.offline(ShkCache.getWarehouses());
            MAIN.post(() -> {
                if (!r.ok()) {
                    // Không lấy được danh sách bể: vẫn phải nhập được, mở ô gõ tay.
                    Toast.makeText(context, r.error, Toast.LENGTH_LONG).show();
                    manual.run();
                    return;
                }
                if (!r.fromCache)
                    cachedWarehouses = r.data;
                showWarehouseTanks(context, ShkImport.findWarehouse(r.data, warehouseId), picked, manual);
            });
        });
    }

    private static void showWarehouseTanks(Context context, ShkWarehouse warehouse, TankPicked picked,
                                           Runnable manual) {
        showTanks(context, warehouse != null ? warehouse.getActiveTanks() : new ArrayList<>(), false,
                picked, manual);
    }

    private static void showTanks(Context context, List<ShkWarehouse.Tank> tanks, boolean atBatchTime,
                                  TankPicked picked, Runnable manual) {
        if (tanks.isEmpty()) {
            Toast.makeText(context, R.string.shk_no_tank, Toast.LENGTH_LONG).show();
            manual.run();
            return;
        }
        String[] names = new String[tanks.size()];
        for (int i = 0; i < tanks.size(); i++)
            names[i] = ShkImport.tankLabel(tanks.get(i), atBatchTime);
        new AlertDialog.Builder(context)
                .setTitle(R.string.shk_choose_tank)
                .setItems(names, (d, which) -> picked.onPicked(tanks.get(which), atBatchTime))
                .setNeutralButton(R.string.shk_manual, (d, w) -> manual.run())
                .setNegativeButton(R.string.back, null)
                .show();
    }

    /**
     * "Chọn phiếu khác": 5 phiếu hoá nghiệm gần nhất của bể tại giờ xuất mẻ. Không tải được
     * (server chưa có API, mất mạng) thì chuyển sang nhập tay — không bao giờ là ngõ cụt.
     */
    public static void chooseReport(Context context, int tankId, Date at,
                                    Picked<ShkReport> picked, Runnable manual) {
        if (!hasValidatedInternet(context)) {
            manual.run(); // offline: nhập tay ngay, không chờ hết timeout
            return;
        }
        IO.execute(() -> {
            ShkImport.Result<List<ShkReport>> r = DataHelper.getShkTankReports(tankId, at);
            MAIN.post(() -> {
                if (!r.ok() || r.data.isEmpty()) {
                    Logger.appendLog("SHK", "Tank reports tank=" + tankId + " -> " + r.code);
                    manual.run();
                    return;
                }
                List<ShkReport> reports = r.data;
                String[] labels = new String[reports.size()];
                for (int i = 0; i < reports.size(); i++)
                    labels[i] = ShkImport.reportLabel(reports.get(i));
                new AlertDialog.Builder(context)
                        .setTitle(R.string.shk_choose_report)
                        .setItems(labels, (d, which) -> picked.onPicked(reports.get(which)))
                        .setNeutralButton(R.string.shk_manual_qc, (d, w) -> manual.run())
                        .setNegativeButton(R.string.back, null)
                        .show();
            });
        });
    }

    /**
     * Có Internet thật (mạng đã được Android xác nhận). Wi-Fi của đồng hồ LCR không ra Internet:
     * gọi server qua đó phải chờ hết timeout, nên coi như không có mạng và dùng bản lưu ngay.
     */
    private static boolean hasValidatedInternet(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network network = cm != null ? cm.getActiveNetwork() : null;
            NetworkCapabilities caps = network != null ? cm.getNetworkCapabilities(network) : null;
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception ex) {
            return true;
        }
    }

    /**
     * Nhân viên bảo quản: chọn trong danh sách nhân viên Số hoá kho, điền {@code Họ tên (Mã NV)}.
     *
     * <p>Kho lấy theo mẻ đã gắn, rồi kho chọn lần trước, rồi kho theo sân bay của xe. Danh sách
     * tải cả kho một lần (kho HAN khoảng 123 người) rồi lọc trên máy, và lưu một bản trên máy.
     * Không có mạng / Số hoá kho lỗi thì dùng bản lưu; không có bản lưu thì gọi {@code manual}
     * để người dùng nhập tay — ô này không bao giờ bị khoá vì mất mạng.
     */
    public static void chooseStaff(Context context, TruckFuelModel model, Picked<ShkStaff> picked,
                                   Runnable manual) {
        final boolean online = hasValidatedInternet(context);
        IO.execute(() -> {
            String airport = loginAirportCode();
            List<ShkWarehouse> warehouses = cachedWarehouses != null ? cachedWarehouses : ShkCache.getWarehouses();
            Integer last = lastWarehouseId != null ? lastWarehouseId : ShkCache.getLastWarehouseId();
            Integer warehouseId = ShkImport.staffWarehouseId(model, last, warehouses, airport);
            if (warehouseId == null && online) {
                ShkImport.Result<List<ShkWarehouse>> w = DataHelper.getShkWarehouses();
                if (w.ok()) {
                    cachedWarehouses = w.data;
                    warehouseId = ShkImport.staffWarehouseId(model, null, w.data, airport);
                }
            }
            if (warehouseId == null) {
                MAIN.post(manual);
                return;
            }
            final int id = warehouseId;
            List<ShkStaff> inMemory;
            synchronized (cachedStaff) {
                inMemory = cachedStaff.get(id);
            }
            ShkImport.Result<List<ShkStaff>> r = inMemory != null
                    ? ShkImport.Result.offline(inMemory)
                    : online ? DataHelper.getShkStaff(id) : ShkImport.Result.offline(ShkCache.getStaff(id));
            boolean fromDevice = inMemory == null && r.fromCache;
            if (r.ok() && !r.fromCache) {
                synchronized (cachedStaff) {
                    cachedStaff.put(id, r.data);
                }
            }
            ShkWarehouse warehouse = ShkImport.findWarehouse(warehouses, id);
            String title = context.getString(R.string.shk_choose_staff)
                    + (warehouse != null ? " – " + warehouse.getWarehouseCode() : "");
            MAIN.post(() -> {
                if (!r.ok() || r.data.isEmpty()) {
                    Toast.makeText(context, r.ok() ? context.getString(R.string.shk_no_staff) : r.error,
                            Toast.LENGTH_LONG).show();
                    manual.run();
                    return;
                }
                showStaff(context, title, r.data, fromDevice, model, picked, manual);
            });
        });
    }

    private static void showStaff(Context context, String title, List<ShkStaff> staff, boolean fromDevice,
                                  TruckFuelModel model, Picked<ShkStaff> picked, Runnable manual) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (12 * context.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, 0);
        if (fromDevice) {
            TextView note = new TextView(context);
            note.setText(R.string.shk_staff_offline);
            note.setTextColor(Color.parseColor("#8a6d00"));
            box.addView(note);
        }
        EditText search = new EditText(context);
        search.setHint(R.string.shk_search_staff);
        search.setSingleLine(true);
        ListView list = new ListView(context);
        box.addView(search);
        box.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (360 * context.getResources().getDisplayMetrics().density)));

        ArrayAdapter<ShkStaff> adapter = new ArrayAdapter<>(context,
                android.R.layout.simple_list_item_1, new ArrayList<>());
        list.setAdapter(adapter);
        Runnable refresh = () -> {
            adapter.clear();
            adapter.addAll(ShkImport.staffChoices(staff, search.getText().toString(),
                    model.getShkDeliveryPersonId(), model.getShkDeliveryPersonName(),
                    model.getShkDeliveryPersonCode()));
        };
        refresh.run();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { refresh.run(); }
        });

        AlertDialog d = new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(box)
                .setNeutralButton(R.string.shk_manual, (dialog, w) -> manual.run())
                .setNegativeButton(R.string.back, null)
                .create();
        list.setOnItemClickListener((parent, v, position, id) -> {
            picked.onPicked(adapter.getItem(position));
            d.dismiss();
        });
        d.show();
    }
}
