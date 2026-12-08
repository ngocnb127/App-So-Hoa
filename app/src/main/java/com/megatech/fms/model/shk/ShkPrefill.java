package com.megatech.fms.model.shk;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Kết quả {@code GET api/bm2502/prefill}.
 *
 * <p>{@code Form} đọc vào lớp riêng chứ không vào {@code TruckFuelModel}: constructor của
 * {@code TruckFuelModel} tự điền xe, giờ… từ app, và mọi trường server để null phải giữ được
 * là null để biết cái gì kho không có.
 */
public class ShkPrefill {

    public static class Form {
        private Integer deliverySessionId;
        private Double amount;
        @com.google.gson.annotations.SerializedName(value = "QCNo", alternate = {"QcNo"})
        private String qcNo;
        private String tankNo;
        private Integer shkWarehouseId;
        private Integer shkDischargePortId;
        private Integer shkTankId;
        private Integer shkDeliveryPersonId;
        private String shkDeliveryPersonName;
        private String shkDeliveryPersonCode;
        private Date startTime;
        private Date endTime;
        private Double accumulateRefuelAmount;
        private Double truckMeterEnd;
        private Double shkClockEnd;
        /** Số niêm chì gợi ý (SHK: số niêm gần nhất của kho + 1); null = không gợi ý. */
        private String sealNumber;
        /** Id phiếu hoá nghiệm khớp QCNo của mẻ. */
        private Integer shkReportId;

        public Integer getDeliverySessionId() { return deliverySessionId; }
        public Double getAmount() { return amount; }
        public String getQcNo() { return qcNo; }
        public String getTankNo() { return tankNo; }
        public Integer getShkWarehouseId() { return shkWarehouseId; }
        public Integer getShkDischargePortId() { return shkDischargePortId; }
        public Integer getShkTankId() { return shkTankId; }
        public Integer getShkDeliveryPersonId() { return shkDeliveryPersonId; }
        public String getShkDeliveryPersonName() { return shkDeliveryPersonName; }
        public String getShkDeliveryPersonCode() { return shkDeliveryPersonCode; }
        public Date getStartTime() { return startTime; }
        public Date getEndTime() { return endTime; }
        public Double getAccumulateRefuelAmount() { return accumulateRefuelAmount; }
        public Double getTruckMeterEnd() { return truckMeterEnd; }
        public Double getShkClockEnd() { return shkClockEnd; }
        public String getSealNumber() { return sealNumber; }
        public Integer getShkReportId() { return shkReportId; }
    }

    public static class Warning {
        private String code;
        private String message;

        public Warning() {
        }

        public Warning(String code, String message) {
            this.code = code;
            this.message = message;
        }

        public String getCode() { return code; }
        public String getMessage() { return message; }
    }

    /** Đồng hồ xe tra nạp do server tính (đặc tả mục 4, {@code Bm2502Meter}). */
    public static class Meter {
        private String meterUnit;
        private Double baseline;
        private Double currentMeter;
        private Double dispensedByMeter;
        private String suggestedSource;

        public Meter() {
        }

        public Meter(String meterUnit, Double baseline, Double currentMeter) {
            this.meterUnit = meterUnit;
            this.baseline = baseline;
            this.currentMeter = currentMeter;
        }

        /** {@code GAL} hoặc {@code L}. */
        public String getMeterUnit() { return meterUnit; }
        /** Số đồng hồ kết thúc ở phiếu BM2502 trước của xe. */
        public Double getBaseline() { return baseline; }
        /** Số đồng hồ kết thúc hiện tại của xe (lần tra nạp gần nhất). */
        public Double getCurrentMeter() { return currentMeter; }
        public Double getDispensedByMeter() { return dispensedByMeter; }
        public String getSuggestedSource() { return suggestedSource; }
    }

    private int truckId;
    private String truckCode;
    private Date time;
    private Form form;
    private ShkDeliverySession session;
    private List<Warning> warnings;
    private Meter meter;
    /**
     * Số đồng hồ kết thúc ở phiếu BM2502 trước, đọc từ máy (không phải JSON của server): phiếu
     * trước có thể còn chờ đồng bộ nên server chưa biết.
     */
    private transient Double localBaseline;
    /**
     * Bể của kho, mỗi bể kèm phiếu hoá nghiệm mới nhất TẠI GIỜ XUẤT MẺ. Đã chọn mẻ thì chọn bể
     * trong danh sách này, không dùng {@code api/shk/warehouses}: phiếu tại giờ xuất trùng số
     * kho đã dùng 91%, phiếu "mới nhất hiện tại" chỉ trùng 3% (đặc tả mục 6.3).
     */
    private List<ShkWarehouse.Tank> tanks;

    public int getTruckId() { return truckId; }
    public String getTruckCode() { return truckCode; }
    public Form getForm() { return form; }
    public ShkDeliverySession getSession() { return session; }
    public Meter getMeter() { return meter; }
    public Double getLocalBaseline() { return localBaseline; }
    public void setLocalBaseline(Double localBaseline) { this.localBaseline = localBaseline; }

    /** Bể đang hoạt động; rỗng khi server chưa có bản trả {@code Tanks}. */
    public List<ShkWarehouse.Tank> getTanks() {
        List<ShkWarehouse.Tank> out = new ArrayList<>();
        if (tanks != null)
            for (ShkWarehouse.Tank t : tanks)
                if (t != null && t.isActive()) out.add(t);
        return out;
    }

    public List<Warning> getWarnings() {
        return warnings != null ? warnings : new ArrayList<>();
    }
}
