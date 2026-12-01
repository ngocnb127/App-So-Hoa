package com.megatech.fms.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.megatech.fms.FMSApplication;
import com.megatech.fms.data.AppDatabase;
import com.megatech.fms.data.DataRepository;
import com.megatech.fms.data.entity.RefuelItem;
import com.megatech.fms.model.REFUEL_ITEM_STATUS;
import com.megatech.fms.model.RefuelItemData;
import com.megatech.fms.model.TruckModel;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

/**
 * Tình huống quanh sự cố trùng UniqueId ngày 30-11 / 01-12-2026.
 *
 * <p>Diễn biến (phản hồi server 01-12-2026): xe SKP-20-006 POST chuyến CV5781 nhiều lần với
 * {@code Id = 0}, server cũ tạo 4 dòng cùng uid {@code 1db22324-…}. Endpoint
 * {@code refuels/modified} trả cả 4 dòng cho mọi tablet ở sân bay, và app bỏ CẢ LÔ, nên xe
 * SKP-20-902 trống kế hoạch.
 *
 * <p>Hai nhóm tình huống:
 * <ul>
 *   <li><b>PULL</b>: dữ liệu xấu trong response chỉ được làm hỏng chính bản ghi đó, không
 *       được làm mất kế hoạch của cả xe.</li>
 *   <li><b>POST</b>: khi server có thể đã tạo bản ghi, app không được gửi lại {@code Id = 0}.</li>
 * </ul>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = FMSApplication.class)
public class DuplicateUniqueIdScenarioTest {

    private static final String OWN_TRUCK = "SKP-20-902";
    private static final int OWN_TRUCK_ID = 10;
    private static final String OTHER_TRUCK = "SKP-20-006";
    private static final int OTHER_TRUCK_ID = 229;

    private static final String DUP_UID = "1db22324-b3de-463e-8422-05ff3428add8";

    private AppDatabase db;
    private DataRepository repo;
    private ScenarioHttpClient http;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        TruckModel setting = new TruckModel();
        setting.setTruckNo(OWN_TRUCK);
        setting.setTruckId(OWN_TRUCK_ID);
        ((FMSApplication) context).saveSetting(setting, false);

        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        repo = DataRepository.forTesting(db);
        http = new ScenarioHttpClient();
        DataHelper.installTestDependencies(repo, http);
        DataHelper.clearRefuelPullCursorForTesting();
        DataHelper.lockSync();
        PostConflictPolicy.shared().clearAll();
    }

    @After
    public void tearDown() {
        PostConflictPolicy.shared().clearAll();
        DataHelper.resetTestDependencies();
        db.close();
    }

    // =========================================================== PULL

    /** P1: hai bản cùng uid của xe khác không được làm mất chuyến của chính xe này. */
    @Test
    public void p1_haiBanCungUidKhongDuocLamMatChuyenKhacTrongLo() throws Exception {
        RefuelItemData a = remote(DUP_UID, 2212503, OTHER_TRUCK, OTHER_TRUCK_ID, 2, 4528);
        RefuelItemData b = remote(DUP_UID, 2212506, OTHER_TRUCK, OTHER_TRUCK_ID, 3, 4528);
        RefuelItemData own = remote("plan-own-1", 2300001, OWN_TRUCK, OWN_TRUCK_ID, 1, 0);

        applyPull(a, b, own);

        assertNotNull("chuyến của xe SKP-20-902 phải vào danh sách dù lô có uid trùng ở xe khác",
                repo.getRefuel("plan-own-1"));
    }

    /** P2: đúng bốn dòng của sự cố CV5781: phải giữ bản mới nhất (Id 2212506, revision 3). */
    @Test
    public void p2_bonBanCuaSuCoCV5781ChiGiuBanMoiNhat() throws Exception {
        RefuelItemData r1 = remote(DUP_UID, 2212503, OTHER_TRUCK, OTHER_TRUCK_ID, 2, 4528);
        RefuelItemData r2 = remote(DUP_UID, 2212502, OTHER_TRUCK, OTHER_TRUCK_ID, 2, 4528);
        RefuelItemData r3 = remote(DUP_UID, 2212505, OTHER_TRUCK, OTHER_TRUCK_ID, 2, 4528);
        RefuelItemData r4 = remote(DUP_UID, 2212506, OTHER_TRUCK, OTHER_TRUCK_ID, 3, 4528);
        r4.setDateUpdated(new Date(1_796_000_000_000L));

        applyPull(r1, r2, r3, r4);

        RefuelItem stored = repo.getRefuel(DUP_UID);
        assertNotNull("chuyến CV5781 phải hiện, lấy bản mới nhất trong các bản trùng", stored);
        assertEquals("phải giữ bản có ServerRevision cao nhất",
                2212506, (int) stored.getId());
    }

    /** P3: bản đã xoá mang uid lạ, máy chưa từng có: bỏ qua, không thêm vào kế hoạch. */
    @Test
    public void p3_banDaXoaUidLaMaMayKhongCoThiBoQua() throws Exception {
        RefuelItemData tomb = remote("new-uid-of-2212503", 2212503,
                OTHER_TRUCK, OTHER_TRUCK_ID, 4, 4528);
        tomb.setDeleted(true);
        RefuelItemData own = remote("plan-own-3", 2300003, OWN_TRUCK, OWN_TRUCK_ID, 1, 0);

        boolean complete = applyPull(tomb, own);

        assertTrue("bản đã xoá chưa từng có trên máy không được giữ cursor", complete);
        assertNull("bản đã xoá không được xuất hiện trên máy", repo.getRefuel("new-uid-of-2212503"));
        assertNotNull(repo.getRefuel("plan-own-3"));
    }

    /**
     * P4: máy đã có row Id 2212503 mang uid CŨ; server dọn bằng cách xoá mềm và đổi uid.
     * Row cũ phải biến mất, và lô không được kẹt cursor mãi.
     */
    @Test
    public void p4_banDaXoaUidMoiTrungIdRowLocalThiAnRowCu() throws Exception {
        RefuelItemData old = remote(DUP_UID, 2212503, OTHER_TRUCK, OTHER_TRUCK_ID, 2, 4528);
        applyPull(old);
        assertNotNull("chuẩn bị: máy phải đang có row cũ", repo.getRefuel(DUP_UID));

        RefuelItemData tomb = remote("new-uid-of-2212503", 2212503,
                OTHER_TRUCK, OTHER_TRUCK_ID, 4, 4528);
        tomb.setDeleted(true);

        boolean complete = applyPull(tomb);

        assertNull("row Id 2212503 đã bị server xoá phải biến khỏi máy",
                repo.getRefuel(2212503, 0));
        assertTrue("không được giữ cursor mãi vì một bản đã xoá đổi uid", complete);
    }

    /** P5: một item thiếu uid chỉ được bỏ riêng item đó. */
    @Test
    public void p5_itemThieuUidKhongLamMatCaLo() throws Exception {
        RefuelItemData broken = remote("tmp", 2300050, OTHER_TRUCK, OTHER_TRUCK_ID, 1, 100);
        broken.setUniqueId(null);
        broken.setRawJson(raw(broken));
        RefuelItemData own = remote("plan-own-5", 2300005, OWN_TRUCK, OWN_TRUCK_ID, 1, 0);

        applyPull(broken, own);

        assertNotNull("item thiếu uid không được làm mất chuyến khác",
                repo.getRefuel("plan-own-5"));
    }

    /** P6: hai uid khác nhau mang cùng Id: không được làm mất chuyến thứ ba. */
    @Test
    public void p6_idTrungKhacUidKhongLamMatChuyenKhac() throws Exception {
        RefuelItemData a = remote("uid-a", 2300060, OTHER_TRUCK, OTHER_TRUCK_ID, 1, 100);
        RefuelItemData b = remote("uid-b", 2300060, OTHER_TRUCK, OTHER_TRUCK_ID, 1, 200);
        RefuelItemData own = remote("plan-own-6", 2300006, OWN_TRUCK, OWN_TRUCK_ID, 1, 0);

        applyPull(a, b, own);

        assertNotNull("Id trùng ở xe khác không được làm mất chuyến của xe này",
                repo.getRefuel("plan-own-6"));
    }

    /**
     * P7: đúng response sau khi server dọn lúc 16:22: 1 bản sống + 3 bản đã xoá mang uid mới.
     * Đây là điều tablet SKP-20-902 sẽ nhận khi bấm Cập nhật K.hoạch.
     */
    @Test
    public void p7_sauKhiServerDonThiKeHoachVeDuVaCursorTien() throws Exception {
        List<RefuelItemData> list = new ArrayList<>();
        list.add(remote(DUP_UID, 2212506, OTHER_TRUCK, OTHER_TRUCK_ID, 3, 4528));
        int[] deletedIds = {2212502, 2212503, 2212505};
        for (int id : deletedIds) {
            RefuelItemData t = remote("cleaned-" + id, id, OTHER_TRUCK, OTHER_TRUCK_ID, 4, 4528);
            t.setDeleted(true);
            list.add(t);
        }
        list.add(remote("plan-own-7", 2300007, OWN_TRUCK, OWN_TRUCK_ID, 1, 0));

        boolean complete = DataHelper.applyModifiedRefuelBatch(
                list, DataHelper.beginUnscopedRefuelRead());

        assertTrue("response đã sạch phải được nhận trọn lô để cursor tiến", complete);
        assertNotNull(repo.getRefuel("plan-own-7"));
        assertNotNull(repo.getRefuel(DUP_UID));
        for (int id : deletedIds)
            assertNull("bản đã xoá " + id + " không được hiện", repo.getRefuel(id, 0));
    }

    // =========================================================== POST

    /**
     * S1: server trả 200 mang Id mới nhưng app không coi là ACK (số đồng hồ lệch). App vẫn
     * phải giữ Id đó. Bỏ Id là lần sau lại gửi Id = 0 và server cũ tạo thêm dòng (dòng thứ
     * 3, 4 của sự cố).
     */
    @Test
    public void s1_postKhongPhaiAckVanPhaiGiuIdServerTraVe() throws Exception {
        seedNewOwnRow("new-own-s1", 4528);
        RefuelItemData response = ownPayload("new-own-s1", 2212503, 4528);
        response.setEndNumber(response.getEndNumber() + 7); // lệch ⇒ non-ACK
        http.postResponses.add(response);

        DataHelper.syncModifiedRefuels();

        assertEquals("đã POST đúng một lần", 1, http.postCount);
        assertEquals("Id server trả về phải được lưu, nếu không lần sau lại gửi Id = 0",
                2212503, (int) repo.getRefuel("new-own-s1").getId());
    }

    /**
     * S2: POST mất response (timeout). Server có thể đã ghi. Lần gửi lại phải hỏi server
     * theo uid trước, rồi POST bằng Id server đang có.
     */
    @Test
    public void s2_postMatResponseThiPhaiHoiTheoUidTruocKhiGuiLai() throws Exception {
        seedNewOwnRow("new-own-s2", 4528);
        http.postResponses.add(null);                       // lần 1: timeout
        RefuelItemData onServer = ownPayload("new-own-s2", 2212503, 4528);
        http.getByUid = onServer;                           // server thực ra đã ghi
        http.postResponses.add(ownPayload("new-own-s2", 2212503, 4528));

        DataHelper.syncModifiedRefuels();
        DataHelper.syncModifiedRefuels();

        assertTrue("trước khi gửi lại phải GET theo uid", http.getUids.contains("new-own-s2"));
        assertEquals("phải có lần gửi lại", 2, http.postCount);
        assertEquals("lần gửi lại phải mang Id server đang có, không được Id = 0",
                2212503, (int) http.posted.get(1).getId());
    }

    /** S3: hỏi theo uid mà server chưa có (404) thì mới được gửi Id = 0. */
    @Test
    public void s3_serverChuaCoBanGhiThiMoiGuiIdBangKhong() throws Exception {
        seedNewOwnRow("new-own-s3", 4528);
        http.postResponses.add(null);
        http.getByUid = null;                               // 404
        http.postResponses.add(ownPayload("new-own-s3", 2212600, 4528));

        DataHelper.syncModifiedRefuels();
        DataHelper.syncModifiedRefuels();

        assertTrue("trước khi gửi lại phải GET theo uid", http.getUids.contains("new-own-s3"));
        assertEquals(2, http.postCount);
        assertEquals(0, (int) http.posted.get(1).getId());
        assertEquals("ACK của lần gửi lại phải lưu Id",
                2212600, (int) repo.getRefuel("new-own-s3").getId());
    }

    /**
     * S4: hai đường cùng gửi một uid (POST trực tiếp đang bay thì sync nền chạy). Chỉ được
     * có một request bay. Đây là hướng 1 trong phản hồi server: hai POST cách nhau 54 ms.
     */
    @Test
    public void s4_haiDuongCungGuiMotUidThiChiMotRequestBay() throws Exception {
        seedNewOwnRow("new-own-s4", 4528);
        http.postResponses.add(ownPayload("new-own-s4", 2212700, 4528));
        http.postResponses.add(ownPayload("new-own-s4", 2212701, 4528));
        http.onPost = () -> DataHelper.syncModifiedRefuels(); // sync nền chen vào giữa

        DataHelper.syncModifiedRefuels();

        assertEquals("không được có POST thứ hai cùng uid khi POST đầu còn đang bay",
                1, http.maxConcurrent);
        assertEquals(1, http.postCount);
    }

    /**
     * S5: người dùng sửa tiếp trong lúc POST đầu tiên (Id = 0) đang bay, response non-ACK.
     * Đây là đúng hình ClientSeq 2 và 4 của sự cố. Id server vẫn phải được giữ.
     */
    @Test
    public void s5_rowTienLenTrongLucPostVanPhaiGiuIdServer() throws Exception {
        seedNewOwnRow("new-own-s5", 4528);
        RefuelItemData response = ownPayload("new-own-s5", 2212503, 4528);
        response.setEndNumber(response.getEndNumber() + 7);
        http.postResponses.add(response);
        http.onPost = () -> {
            RefuelItem row = repo.getRefuel("new-own-s5");
            RefuelItemData edited = row.toRefuelItemData();
            edited.setTemperature(31);
            row.updateData(edited);
            row.setClientSeq(row.getClientSeq() + 2);
            row.setLocalModified(true);
            repo.insertRefuel(row);
        };

        DataHelper.syncModifiedRefuels();

        RefuelItem stored = repo.getRefuel("new-own-s5");
        assertEquals("Id server phải được giữ dù row đã tiến lên",
                2212503, (int) stored.getId());
        assertTrue("thay đổi mới vẫn phải nằm trong hàng đợi", stored.isLocalModified());
    }

    /** S6: trường hợp bình thường: ACK thì lưu Id, hết dirty, lần sau không gửi Id = 0. */
    @Test
    public void s6_ackThiLuuIdVaRaKhoiHangDoi() throws Exception {
        seedNewOwnRow("new-own-s6", 4528);
        http.postResponses.add(ownPayload("new-own-s6", 2212800, 4528));

        DataHelper.syncModifiedRefuels();

        RefuelItem stored = repo.getRefuel("new-own-s6");
        assertEquals(2212800, (int) stored.getId());
        assertFalse(stored.isLocalModified());
    }

    /**
     * S7: tái hiện cả chuỗi của sự cố. Bốn lượt sync liên tiếp, response lần 1 non-ACK.
     * Số POST mang Id = 0 phải đúng 1.
     */
    @Test
    public void s7_chuoiSuCoChiDuocCoMotPostIdBangKhong() throws Exception {
        seedNewOwnRow("new-own-s7", 4528);
        RefuelItemData first = ownPayload("new-own-s7", 2212503, 4528);
        first.setEndNumber(first.getEndNumber() + 7);
        http.postResponses.add(first);
        http.getByUid = null;                                  // lúc đầu server chưa có
        http.onPost = () -> http.getByUid = ownPayload("new-own-s7", 2212503, 4528);
        for (int i = 0; i < 3; i++)
            http.postResponses.add(ownPayload("new-own-s7", 2212503, 4528));

        for (int i = 0; i < 4; i++) {
            PostConflictPolicy.shared().clearAll();
            DataHelper.syncModifiedRefuels();
        }

        int zeroIdPosts = 0;
        for (RefuelItemData p : http.posted) if (p.getId() == null || p.getId() == 0) zeroIdPosts++;
        assertEquals("chỉ lần gửi đầu tiên được mang Id = 0", 1, zeroIdPosts);
    }

    /**
     * S8: không hỏi được server (mất mạng/5xx) thì hoãn POST Id = 0. Hoãn đủ
     * {@link DataHelper#ID_LOOKUP_MAX_UNKNOWN} lượt thì gửi như cũ, để chuyến mới không kẹt
     * mãi trên máy khi endpoint GET hỏng.
     */
    @Test
    public void s8_khongHoiDuocServerThiHoanRoiMoiGuiIdBangKhong() throws Exception {
        seedNewOwnRow("new-own-s8", 4528);
        http.getThrows = true;
        http.postResponses.add(ownPayload("new-own-s8", 2212900, 4528));

        for (int i = 1; i < DataHelper.ID_LOOKUP_MAX_UNKNOWN; i++) {
            DataHelper.syncModifiedRefuels();
            assertEquals("chưa hỏi được server thì chưa được POST Id = 0 (lượt " + i + ")",
                    0, http.postCount);
        }
        DataHelper.syncModifiedRefuels();

        assertEquals("hết lượt hoãn thì phải gửi, không để chuyến kẹt mãi", 1, http.postCount);
        assertEquals(2212900, (int) repo.getRefuel("new-own-s8").getId());
    }

    // =========================================================== helpers

    private boolean applyPull(RefuelItemData... items) {
        return DataHelper.applyModifiedRefuelBatch(
                new ArrayList<>(Arrays.asList(items)), DataHelper.beginUnscopedRefuelRead());
    }

    private static RefuelItemData remote(String uid, int id, String truckNo, int truckId,
                                         int revision, double amount) throws Exception {
        RefuelItemData item = base(uid, id, truckNo, truckId, amount);
        item.setServerRevision(revision);
        item.setClientSeq(revision);
        item.setStatus(amount > 0 ? REFUEL_ITEM_STATUS.DONE : REFUEL_ITEM_STATUS.NONE);
        item.setDateUpdated(new Date(1_795_000_000_000L + revision * 1000L));
        item.setRawJson(raw(item));
        return item;
    }

    private static RefuelItemData ownPayload(String uid, int id, double amount) {
        RefuelItemData item = base(uid, id, OWN_TRUCK, OWN_TRUCK_ID, amount);
        item.setStatus(REFUEL_ITEM_STATUS.DONE);
        item.setServerRevision(1);
        item.setClientSeq(1);
        return item;
    }

    private static RefuelItemData base(String uid, int id, String truckNo, int truckId,
                                       double amount) {
        RefuelItemData item = new RefuelItemData();
        item.setId(id);
        item.setUniqueId(uid);
        item.setFlightId(1356018);
        item.setFlightCode("CV5781");
        item.setTruckNo(truckNo);
        item.setTruckId(truckId);
        item.setRefuelItemType(RefuelItemData.REFUEL_ITEM_TYPE.REFUEL);
        item.setRealAmount(amount);
        item.setStartNumber(53417757);
        item.setEndNumber(53417757 + amount);
        item.setStartTime(new Date(1_796_031_000_000L));
        item.setEndTime(new Date(1_796_032_000_000L));
        item.setRefuelTime(new Date(1_796_030_000_000L));
        return item;
    }

    private static String raw(RefuelItemData item) throws Exception {
        JSONObject raw = new JSONObject(item.toJson());
        raw.remove("Others");
        return raw.toString();
    }

    /** Chuyến mới tạo trên máy, chưa từng lên server: Id = 0, đang chờ gửi. */
    private void seedNewOwnRow(String uid, double amount) {
        RefuelItemData data = ownPayload(uid, 0, amount);
        data.setServerRevision(0);
        data.setClientSeq(2);
        RefuelItem row = RefuelItem.fromRefuelItemData(data);
        row.setRemoteReplica(false);
        row.setLocalModified(true);
        repo.insertRefuel(row);
    }

    private static final class ScenarioHttpClient extends HttpClient {
        final List<RefuelItemData> postResponses = new ArrayList<>();
        final List<RefuelItemData> posted = new ArrayList<>();
        final List<String> getUids = new ArrayList<>();
        RefuelItemData getByUid;
        boolean getThrows;
        Runnable onPost;
        int postCount;
        int inFlight;
        int maxConcurrent;

        ScenarioHttpClient() {
            super("test-token");
        }

        @Override
        public RefuelItemData getRefuelItem(String uniqueId) {
            getUids.add(uniqueId);
            if (getThrows) throw new IllegalStateException("mất mạng");
            return getByUid == null ? null : copy(getByUid);
        }

        @Override
        public RefuelItemData postRefuel(RefuelItemData refuelData) {
            postCount++;
            posted.add(copy(refuelData));
            inFlight++;
            maxConcurrent = Math.max(maxConcurrent, inFlight);
            try {
                if (onPost != null) {
                    Runnable r = onPost;
                    onPost = null;
                    r.run();
                }
                if (postResponses.isEmpty()) return null;
                RefuelItemData response = postResponses.remove(0);
                if (response == null) return null;
                RefuelItemData out = copy(response);
                out.setClientSeq(refuelData.getClientSeq());
                return out;
            } finally {
                inFlight--;
            }
        }

        @Override
        public List<RefuelItemData> getModifiedRefuels(Integer type, Date lastModified) {
            return null;
        }

        private RefuelItemData copy(RefuelItemData src) {
            try {
                return parseRefuelItemResponse(src.toJson());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
