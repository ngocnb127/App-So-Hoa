package com.megatech.fms.helpers;

import com.megatech.fms.model.ReceiptItemModel;
import com.megatech.fms.model.UserInfo;
import com.megatech.fms.model.UserModel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ai là người ký ô "Seller" trên phiếu — khi tài khoản đăng nhập KHÔNG phải người được phân
 * công cho mẻ.
 *
 * <p>Chủ dự án chốt ngày 2026-09-30, sau phiếu 261A6B5: tablet vẫn đăng nhập tài khoản ca
 * trước (Lê Doãn Thọ) trong khi người khác tra nạp và ký, nên tên in dưới chữ ký sai người.
 * Mỗi mẻ đã được phân công lái xe và thợ bơm; tài khoản đăng nhập không phải một trong hai thì
 * CẢNH BÁO và cho chọn người ký trong ba người đó. Không chặn: bỏ qua thì in như cũ (tài khoản
 * đăng nhập).
 */
public final class SellerSignerPolicy {

    private SellerSignerPolicy() {
    }

    public enum Role { LOGIN, DRIVER, OPERATOR }

    public static final class Candidate {
        public final int userId;
        public final String name;
        /** Mã nhân viên (tên đăng nhập); rỗng khi danh sách người dùng chưa có. */
        public final String code;
        public final Role role;

        Candidate(int userId, String name, String code, Role role) {
            this.userId = userId;
            this.name = name;
            this.code = code;
            this.role = role;
        }
    }

    /**
     * Lái xe và thợ bơm của các mẻ THUỘC XE NÀY, không trùng, theo thứ tự xuất hiện.
     *
     * <p>Phiếu gộp có thể chứa mẻ của xe khác — người được phân công ở đó không đứng ở xe này
     * nên không tính. {@code truckId <= 0} (chưa cấu hình xe) thì lấy mọi mẻ.
     */
    static Map<Integer, Role> assigned(List<ReceiptItemModel> items, int truckId) {
        Map<Integer, Role> people = new LinkedHashMap<>();
        if (items == null) return people;
        for (ReceiptItemModel item : items) {
            if (item == null) continue;
            if (truckId > 0 && item.getTruckId() != truckId) continue;
            if (item.getDriverId() > 0 && !people.containsKey(item.getDriverId()))
                people.put(item.getDriverId(), Role.DRIVER);
            if (item.getOperatorId() > 0 && !people.containsKey(item.getOperatorId()))
                people.put(item.getOperatorId(), Role.OPERATOR);
        }
        return people;
    }

    /**
     * Chỉ cảnh báo khi có người được phân công VÀ tài khoản đăng nhập không phải một trong số
     * đó. Chưa phân công ai thì không có gì để so, không cảnh báo.
     */
    public static boolean needsConfirmation(int loginUserId, List<ReceiptItemModel> items, int truckId) {
        Map<Integer, Role> people = assigned(items, truckId);
        return !people.isEmpty() && !people.containsKey(loginUserId);
    }

    /** Tài khoản đăng nhập đứng đầu, sau đó lái xe, thợ bơm; bỏ người trùng. */
    public static List<Candidate> candidates(UserInfo login, List<ReceiptItemModel> items,
                                             int truckId, List<UserModel> users) {
        List<Candidate> list = new ArrayList<>();
        int loginId = login == null ? 0 : login.getUserId();
        if (loginId > 0) {
            UserModel u = find(users, loginId);
            list.add(new Candidate(loginId,
                    u != null && !isBlank(u.getName()) ? u.getName() : login.getUserName(),
                    login.getUserName(), Role.LOGIN));
        }
        for (Map.Entry<Integer, Role> e : assigned(items, truckId).entrySet()) {
            if (e.getKey() == loginId) continue;
            UserModel u = find(users, e.getKey());
            String name = u != null && !isBlank(u.getName()) ? u.getName() : "#" + e.getKey();
            String code = u != null && !isBlank(u.getUserName()) ? u.getUserName() : "";
            list.add(new Candidate(e.getKey(), name, code, e.getValue()));
        }
        return list;
    }

    private static UserModel find(List<UserModel> users, int id) {
        if (users == null) return null;
        for (UserModel u : users)
            if (u != null && u.getId() != null && u.getId() == id) return u;
        return null;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
