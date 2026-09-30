package com.megatech.fms.model.shk;

/** Nhân viên kho, từ {@code GET api/shk/warehouses/{id}/staff}. */
public class ShkStaff {
    private int warehouseId;
    private int customerId;
    private String fullName;
    private String employeeCode;

    public ShkStaff() {
    }

    public ShkStaff(int customerId, String fullName, String employeeCode) {
        this.customerId = customerId;
        this.fullName = fullName;
        this.employeeCode = employeeCode;
    }

    public int getWarehouseId() { return warehouseId; }
    public int getCustomerId() { return customerId; }
    public String getFullName() { return fullName; }
    public String getEmployeeCode() { return employeeCode; }

    @Override
    public String toString() {
        return employeeCode == null || employeeCode.isEmpty()
                ? String.valueOf(fullName)
                : fullName + " (" + employeeCode + ")";
    }
}
