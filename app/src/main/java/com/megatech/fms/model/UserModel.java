package com.megatech.fms.model;

import androidx.annotation.NonNull;

public class UserModel extends BaseModel {


    private  String fullName;
    private String displayName;
    private  String name;
    /**
     * Tên đăng nhập = mã nhân viên, in dưới chữ ký SKYPEC. {@code api/users} chưa trả trường
     * này (đo 2026-09-30) — có thì app dùng ngay, chưa có thì phiếu chỉ in họ tên.
     */
    private String userName;

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }


    public void setId(int id) {
        this.id = id;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    @NonNull
    @Override
    public String toString() {
        return name;
    }

}
