package com.megatech.fms.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.megatech.fms.FMSApplication;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * Phản hồi hiện trường: sửa tỉ trọng rồi bấm "Chỉ In lại phiếu" vẫn ra tỉ trọng cũ, vì nút đó
 * in nguyên bản đã lưu. {@link ReceiptModel#describeChangesSince} là chỗ nút đó biết bản lưu
 * đã cũ.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = FMSApplication.class)
public class ReceiptReprintStaleTest {

    @Before
    public void setUpApplicationSetting() {
        Context context = ApplicationProvider.getApplicationContext();
        TruckModel setting = new TruckModel();
        setting.setTruckNo("HAN3-20-7002");
        setting.setTruckId(7002);
        ((FMSApplication) context).saveSetting(setting, false);
    }

    private static ReceiptItemModel item(String uid, double density) {
        ReceiptItemModel item = new ReceiptItemModel();
        item.setRefuelItemId(uid);
        item.setTruckNo("60C-12345");
        item.setGallon(2000);
        item.setVolume(7571);
        item.setDensity(density);
        item.setTemperature(30);
        item.setStartNumber(1000);
        item.setEndNumber(3000);
        return item;
    }

    private static ReceiptModel receipt(ReceiptItemModel... items) {
        ReceiptModel model = new ReceiptModel();
        model.setAircraftCode("VN-A321");
        model.setRouteName("HAN-SGN");
        List<ReceiptItemModel> list = new ArrayList<>();
        for (ReceiptItemModel i : items) list.add(i);
        model.setItems(list);
        return model;
    }

    @Test
    public void unchangedDataReprintsTheStoredCopy() {
        assertTrue(ReceiptModel.describeChangesSince(
                receipt(item("a", 0.7800)), receipt(item("a", 0.7800))).isEmpty());
    }

    @Test
    public void editedDensityIsReportedWithBothValues() {
        List<String> changes = ReceiptModel.describeChangesSince(
                receipt(item("a", 0.7800)), receipt(item("a", 0.7900)));

        assertTrue(changes.toString(), changes.contains("Xe 60C-12345: tỉ trọng 0.7800 → 0.7900"));
        // Kg dẫn xuất từ tỉ trọng nên cũng đổi theo.
        assertTrue(changes.toString(), changes.contains("Xe 60C-12345: Kg 5905 → 5981"));
    }

    @Test
    public void addedOrRemovedBatchIsReported() {
        List<String> changes = ReceiptModel.describeChangesSince(
                receipt(item("a", 0.78)), receipt(item("b", 0.78)));

        assertEquals(2, changes.size());
    }

    @Test
    public void missingStoredReceiptIsNotTreatedAsChanged() {
        assertTrue(ReceiptModel.describeChangesSince(null, receipt(item("a", 0.78))).isEmpty());
    }
}
