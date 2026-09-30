package com.megatech.fms.model.shk;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Kho Số hoá kho kèm họng xuất và bể, từ {@code GET api/shk/warehouses}. */
public class ShkWarehouse {

    public static class DischargePort {
        private int dischargePortId;
        private String dischargePortName;
        private Boolean isActive;
        private String unit;

        public int getDischargePortId() { return dischargePortId; }
        public String getDischargePortName() { return dischargePortName; }
        public boolean isActive() { return isActive == null || isActive; }
        public String getUnit() { return unit; }

        /** Hiện trong Spinner. */
        @Override
        public String toString() { return dischargePortName; }
    }

    public static class Tank {
        private int tankId;
        private int warehouseId;
        private String tankName;
        private String tankCode;
        private Integer tankNumber;
        private Boolean isActive;
        /**
         * Phiếu hoá nghiệm mới nhất của bể: trong {@code prefill.Tanks} là TẠI GIỜ XUẤT MẺ, trong
         * {@code api/shk/warehouses} là HIỆN TẠI. {@code null} khi bể chưa được SHK gán mã nhiên
         * liệu nên chưa có phiếu (khoảng 1/3 số bể).
         */
        private Integer latestReportId;
        private String latestReportNo;
        private Date latestReportDate;

        public int getTankId() { return tankId; }
        public int getWarehouseId() { return warehouseId; }
        public String getTankName() { return tankName; }
        public String getTankCode() { return tankCode; }
        public boolean isActive() { return isActive == null || isActive; }
        public Integer getLatestReportId() { return latestReportId; }
        public String getLatestReportNo() { return latestReportNo; }
        public Date getLatestReportDate() { return latestReportDate; }

        @Override
        public String toString() { return tankName; }
    }

    private int warehouseId;
    private String warehouseCode;
    private String warehouseName;
    private List<DischargePort> dischargePorts;
    private List<Tank> tanks;

    public int getWarehouseId() { return warehouseId; }
    public String getWarehouseCode() { return warehouseCode; }
    public String getWarehouseName() { return warehouseName; }

    /** Chỉ họng đang hoạt động. */
    public List<DischargePort> getActivePorts() {
        List<DischargePort> out = new ArrayList<>();
        if (dischargePorts != null)
            for (DischargePort p : dischargePorts)
                if (p.isActive()) out.add(p);
        return out;
    }

    /** Chỉ bể đang hoạt động. */
    public List<Tank> getActiveTanks() {
        List<Tank> out = new ArrayList<>();
        if (tanks != null)
            for (Tank t : tanks)
                if (t.isActive()) out.add(t);
        return out;
    }

    @Override
    public String toString() {
        return warehouseCode + " – " + warehouseName;
    }
}
