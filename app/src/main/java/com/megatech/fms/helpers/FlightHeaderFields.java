package com.megatech.fms.helpers;

import com.megatech.fms.model.AirlineModel;
import com.megatech.fms.model.REFUEL_ITEM_STATUS;
import com.megatech.fms.model.RefuelItemData;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Nhóm trường CỦA CHUYẾN BAY — mọi xe tra nạp cùng chuyến phải mang cùng một giá trị.
 *
 * <p>Sự cố DV5331 ngày 25/11/2026: chuyến có hai mẻ (SKP-20-731 và SKP-20-734). Xe 734 sửa
 * số hiệu tàu bay UP-3739 → UP-B3739, nhưng {@code setAll} chỉ ghi mẻ của xe 734. Phiếu gộp
 * lấy số hiệu tàu bay từ mẻ đầu danh sách — mẻ của xe 731 — nên in ra UP-3739.
 *
 * <p>Chủ dự án chốt: sửa số hiệu, loại tàu, bãi đỗ, hãng bay, loại chuyến, chặng bay trên một
 * xe thì TỰ ÁP cho các xe còn lại của chuyến. Đường ghi lên mẻ xe khác là
 * {@link DataHelper#patchRefuelFlightHeader}: server nhận trước, khoá trắng là {@link #KEYS}.
 *
 * <p>Đổi hãng bay hoặc loại chuyến kéo theo đổi giá, VAT, mẫu in, tên in hoá đơn — nên các
 * khoá đó cũng nằm trong nhóm. Chỉ những khoá THỰC SỰ đổi trên mẻ của xe này mới được chép
 * sang xe khác ({@link #changedKeys}); sửa riêng đơn giá không đi qua đường này.
 */
public final class FlightHeaderFields {

    private FlightHeaderFields() {
    }

    /** Tên khoá JSON (Gson UPPER_CAMEL_CASE) của nhóm trường chuyến bay. */
    public static final Set<String> KEYS = Collections.unmodifiableSet(new LinkedHashSet<>(
            Arrays.asList(
                    "AircraftCode", "AircraftType", "ParkingLot", "RouteName",
                    // loại chuyến bay (QT/NĐ theo chặng) — KHÔNG phải loại khách hàng
                    "IsInternational",
                    // hãng bay và các trường setAirline() kéo theo
                    "AirlineId", "AirlineModel", "Currency", "Unit", "ProductName",
                    "InvoiceNameCharter",
                    // đổi hãng / loại chuyến thì giá, VAT, mẫu in tính lại theo
                    "Price", "TaxRate", "PrintTemplate")));

    /** Lý do KHÔNG áp sang một mẻ khác. {@link #NONE} nghĩa là áp được. */
    public enum Skip {
        NONE,
        /** Chính mẻ nguồn. */
        SAME_ITEM,
        /** Không chứng minh được cùng chuyến bay. */
        DIFFERENT_FLIGHT,
        /** Mẻ đó đã xuất hoá đơn — đổi lúc này lệch với chứng từ đã phát hành. */
        DOCUMENT_ISSUED,
        /** Mẻ chưa Done: xe kia còn đang ghi, đẩy bản replica lên dễ đè số của họ. */
        NOT_DONE
    }

    /** Các khoá trong {@link #KEYS} có giá trị khác nhau giữa hai bản. */
    public static Set<String> changedKeys(RefuelItemData before, RefuelItemData after) {
        Set<String> changed = new LinkedHashSet<>();
        if (before == null || after == null) return changed;
        for (String key : KEYS) {
            if (!Objects.equals(valueOf(before, key), valueOf(after, key))) changed.add(key);
        }
        return changed;
    }

    /** Chép đúng các khoá {@code keys} (phải thuộc {@link #KEYS}) từ {@code from} sang {@code to}. */
    public static void copy(RefuelItemData from, RefuelItemData to, Collection<String> keys) {
        if (from == null || to == null || keys == null) return;
        for (String key : keys) {
            switch (key) {
                case "AircraftCode": to.setAircraftCode(from.getAircraftCode()); break;
                case "AircraftType": to.setAircraftType(from.getAircraftType()); break;
                case "ParkingLot": to.setParkingLot(from.getParkingLot()); break;
                case "RouteName": to.setRouteName(from.getRouteName()); break;
                case "IsInternational": to.setInternational(from.isInternational()); break;
                case "AirlineId": to.setAirlineId(from.getAirlineId()); break;
                case "AirlineModel": to.setAirlineModel(from.getAirlineModel()); break;
                case "Currency": to.setCurrency(from.getCurrency()); break;
                case "Unit": to.setUnit(from.getUnit()); break;
                case "ProductName": to.setProductName(from.getProductName()); break;
                case "InvoiceNameCharter":
                    to.setInvoiceNameCharter(from.getInvoiceNameCharter()); break;
                case "Price": to.setPrice(from.getPrice()); break;
                case "TaxRate": to.setTaxRate(from.getTaxRate()); break;
                case "PrintTemplate": to.setPrintTemplate(from.getPrintTemplate()); break;
                default:
                    throw new IllegalArgumentException("Không thuộc nhóm trường chuyến bay: " + key);
            }
        }
    }

    /**
     * Có áp được nhóm trường chuyến bay từ {@code source} sang {@code target} không.
     *
     * <p>Cùng chuyến phải chứng minh được bằng {@code FlightId > 0} trùng nhau hoặc
     * {@code FlightUniqueId} trùng nhau — không đủ căn cứ thì KHÔNG áp.
     */
    public static Skip skipReason(RefuelItemData source, RefuelItemData target) {
        if (source == null || target == null) return Skip.DIFFERENT_FLIGHT;
        if (source.getUniqueId() != null && source.getUniqueId().equals(target.getUniqueId()))
            return Skip.SAME_ITEM;
        if (!sameFlight(source, target)) return Skip.DIFFERENT_FLIGHT;
        // Mẻ hút/trả cùng chuyến có chứng từ riêng — không kéo theo mẻ tra nạp.
        if (source.getRefuelItemType() != target.getRefuelItemType())
            return Skip.DIFFERENT_FLIGHT;
        if (target.isExported() || !isBlank(target.getInvoiceNumber()))
            return Skip.DOCUMENT_ISSUED;
        if (target.getStatus() != REFUEL_ITEM_STATUS.DONE) return Skip.NOT_DONE;
        return Skip.NONE;
    }

    public static boolean sameFlight(RefuelItemData a, RefuelItemData b) {
        if (a == null || b == null) return false;
        if (a.getFlightId() > 0 && b.getFlightId() > 0) return a.getFlightId() == b.getFlightId();
        String fa = a.getFlightUniqueId();
        String fb = b.getFlightUniqueId();
        return !isBlank(fa) && !isBlank(fb) && fa.trim().equalsIgnoreCase(fb.trim());
    }

    private static Object valueOf(RefuelItemData item, String key) {
        switch (key) {
            case "AircraftCode": return trim(item.getAircraftCode());
            case "AircraftType": return trim(item.getAircraftType());
            case "ParkingLot": return trim(item.getParkingLot());
            case "RouteName": return trim(item.getRouteName());
            case "IsInternational": return item.isInternational();
            case "AirlineId": return item.getAirlineId();
            case "AirlineModel": {
                // So theo định danh: object hãng bay được nạp lại mỗi lần mở màn hình.
                AirlineModel airline = item.getAirlineModel();
                return airline == null ? null : airline.getId();
            }
            case "Currency": return item.getCurrency();
            case "Unit": return item.getUnit();
            case "ProductName": return trim(item.getProductName());
            case "InvoiceNameCharter": return trim(item.getInvoiceNameCharter());
            case "Price": return item.getPrice();
            case "TaxRate": return item.getTaxRate();
            case "PrintTemplate": return item.getPrintTemplate();
            default:
                throw new IllegalArgumentException("Không thuộc nhóm trường chuyến bay: " + key);
        }
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
