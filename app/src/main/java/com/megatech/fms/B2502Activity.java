package com.megatech.fms;

import androidx.appcompat.app.AppCompatActivity;
import androidx.databinding.DataBindingUtil;
import androidx.fragment.app.FragmentManager;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.AsyncTask;
import android.os.Bundle;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.DatePicker;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import com.megatech.fms.helpers.B2502Printer;
import com.megatech.fms.helpers.DataHelper;
import com.megatech.fms.helpers.ZebraWorker;
import com.megatech.fms.model.AirportsModel;
import com.megatech.fms.model.TruckModel;
import java.util.HashMap;
import java.util.Map;
import com.megatech.fms.helpers.DateUtils;
import com.megatech.fms.helpers.Logger;
import com.megatech.fms.model.RefuelItemData;
import com.megatech.fms.model.TruckFuelModel;
import com.megatech.fms.model.UserModel;
import com.megatech.fms.view.TruckFuelArrayAdapter;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;

public class B2502Activity extends UserBaseActivity implements OnClickListener, UpdateSensitiveScreen {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_b2502);

        loaddata();
    }

    public void loaddata() {
        setProgressDialog();
        //String mData = b.getString("REFUEL", "");
        new AsyncTask<Void, Void, List<TruckFuelModel>>() {
            @Override
            protected List<TruckFuelModel> doInBackground(Void... voids) {
                userList = DataHelper.getUsers();
                return DataHelper.getTruckFuels(selectedDate);
            }

            @Override
            protected void onPostExecute(List<TruckFuelModel> models) {
                truckFuelModels = models;
                bindData();
            }
        }.execute();
    }
    List<TruckFuelModel> truckFuelModels;
    public void bindData() {
        TruckFuelArrayAdapter adapter = new TruckFuelArrayAdapter(this, truckFuelModels);
        ((ListView)findViewById(R.id.b2502_list)).setAdapter(adapter);

        ((ListView)findViewById(R.id.b2502_list)).setOnItemClickListener((adapterView, view, i, l) -> {
            TruckFuelModel model = (TruckFuelModel)adapterView.getItemAtPosition(i);
            openEdit(model);
        });

        ((TextView)findViewById(R.id.b2502_truck_no)).setText(currentApp.getTruckNo());
        ((TextView)findViewById(R.id.b2502_capacity)).setText(String.format("%,.0f",currentApp.getSetting().getCapacity()));
        ((TextView)findViewById(R.id.b2502_date)).setText(DateUtils.formatDate(selectedDate,"dd/MM/yyyy"));

        closeProgressDialog();
    }

    @Override
    public void onClick(View view) {
        int id = view.getId();
        switch (id)
        {
            case R.id.btnBack:
                finish();
                break;
            case R.id.btnNew:
                openNew();
                break;
            case R.id.btnDelete:
                openDelete();
                break;

            case R.id.btnPrint2502:
                print2502();
                break;

            case R.id.b2502_date:
                showDateDialog();
            default:
                break;
        }
    }

    private void openDelete() {
        ListView lv = (ListView)findViewById(R.id.b2502_list);
        List<Integer> list = ((TruckFuelArrayAdapter)lv.getAdapter()).getCheckedItems();
        if(list.size()>0) {
            int[] ids = new int[list.size()];
            for (int i=0;i<list.size(); i++)
                ids[i] = list.get(i);

            showConfirmMessage(R.string.delete_confirm, new Callable<Void>() {
                @Override
                public Void call() throws Exception {
                    setProgressDialog();
                    //String mData = b.getString("REFUEL", "");
                    new AsyncTask<Void, Void, List<TruckFuelModel>>() {
                        @Override
                        protected List<TruckFuelModel> doInBackground(Void... voids) {
                            DataHelper.deleteTruckFuels(ids);
                            // Xoá phiếu mới nhất thì số phiếu hoá nghiệm quay về phiếu còn lại
                            // mới nhất (luật 2026-09-16). Room không đọc được từ luồng giao diện.
                            qcNoAfterDelete = DataHelper.qcNoForNextFlights(currentApp.getTruckId());
                            List<TruckFuelModel> lst = DataHelper.getTruckFuels(selectedDate);
                            return lst;
                        }

                        @Override
                        protected void onPostExecute(List<TruckFuelModel> models) {
                            if (qcNoAfterDelete != null)
                                currentApp.setQCNo(qcNoAfterDelete);
                            truckFuelModels = models;
                            bindData();
                        }
                    }.execute();
                    return  null;
                }
            });
        }
    }

    private final Context context = this;
    private int mHour;
    private int mMinute;
    private Date selectedDate = new Date();

    private void showDateDialog() {

        final Calendar c = Calendar.getInstance();
        c.setTime(selectedDate);
        int mYear = c.get(Calendar.YEAR);
        int mMonth = c.get(Calendar.MONTH);
        int mDay = c.get(Calendar.DAY_OF_MONTH);

        DatePickerDialog datePickerDialog = new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override
            public void onDateSet(DatePicker view, int year, int month, int dayOfMonth) {
                c.set(year, month, dayOfMonth);

                selectedDate = c.getTime();
                loaddata();

            }
        }, mYear, mMonth, mDay);
        datePickerDialog.show();
    }

    private void openEdit( TruckFuelModel model) {

        FragmentManager fm = getSupportFragmentManager();
        B2502NewItemFragement newItemFragement = B2502NewItemFragement.newInstance(model);
        newItemFragement.show(fm, "fragment_edit_name");

    }

    private void openNew() {

        FragmentManager fm = getSupportFragmentManager();
        B2502NewItemFragement newItemFragement = B2502NewItemFragement.newInstance(null);
        newItemFragement.show(fm, "fragment_edit_name");

    }

    public List<UserModel> userList = null;

    // ------------------------------------------------------------------ in

    private ZebraWorker zebra;

    /** In BM 25.02 của ngày đang chọn: mọi phiếu của xe trong ngày, theo mẫu giấy. */
    private void print2502() {
        if (!BuildConfig.THERMAL_PRINTER) {
            showInfoMessage(R.string.printer_nhiet);
            return;
        }
        List<TruckFuelModel> forms = truckFuelModels == null ? new ArrayList<>() : new ArrayList<>(truckFuelModels);
        if (forms.isEmpty()) {
            showInfoMessage(R.string.b2502_print_empty);
            return;
        }
        final Date day = selectedDate;
        setProgressDialog();
        new Thread(() -> {
            B2502Printer.Options options = printOptions();
            String zpl = B2502Printer.create2502(forms, day, options);
            Logger.appendLog("B2502", "In BM 25.02 ngày " + DateUtils.formatDate(day, "dd/MM/yyyy")
                    + ", " + forms.size() + " phiếu");
            printer().printForm("BM 25.02", zpl);
        }, "B2502-Print").start();
    }

    /**
     * Thông tin chung của bản in (công ty, chi nhánh, sân bay, xe, tên nhân viên). Đọc bảng sân
     * bay trong Room nên chỉ gọi trên luồng nền.
     */
    B2502Printer.Options printOptions() {
        TruckModel setting = currentApp.getSetting();
        B2502Printer.Options options = new B2502Printer.Options()
                .truckNo(currentApp.getTruckNo())
                .truckCapacity(setting != null ? setting.getCapacity() : 0)
                .zq520(setting != null
                        && setting.getThermalPrinterType() == TruckModel.THERMAL_PRINTER_TYPE.ZQ520);
        if (currentUser != null && currentUser.getInvoiceName() != null)
            options.companyName(currentUser.getInvoiceName());

        String code = null;
        try {
            code = ShkImportDialog.loginAirportCode();
            if (code != null)
                for (AirportsModel a : DataHelper.getAirports())
                    if (a.getCode() != null && code.equalsIgnoreCase(a.getCode().trim())) {
                        options.branchName(a.getBranch());
                        break;
                    }
        } catch (Exception ex) {
            Logger.appendLog("B2502", "Tra sân bay để in lỗi: " + ex.getMessage());
        }
        options.airport(code == null ? "" : code);

        Map<Integer, String> names = new HashMap<>();
        if (userList != null)
            for (UserModel u : userList)
                names.put(u.getId(), u.getName());
        options.operatorNames(names);
        return options;
    }

    /** Máy in dùng chung cho màn danh sách và phiếu đang mở (một kết nối Bluetooth). */
    ZebraWorker printer() {
        if (zebra == null) {
            zebra = new ZebraWorker(this);
            zebra.setStateListener(new ZebraWorker.ZebraStateListener() {
                @Override
                public void onConnectionError() {
                    runOnUiThread(() -> {
                        closeProgressDialog();
                        showErrorMessage(R.string.b2502_print_failed);
                    });
                }

                @Override
                public void onError() {
                    onConnectionError();
                }

                @Override
                public void onSuccess() {
                    runOnUiThread(() -> closeProgressDialog());
                }
            });
        }
        return zebra;
    }

    /** Số phiếu hoá nghiệm sau khi xoá, tính trên luồng nền. */
    private String qcNoAfterDelete;



}
