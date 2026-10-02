package com.megatech.fms.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.Cursor;

import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.HashMap;
import java.util.Map;

/** Kiểm tra trực tiếp DDL migration thêm ranh giới replica/membership. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class AppDatabaseMigrationTest {

    @Test
    public void migration13To14AddsReplicaColumnsWithoutChangingExistingRows() {
        SupportSQLiteOpenHelper helper = openWithRefuelItem();

        try {
            SupportSQLiteDatabase db = helper.getWritableDatabase();
            db.execSQL("INSERT INTO RefuelItem(localId, uniqueId) VALUES(1, 'legacy')");

            AppDatabase.MIGRATION_13_14.migrate(db);

            Map<String, String> defaults = new HashMap<>();
            try (Cursor cursor = db.query("PRAGMA table_info(RefuelItem)")) {
                int nameIndex = cursor.getColumnIndexOrThrow("name");
                int defaultIndex = cursor.getColumnIndexOrThrow("dflt_value");
                while (cursor.moveToNext()) {
                    defaults.put(cursor.getString(nameIndex),
                            cursor.isNull(defaultIndex) ? null : cursor.getString(defaultIndex));
                }
            }
            assertTrue(defaults.containsKey("remoteReplica"));
            assertTrue(defaults.containsKey("remoteOthersUidsJson"));
            assertEquals("0", defaults.get("remoteReplica"));

            try (Cursor cursor = db.query("SELECT remoteReplica, remoteOthersUidsJson "
                    + "FROM RefuelItem WHERE localId = 1")) {
                assertTrue(cursor.moveToFirst());
                assertEquals(0, cursor.getInt(0));
                assertTrue(cursor.isNull(1));
            }
        } finally {
            helper.close();
        }
    }

    /**
     * Máy test đang chạy bản replica ở version 14: đã có cột replica, chưa có bảng BM.
     * Lên 15 phải có đủ bảng BM2506/BM2509 mà không vấp lỗi "duplicate column".
     */
    @Test
    public void mayBanReplicaVersion14LenDuoc15VaCoBangBM2506BM2509() {
        SupportSQLiteOpenHelper helper = openWithRefuelItem();
        try {
            SupportSQLiteDatabase db = helper.getWritableDatabase();
            db.execSQL("INSERT INTO RefuelItem(localId, uniqueId) VALUES(1, 'legacy')");
            AppDatabase.MIGRATION_13_14.migrate(db);
            db.execSQL("UPDATE RefuelItem SET remoteReplica = 1 WHERE localId = 1");

            AppDatabase.MIGRATION_14_15.migrate(db);

            assertTrue("Thiếu bảng BM2506 sau khi lên 15", hasTable(db, "BM2506"));
            assertTrue("Thiếu bảng BM2509 sau khi lên 15", hasTable(db, "BM2509"));
            try (Cursor cursor = db.query("SELECT remoteReplica FROM RefuelItem WHERE localId = 1")) {
                assertTrue(cursor.moveToFirst());
                assertEquals("Lên 15 không được xoá cờ replica đã có", 1, cursor.getInt(0));
            }
        } finally {
            helper.close();
        }
    }

    /**
     * Máy test đang chạy bản BM 25.06/25.09 ở version 14: đã có bảng BM (có thể đã có phiếu),
     * chưa có cột replica. Lên 15 phải bù cột và giữ nguyên phiếu BM đã nhập.
     */
    @Test
    public void mayBanBM2506Version14LenDuoc15VaGiuPhieuDaNhap() {
        SupportSQLiteOpenHelper helper = openWithRefuelItem();
        try {
            SupportSQLiteDatabase db = helper.getWritableDatabase();
            db.execSQL("CREATE TABLE BM2506 (localId INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "jsonData TEXT)");
            db.execSQL("INSERT INTO BM2506(localId, jsonData) VALUES(7, '{}')");

            AppDatabase.MIGRATION_14_15.migrate(db);

            Map<String, String> defaults = columnDefaults(db, "RefuelItem");
            assertTrue("Thiếu cột remoteReplica sau khi lên 15", defaults.containsKey("remoteReplica"));
            assertTrue("Thiếu cột remoteOthersUidsJson sau khi lên 15",
                    defaults.containsKey("remoteOthersUidsJson"));
            assertEquals("0", defaults.get("remoteReplica"));
            assertTrue("Thiếu bảng BM2509 sau khi lên 15", hasTable(db, "BM2509"));
            try (Cursor cursor = db.query("SELECT COUNT(*) FROM BM2506 WHERE localId = 7")) {
                assertTrue(cursor.moveToFirst());
                assertEquals("Lên 15 làm mất phiếu BM2506 đã nhập", 1, cursor.getInt(0));
            }
        } finally {
            helper.close();
        }
    }

    private static SupportSQLiteOpenHelper openWithRefuelItem() {
        Context context = ApplicationProvider.getApplicationContext();
        return new FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                        .name(null)
                        .callback(new SupportSQLiteOpenHelper.Callback(1) {
                            @Override
                            public void onCreate(SupportSQLiteDatabase db) {
                                db.execSQL("CREATE TABLE RefuelItem ("
                                        + "localId INTEGER PRIMARY KEY NOT NULL, "
                                        + "uniqueId TEXT)");
                            }

                            @Override
                            public void onUpgrade(
                                    SupportSQLiteDatabase db, int oldVersion, int newVersion) {
                            }
                        })
                        .build());
    }

    private static Map<String, String> columnDefaults(SupportSQLiteDatabase db, String table) {
        Map<String, String> defaults = new HashMap<>();
        try (Cursor cursor = db.query("PRAGMA table_info(" + table + ")")) {
            int nameIndex = cursor.getColumnIndexOrThrow("name");
            int defaultIndex = cursor.getColumnIndexOrThrow("dflt_value");
            while (cursor.moveToNext()) {
                defaults.put(cursor.getString(nameIndex),
                        cursor.isNull(defaultIndex) ? null : cursor.getString(defaultIndex));
            }
        }
        return defaults;
    }

    private static boolean hasTable(SupportSQLiteDatabase db, String table) {
        try (Cursor cursor = db.query(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new Object[]{table})) {
            return cursor.moveToFirst();
        }
    }
}
