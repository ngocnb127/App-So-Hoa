package com.megatech.fms.helpers;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.reflect.TypeToken;
import com.megatech.fms.FMSApplication;
import com.megatech.fms.model.shk.ShkStaff;
import com.megatech.fms.model.shk.ShkWarehouse;

import java.util.List;

/**
 * Bản lưu trên máy của danh sách kho và nhân viên Số hoá kho, để mất mạng vẫn chọn được
 * nhân viên bảo quản. Lưu trong SharedPreferences, không đụng Room (AppDatabase giữ version 15).
 *
 * <p>Mỗi lần gọi server thành công thì ghi đè; gọi lỗi thì đọc bản lưu gần nhất. Mọi lỗi đọc
 * ghi đều bị nuốt: không có bản lưu thì người dùng nhập tay.
 */
public final class ShkCache {

    private static final String PREFS = "shk_cache";
    private static final String KEY_WAREHOUSES = "warehouses";
    private static final String KEY_STAFF = "staff_";
    private static final String KEY_LAST_WAREHOUSE = "last_warehouse_id";

    private ShkCache() {
    }

    private static SharedPreferences prefs() {
        try {
            FMSApplication app = FMSApplication.getApplication();
            return app == null ? null : app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        } catch (Exception ex) {
            return null;
        }
    }

    private static void put(String key, Object value) {
        SharedPreferences p = prefs();
        if (p == null || value == null)
            return;
        try {
            p.edit().putString(key, ShkImport.GSON.toJson(value)).apply();
        } catch (Exception ex) {
            Logger.appendLog("SHK", "Cache write failed: " + ex.getMessage());
        }
    }

    private static <T> T get(String key, java.lang.reflect.Type type) {
        SharedPreferences p = prefs();
        if (p == null)
            return null;
        try {
            String json = p.getString(key, null);
            return json == null ? null : ShkImport.GSON.fromJson(json, type);
        } catch (Exception ex) {
            return null;
        }
    }

    public static void putWarehouses(List<ShkWarehouse> warehouses) {
        put(KEY_WAREHOUSES, warehouses);
    }

    public static List<ShkWarehouse> getWarehouses() {
        return get(KEY_WAREHOUSES, new TypeToken<List<ShkWarehouse>>() { }.getType());
    }

    public static void putStaff(int warehouseId, List<ShkStaff> staff) {
        put(KEY_STAFF + warehouseId, staff);
    }

    public static List<ShkStaff> getStaff(int warehouseId) {
        return get(KEY_STAFF + warehouseId, new TypeToken<List<ShkStaff>>() { }.getType());
    }

    /** Kho người dùng chọn gần nhất, dùng làm kho mặc định cho danh sách nhân viên. */
    public static void putLastWarehouseId(int warehouseId) {
        SharedPreferences p = prefs();
        if (p != null)
            p.edit().putInt(KEY_LAST_WAREHOUSE, warehouseId).apply();
    }

    public static Integer getLastWarehouseId() {
        SharedPreferences p = prefs();
        if (p == null || !p.contains(KEY_LAST_WAREHOUSE))
            return null;
        return p.getInt(KEY_LAST_WAREHOUSE, 0);
    }
}
