package com.megatech.fms;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.SearchView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.databinding.DataBindingUtil;
import androidx.databinding.ViewDataBinding;
import androidx.fragment.app.DialogFragment;

import com.megatech.fms.helpers.BMFormPrinter;
import com.megatech.fms.helpers.ZebraWorker;
import com.megatech.fms.model.BM2509Model;
import com.megatech.fms.model.BaseModel;
import com.megatech.fms.model.FlightModel;
import com.megatech.fms.model.TruckModel;
import com.megatech.fms.view.FlightArrayAdapter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

// Màn hình nhập dùng chung cho BM 25.06 / 25.09 (cùng cách nhập "chạm để sửa" như B2505NewItemFragement)
public abstract class BMFormItemFragment<T extends BaseModel> extends DialogFragment {

    protected final T model;
    protected ViewDataBinding binding;

    protected BMFormItemFragment(T model) {
        this.model = model;
    }

    protected abstract int getLayoutRes();

    // xử lý khi chạm vào một ô trên biểu mẫu
    protected abstract void onFieldClick(int id);

    // lưu offline + đồng bộ (DataHelper.postBM25xx)
    protected abstract void saveModel();

    // tên biểu mẫu cho log máy in, ví dụ "BM 25.06"
    protected abstract String getFormName();

    // ZPL bản in nhiệt (BMFormPrinter)
    protected abstract String createZpl(BMFormPrinter.Options options);

    private ZebraWorker zebra;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        try {
            binding = DataBindingUtil.inflate(inflater, getLayoutRes(), container, false);
            binding.setVariable(BR.mItem, model);
            return binding.getRoot();
        } catch (Throwable t) {
            reportError("onCreateView", t);
            return null;
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        try {
            setClickListeners(view);
            bindViews(view);
        } catch (Throwable t) {
            reportError("onViewCreated", t);
        }
    }

    // gắn spinner... cho từng biểu mẫu
    protected void bindViews(View view) {
    }

    protected void reportError(String where, Throwable t) {
        if (getActivity() instanceof BMFormListActivity)
            ((BMFormListActivity<?>) getActivity()).showException(getClass().getSimpleName() + "." + where, t);
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog != null && dialog.getWindow() != null)
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private void setClickListeners(View v) {
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++)
                setClickListeners(vg.getChildAt(i));
        } else if (v instanceof TextView && v.getId() != View.NO_ID) {
            v.setOnClickListener(this::onClick);
        }
    }

    private void onClick(View view) {
        int id = view.getId();
        try {
            if (id == R.id.bm_new_back)
                dismiss();
            else if (id == R.id.bm_new_save)
                save();
            else if (id == R.id.bm_new_print)
                print();
            else
                onFieldClick(id);
        } catch (Throwable t) {
            reportError("onClick", t);
        }
    }

    protected void refresh() {
        binding.invalidateAll();
    }

    private boolean saving = false;

    private void save() {
        // bấm Lưu lần hai trước khi hộp thoại đóng sẽ chèn phiếu mới hai lần
        if (saving) return;
        saving = true;
        new AsyncTask<Void, Void, Void>() {
            private Throwable error;

            @Override
            protected Void doInBackground(Void... voids) {
                try {
                    saveModel();
                } catch (Throwable t) {
                    error = t;
                }
                return null;
            }

            @Override
            protected void onPostExecute(Void aVoid) {
                saving = false;
                if (error != null) {
                    reportError("save", error);
                    return;
                }
                if (getActivity() instanceof BMFormListActivity)
                    ((BMFormListActivity<?>) getActivity()).loaddata();
                dismiss();
            }
        }.execute();
    }

    // In đúng nội dung đang hiển thị; không lưu, không đồng bộ — in lại bao nhiêu lần cũng được.
    private void print() {
        BaseActivity activity = (BaseActivity) requireActivity();
        if (!BuildConfig.THERMAL_PRINTER) {
            activity.showInfoMessage(R.string.printer_nhiet);
            return;
        }
        FMSApplication app = FMSApplication.getApplication();
        BMFormPrinter.Options options = new BMFormPrinter.Options()
                .truckNo(app.getTruckNo())
                .zq520(app.getSetting() != null
                        && app.getSetting().getThermalPrinterType() == TruckModel.THERMAL_PRINTER_TYPE.ZQ520);
        if (app.getUser() != null && app.getUser().getInvoiceName() != null)
            options.companyName(app.getUser().getInvoiceName());
        String zpl = createZpl(options);

        if (zebra == null) {
            zebra = new ZebraWorker(activity);
            zebra.setStateListener(new ZebraWorker.ZebraStateListener() {
                @Override
                public void onConnectionError() {
                    activity.runOnUiThread(() -> {
                        activity.closeProgressDialog();
                        activity.showErrorMessage(R.string.print_bm7501_no_printer);
                    });
                }

                @Override
                public void onError() {
                    onConnectionError();
                }

                @Override
                public void onSuccess() {
                    activity.runOnUiThread(activity::closeProgressDialog);
                }
            });
        }
        activity.setProgressDialog();
        String name = getFormName();
        new Thread(() -> zebra.printForm(name, zpl), name + "-Print").start();
    }

    public interface OnValue<V> {
        void set(V value);
    }

    protected void editText(int titleRes, String current, OnValue<String> onValue) {
        showInput(titleRes, current, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS,
                text -> onValue.set(text.isEmpty() ? null : text));
    }

    // Số để trống = null. Bàn phím tiếng Việt chỉ có dấu ',' -> đổi thành '.' rồi parse (không theo Locale máy)
    protected void editNumber(int titleRes, Double current, OnValue<Double> onValue) {
        showInput(titleRes, current == null ? "" : BM2509Model.num(current),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED,
                text -> {
                    try {
                        onValue.set(text.isEmpty() ? null : Double.parseDouble(text.replace(',', '.')));
                    } catch (Exception ex) {
                        ((BaseActivity) requireActivity()).showErrorMessage(R.string.invalid_number_format);
                    }
                });
    }

    // chọn trong danh sách hoặc nhập tự do (mục cuối)
    protected void chooseText(int titleRes, String[] options, String current, OnValue<String> onValue) {
        String[] items = Arrays.copyOf(options, options.length + 1);
        items[options.length] = getString(R.string.other) + "...";
        new AlertDialog.Builder(requireContext())
                .setTitle(titleRes)
                .setItems(items, (d, which) -> {
                    if (which < options.length) {
                        onValue.set(options[which]);
                        refresh();
                    } else
                        editText(titleRes, current, onValue);
                })
                .show();
    }

    // chọn chuyến bay trong danh sách, hoặc nhập tay số hiệu (khi đó FlightId = null)
    protected void chooseFlight(int titleRes, String currentNo, OnValue<FlightModel> onFlight, OnValue<String> onManualNo) {
        new AlertDialog.Builder(requireContext())
                .setTitle(titleRes)
                .setItems(new String[]{getString(R.string.bm_select_flight), getString(R.string.bm_enter_flight_no)}, (d, which) -> {
                    if (which == 0)
                        selectFlight(onFlight);
                    else
                        editText(titleRes, currentNo, onManualNo);
                })
                .show();
    }

    private void showInput(int titleRes, String current, int inputType, OnValue<String> onValue) {
        EditText input = new EditText(requireContext());
        input.setInputType(inputType);
        if ((inputType & InputType.TYPE_NUMBER_FLAG_DECIMAL) > 0)
            input.setKeyListener(DigitsKeyListener.getInstance("-0123456789,."));
        input.setGravity(Gravity.CENTER_HORIZONTAL);
        input.setText(current);
        input.selectAll();

        new AlertDialog.Builder(requireContext())
                .setTitle(titleRes)
                .setView(input)
                .setPositiveButton(R.string.save, (d, w) -> {
                    onValue.set(input.getText().toString().trim());
                    refresh();
                })
                .setNegativeButton(R.string.back, (d, w) -> d.cancel())
                .show();
        input.requestFocus();
    }

    protected void pickTime(Date current, OnValue<Date> onValue) {
        Calendar c = Calendar.getInstance();
        if (current != null)
            c.setTime(current);
        new DatePickerDialog(requireContext(), (view, year, month, day) -> {
            c.set(year, month, day);
            new TimePickerDialog(requireContext(), (v, hour, minute) -> {
                c.set(Calendar.HOUR_OF_DAY, hour);
                c.set(Calendar.MINUTE, minute);
                onValue.set(c.getTime());
                refresh();
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    protected void selectFlight(OnValue<FlightModel> onValue) {
        List<FlightModel> flights = getActivity() instanceof BMFormListActivity
                ? ((BMFormListActivity<?>) getActivity()).flightList : null;
        if (flights == null)
            flights = new ArrayList<>();

        Dialog flightDlg = new Dialog(requireContext());
        flightDlg.setTitle(R.string.app_name);
        flightDlg.setContentView(R.layout.flight_select_dialog);
        ListView lvFlight = flightDlg.findViewById(R.id.list_airline);
        FlightArrayAdapter adapter = new FlightArrayAdapter(requireActivity(), flights);
        lvFlight.setAdapter(adapter);
        ((SearchView) flightDlg.findViewById(R.id.flight_dlg_search)).setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                adapter.getFilter().filter(query);
                return false;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                adapter.getFilter().filter(newText);
                return false;
            }
        });
        lvFlight.setOnItemClickListener((parent, view, position, id) -> {
            onValue.set((FlightModel) parent.getItemAtPosition(position));
            flightDlg.dismiss();
            refresh();
        });
        flightDlg.show();
    }
}
