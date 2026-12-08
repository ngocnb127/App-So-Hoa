package com.megatech.fms.model.shk;

import java.util.Date;

/** Một mẻ xuất của Số hoá kho, từ {@code GET api/shk/delivery-sessions}. */
public class ShkDeliverySession {
    private int deliverySessionId;
    private int warehouseId;
    private int dischargePortId;
    private String dischargePortName;
    private Date time;
    private Date startTime;
    private Date endTime;
    private Double grossQuality;
    private String unit;
    private Double gallon;
    private Double clockStart;
    private Double clockEnd;
    private Boolean hasDeliveryNote;
    private String certificateNo;
    private Integer tankId;
    private String tankName;
    private Integer deliveryPersonId;
    private String deliveryPersonName;
    private String deliveryPersonCode;
    private String noteTruckCode;
    private Integer usedByTruckFuelId;

    public int getDeliverySessionId() { return deliverySessionId; }
    public int getWarehouseId() { return warehouseId; }
    public int getDischargePortId() { return dischargePortId; }
    public String getDischargePortName() { return dischargePortName; }
    public Date getTime() { return time; }
    public Date getStartTime() { return startTime; }
    public Date getEndTime() { return endTime; }
    public Double getGrossQuality() { return grossQuality; }
    public String getUnit() { return unit; }
    public Double getGallon() { return gallon; }
    public Double getClockStart() { return clockStart; }
    public Double getClockEnd() { return clockEnd; }
    public Boolean getHasDeliveryNote() { return hasDeliveryNote; }
    public String getCertificateNo() { return certificateNo; }
    public Integer getTankId() { return tankId; }
    public String getTankName() { return tankName; }
    public Integer getDeliveryPersonId() { return deliveryPersonId; }
    public String getDeliveryPersonName() { return deliveryPersonName; }
    public String getDeliveryPersonCode() { return deliveryPersonCode; }
    public String getNoteTruckCode() { return noteTruckCode; }
    public Integer getUsedByTruckFuelId() { return usedByTruckFuelId; }
}
