package com.megatech.fms.helpers;

import com.megatech.fms.model.AirportsModel;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Nhận diện chuyến bay nội địa / quốc tế theo CHẶNG BAY, đối chiếu với cờ Quốc tế của mẻ.
 *
 * <p>Chủ dự án chốt ngày 2026-10-27: chặng đến có trong bảng Airports là nội địa, không có
 * là quốc tế — đầu đi không xét. Lệch với dữ liệu thì chỉ CẢNH BÁO khi xuất hoá đơn,
 * không chặn.
 *
 * <p>Mã ICAO bắt đầu bằng {@code VV} cũng tính là sân bay Việt Nam, vì định dạng chặng hợp lệ
 * cho phép đầu đến dạng ICAO ({@code HAN-VVGL}) mà bảng Airports có thể chỉ có mã IATA.
 */
public final class RouteTypeChecker {

    public enum RouteType { DOMESTIC, INTERNATIONAL, UNKNOWN }

    private RouteTypeChecker() {
    }

    public static Set<String> airportCodes(Collection<AirportsModel> airports) {
        Set<String> codes = new HashSet<>();
        if (airports == null) return codes;
        for (AirportsModel airport : airports) {
            if (airport == null || airport.getCode() == null) continue;
            String code = airport.getCode().trim().toUpperCase(Locale.ROOT);
            if (!code.isEmpty()) codes.add(code);
        }
        return codes;
    }

    /**
     * UNKNOWN khi không đủ căn cứ để cảnh báo: chặng sai định dạng hoặc bảng Airports rỗng
     * (chưa đồng bộ).
     */
    public static RouteType classify(String routeName, Set<String> airportCodes) {
        if (routeName == null || airportCodes == null || airportCodes.isEmpty())
            return RouteType.UNKNOWN;

        String[] ends = routeName.trim().toUpperCase(Locale.ROOT).split("-");
        if (ends.length != 2) return RouteType.UNKNOWN;
        String from = ends[0].trim();
        String to = ends[1].trim();
        if (from.isEmpty() || to.isEmpty()) return RouteType.UNKNOWN;

        // Chủ dự án chốt ngày 2026-10-27: chỉ xét CHẶNG ĐẾN, đầu đi không ảnh hưởng.
        return isKnown(to, airportCodes) ? RouteType.DOMESTIC : RouteType.INTERNATIONAL;
    }

    /** true khi chặng nhận diện được và lệch với cờ Quốc tế đang ghi nhận. */
    public static boolean mismatches(RouteType routeType, boolean recordedInternational) {
        if (routeType == RouteType.DOMESTIC) return recordedInternational;
        if (routeType == RouteType.INTERNATIONAL) return !recordedInternational;
        return false;
    }

    private static boolean isKnown(String code, Set<String> airportCodes) {
        return airportCodes.contains(code) || (code.length() == 4 && code.startsWith("VV"));
    }
}
