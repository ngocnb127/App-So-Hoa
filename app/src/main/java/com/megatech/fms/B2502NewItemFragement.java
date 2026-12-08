package com.megatech.fms;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.widget.Toast;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.TimePicker;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.databinding.DataBindingUtil;
import androidx.fragment.app.DialogFragment;

import com.megatech.fms.databinding.B2502NewBinding;
import com.megatech.fms.helpers.B2502Files;
import com.megatech.fms.helpers.B2502LocalFields;
import com.megatech.fms.helpers.B2502Printer;
import com.megatech.fms.helpers.B2502TimeRules;
import com.megatech.fms.helpers.ShkCache;
import com.megatech.fms.helpers.DataHelper;
import com.megatech.fms.helpers.Logger;
import com.megatech.fms.model.shk.ShkWarehouse;
import com.megatech.fms.helpers.ShkImport;
import com.megatech.fms.model.TruckFuelModel;
import com.megatech.fms.model.UserModel;

import java.text.NumberFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.megatech.fms.model.RefuelItemData.GALLON_TO_LITTER;

public class B2502NewItemFragement extends DialogFragment {

    private static final String ARG_MODEL = "B2502_MODEL";
    private static final String STATE_MODEL = "B2502_STATE_MODEL";

    private int mYear, mMonth, mDay, mHour, mMinute;
    public B2502NewItemFragement() {
    }

    private TruckFuelModel createNewModel() {
        TruckFuelModel newModel = new TruckFuelModel();
        newModel.setUnit("Gallon");

        newModel.setWaterCheck(true);
        newModel.setOperatorId(FMSApplication.getApplication().getUser().getUserId());
        newModel.setTruckId(FMSApplication.getApplication().getTruckId());
        if (newModel.getQcNo() == null || newModel.getQcNo().trim().isEmpty()) {
            newModel.setQcNo(FMSApplication.getApplication().getQCNo());
        }
        return newModel;
    }

    public static B2502NewItemFragement newInstance(@Nullable TruckFuelModel model) {
        B2502NewItemFragement fragment = new B2502NewItemFragement();
        if (model != null) {
            Bundle args = new Bundle();
            // Bundle chưa bị tuần tự hoá sẽ trả lại đúng object này. Truyền thẳng dòng của danh
            // sách thì bấm Quay lại (hoặc Lưu bị chặn) vẫn để giá trị chưa lưu hiện trên danh sách.
            args.putSerializable(ARG_MODEL, model.copy());
            fragment.setArguments(args);
        }
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null && savedInstanceState.containsKey(STATE_MODEL)) {
            model = (TruckFuelModel) savedInstanceState.getSerializable(STATE_MODEL);
            pendingSignSlot = savedInstanceState.getString(STATE_SIGN_SLOT);
        } else if (getArguments() != null && getArguments().containsKey(ARG_MODEL)) {
            model = (TruckFuelModel) getArguments().getSerializable(ARG_MODEL);
        }

        if (model == null) {
            model = createNewModel();
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putSerializable(STATE_MODEL, model);
        outState.putString(STATE_SIGN_SLOT, pendingSignSlot);
    }

    Locale locale = Locale.getDefault();
    NumberFormat numberFormat = NumberFormat.getInstance(locale);
    Dialog dlg;
    TruckFuelModel model;
    private B2502Activity activity;

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {

        dlg = super.onCreateDialog(savedInstanceState);
        return dlg;
    }

    public void findViews(View v) {
        try {
            if (v instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) v;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View child = vg.getChildAt(i);
                    // recursively call this method
                    findViews(child);
                }
            } else if (v instanceof TextView) {

                v.setOnClickListener(this::onClick);
                //do whatever you want ...
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    View rootView;
    B2502NewBinding binding;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        //return super.onCreateView(inflater, container, savedInstanceState);
        binding = DataBindingUtil.inflate(inflater, R.layout.b2502_new, container, false);
        binding.setMItem(this.model);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        findViews(view);
        showShkNote(view);
        activity = ((B2502Activity) getActivity());
        List<UserModel> userList = activity.userList;
        Spinner spn = view.findViewById(R.id.b2502_new_operator);
        ArrayAdapter<UserModel> spinnerAdapter = new ArrayAdapter<UserModel>(activity, R.layout.support_simple_spinner_dropdown_item, userList);
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_list_item_single_choice);
        spn.setAdapter(spinnerAdapter);
        if (model.getOperatorId() > 0) {
            for (int i = 0; i < userList.size(); i++)
                if (model.getOperatorId() == userList.get(i).getId()) {
                    spn.setSelection(i);
                    break;
                }
        }
        loadSignatures();
        view.findViewById(R.id.b2502_new_shk_import).setVisibility(
                ShkImportDialog.isOnline(requireContext()) ? View.VISIBLE : View.GONE);

        spn.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> adapterView, View view, int i, long l) {
                UserModel user = (UserModel) adapterView.getItemAtPosition(i);
                model.setOperatorId(user.getId());
                model.setOperatorName(user.getName());
            }

            @Override
            public void onNothingSelected(AdapterView<?> adapterView) {

            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        getDialog().getWindow().setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);

    }


    @SuppressLint("NonConstantResourceId")
    public void onClick(View view) {
        int id = view.getId();
        switch (id) {
            case R.id.b2502_new_amount:
                m_Title = getString(R.string.update_fuel_amount);
                showEditDialog(id, InputType.TYPE_CLASS_NUMBER);
                break;

            case R.id.b2502_new_accumulatedRefuelAmount:
                m_Title = getString(R.string.update_fuel_accumulatedRefuelAmount);
                showEditDialog(id, InputType.TYPE_CLASS_NUMBER);
                break;

            case R.id.b2502_new_back:
                dlg.dismiss();

                break;
            case R.id.b2502_new_save:
                save();

                break;

            case R.id.b2502_new_shk_import:
                openShkImport();
                break;
            case R.id.b2502_new_shk_linked:
                confirmUnlinkShk();
                break;

            case R.id.b2502_new_tank_no:
                // Phiếu gắn mẻ: bể chọn trong danh sách của kho, server ghi TankNo theo bể này.
                if (ShkImport.isLinked(model)) {
                    chooseShkTank(false);
                    break;
                }
                editTankNo();
                break;
            case R.id.b2502_new_ticket_no:
                m_Title = getString(R.string.update_ticket_no);
                showEditDialog(id, InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
                break;
            case R.id.b2502_new_maintenance_staff:
                // Chọn trong danh sách nhân viên Số hoá kho (có bản lưu trên máy khi offline);
                // không có danh sách thì nhập tay.
                chooseShkStaff();
                break;
            case R.id.b2502_new_qc_no:
                // Phiếu gắn mẻ đã chọn bể: chọn phiếu hoá nghiệm khác của bể, hoặc nhập tay.
                if (ShkImport.isLinked(model) && model.getShkTankId() != null) {
                    ShkImportDialog.chooseReport(requireContext(), model.getShkTankId(), model.getEndTime(),
                            report -> {
                                if (!isAdded()) return;
                                ShkImport.applyReport(model, report);
                                updateBinding();
                            },
                            () -> {
                                if (isAdded()) editQcNo();
                            });
                    break;
                }
                editQcNo();
                break;

            case R.id.b2505_new_appearance_cb:
                dlg.findViewById(R.id.b2505_new_appearance).setVisibility(View.GONE);
                model.setAppearanceCheck("C&B");
                binding.invalidateAll();
                break;
            case R.id.b2505_new_appearance_other:
            case R.id.b2505_new_appearance:
                dlg.findViewById(R.id.b2505_new_appearance).setVisibility(View.VISIBLE);
                m_Title = getString(R.string.update_appearance_check);
                showEditDialog(id, InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
                break;

            case R.id.b2502_new_clock_start:
                m_Title = getString(R.string.b7808_clock_start);
                showEditDialog(id, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                break;
            case R.id.b2502_new_clock_end:
                m_Title = getString(R.string.b7808_clock_end);
                showEditDialog(id, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                break;
            case R.id.b2502_new_seal_no:
                m_Title = getString(R.string.b7808_seal_no);
                showEditDialog(id, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
                break;
            case R.id.b2502_new_temperature:
                m_Title = getString(R.string.b7808_temperature);
                showEditDialog(id, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                        | InputType.TYPE_NUMBER_FLAG_SIGNED);
                break;
            case R.id.b2502_new_density:
                m_Title = getString(R.string.b7808_density);
                showEditDialog(id, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                break;
            case R.id.b2502_new_sign_deliverer:
                openSign(B2502Files.SLOT_DELIVERER);
                break;
            case R.id.b2502_new_sign_receiver:
                openSign(B2502Files.SLOT_RECEIVER);
                break;
            case R.id.b2502_new_print_7808:
                print7808();
                break;

            case R.id.b2502_new_start_time:
            case R.id.b2502_new_end_time:
            case R.id.b2502_new_test_start_time:
            case R.id.b2502_new_test_end_time:
                showTimeDialog(id);
                break;
        }
    }

    /** Số để trống = null; nhận cả ',' lẫn '.' làm dấu thập phân (bàn phím tiếng Việt). */
    private static Double parseDecimal(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) return null;
        if (t.indexOf('.') < 0) t = t.replace(',', '.');
        else t = t.replace(",", "");
        return Double.parseDouble(t);
    }

    // ------------------------------------------------------------------ chữ ký, in BM 78.08

    /** Ô ký đang mở; giữ qua xoay màn hình bằng onSaveInstanceState. */
    private String pendingSignSlot;
    private static final String STATE_SIGN_SLOT = "B2502_SIGN_SLOT";

    private final ActivityResultLauncher<android.content.Intent> signLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                String slot = pendingSignSlot;
                pendingSignSlot = null;
                if (result.getResultCode() != android.app.Activity.RESULT_OK || result.getData() == null
                        || slot == null)
                    return;
                String source = result.getData().getStringExtra("signature_file");
                String key = model.ensureDocumentKey();
                android.content.Context app = requireContext().getApplicationContext();
                IO.execute(() -> {
                    String stored = null;
                    try {
                        stored = B2502Files.storeSignature(app, key, slot, source);
                    } catch (Exception ex) {
                        Logger.appendLog("B2502", "Lưu chữ ký " + slot + " lỗi: " + ex.getMessage());
                    }
                    Logger.appendLog("B2502", "Chữ ký " + slot + " -> " + stored);
                    final boolean ok = stored != null;
                    if (getActivity() != null)
                        getActivity().runOnUiThread(() -> {
                            if (!isAdded()) return;
                            if (!ok) activity.showErrorMessage(R.string.b7808_sign_save_failed);
                            loadSignatures();
                        });
                });
            });

    /** Một luồng nền cho đọc/ghi ảnh: không tạo luồng mới mỗi lần, ảnh không giải mã song song. */
    private static final java.util.concurrent.ExecutorService IO =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    private void openSign(String slot) {
        model.ensureDocumentKey();
        pendingSignSlot = slot;
        signLauncher.launch(new android.content.Intent(requireContext(), ReceiptSignActivity.class));
    }

    private static final int[][] SIGN_VIEWS = {
            {R.id.b2502_new_sign_deliverer, R.id.b2502_new_sign_deliverer_img},
            {R.id.b2502_new_sign_receiver, R.id.b2502_new_sign_receiver_img}};
    private static final String[] SIGN_SLOTS = {
            B2502Files.SLOT_DELIVERER, B2502Files.SLOT_RECEIVER};

    /** Hiện ảnh chữ ký đã lưu, giải mã trên luồng nền đúng cỡ khung (160×80dp). */
    private void loadSignatures() {
        if (binding == null || model.getDocumentKey() == null) return;
        android.content.Context app = requireContext().getApplicationContext();
        String key = model.getDocumentKey();
        int w = Math.round(160 * getResources().getDisplayMetrics().density);
        int h = Math.round(80 * getResources().getDisplayMetrics().density);
        IO.execute(() -> {
            android.graphics.Bitmap[] thumbs = new android.graphics.Bitmap[SIGN_SLOTS.length];
            for (int i = 0; i < SIGN_SLOTS.length; i++)
                thumbs[i] = B2502Files.decodeScaled(B2502Files.signaturePath(app, key, SIGN_SLOTS[i]), w, h);
            if (getActivity() == null) return;
            getActivity().runOnUiThread(() -> {
                if (!isAdded() || binding == null) return;
                for (int i = 0; i < SIGN_VIEWS.length; i++) {
                    ImageView img = binding.getRoot().findViewById(SIGN_VIEWS[i][1]);
                    img.setImageBitmap(thumbs[i]);
                    img.setVisibility(thumbs[i] == null ? View.GONE : View.VISIBLE);
                }
            });
        });
    }

    /**
     * In phiếu giao nhận nội bộ BM 78.08 từ số liệu đang hiển thị (chưa lưu cũng in được, như
     * BM 25.06/25.09), kèm ảnh chữ ký. Đồng thời lưu ảnh phiếu vào thư mục của phiếu.
     */
    private void print7808() {
        if (!BuildConfig.THERMAL_PRINTER) {
            activity.showInfoMessage(R.string.printer_nhiet);
            return;
        }
        String key = model.ensureDocumentKey();
        TruckFuelModel snapshot = model.copy();
        String receiver = receiverName();
        String receiverCode = receiverCode();
        // Chụp nội dung trong ScrollView (cả phần đang cuộn khuất), không chỉ khung đang thấy.
        View root = binding.getRoot();
        View content = root instanceof ViewGroup && ((ViewGroup) root).getChildCount() > 0
                ? ((ViewGroup) root).getChildAt(0) : root;
        android.graphics.Bitmap image = B2502Files.captureView(content);
        android.content.Context app = requireContext().getApplicationContext();
        B2502Activity host = activity;
        host.setProgressDialog();
        IO.execute(() -> {
            try {
                B2502Files.writeFormImage(app, key, B2502Files.FORM_IMAGE_7808, image);
            } catch (Exception ex) {
                Logger.appendLog("B2502", "Lưu ảnh phiếu 7808 lỗi: " + ex.getMessage());
            }
            String deliverer = B2502Files.signaturePath(app, key, B2502Files.SLOT_DELIVERER);
            String receiverSign = B2502Files.signaturePath(app, key, B2502Files.SLOT_RECEIVER);
            B2502Printer.Options options = host.printOptions()
                    .receiverName(receiver)
                    .receiverCode(receiverCode)
                    .delivererSignature(deliverer)
                    .receiverSignature(receiverSign);
            java.util.Map<String, String> images = new java.util.LinkedHashMap<>();
            if (deliverer != null) images.put(B2502Printer.GRF_DELIVERER, deliverer);
            if (receiverSign != null) images.put(B2502Printer.GRF_RECEIVER, receiverSign);
            String zpl = B2502Printer.create7808(snapshot, options);
            Logger.appendLog("B2502", "In BM 78.08 số phiếu=" + snapshot.getTicketNo()
                    + ", localId=" + snapshot.getLocalId() + ", chữ ký=" + images.size()
                    + ", lít=" + B2502Printer.actualLiters(snapshot));
            // Chờ in xong trong luồng in; không giữ luồng IO để còn đọc/ghi ảnh khác.
            new Thread(() -> host.printer().printFormWithImages("BM 78.08", zpl, images), "B7808-Print").start();
        });
    }

    /** Mã nhân viên (tên đăng nhập) của nhân viên tra nạp đang chọn. */
    private String receiverCode() {
        if (activity != null && activity.userList != null)
            for (UserModel u : activity.userList)
                if (u.getId() == model.getOperatorId()) return u.getUserName();
        return null;
    }

    /** Nhân viên tra nạp đang chọn trên phiếu. */
    private String receiverName() {
        if (model.getOperatorName() != null && !model.getOperatorName().trim().isEmpty())
            return model.getOperatorName();
        if (activity != null && activity.userList != null)
            for (UserModel u : activity.userList)
                if (u.getId() == model.getOperatorId()) return u.getName();
        return null;
    }

    private void editQcNo() {
        m_Title = getString(R.string.update_qc_no);
        showEditDialog(R.id.b2502_new_qc_no, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
    }

    /**
     * Bể của kho kèm phiếu hoá nghiệm TẠI GIỜ XUẤT của mẻ vừa nhập ({@code prefill.Tanks}).
     * Mở lại phiếu cũ thì chưa có — {@link ShkImportDialog#chooseTank} gọi lại prefill.
     */
    private List<ShkWarehouse.Tank> batchTanks;

    /**
     * Chọn kho → họng → mẻ, chép dữ liệu mẻ vào phiếu. Giờ nạp theo giờ mẻ, giờ kiểm tra tự
     * điền tối thiểu (B2502TimeRules), nên thường bấm Lưu được ngay. Kho chưa ghi bể hay
     * nhân viên (SGN, kho địa phương) thì hỏi tiếp luôn.
     */
    private void openShkImport() {
        new ShkImportDialog(requireContext(), model, prefill -> {
            ShkImport.applyPrefill(model, prefill.getForm(), new Date());
            batchTanks = prefill.getTanks();
            ShkImport.fillQcFromBatchTanks(model, prefill.getForm(), batchTanks);
            // Số gallon cần nhập = đồng hồ hiện tại − đồng hồ ở phiếu trước -> ô "đã xuất cho tàu bay".
            ShkImport.MeterFill meter = ShkImport.applyMeter(model, prefill);
            // Đồng hồ kho Trước/Sau và tên kho cho phiếu giao nhận BM 78.08.
            ShkImport.applySessionExtras(model, prefill.getSession(), ShkCache.getWarehouses());
            Logger.appendLog("B2502", "SHK clock " + model.getShkClockStart() + " -> " + model.getShkClockEnd()
                    + " " + model.getShkClockUnit() + ", kho=" + model.getShkWarehouseName());
            showMeterInfo(meter);
            Logger.appendLog("B2502", "SHK meter=" + (meter == null ? "none"
                    : meter.current + "-" + meter.baseline + "=" + meter.gallon + (meter.localBaseline ? " local" : "")));
            Logger.appendLog("B2502", "SHK import session=" + model.getDeliverySessionId()
                    + ", amount=" + model.getAmount() + ", tank=" + model.getShkTankId()
                    + ", person=" + model.getShkDeliveryPersonId());
            updateBinding();
            if (model.getShkTankId() == null)
                chooseShkTank(true);
            else if (model.getShkDeliveryPersonId() == null)
                chooseShkStaff();
        }).show();
    }

    /** Dòng giải thích số "đã xuất cho tàu bay" tính từ đồng hồ; đỏ khi lệch với số GL của mẻ. */
    private void showMeterInfo(ShkImport.MeterFill meter) {
        TextView info = binding != null ? binding.getRoot().findViewById(R.id.b2502_new_meter_info) : null;
        if (info == null)
            return;
        String text = ShkImport.meterText(meter, model.getAmount());
        info.setText(text);
        info.setTextColor(ShkImport.meterMismatch(meter, model.getAmount())
                ? android.graphics.Color.parseColor("#b00020") : android.graphics.Color.DKGRAY);
        info.setVisibility(text == null ? View.GONE : View.VISIBLE);
    }

    /** Gắn nhầm mẻ: bỏ liên kết, lưu lại thì server trả mẻ về danh sách (đặc tả mục 7.4). */
    private void confirmUnlinkShk() {
        Integer sessionId = model.getDeliverySessionId();
        if (sessionId == null || sessionId <= 0)
            return;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.shk_unlink_title)
                .setMessage(getString(R.string.shk_unlink_message, sessionId))
                .setPositiveButton(R.string.shk_unlink, (d, w) -> {
                    ShkImport.unlink(model);
                    Logger.appendLog("B2502", "SHK unlink session=" + sessionId);
                    updateBinding();
                })
                .setNegativeButton(R.string.back, null)
                .show();
    }

    /** @param thenStaff sau khi chọn bể thì hỏi luôn nhân viên nếu còn trống */
    private void chooseShkTank(boolean thenStaff) {
        ShkImportDialog.chooseTank(requireContext(), model, batchTanks, (tank, atBatchTime) -> {
            if (!isAdded()) return;
            ShkImport.QcOutcome qc = ShkImport.applyTank(model, tank, atBatchTime);
            Logger.appendLog("B2502", "SHK tank=" + tank.getTankId() + " atBatchTime=" + atBatchTime
                    + " qc=" + qc + " qcNo=" + model.getQcNo());
            updateBinding();
            if (qc == ShkImport.QcOutcome.FILLED)
                Toast.makeText(requireContext(), getString(R.string.shk_qc_filled,
                        tank.getTankName(), model.getQcNo()), Toast.LENGTH_SHORT).show();
            else if (qc == ShkImport.QcOutcome.CLEARED)
                new AlertDialog.Builder(requireContext())
                        .setMessage(getString(R.string.shk_qc_cleared, tank.getTankName()))
                        .setPositiveButton(android.R.string.ok, null).show();
            if (thenStaff && model.getShkDeliveryPersonId() == null)
                chooseShkStaff();
        }, () -> {
            if (isAdded()) editTankNo();
        });
    }

    private void chooseShkStaff() {
        ShkImportDialog.chooseStaff(requireContext(), model, staff -> {
            if (!isAdded()) return;
            ShkImport.applyStaff(model, staff);
            updateBinding();
        }, () -> {
            if (isAdded()) editMaintenanceStaff();
        });
    }

    /** Gõ tay số bể: dùng khi không có mạng hoặc không lấy được danh sách bể. */
    private void editTankNo() {
        m_Title = getString(R.string.update_tank_no);
        showEditDialog(R.id.b2502_new_tank_no, InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
    }

    /** Gõ tay nhân viên bảo quản: dùng khi không có mạng và máy chưa lưu danh sách nhân viên. */
    private void editMaintenanceStaff() {
        m_Title = getString(R.string.update_maintenance_staff);
        showEditDialog(R.id.b2502_new_maintenance_staff,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    }

    private void save() {

        // 🔥 Bắt buộc QCNo
        if (model.getQcNo() == null || model.getQcNo().trim().isEmpty()) {
            activity.showErrorMessage(R.string.update_qc_no);
            return;
        }

        // Cùng bộ luật với phần tự điền từ Số hoá kho, xem B2502TimeRules.
        switch (B2502TimeRules.check(model.getStartTime(), model.getEndTime(),
                model.getTestStartTime(), model.getTestEndTime())) {
            case END_NOT_AFTER_START:
                activity.showErrorMessage(R.string.invalid_end_time);
                return;
            case TEST_TOO_SHORT:
                activity.showErrorMessage(R.string.invalid_test_end_time);
                return;
            case TEST_START_NOT_AFTER_END:
                activity.showErrorMessage(R.string.invalid_test_start_time_end_time);
                return;
            default:
                break;
        }

        String missing = missingQcForShk(model);
        if (missing != null) {
            // Không chặn: phiếu xuất SHK vẫn tạo được, chỉ thiếu số liệu hoá nghiệm.
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.b2502_confirm_missing_qc_title)
                    .setMessage(getString(R.string.b2502_confirm_missing_qc, missing))
                    .setPositiveButton(R.string.save, (d, w) -> doSave())
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        doSave();
    }

    /** Ô còn thiếu khi phiếu gắn mẻ SHK, hoặc {@code null} nếu đủ / không gắn mẻ. */
    private String missingQcForShk(TruckFuelModel m) {
        Integer sessionId = m.getDeliverySessionId();
        if (sessionId == null || sessionId <= 0)
            return null;
        boolean noTemp = m.getActualTemperature() == null;
        boolean noDensity = m.getActualDensity() == null;
        if (noTemp && noDensity) return getString(R.string.b2502_temperature_density);
        if (noTemp) return getString(R.string.b2502_temperature_only);
        if (noDensity) return getString(R.string.b2502_density_only);
        return null;
    }

    /** Dòng "Phiếu xuất SHK số …" hoặc lỗi server trả khi tạo phiếu xuất. */
    private void showShkNote(View view) {
        TextView tv = view.findViewById(R.id.b2502_new_shk_note);
        if (tv == null) return;
        String no = model.getShkDeliveryNoteNo();
        String error = model.getShkNoteError();
        if (no != null && !no.trim().isEmpty()) {
            tv.setText(getString(R.string.b2502_shk_note_no, no.trim()));
            tv.setTextColor(0xFF2E7D32);
            tv.setVisibility(View.VISIBLE);
        } else if (error != null && !error.trim().isEmpty()) {
            tv.setText(getString(R.string.b2502_shk_note_error, error.trim()));
            tv.setTextColor(0xFFC62828);
            tv.setVisibility(View.VISIBLE);
        } else {
            tv.setVisibility(View.GONE);
        }
    }

    private void doSave() {
        // ID server vẫn bằng 0 cho tới khi đồng bộ xong. Dùng cả localId để tránh
        // xem một phiếu đang chờ đồng bộ là phiếu mới khi người dùng mở sửa lại.
        final boolean isNewRecord = model.getId() == 0 && model.getLocalId() == 0;

        new AsyncTask<Void, Void, Boolean>() {
            @Override
            protected Boolean doInBackground(Void... voids) {
                try {
                    DataHelper.postTruckFuel(model);
                    // Tính ngay trên luồng nền: Room không đọc được từ luồng giao diện.
                    qcNoForNextFlights = DataHelper.qcNoForNextFlights(
                            FMSApplication.getApplication().getTruckId());
                    return true;
                } catch (Exception ex) {
                    Logger.appendLog("B2502", "Save failed: " + ex.getMessage());
                    return false;
                }
            }

            @Override
            protected void onPostExecute(Boolean saved) {
                super.onPostExecute(saved);
                if (!saved) {
                    activity.showErrorMessage(R.string.error_saving_data);
                    return;
                }

                if (isNewRecord) {
                    if (!model.getFullVolumn())
                        activity.currentApp.setInventory((float) Math.round(model.getAmount()), model.getQcNo());
                    else
                        activity.currentApp.setInventory((float) Math.round(model.getAmount()), model.getQcNo(), model.getFullVolumn());
                }

                // Số cho các chuyến tiếp theo là số của phiếu 2502 MỚI NHẤT, không phải của phiếu
                // vừa lưu: sửa một phiếu cũ không được kéo số quay ngược lại (luật 2026-09-16).
                if (qcNoForNextFlights != null)
                    activity.currentApp.setQCNo(qcNoForNextFlights);
                activity.loaddata();
                dlg.dismiss();
            }


        }.execute();


    }

    private void showTimeDialog(int id) {
        final Date date = new Date();

        if (id == R.id.b2502_new_start_time )
            date.setTime(model.getStartTime().getTime());
        else if (id == R.id.b2502_new_end_time )
            date.setTime(model.getEndTime().getTime());
        else if (id == R.id.b2502_new_test_start_time )
            date.setTime(model.getTestStartTime().getTime());
        else if (id == R.id.b2502_new_test_end_time )
            date.setTime(model.getTestEndTime().getTime());

        final Calendar c = Calendar.getInstance();
        c.setTime(date);
        mYear = c.get(Calendar.YEAR);
        mMonth = c.get(Calendar.MONTH);
        mDay = c.get(Calendar.DAY_OF_MONTH);
        mHour = c.get(Calendar.HOUR_OF_DAY);
        mMinute = c.get(Calendar.MINUTE);

        DatePickerDialog datePickerDialog = new DatePickerDialog(requireContext(), new DatePickerDialog.OnDateSetListener() {
            @Override
            public void onDateSet(DatePicker view, int year, int month, int dayOfMonth) {
                c.set(year, month, dayOfMonth);
                TimePickerDialog timePickerDialog = new TimePickerDialog(requireContext(),
                        new TimePickerDialog.OnTimeSetListener() {
                            @Override
                            public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
                                c.set(Calendar.MINUTE, minute);
                                c.set(Calendar.HOUR_OF_DAY, hourOfDay);
                                updateTime(id, c);
                            }
                        }, mHour, mMinute, false);
                timePickerDialog.show();
            }
        }, mYear, mMonth, mDay);

        datePickerDialog.show();
    }


    private Calendar getCalendar(int id) {
        final Date date = new Date();
        if (id == R.id.b2502_new_start_time)
            date.setTime(this.model.getStartTime().getTime());
        else if (id == R.id.b2502_new_end_time)
            date.setTime(this.model.getEndTime().getTime());
        else if (id == R.id.b2502_new_test_start_time)
            date.setTime(this.model.getTestStartTime().getTime());
        else if (id == R.id.b2502_new_test_end_time)
            date.setTime(this.model.getTestEndTime().getTime());

        final Calendar c = Calendar.getInstance();
        c.setTime(date);
        return c;
    }


    private void updateTime(int id, Calendar c) {

        if (id == R.id.b2502_new_start_time)
            this.model.setStartTime(c.getTime());
        else if (id == R.id.b2502_new_end_time)
            this.model.setEndTime(c.getTime());
        else if (id == R.id.b2502_new_test_start_time)
            this.model.setTestStartTime(c.getTime());
        else if (id == R.id.b2502_new_test_end_time)
            this.model.setTestEndTime(c.getTime());
        updateBinding();
    }
    private void updateBinding() {

        binding.invalidateAll();


    }
    private String m_Text = "";
    private String m_Title = "";
    /** Số phiếu hoá nghiệm cho các chuyến sau, tính trên luồng nền lúc lưu. */
    private String qcNoForNextFlights;

    private void showEditDialog(final int id, int inputType) {
        showEditDialog(id, inputType, ".*");
    }

    private void showEditDialog(final int id, int inputType, String pattern) {
        showEditDialog(id, inputType, pattern, false);
    }

    private void showEditDialog(final int id, int inputType, boolean required) {
        showEditDialog(id, inputType, ".*", required);
    }

    private void showEditDialog(final int id, int inputType, String pattern, boolean required) {


        Context context = this.getActivity();
        final AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(m_Title);
        final EditText input = new EditText(context);
        input.setInputType(inputType);
        input.setTypeface(Typeface.DEFAULT);

        input.setText(((TextView) dlg.findViewById(id)).getText());


        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setGravity(Gravity.CENTER_HORIZONTAL);
        if ((inputType & InputType.TYPE_NUMBER_FLAG_DECIMAL) > 0)
            input.setKeyListener(DigitsKeyListener.getInstance("0123456789,."));

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                return actionId == EditorInfo.IME_ACTION_DONE;
            }


        });
        builder.setView(input);

        builder.setPositiveButton(R.string.save, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {

            }
        });

        if (!required) {
            builder.setNegativeButton(R.string.back, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    dialog.cancel();
                }
            });
        }
        final AlertDialog dialog = builder.create();// builder.show();
        dialog.setCancelable(!required);

        dialog.show();
        input.requestFocus();

        input.setSelection(0, input.getText().length());

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (doUpdateResult())
                    dialog.dismiss();
            }

            private boolean doUpdateResult() {

                m_Text = input.getText().toString().trim();
                if (required && m_Text.isEmpty()) {
                    return false;
                }
                Pattern regex = Pattern.compile(pattern);
                Matcher matcher = regex.matcher(m_Text);
                if (!matcher.find()) {
                    return false;
                }
                try {
                    switch (id) {

                        case R.id.b2502_new_amount:
                            double d = numberFormat.parse(m_Text).doubleValue();
                            if (d > activity.currentApp.getSetting().getCapacityLitter()) {
                                activity.showErrorMessage(R.string.amount_must_less_than_capacity);
                                return false;
                            }
                            model.setAmount(d);
                            break;
                        case R.id.b2502_new_accumulatedRefuelAmount:
                            double db = numberFormat.parse(m_Text).doubleValue();
                                model.setAccumulateRefuelAmount(db);
                            showMeterInfo(null); // sửa tay: dòng tính từ đồng hồ không còn đúng
                            break;
                        case R.id.b2502_new_maintenance_staff:
                            model.setMaintenanceStaff(m_Text);
                            break;
                        case R.id.b2502_new_tank_no:
                            model.setTankNo(m_Text);
                            break;
                        case R.id.b2502_new_ticket_no:
                            model.setTicketNo(m_Text);
                            break;
                        case R.id.b2502_new_qc_no:
                            if (!m_Text.equals(model.getQcNo()))
                                model.setShkReportId(null); // gõ tay: server tra lại phiếu theo số
                            model.setQcNo(m_Text);
                            break;
                        case R.id.b2502_new_seal_no:
                            model.setSealNo(m_Text.isEmpty() ? null : m_Text);
                            break;
                        case R.id.b2502_new_temperature:
                            model.setActualTemperature(parseDecimal(m_Text));
                            break;
                        case R.id.b2502_new_density:
                            model.setActualDensity(parseDecimal(m_Text));
                            break;
                        case R.id.b2502_new_clock_start:
                        case R.id.b2502_new_clock_end: {
                            boolean start = id == R.id.b2502_new_clock_start;
                            Double value = parseDecimal(m_Text);
                            Double old = start ? model.getShkClockStart() : model.getShkClockEnd();
                            Double other = start ? model.getShkClockEnd() : model.getShkClockStart();
                            if (value != null && other != null && (start ? other < value : value < other))
                                Toast.makeText(requireContext(), R.string.b7808_clock_end_before_start,
                                        Toast.LENGTH_LONG).show();
                            if (start) model.setShkClockStart(value);
                            else model.setShkClockEnd(value);
                            String log = B2502LocalFields.meterEditLog(start ? "Trước" : "Sau", model, old, value);
                            if (log != null) Logger.appendLog("B2502", log);
                            break;
                        }

                        case R.id.b2505_new_appearance_other:
                        case R.id.b2505_new_appearance:
                            model.setAppearanceCheck(m_Text);
                            break;

                    }
                } catch (Exception ex) {
                    return false;
                }
                binding.invalidateAll();
                return true;
            }
        });
    }
}
