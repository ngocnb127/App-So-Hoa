package com.megatech.fms.model;

import static com.megatech.fms.model.RefuelItemData.GALLON_TO_LITTER;

import android.util.Log;
import android.widget.Toast;

import com.megatech.fms.BuildConfig;
import com.megatech.fms.FMSApplication;
import com.megatech.fms.enums.RETURN_UNIT;
import com.megatech.fms.exceptions.InvalidRefuelTimeException;
import com.megatech.fms.helpers.DateUtils;
import com.megatech.fms.helpers.Logger;

import java.time.Year;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

public class ReceiptModel extends BaseModel {

    /** Khoảng nhiệt độ thực tế được phép nhập và xuất phiếu (°C). */
    public static final double MIN_TEMPERATURE = 10;
    public static final double MAX_TEMPERATURE = 40;

    public static boolean isValidTemperature(double t) {
        return t >= MIN_TEMPERATURE && t <= MAX_TEMPERATURE;
    }

    public static ReceiptModel createReceipt(List<RefuelItemData> refuels) {
        return createReceipt(refuels,null, false, null,false);
    }
    public static ReceiptModel createReceipt(List<RefuelItemData> refuels, String oldNumber, boolean createNew) {
        return createReceipt(refuels, null, false,oldNumber, createNew);
    }

    private static final String TAG = "ReceiptNum";

    /** Gom kho+xe+ngày+giờ+lần thành 1 khối base36 8 ký tự (mốc 2026-01-01). */
    static String genReceiptNumber(String receiptCode, Date endTime, int lan) {
        int kho, xe;
        try {
            kho = Integer.parseInt(receiptCode.substring(0, 2));   // "39"
            xe  = Integer.parseInt(receiptCode.substring(2, 4));   // "05"
        } catch (Exception e) {
            Log.e(TAG, "receiptCode sai định dạng (cần 4 số kho+xe): " + receiptCode, e);
            kho = 0; xe = 0;
        }
        if (lan < 1) lan = 1;
        if (lan > 10) lan = 10;

        Calendar c = Calendar.getInstance();
        c.setTime(endTime);
        Calendar epoch = new GregorianCalendar(c.getTimeZone());   // cùng múi giờ -> đúng ngày local
        epoch.clear();
        epoch.set(2026, Calendar.JANUARY, 1);
        long day = (c.getTimeInMillis() - epoch.getTimeInMillis()) / 86400000L;
        if (day < 0) { Log.e(TAG, "endTime trước 2026: " + endTime); day = 0; }
        int minute = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);

        long n = day;                      // ngày = trường ngoài cùng (không giới hạn)
        n = n * 1440 + minute;
        n = n * 43 + (kho - 1);            // kho 1..43
        n = n * 99 + (xe  - 1);            // xe  1..99
        n = n * 10 + (lan - 1);            // lần 1..10

        String code = Long.toString(n, 36).toUpperCase();
        while (code.length() < 8) code = "0" + code;   // cố định 8 ký tự
        return code;
    }

    /** Giải mã -> [kho, xe, epochDay(số ngày từ 2026-01-01), giờ, phút, lần] */
    static long[] decodeReceiptNumber(String number) {
        String s = number.endsWith("HT") ? number.substring(0, number.length() - 2) : number;
        long n = Long.parseLong(s, 36);
        int lan = (int)(n % 10) + 1; n /= 10;
        int xe  = (int)(n % 99) + 1; n /= 99;
        int kho = (int)(n % 43) + 1; n /= 43;
        int minute = (int)(n % 1440); n /= 1440;
        long day = n;
        return new long[]{ kho, xe, day, minute / 60, minute % 60, lan };
    }

    private static String appendNumericSuffix(String number, int suffix) {
        String suffixText = String.valueOf(suffix);
        if (number.endsWith("HT")) {
            return number.substring(0, number.length() - 2) + suffixText + "HT";
        }
        return number + suffixText;
    }

    /**
     * Bảo đảm số phiếu không trùng database local. Khi needNewNumber=true,
     * luôn thêm hậu tố số ngay cả khi số cơ sở chưa tồn tại.
     */
    private static String ensureUniqueLocalNumber(String number, boolean needNewNumber) {
        if (number == null || number.isEmpty()) return number;

        FutureTask<String> numberTask = new FutureTask<>(() -> {
            boolean exists = FMSApplication.getApplication().getRepository()
                    .receiptNumberExists(number);
            if (!needNewNumber && !exists) return number;

            int suffix = 0;
            String candidate;
            do {
                candidate = appendNumericSuffix(number, suffix++);
            } while (FMSApplication.getApplication().getRepository()
                    .receiptNumberExists(candidate));
            return candidate;
        });
        new Thread(numberTask, "Receipt-Number-Check").start();
        try {
            return numberTask.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Không thể kiểm tra số phiếu do tác vụ bị gián đoạn", ex);
        } catch (ExecutionException ex) {
            throw new IllegalStateException("Không thể kiểm tra số phiếu trong database local", ex);
        }
    }

    public static ReceiptModel createReceipt(List<RefuelItemData> refuels, String[] replacedReceipts, boolean isReturn, String oldNumber, boolean createNew) {
        if (refuels == null || refuels.isEmpty())
            throw new InvalidRefuelTimeException("Chưa chọn mẻ để tạo phiếu");

        // =================================================
        // 🔴 VALIDATE TIME CHO TỪNG REFUEL ITEM (>= 3 PHÚT)
        // =================================================
        Set<Double> densitySet = new HashSet<>();
        boolean hasDensityWarning = false;
        boolean isSpecialAirline = false;
        for (RefuelItemData item : refuels) {

            Date start = item.getStartTime();
            Date end   = item.getEndTime();

            if (start == null || end == null) {
                throw buildItemException(
                        item,
                        "thiếu thời gian bắt đầu hoặc kết thúc"
                );
            }

            long diffMs = end.getTime() - start.getTime();
            long diffMinutes = diffMs / (60 * 1000);

            if (diffMinutes < 0) {
                throw buildItemException(
                        item,
                        "thời gian kết thúc nhỏ hơn thời gian bắt đầu (" +
                                DateUtils.formatDate(start, "HH:mm:ss dd/MM/yyyy") + " -> " +
                                DateUtils.formatDate(end, "HH:mm:ss dd/MM/yyyy") + ")"
                );
            }

            if (diffMinutes > 180) {
                throw buildItemException(
                        item,
                        "thời gian tra nạp quá dài: " + diffMinutes + " phút, tối đa cho phép 180 phút"
                );
            }

            double temp = item.getManualTemperature();
            if (!isValidTemperature(temp)) {
                throw buildItemException(
                        item,
                        String.format(Locale.US,
                                "nhiệt độ %.1f°C không hợp lệ, chỉ cho phép từ %.0f°C đến %.0f°C",
                                temp, MIN_TEMPERATURE, MAX_TEMPERATURE)
                );
            }

            if (item.getAircraftCode() == null || item.getAircraftCode().trim().isEmpty()) {
                throw buildItemException(
                        item,
                        "số hiệu tàu bay không được để trống"
                );
            }

            if (item.getAircraftType() == null || item.getAircraftType().trim().isEmpty()) {
                throw buildItemException(
                        item,
                        "loại tàu bay không được để trống"
                );
            }

            String routeName = item.getRouteName();
            if (routeName == null || routeName.trim().isEmpty()) {
                throw buildItemException(
                        item,
                        "chặng bay không được để trống"
                );
            }

            routeName = routeName.trim().toUpperCase();

            // Phải có dạng như HAN-SGN hoặc HAN-VVGL
            if (!routeName.matches("^[A-Z]{3}-[A-Z0-9]{3,}$")) {
                throw new InvalidRefuelTimeException(
                        "Chặng bay không hợp lệ. Định dạng phải như HAN-SGN hoặc HAN-VVGL"
                );
            }

            // =================================================
            // 🔴 VALIDATE DENSITY
            // =================================================
            Double density = item.getDensity();

            if (density == null || density < 0.72 || density > 0.86) {
                throw new InvalidRefuelTimeException(
                        "Density phải nằm trong khoảng 0.72 đến 0.86"
                );
            }

            densitySet.add(density);

            // check airline đặc biệt
            int airlineId = item.getAirlineId();
            if (airlineId == 1 || airlineId == 3 || airlineId == 476
                    || airlineId == 489 || airlineId == 497) {
                isSpecialAirline = true;
            }

        }

        // =================================================
        // 🔴 CHECK DENSITY KHÁC NHAU (CHỈ CẢNH BÁO)
        // =================================================
        if (isSpecialAirline && densitySet.size() > 1) {
            hasDensityWarning = true;
        }

        // =================================================
        // ⬇️ TỪ ĐÂY TRỞ ĐI MỚI ĐƯỢC PHÉP TẠO RECEIPT
        // =================================================


        ReceiptModel model = null;

        TruckModel  setting  = FMSApplication.getApplication().getSetting();

        String receiptCode = setting.getReceiptCode();
        int receiptCount = setting.getReceiptCount();
        receiptCount ++;




        if (refuels.size() > 0) {
            RefuelItemData refuel = refuels.get(0);

            // CHỈ quyết định có cần số mới — chưa sinh vội (cần endTime)
            String existing = refuel.getReceiptNumber();
            boolean needNewNumber = (existing == null || existing.isEmpty()
                    || (refuel.getReceiptCount() > 0 && createNew));

            String data = gson.toJson(refuel);
            model = gson.fromJson(data, ReceiptModel.class);
            model.uniqueId = UUID.randomUUID().toString();
            model.setId(0);
            model.setLocalId(0);
            model.setReplaceNumber(oldNumber);
            model.setReplacedId(replacedReceipts);
            model.setGallon(0);
            model.setVolume(0);
            model.setWeight(0);
            model.setSignType(1);
            model.isFHS = BuildConfig.FHS;
            model.isThermal = BuildConfig.THERMAL_PRINTER;
            model.setRefuelMethod(model.isFHS ? REFUEL_METHOD.FHS : REFUEL_METHOD.REFUELER);
            model.customerId = refuel.getAirlineId();
            AirlineModel airline = refuel.getAirlineModel();
            if (airline == null)
                throw buildItemException(refuel, "thiếu thông tin hãng bay");
            model.customerName = trimToEmpty(refuel.getInvoiceNameCharter());
            if (model.customerName.isEmpty())
                model.customerName = trimToEmpty(airline.getName());
            model.customerCode = trimToEmpty(airline.getCode());
            model.customerAddress = trimToEmpty(airline.getAddress());
            model.taxCode = trimToEmpty(airline.getTaxCode());
            model.customerType = airline.isInternational() ? 1 : 0;
            model.productName = trimToEmpty(airline.getProductName());
            model.isReturn = isReturn;
            model.setFlightType(refuel.isInternational() ? 1 : 0);

            for (RefuelItemData item : refuels) {
                if (item.getProductId() == 6) {
                    model.setProductId(item.getProductId());
                    model.setPName(item.getPName());
                    model.setPCode(item.getPCode());
                    break;
                }
            }

            if (refuel.getWeightNote() != null && !refuel.getWeightNote().isEmpty()) {
                try {
                    model.techLog = Double.parseDouble(refuel.getWeightNote());
                } catch (NumberFormatException ex) {
                    Logger.appendLog("RECEIPT", "Bỏ qua TechLog không phải số uid="
                            + refuel.getUniqueId());
                }
            }

            int id = 0;
            for (RefuelItemData itemData : refuels) {
                addItem(model, itemData);
                if (itemData.getStartTime().compareTo(model.getStartTime()) < 0)
                    model.setStartTime(itemData.getStartTime());
                if (itemData.getEndTime().compareTo(model.getEndTime()) > 0)
                    model.setEndTime(itemData.getEndTime());
                id = Math.max(id, itemData.getId());
            }

            model.setDate(model.getEndTime());

            // ===== SINH SỐ PHIẾU: endTime đã chốt, model đã có =====
            String number;
            if (oldNumber != null && !createNew) {
                number = oldNumber;                 // tái sử dụng
                model.setReuse(true);
            } else if (!needNewNumber) {
                number = existing;                  // giữ số đã có
            }  else {
            int lan = Math.min(10, Math.max(1, refuel.getReceiptCount() + 1));
            number = genReceiptNumber(receiptCode, model.getEndTime(), lan);  // 8 ký tự
        }
        if (model.isReturn) number += "HT";
        number = ensureUniqueLocalNumber(number, needNewNumber);
        model.setNumber(number);
        }

        return model;
    }

    private static void addItem(ReceiptModel model, RefuelItemData itemData) {
        if (model.items == null)
            model.items = new ArrayList<>();

        if (!model.isReturn || itemData.getReturnAmount() > 0) {
            ReceiptItemModel itemModel = gson.fromJson(itemData.toJson(), ReceiptItemModel.class);

            // GALLON là số duy nhất đo được từ đồng hồ; số lít và khối lượng đều là dẫn xuất
            // của nó. Dựng phiếu là lần cuối cùng còn chặn được một con số sai trước khi nó
            // ra tờ giấy, nên cả hai đều được tính lại từ gallon tại đây.
            //
            // Sửa trên DÒNG CHỨNG TỪ, không gọi reconcileVolume() trên source: source có thể
            // là snapshot authoritative của xe khác và phải giữ nguyên cả trong RAM.
            //
            // Phải chụp số đang có TRƯỚC khi chạm vào, vì setVolume()/setDensity() của dòng in
            // tự tính lại khối lượng — đọc sau đó thì không còn biết dữ liệu vào là gì.
            double rawVolume = itemModel.getVolume();
            double density = itemData.getDensity();
            double derivedVolume = itemData.getVolume();
            double derivedWeight = itemData.getWeight();

            // RefuelItemData KHÔNG có field weight, nên khối lượng "đang có" không nằm trong
            // JSON mà chỉ tồn tại gián tiếp qua số lít cũ. So bằng đúng công thức dòng in
            // dùng, nếu không thì lấy 0 ra so và lần nào cũng báo sai.
            double rawWeight = Math.round(rawVolume * density);

            // Khớp thì im lặng: đây là đường đi bình thường của mọi phiếu, ghi log ở đây chỉ
            // làm trôi mất những dòng đáng chú ý.
            if (Math.abs(rawVolume - derivedVolume)
                    > RefuelItemData.VOLUME_TOLERANCE_LITTER) {
                Logger.appendLog("VOLUME_MISMATCH", String.format(java.util.Locale.US,
                        "dựng phiếu uid=%s gallon=%.0f volume_in=%.0f volume_calc=%.0f"
                                + " -> chỉ sửa dòng in",
                        itemData.getUniqueId(), itemData.getRealAmount(),
                        rawVolume, derivedVolume));
            }
            if (Math.abs(rawWeight - derivedWeight)
                    > RefuelItemData.WEIGHT_TOLERANCE_KG) {
                Logger.appendLog("WEIGHT_MISMATCH", String.format(java.util.Locale.US,
                        "dựng phiếu uid=%s gallon=%.0f density=%.4f weight_in=%.0f"
                                + " weight_calc=%.0f -> chỉ sửa dòng in",
                        itemData.getUniqueId(), itemData.getRealAmount(), density,
                        rawWeight, derivedWeight));
            }

            itemModel.setVolume(derivedVolume);
            itemModel.setRefuelItemId(itemData.getUniqueId());
            itemModel.setRefuelId(itemData.getId());
            itemModel.setTemperature(itemData.getManualTemperature());
            itemModel.setQualityNo(itemData.getQualityNo());
            // Đặt sau setVolume(): setVolume() cũng tự tính khối lượng, nhưng theo density của
            // DÒNG IN. Đặt lại tường minh để nguồn của cả hai số chắc chắn là cùng một mẻ.
            itemModel.setWeight(derivedWeight);
            itemModel.setDriverId(itemData.getDriverId());
            itemModel.setOperatorId(itemData.getOperatorId());
            if (itemData.getReturnAmount() > 0) {

                double returnA = itemData.getReturnAmount();
                double returnV = Math.round(returnA / itemData.getDensity());
                double returnG = Math.round(returnV / RefuelItemData.GALLON_TO_LITTER);
                RETURN_UNIT unit = itemData.getReturnUnit();
                if (unit == RETURN_UNIT.GALLON)
                {
                    returnG = itemData.getReturnAmount();
                }
                returnV = Math.round(returnG * GALLON_TO_LITTER);
                returnA = Math.round(returnV * itemData.getDensity());


                if (model.isReturn) {
                    itemModel.setGallon(returnG);
                    itemModel.setVolume(returnV);
                    //itemModel.setWeight(returnA);
                    itemModel.setEndNumber(itemModel.getStartNumber() + itemModel.getGallon());
                    model.setReturnAmount(model.getReturnAmount() + returnA);
                } else {
                    itemModel.setGallon(itemModel.getGallon() - returnG);
                    itemModel.setVolume(itemModel.getVolume() - returnV);
                    //itemModel.setWeight(itemModel.getWeight() - returnA);
                    itemModel.setStartNumber(itemModel.getStartNumber() + returnG);
                }

            }

            model.setGallon(model.getGallon() + itemModel.getGallon());
            model.setVolume(model.getVolume() + itemModel.getVolume());
            model.setWeight(model.getWeight() + itemModel.getWeight());
            //model.setReturnAmount(model.getReturnAmount() + itemModel.getReturnAmount());


            // Hai số đã được ghi vào mẻ ngay lúc tra nạp nên in lại lúc nào cũng có,
            // không phải hỏi lại thiết bị.
            if (isBlank(model.getDeviceSaleNumber()) && !isBlank(itemData.getSaleNumber()))
                model.setDeviceSaleNumber(itemData.getSaleNumber().trim());

            if (isBlank(model.getDeviceTicketNumber()) && !isBlank(itemData.getTicketNumber()))
                model.setDeviceTicketNumber(itemData.getTicketNumber().trim());

            model.items.add(itemModel);
        }
    }

    /**
     * Những gì đã đổi giữa phiếu đã in ({@code printed}, đọc từ DB) và phiếu dựng lại từ dữ
     * liệu mẻ hiện tại ({@code current}). Rỗng = in lại bản đã lưu vẫn đúng với giấy.
     *
     * <p>"Chỉ In lại phiếu" in nguyên JSON đã lưu lúc in lần đầu. Người dùng sửa tỉ trọng rồi
     * bấm nút đó thì ra đúng tờ cũ — phản hồi thật từ hiện trường. Hàm này cho nút đó biết
     * khi nào bản lưu đã cũ. So bằng {@code current} dựng qua {@link #createReceipt} chứ không
     * so thẳng với mẻ, để hai bên đi qua cùng phép tính (hàng trả, lít/Kg dẫn xuất).
     */
    public static List<String> describeChangesSince(ReceiptModel printed, ReceiptModel current) {
        List<String> changes = new ArrayList<>();
        if (printed == null || current == null) return changes;

        addTextChange(changes, "", "Số hiệu tàu bay",
                printed.getAircraftCode(), current.getAircraftCode());
        addTextChange(changes, "", "Chặng bay", printed.getRouteName(), current.getRouteName());

        List<ReceiptItemModel> before = printed.getItems() == null
                ? new ArrayList<>() : printed.getItems();
        List<ReceiptItemModel> after = current.getItems() == null
                ? new ArrayList<>() : current.getItems();

        for (ReceiptItemModel old : before) {
            ReceiptItemModel now = findItem(after, old.getRefuelItemId());
            String who = "Xe " + trimToEmpty(old.getTruckNo()) + ": ";
            if (now == null) {
                changes.add(who + "mẻ không còn trong phiếu");
                continue;
            }
            addNumberChange(changes, who, "tỉ trọng", "%.4f",
                    old.getDensity(), now.getDensity(), 0.00005);
            addNumberChange(changes, who, "nhiệt độ", "%.1f",
                    old.getTemperature(), now.getTemperature(), 0.05);
            addNumberChange(changes, who, "Gallon", "%.0f", old.getGallon(), now.getGallon(), 0.5);
            addNumberChange(changes, who, "Lít", "%.0f", old.getVolume(), now.getVolume(), 0.5);
            addNumberChange(changes, who, "Kg", "%.0f", old.getWeight(), now.getWeight(), 0.5);
            addNumberChange(changes, who, "đồng hồ đầu", "%.0f",
                    old.getStartNumber(), now.getStartNumber(), 0.5);
            addNumberChange(changes, who, "đồng hồ cuối", "%.0f",
                    old.getEndNumber(), now.getEndNumber(), 0.5);
            addTextChange(changes, who, "số phiếu chất lượng",
                    old.getQualityNo(), now.getQualityNo());
        }
        for (ReceiptItemModel now : after) {
            if (findItem(before, now.getRefuelItemId()) == null)
                changes.add("Xe " + trimToEmpty(now.getTruckNo()) + ": mẻ mới thêm vào phiếu");
        }
        return changes;
    }

    private static ReceiptItemModel findItem(List<ReceiptItemModel> items, String refuelItemId) {
        for (ReceiptItemModel item : items)
            if (refuelItemId != null && refuelItemId.equals(item.getRefuelItemId())) return item;
        return null;
    }

    private static void addNumberChange(List<String> changes, String who, String label,
                                        String format, double before, double after,
                                        double tolerance) {
        if (Math.abs(before - after) <= tolerance) return;
        changes.add(who + label + " " + String.format(Locale.US, format, before)
                + " → " + String.format(Locale.US, format, after));
    }

    private static void addTextChange(List<String> changes, String who, String label,
                                      String before, String after) {
        String b = trimToEmpty(before);
        String a = trimToEmpty(after);
        if (b.equalsIgnoreCase(a)) return;
        changes.add(who + label + " " + b + " → " + a);
    }

    public String createPrintText() {


        String LS_18 = new String(new char[]{27, 51, 18});
        String LS_24 = new String(new char[]{27, 51, 24});
        String LS_DEFAULT = new String(new char[]{27, 50});
        StringBuilder builder = new StringBuilder();
        builder.append("The Seller: " + user.getInvoiceName() + "\n");
        builder.append("Tax code: " + user.getTaxCode() + "\n");
        builder.append("Address: " + user.getAddress() + "\n");
        builder.append("------------------------------------------------------------------\n");
        builder.append("                    FUEL DELIVERY RECEIPT                         \n");
        builder.append("                    Phiếu Giao Nhiên Liệu                         \n");
        builder.append("------------------------------------------------------------------\n");
        builder.append(String.format("No.: %-15s            (%s)\n", this.number, DateUtils.formatDate(this.date, "dd/MM/yyyy")));
        builder.append(LS_18);
        builder.append(String.format("Buyer: %s\n", this.customerName));
        builder.append(LS_DEFAULT);
        builder.append("\n");
        builder.append(String.format("A/C Type         : %-16s A/C reg     : %s\n", this.aircraftType, this.aircraftCode));
        builder.append(String.format("Flight No.       : %-16s Route       : %s\n", this.flightCode, this.routeName));
        builder.append(String.format("Cert No.         : %-16s Product Name: %s\n", this.qualityNo, (this.pCode == null ? "JET A-1" : this.pCode)));
        builder.append(String.format("Start Time       : %-16s End Time    : %s\n", DateUtils.formatDate(this.startTime, "HH:mm dd/MM/yyyy"), DateUtils.formatDate(this.endTime, "HH:mm dd/MM/yyyy")));
        builder.append("Refueling Method : " + (isFHS ? "FHS" : "Refueler") + "\n");
        builder.append("------------------------------------------------------------------\n");
        builder.append("| # |  Refueler No.     |   Temp.   |   USG  |  Lit |    Kg   |\n");
        builder.append(LS_18);
        builder.append("|   | Start/End Meter   | Density   |        |         |         |\n");
        builder.append(LS_DEFAULT);
        builder.append("------------------------------------------------------------------\n");
        int i = 1;
        for (ReceiptItemModel itemModel : this.items) {
            builder.append(String.format("|%2d |%-19s|%8.2f oC|%8.0f|%9.0f|%9.0f|\n", i++, itemModel.getTruckNo(), itemModel.getTemperature(), itemModel.getGallon(), itemModel.getVolume(), itemModel.getWeight()));
            builder.append(LS_18);
            builder.append(String.format("|   |%9.0f/%-9.0f|%6.4f kg/l|        |         |         |\n", itemModel.getStartNumber(), itemModel.getEndNumber(), itemModel.getDensity()));
            builder.append(LS_DEFAULT);
            builder.append("------------------------------------------------------------------\n");
        }
        builder.append(LS_18);
        builder.append(String.format("|   | Total                         |%8.0f|%9.0f|%9.0f|\n", this.gallon, this.volume, this.weight));
        builder.append(LS_DEFAULT);
        builder.append("------------------------------------------------------------------\n");
        builder.append("           Buyer                            Seller        \n");
        builder.append("  (Signature and full name)      (Signature and full name)     \n");
        appendDotMatrixSellerIdentity(builder, sellerFullName, sellerEmployeeCode);
        return builder.toString();

    }

    UserInfo user = FMSApplication.getApplication().getUser();

    /**
     * Người đăng nhập lúc TẠO phiếu — người bán ký trên phiếu.
     *
     * <p>Lưu cùng phiếu trong máy (JSON "User") nên in lại vẫn ra đúng người tạo, kể cả khi
     * người khác đang đăng nhập và in hộ. {@code null} hoặc {@code userId <= 0} là không rõ.
     */
    public UserInfo getCreator() {
        return user;
    }

    public void setCreator(UserInfo creator) {
        if (creator != null) user = creator;
    }

    /**
     * Người ký bán được chọn khi tài khoản đăng nhập không phải lái xe/thợ bơm của mẻ (xem
     * {@code SellerSignerPolicy}). Ghi vào khối "User" — server lấy khối này làm
     * {@code CreatorUserId}, nên in lại ở máy khác vẫn ra đúng người ký. Tên công ty/MST/địa
     * chỉ ở đầu phiếu giữ theo tài khoản đăng nhập.
     */
    public void setSellerAccount(int userId, String userName) {
        UserInfo company = user == null ? new UserInfo() : user;
        user = new UserInfo(userId, userName == null ? "" : userName, "", 0,
                company.getAirport(), company.getAddress(), company.getTaxCode(),
                company.getInvoiceName(), company.getAirportId());
    }

    /**
     * Phiếu tải từ server không có khối "User", nên Gson để nguyên giá trị khởi tạo của
     * {@link #user} — tức người ĐANG đăng nhập. In như vậy là ghi tên người in hộ vào ô người
     * bán. Bỏ danh tính, chỉ giữ tên công ty/MST/địa chỉ cho phần đầu phiếu; người tạo thật
     * lấy từ {@code CreatorUserId/UserName/FullName} server trả.
     */
    public void forgetCreator() {
        UserInfo company = user == null ? new UserInfo() : user;
        user = new UserInfo(0, "", "", 0, company.getAirport(), company.getAddress(),
                company.getTaxCode(), company.getInvoiceName(), company.getAirportId());
    }

    TruckModel setting = FMSApplication.getApplication().getSetting();
    /** Chiều cao ảnh chữ ký khi nạp vào máy in (xem ZebraWorker.storeImage). */
    private static final int SIGNATURE_HEIGHT = 200;

    /** 1 cm ở 203 dpi ≈ 80 dot. */
    private static final int ONE_CM_DOTS = 80;

    /**
     * Độ đậm cộng thêm cho đầu in nhiệt, thang ^MD của ZPL (-30..30).
     *
     * <p>Phiếu trước đây không gửi một lệnh chất lượng in nào, nên hoàn toàn phụ thuộc vào
     * cấu hình còn lưu trong từng máy in. Máy mới, máy vừa reset hay máy đổi loại giấy sẽ in
     * nhạt mà không ai chỉnh được từ app. Cộng thêm ở mức vừa: đậm quá thì mực loang, nét
     * dính vào nhau và đầu in nhanh hỏng.
     */
    private static final int PRINT_DARKNESS_BOOST = 14;

    /**
     * Tốc độ in, đơn vị inch/giây (lệnh ^PR).
     *
     * <p>In chậm thì mỗi chấm được nung lâu hơn nên nét đen và sắc hơn. Phiếu chỉ dài vài
     * chục cm, chậm hơn một nhịp không ai thấy, nhưng khác biệt trên giấy thì thấy rõ.
     */
    private static final int PRINT_SPEED_IPS = 1;

    /**
     * In đậm toàn phiếu bằng cách đắp mỗi trường thêm một lần, lệch 1 dot.
     *
     * <p>ZPL không có thuộc tính đậm cho font TrueType, và máy in chỉ nạp sẵn OPENSANS-RE
     * (nét thường) — không có file nét đậm để trỏ tới. Cách duy nhất còn lại là in chồng:
     * cùng một trường in hai lần, lần sau lệch ngang 1 dot, nên nét dày thêm đúng một chấm.
     * Đây là kỹ thuật tiêu chuẩn cho máy in nhiệt, khác hẳn việc phóng to cỡ chữ vì toạ độ
     * và chiều rộng ô chữ giữ nguyên — bố cục không xê dịch.
     *
     * <p>Trường ảnh (^XG: chữ ký) bị loại trừ: in chồng lệch 1 dot lên ảnh bitmap chỉ làm
     * nét chữ ký nhoè ra chứ không đậm thêm.
     *
     * <p>Đường kẻ (^GB) vẫn được đắp — dày thêm 1 dot là đúng mong muốn.
     */
    public static String emboldenFields(String zpl) {
        if (zpl == null || zpl.isEmpty()) return zpl;

        StringBuilder out = new StringBuilder(zpl.length() * 2);
        int cursor = 0;
        while (true) {
            int start = zpl.indexOf("^FO", cursor);
            if (start < 0) break;
            int close = zpl.indexOf("^FS", start);
            if (close < 0) break;
            int end = close + 3;

            String field = zpl.substring(start, end);
            out.append(zpl, cursor, end);

            String shifted = shiftFieldOrigin(field);
            if (shifted != null) out.append(shifted);

            cursor = end;
        }
        out.append(zpl, cursor, zpl.length());
        return out.toString();
    }

    /**
     * Chép một trường sang toạ độ x + 1.
     *
     * @return bản đã dịch, hoặc {@code null} nếu không nên in chồng trường này.
     */
    private static String shiftFieldOrigin(String field) {
        if (field.contains("^XG")) return null;      // ảnh: xem emboldenFields

        int comma = field.indexOf(',', 3);
        if (comma < 0) return null;
        int x;
        try {
            x = Integer.parseInt(field.substring(3, comma).trim());
        } catch (NumberFormatException ex) {
            // Toạ độ không đọc được thì bỏ qua trường này, không đoán.
            return null;
        }
        return "^FO" + (x + 1) + field.substring(comma);
    }

    /**
     * Các lệnh chất lượng in, đặt ngay sau ^XA của mọi phiếu.
     *
     * <p>^JMA buộc máy in ở ĐỦ độ phân giải chấm. Máy đang ở ^JMB in nửa độ phân giải —
     * chữ nhoè hẳn — và không có gì trong app phát hiện được điều đó; gửi ^JMA mỗi lần in
     * là cách duy nhất chắc chắn. Máy đã ở chế độ đủ thì lệnh này không đổi gì.
     *
     * <p>Chỉ chạm vào độ đậm, tốc độ và độ phân giải — không đụng toạ độ, nên bố cục phiếu
     * giữ nguyên từng dot.
     */
    public static String printQualityHeader() {
        return "^JMA\n"
                + "^MD" + PRINT_DARKNESS_BOOST + "\n"
                + "^PR" + PRINT_SPEED_IPS + "\n";
    }

    /**
     * LCR gọi số này là Sale Number, TCS gọi là Ticket Number — in đúng tên của từng loại
     * để nhân viên đối chiếu được với màn hình thiết bị.
     */
    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * In số của đồng hồ: chữ nhỏ, dưới ảnh chữ ký và cách 1cm.
     *
     * <p>Nhãn là TÊN LOẠI ĐỒNG HỒ ("LCR" / "TCS"), không phải tên kỹ thuật của trường.
     * "Sale No." và "Ticket No." đứng cạnh "Receipt No." ở đầu phiếu làm nhiều người đọc
     * nhầm thành một số phiếu thứ hai. Nhân viên chỉ cần biết đây là số trên đồng hồ nào
     * để đối chiếu với màn hình thiết bị.
     *
     * <p>Mỗi loại thiết bị chỉ in đúng một số của nó. Cả hai số vẫn được lưu trong mẻ để
     * đối chiếu, nhưng phiếu chỉ in số mà nhân viên dùng.
     *
     * @param height đáy khối chữ ký người bán (xem {@link #appendSellerSignature})
     * @return chiều cao sau khi in
     */
    private int appendDeviceNumbers(StringBuilder builder, int height) {
        boolean isTcs = setting != null && setting.getDeviceType() == TruckModel.DEVICE_TYPE.TCS;

        String label = isTcs ? "TCS" : "LCR";
        String value = isTcs ? deviceTicketNumber : deviceSaleNumber;

        // TCS chỉ có một số, hai trường bằng nhau nên lấy trường còn lại nếu thiếu.
        if (isTcs && isBlank(value)) value = deviceSaleNumber;

        if (isBlank(value)) return height;

        height += ONE_CM_DOTS;
        // 18 dot ở 203 dpi chỉ còn ~2,2 mm: nét chữ mảnh hơn một chấm nên đứt quãng khi
        // nung, đọc ra mờ. 22 dot là mức nhỏ nhất còn ăn chắc mặt giấy.
        builder.append("^CFZ,22\n")
                .append("^FO0,").append(height)
                .append("^FB600,1,0,C,0^FD").append(label).append(": ")
                .append(value.trim()).append("^FS\n");
        return height + 30;
    }

    /**
     * Khối chữ ký SKYPEC: nhãn "Seller", ảnh chữ ký, rồi họ tên và "(mã nhân viên)" người ký
     * phiếu — tất cả căn giữa.
     *
     * <p>Họ tên in ở ĐÁY vùng dành cho ảnh chữ ký (cao {@link #SIGNATURE_HEIGHT}) kể cả khi
     * chưa ký, để tờ phiếu luôn nói ai là người bán và chỗ ký tay vẫn còn nguyên. Dòng nào
     * trống thì bỏ, không in dòng rỗng.
     *
     * @param height toạ độ y của nhãn "Seller"
     * @return đáy khối chữ ký
     */
    static int appendSellerSignature(StringBuilder builder, int height, boolean hasSignature,
                                     String fullName, String employeeCode) {
        builder.append("^FO0,").append(height).append("^FB600,1,0,C,0^FDSeller^FS");
        if (hasSignature) {
            height += 20;
            builder.append("^FO150,").append(height).append("^XGE:SELLER.GRF,1,1^FS");
        }
        height += SIGNATURE_HEIGHT;
        String code = isBlank(employeeCode) ? null : "(" + employeeCode.trim() + ")";
        for (String line : new String[]{fullName, code}) {
            if (isBlank(line)) continue;
            builder.append("^FO0,").append(height)
                    .append("^FB600,1,0,C,0^FD").append(line.trim()).append("^FS\n");
            height += 30;
        }
        return height;
    }

    /** Số dòng trống chừa để ký tay giữa nhãn "(Signature and full name)" và họ tên. */
    static final int DOT_MATRIX_SIGN_LINES = 4;
    /** Cột "Seller" trên bản in kim: bắt đầu và độ rộng của nhãn "(Signature and full name)". */
    private static final int DOT_MATRIX_SELLER_COL = 33;
    private static final int DOT_MATRIX_SELLER_WIDTH = 25;
    private static final int DOT_MATRIX_LINE_WIDTH = 66;

    /**
     * Bản in kim: "Họ tên (mã nhân viên)" người ký bán trên CÙNG một dòng, cách nhãn
     * "(Signature and full name)" {@link #DOT_MATRIX_SIGN_LINES} dòng trống để ký tay, căn giữa
     * cột Seller.
     *
     * <p>Không rõ người ký thì không in gì, kể cả dòng trống.
     */
    static void appendDotMatrixSellerIdentity(StringBuilder builder, String fullName,
                                              String employeeCode) {
        String code = isBlank(employeeCode) ? null : "(" + employeeCode.trim() + ")";
        String line = isBlank(fullName) ? code
                : code == null ? fullName.trim() : fullName.trim() + " " + code;
        if (line == null) return;
        for (int i = 0; i < DOT_MATRIX_SIGN_LINES; i++) builder.append("\n");
        int start = line.length() <= DOT_MATRIX_SELLER_WIDTH
                ? DOT_MATRIX_SELLER_COL + (DOT_MATRIX_SELLER_WIDTH - line.length()) / 2
                : Math.max(0, Math.min(DOT_MATRIX_SELLER_COL,
                        DOT_MATRIX_LINE_WIDTH - line.length()));
        for (int i = 0; i < start; i++) builder.append(' ');
        builder.append(line).append("\n");
    }

    public String createThermalText() {
        StringBuilder builder = new StringBuilder();
        int height = 80;
        String LEFT_INDENT =setting.getThermalPrinterType() == TruckModel.THERMAL_PRINTER_TYPE.ZQ520? "^LH130,0\n": "^LH000,0\n";
        builder.append("^XA");
        builder.append(printQualityHeader());
        builder.append("^CWZ,E:OPENSANS-RE.TTF^FS  \n" +
                LEFT_INDENT +
                "^CI28");
        builder.append("^CFZ,25\n" +
                "^FO0," + height + "^FB600,2,0,C,0^FD" + user.getInvoiceName().toUpperCase() + "^FS\n" +
                "^CFZ,40\n" +
                "^FO0," + (height + 50) + "^FB600,1,0,C,0^FDFUEL DELIVERY RECEIPT^FS\n" +
                "^FO0," + (height + 90) + "^FB600,1,0,C,0^FD(PHIẾU GIAO NHIÊN LIỆU)^FS");
        height += 140;
        builder.append("^CFZ,20\n" +
                "^FO0," + height + "^FB600,1,0,C,0^FDReceipt No. : " + this.number + "^FS\n" +
                "^FO0," + (height + 20)+ "^FB600,1,0,C,0^FD" + DateUtils.formatDate(this.date, "dd/MM/yyyy") + "^FS\n" +
                "^FO0," + (height + 40) + "^GB700,1,3^FS");
        builder.append("^CFZ,27");
        height += 50;
        int nameLines = (int) Math.ceil(this.customerName.length() *1.0 / 18);
        builder.append("^FO0," + height + "^FB250,1,0,L,0^FDBuyer ^FS\n" +
                "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + height + "^FB320," + nameLines + ",0,L,0^FD" + this.customerName + "^FS");

        height += nameLines * 30;
        builder.append("^FO0," + height + "^FB250,1,0,L,0^FDFlight No.        ^FS\n" +
                "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + height + "^FB320,1,0,R,0^FD" + flightCode + "^FS\n" +
                "^FO0," + (height + 30) + "^FB250,1,0,L,0^FDRoute        ^FS\n" +
                "^FO240," + (height + 30) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 30) + "^FB320,1,0,R,0^FD" + routeName + "^FS\n" +
                "^FO0," + (height + 60) + "^FB250,1,0,L,0^FDA/C Type        ^FS\n" +
                "^FO240," + (height + 60) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 60) + "^FB320,1,0,R,0^FD" + aircraftType + "^FS\n" +
                "^FO0," + (height + 90) + "^FB250,1,0,L,0^FDA/C Reg        ^FS\n" +
                "^FO240," + (height + 90) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 90) + "^FB320,1,0,R,0^FD" + aircraftCode + "^FS\n" +
                "^FO0," + (height + 120) + "^FB250,1,0,L,0^FDCert No.        ^FS\n" +
                "^FO240," + (height + 120) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 120) + "^FB320,1,0,R,0^FD" + qualityNo + "^FS\n" +
                "^FO0," + (height + 150) + "^FB250,1,0,L,0^FDStart Time        ^FS\n" +
                "^FO240," + (height + 150) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 150) + "^FB320,1,0,R,0^FD" + DateUtils.formatDate(startTime, "HH:mm dd/MM/yyyy") + "^FS\n" +
                "^FO0," + (height + 180) + "^FB250,1,0,L,0^FDEnd Time        ^FS\n" +
                "^FO240," + (height + 180) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 180) + "^FB320,1,0,R,0^FD" + DateUtils.formatDate(endTime, "HH:mm dd/MM/yyyy") + "^FS\n" +
                "^FO0," + (height + 210) + "^FB250,1,0,L,0^FDProduct Name        ^FS\n" +
                "^FO240," + (height + 210) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 210) + "^FB320,1,0,R,0^FD"+(pCode == null ? "JET A-1" : pCode)+"^FS\n" +
                "^FO0," + (height + 240) + "^FB250,1,0,L,0^FDRefueling Method^FS\n" +
                "^FO240," + (height + 240) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 240) + "^FB320,1,0,R,0^FD" + (isFHS ? "FHS" : "Refueler") + "^FS  \n" +
                "^FO0," + (height + 270) + "^GB700,1,3^FS");
        height = height + 270 + 10;
        builder.append("^CFZ,40\n" +
                "^FO0," + height + "^FB600,1,0,C,0^FDDETAIL^FS\n" +
                "^FO0," + (height + 40) + "^GB700,1,3^FS");

        height = height + 50;
        builder.append("^CFZ,30");
        int i = 1;

        for (ReceiptItemModel item : items) {
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FD#        ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + i + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDRefueler No.        ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + item.getTruckNo() + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDStart Meter        ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", item.getStartNumber()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDEnd Meter        ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", item.getEndNumber()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDTemp.(°C)       ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.2f", item.getTemperature()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDDensity(kg/l)      ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.4f", item.getDensity()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDUSG      ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", item.getGallon()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDLiter      ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", item.getVolume()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDKg      ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", item.getWeight()) + "^FS");
            height += 30;
            builder.append(" \"^FO0," + height + "^GB700,1,3^FS\"");
            height += 10;
            i++;

        }


        builder.append("^CFZ,40\n" +
                "^FO0," + height + "^FB600,1,0,C,0^FDTOTAL^FS");
        height += 40;
        builder.append("^FO0," + height + "^GB700,1,3^FS");
        builder.append("^CFZ,30\n");
        height += 10;
        builder.append("^FO0," + height + "^FB250,1,0,L,0^FDUSG      ^FS\n" +
                "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", gallon) + "^FS");
        height += 30;
        builder.append("^FO0," + height + "^FB250,1,0,L,0^FDLiter      ^FS\n" +
                "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", volume) + "^FS");
        height += 30;
        builder.append("^FO0," + height + "^FB250,1,0,L,0^FDKg      ^FS\n" +
                "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", weight) + "^FS");
        height += 30;
        builder.append("^FO0," + height + "^GB700,1,3^FS");
        height += 10;
        builder.append("^FO0," + height + "^FB600,1,0,C,0^FDBuyer^FS");
        //print signature
        if (signaturePath != null) {
            height += 20;
            builder.append("^FO150," + height + "^XGE:BUYER.GRF,1,1^FS");
        }
        height += 200;
        height = appendSellerSignature(builder, height, sellerSignaturePath != null,
                sellerFullName, sellerEmployeeCode);

//        String qrData = String.format(Locale.US,
//                "{\"number\":\"%s\",\"gallon\":%.0f,\"volume\":%.0f,\"weight\":%.0f}",
//                this.number, gallon, volume, weight);
//
//// Tăng khoảng cách trước khi đặt QR
//        height += 40;
//
//// ^BQN: QR Code (Model 2), module size (ví dụ 6–8)
//// ^FDLA: L = error correction thấp, A = auto-encode
//        int qrModuleSize = 7; // tuỳ máy in, 6–10 là đẹp
//        builder.append("^FO0,").append(String.valueOf(height))
//                .append("^BQN,2,").append(String.valueOf(qrModuleSize)).append("\n")
//                .append("^FDLA,").append(qrData).append("^FS\n");
//
//// Tăng chiều cao label cho đủ chỗ QR
//        height += 200;


        height = appendDeviceNumbers(builder, height);

        builder.append("^PQ1");
        builder.append("^LH0,0\n" );
        builder.append("^XZ");



        // ^LL phải nằm SAU ^JMA: ^JM đổi mật độ chấm, nên chiều dài nhãn khai trước nó có
        // thể bị tính lại theo mật độ cũ.
        builder.insert(3 + printQualityHeader().length(), "^LL" + (height + 200));
        return emboldenFields(builder.toString());

    }

    public String createReturnThermalText() {
        StringBuilder builder = new StringBuilder();
        int height = 80;
        String LEFT_INDENT =setting.getThermalPrinterType() == TruckModel.THERMAL_PRINTER_TYPE.ZQ520? "^LH130,0\n": "^LH000,0\n";
        builder.append("^XA");
        builder.append(printQualityHeader());
        builder.append("^CWZ,E:OPENSANS-RE.TTF^FS  \n" +
               LEFT_INDENT +
                "^CI28");
        builder.append("^CFZ,25\n" +
                "^FO0," + height + "^FB600,2,0,C,0^FD" + user.getInvoiceName().toUpperCase() + "^FS\n" +
                "^CFZ,40\n" +
                "^FO0," + (height + 50) + "^FB600,1,0,C,0^FDFUEL RETURNING FORM^FS\n" +
                "^FO0," + (height + 90) + "^FB600,1,0,C,0^FD(PHIẾU HOÀN TRẢ NHIÊN LIỆU)^FS");
        height += 140;
        builder.append("^CFZ,20\n" +
                "^FO0," + height + "^FB600,1,0,C,0^FDReceipt No. : " + this.number + "^FS\n" +
                "^FO0," + (height + 20)+ "^FB600,1,0,C,0^FD" + DateUtils.formatDate(this.date, "dd/MM/yyyy") + "^FS\n" +
                "^FO0," + (height + 40) + "^GB700,1,3^FS");
        builder.append("^CFZ,30");
        height += 50;
        int nameLines = (int) Math.ceil(this.customerName.length() *1.0 / 18);
        builder.append("^FO0," + height + "^FB250,1,0,L,0^FDBuyer ^FS\n" +
                "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + height + "^FB320," + nameLines + ",0,L,0^FD" + this.customerName + "^FS");

        height += nameLines * 30;
        builder.append("^FO0," + height + "^FB250,1,0,L,0^FDFlight No.        ^FS\n" +
                "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + height + "^FB320,1,0,R,0^FD" + flightCode + "^FS\n" +
                "^FO0," + (height + 30) + "^FB250,1,0,L,0^FDRoute        ^FS\n" +
                "^FO240," + (height + 30) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 30) + "^FB320,1,0,R,0^FD" + routeName + "^FS\n" +
                "^FO0," + (height + 60) + "^FB250,1,0,L,0^FDA/C Type        ^FS\n" +
                "^FO240," + (height + 60) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 60) + "^FB320,1,0,R,0^FD" + aircraftType + "^FS\n" +
                "^FO0," + (height + 90) + "^FB250,1,0,L,0^FDA/C Reg        ^FS\n" +
                "^FO240," + (height + 90) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 90) + "^FB320,1,0,R,0^FD" + aircraftCode + "^FS\n" +
                "^FO0," + (height + 120) + "^FB250,1,0,L,0^FDCert No.        ^FS\n" +
                "^FO240," + (height + 120) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 120) + "^FB320,1,0,R,0^FD" + qualityNo + "^FS\n" +
                "^FO0," + (height + 150) + "^FB250,1,0,L,0^FDStart Time        ^FS\n" +
                "^FO240," + (height + 150) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 150) + "^FB320,1,0,R,0^FD" + DateUtils.formatDate(startTime, "HH:mm dd/MM/yyyy") + "^FS\n" +
                "^FO0," + (height + 180) + "^FB250,1,0,L,0^FDEnd Time        ^FS\n" +
                "^FO240," + (height + 180) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 180) + "^FB320,1,0,R,0^FD" + DateUtils.formatDate(endTime, "HH:mm dd/MM/yyyy") + "^FS\n" +
                "^FO0," + (height + 210) + "^FB250,1,0,L,0^FDProduct Name        ^FS\n" +
                "^FO240," + (height + 210) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 210) + "^FB320,1,0,R,0^FD"+(pCode == null ? "JET A-1" : pCode)+"^FS\n" +
                "^FO0," + (height + 240) + "^FB250,1,0,L,0^FDRefueling Method^FS\n" +
                "^FO240," + (height + 240) + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + (height + 240) + "^FB320,1,0,R,0^FD" + (isFHS ? "FHS" : "Refueler") + "^FS  \n" +
                "^FO0," + (height + 270) + "^GB700,1,3^FS");
        height = height + 270 + 10;
        builder.append("^CFZ,40\n" +
                "^FO0," + height + "^FB600,1,0,C,0^FDDETAIL^FS\n" +
                "^FO0," + (height + 40) + "^GB700,1,3^FS");

        height = height + 50;
        builder.append("^CFZ,30");
        int i = 1;

        for (ReceiptItemModel item : items) {
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FD#        ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + i + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDRefueler No.        ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + item.getTruckNo() + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDStart Meter        ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", item.getStartNumber()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDEnd Meter        ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", item.getEndNumber()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDTemp.(°C)       ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.2f", item.getTemperature()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDDensity(kg/l)      ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.4f", item.getDensity()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDUSG      ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", item.getGallon()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDLiter      ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", item.getVolume()) + "^FS");
            height += 30;
            builder.append("^FO0," + height + "^FB250,1,0,L,0^FDKg      ^FS\n" +
                    "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                    "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", item.getWeight()) + "^FS");
            height += 30;
            builder.append(" \"^FO0," + height + "^GB700,1,3^FS\"");
            height += 10;
            i++;

        }


        builder.append("^CFZ,40\n" +
                "^FO0," + height + "^FB600,1,0,C,0^FDTOTAL^FS");
        height += 40;
        builder.append("^FO0," + height + "^GB700,1,3^FS");
        builder.append("^CFZ,30\n");
        height += 10;
        builder.append("^FO0," + height + "^FB250,1,0,L,0^FDUSG      ^FS\n" +
                "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", gallon) + "^FS");
        height += 30;
        builder.append("^FO0," + height + "^FB250,1,0,L,0^FDLiter      ^FS\n" +
                "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", volume) + "^FS");
        height += 30;
        builder.append("^FO0," + height + "^FB250,1,0,L,0^FDKg      ^FS\n" +
                "^FO240," + height + "^FB10,1,0,C,0^FD:^FS\n" +
                "^FO250," + height + "^FB320,1,0,R,0^FD" + String.format("%.0f", weight) + "^FS");
        height += 30;
        builder.append("^FO0," + height + "^GB700,1,3^FS");
        height += 10;

        // Ghi chú trách nhiệm khách hàng trước chữ ký Buyer
        builder.append("^CFZ,20\n");

        builder.append("^FO0," + height + "^FB600,4,0,L,0^FD" +
                "Khách hàng chịu mọi trách nhiệm nếu yêu cầu tra nạp lại lượng nhiên liệu đã hút mà chất lượng nhiên liệu đã hút này không    đạt theo quy định tại số phiếu hút số:" +
                "^FS");
        height += 85;


        builder.append("^FO0," + height + "^FB600,4,0,L,0^FD" +
                "(Customers have sole responsibilities for requiring to return    the defuelled fuel which is not met the requirements of \"Jet fuel request form for defuelling\" No.):" +
                "^FS");
        height += 85;


        builder.append("^CFZ,30\n");
        builder.append("^FO0," + height + "^FB600,1,0,C,0^FDBuyer^FS");

        builder.append("^FO0," + height + "^FB600,1,0,C,0^FDBuyer^FS");
        //print signature
        if (signaturePath != null) {
            height += 20;
            builder.append("^FO150," + height + "^XGE:BUYER.GRF,1,1^FS");
        }
        height += 200;
        height = appendSellerSignature(builder, height, sellerSignaturePath != null,
                sellerFullName, sellerEmployeeCode);

        height = appendDeviceNumbers(builder, height);

        builder.append("^PQ1");
        builder.append("^LH0,0\n" );
        builder.append("^XZ");
        // ^LL phải nằm SAU ^JMA: ^JM đổi mật độ chấm, nên chiều dài nhãn khai trước nó có
        // thể bị tính lại theo mật độ cũ.
        builder.insert(3 + printQualityHeader().length(), "^LL" + (height + 200));
        return emboldenFields(builder.toString());

    }

    public String createReturnText() {


        String LS_18 = new String(new char[]{27, 51, 18});
        String LS_24 = new String(new char[]{27, 51, 24});
        String LS_DEFAULT = new String(new char[]{27, 50});
        StringBuilder builder = new StringBuilder();
        builder.append("The Seller: " + user.getInvoiceName() + "\n");
        builder.append("Tax code: " + user.getTaxCode() + "\n");
        builder.append("Address: " + user.getAddress() + "\n");
        builder.append("------------------------------------------------------------------\n");
        builder.append("                    FUEL RETURNING FORM                           \n");
        builder.append("                    Phiếu Hoàn Trả Nhiên Liệu                     \n");
        builder.append("------------------------------------------------------------------\n");
        builder.append(String.format("No.: %-15s            (%s)\n", this.number, DateUtils.formatDate(this.date, "dd/MM/yyyy")));
        builder.append(LS_18);
        builder.append(String.format("Buyer: %s\n", this.customerName));
        builder.append(LS_DEFAULT);
        builder.append("\n");
        builder.append(String.format("A/C Type         : %-16s A/C reg     : %s\n", this.aircraftType, this.aircraftCode));
        builder.append(String.format("Flight No.       : %-16s Route       : %s\n", this.flightCode, this.routeName));
        builder.append(String.format("Cert No.         : %-16s Product Name: %s\n", this.qualityNo, (this.pCode == null ? "JET A-1" : this.pCode)));
        builder.append(String.format("Start Time       : %-16s End Time    : %s\n", DateUtils.formatDate(this.startTime, "HH:mm dd/MM/yyyy"), DateUtils.formatDate(this.endTime, "HH:mm dd/MM/yyyy")));
        builder.append("Refueling Method : " + (isFHS ? "FHS" : "Refueler") + "\n");
        builder.append("------------------------------------------------------------------\n");
        builder.append("| # |  Refueler No.     |   Temp.   |   USG  |  Lit |    Kg   |\n");
        builder.append(LS_18);
        builder.append("|   | Start/End Meter   | Density   |        |         |         |\n");
        builder.append(LS_DEFAULT);
        builder.append("------------------------------------------------------------------\n");
        int i = 1;
        for (ReceiptItemModel itemModel : this.items) {
            builder.append(String.format("|%2d |%-19s|%8.2f oC|%8.0f|%9.0f|%9.0f|\n", i++, itemModel.getTruckNo(), itemModel.getTemperature(), itemModel.getGallon(), itemModel.getVolume(), itemModel.getWeight()));
            builder.append(LS_18);
            builder.append(String.format("|   |%9.0f/%-9.0f|%6.4f kg/l|        |         |         |\n", itemModel.getStartNumber(), itemModel.getEndNumber(), itemModel.getDensity()));
            builder.append(LS_DEFAULT);
            builder.append("------------------------------------------------------------------\n");
        }
        builder.append(LS_18);
        builder.append(String.format("|   | Total                         |%8.0f|%9.0f|%9.0f|\n", this.gallon, this.volume, this.weight));
        builder.append(LS_DEFAULT);
        builder.append("------------------------------------------------------------------\n");
        builder.append("           Buyer                            Seller        \n");
        builder.append("  (Signature and full name)      (Signature and full name)     \n");
        appendDotMatrixSellerIdentity(builder, sellerFullName, sellerEmployeeCode);
        return builder.toString();
    }

    /** Số bán hàng của mẻ (SALENUMBER của LCR / ticket của TCS), in nhỏ cuối bản in nhiệt. */
    private String deviceSaleNumber;

    /** Số ticket của mẻ đọc từ đồng hồ. Với LCR đây là số khác với số bán hàng. */
    private String deviceTicketNumber;

    public String getDeviceSaleNumber() {
        return deviceSaleNumber;
    }

    public void setDeviceSaleNumber(String deviceSaleNumber) {
        this.deviceSaleNumber = deviceSaleNumber;
    }

    public String getDeviceTicketNumber() {
        return deviceTicketNumber;
    }

    public void setDeviceTicketNumber(String deviceTicketNumber) {
        this.deviceTicketNumber = deviceTicketNumber;
    }

    private String number;
    private Date date;

    private int customerId;
    private String customerName;
    private String customerCode;
    private String customerAddress;
    private String taxCode;
    private String productName;
    private Integer productId =1;
    private String pName;
    private String pCode;


    private int flightId;
    private String flightCode;
    private String aircraftCode;
    private String aircraftType;
    private String routeName;

    private String qualityNo;
    private Date startTime;
    private Date endTime;


    private double gallon;
    private double volume;
    private double weight;

    private double returnAmount;
    private String defuelingNo;

    private boolean invoiceSplit;
    private double splitAmount;

    private String replaceNumber;

    public String getReplaceNumber() {
        return replaceNumber;
    }

    public void setReplaceNumber(String replaceNumber) {
        this.replaceNumber = replaceNumber;
    }

    List<ReceiptItemModel> items;

    public static ReceiptModel fromJson(String data) {

        return gson.fromJson(data, ReceiptModel.class);
    }

    public String getNumber() {
        return number;
    }

    public void setNumber(String number) {
        this.number = number;
    }

    public Date getDate() {
        return date;
    }

    public void setDate(Date date) {
        this.date = date;
    }

    public int getCustomerId() {
        return customerId;
    }

    public void setCustomerId(int customerId) {
        this.customerId = customerId;
    }

    public String getCustomerName() {
        return customerName;
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public String getCustomerCode() {
        return customerCode;
    }

    public void setCustomerCode(String customerCode) {
        this.customerCode = customerCode;
    }

    public String getCustomerAddress() {
        return customerAddress;
    }

    public void setCustomerAddress(String customerAddress) {
        this.customerAddress = customerAddress;
    }

    public String getTaxCode() {
        return taxCode;
    }

    public void setTaxCode(String taxCode) {
        this.taxCode = taxCode;
    }

    private int customerType;

    public int getCustomerType() {
        return customerType;
    }

    public void setCustomerType(int customerType) {
        this.customerType = customerType;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public int getProductId() {
        return productId;
    }

    public void setProductId(int productId) {
        this.productId = productId;
    }

    public String getPName() {
        return pName;
    }

    public void setPName(String pName) {
        this.pName = pName;
    }

    public String getPCode() {
        return pCode;
    }

    public void setPCode(String pCode) {
        this.pCode = pCode;
    }

    public int getFlightId() {
        return flightId;
    }

    public void setFlightId(int flightId) {
        this.flightId = flightId;
    }

    public String getFlightCode() {
        return flightCode;
    }

    public void setFlightCode(String flightCode) {
        this.flightCode = flightCode;
    }

    private int flightType;

    public int getFlightType() {
        return flightType;
    }

    public void setFlightType(int flightType) {
        this.flightType = flightType;
    }

    public String getAircraftCode() {
        return aircraftCode;
    }

    public void setAircraftCode(String aircraftCode) {
        this.aircraftCode = aircraftCode;
    }

    public String getAircraftType() {
        return aircraftType;
    }

    public void setAircraftType(String aircraftType) {
        this.aircraftType = aircraftType;
    }

    public String getRouteName() {
        return routeName;
    }

    public void setRouteName(String routeName) {
        this.routeName = routeName;
    }

    public String getQualityNo() {
        return qualityNo;
    }

    public void setQualityNo(String qualityNo) {
        this.qualityNo = qualityNo;
    }

    public Date getStartTime() {
        return startTime;
    }

    public void setStartTime(Date startTime) {
        this.startTime = startTime;
    }

    public Date getEndTime() {
        return endTime;
    }

    public void setEndTime(Date endTime) {
        this.endTime = endTime;
    }

    public double getGallon() {
        return gallon;
    }

    public void setGallon(double gallon) {
        this.gallon = gallon;
    }

    public double getVolume() {
        return volume;
    }

    public void setVolume(double volume) {
        this.volume = volume;
    }

    public double getWeight() {
        return weight;
    }

    public void setWeight(double weight) {
        this.weight = weight;
    }

    public double getReturnAmount() {
        return returnAmount;
    }

    public void setReturnAmount(double returnAmount) {
        this.returnAmount = returnAmount;
    }

    public String getDefuelingNo() {
        return defuelingNo;
    }

    public void setDefuelingNo(String defuelingNo) {
        this.defuelingNo = defuelingNo;
    }

    public boolean isInvoiceSplit() {
        return invoiceSplit;
    }

    public void setInvoiceSplit(boolean invoiceSplit) {
        this.invoiceSplit = invoiceSplit;
    }

    public double getSplitAmount() {
        return splitAmount;
    }

    public void setSplitAmount(double splitAmount) {
        this.splitAmount = splitAmount;
    }

    public List<ReceiptItemModel> getItems() {
        return items;
    }

    public void setItems(List<ReceiptItemModel> items) {
        this.items = items;
    }


    private String pdfImageString;

    public String getPdfImageString() {
        return pdfImageString;
    }

    public void setPdfImageString(String pdfImageString) {
        this.pdfImageString = pdfImageString;
    }

    private String pdfPath;
    private String signaturePath;
    private String sellerSignaturePath;

    /**
     * Họ tên và mã nhân viên của người tạo phiếu ({@link #getCreator()}), in dưới ảnh chữ ký
     * SKYPEC.
     *
     * <p>{@code transient}: chỉ để in, gán ngay trước lúc dựng ZPL (xem
     * {@code ZebraWorker}), không lưu cùng phiếu và không gửi lên server.
     */
    private transient String sellerFullName;
    private transient String sellerEmployeeCode;

    public void setSellerIdentity(String fullName, String employeeCode) {
        this.sellerFullName = fullName;
        this.sellerEmployeeCode = employeeCode;
    }

    /**
     * Người tạo phiếu do SERVER trả ({@code GET api/receipts/{id}} và {@code by-number}), lấy
     * từ khối "User" app gửi lúc tạo phiếu (docs/YEUCAU-SERVER-NGUOI-TAO-PHIEU.md). Phiếu cũ
     * chưa có thì server bỏ hẳn ba trường, đọc ra {@code null}.
     *
     * <p>Không transient: phiếu in lại đi qua Intent dưới dạng JSON. Phiếu tạo trong máy để
     * {@code null} nên Gson không gửi chúng lên server.
     */
    private Integer creatorUserId;
    private String creatorUserName;
    private String creatorFullName;

    public Integer getCreatorUserId() {
        return creatorUserId;
    }

    public String getCreatorUserName() {
        return creatorUserName;
    }

    public String getCreatorFullName() {
        return creatorFullName;
    }

    /**
     * Chốt họ tên + mã NV in dưới chữ ký SKYPEC theo NGƯỜI TẠO PHIẾU, không theo người đang
     * đăng nhập — in lại ở menu Hoá đơn thường là in hộ.
     *
     * <p>Thứ tự: người tạo server trả (phiếu tải về), rồi người tạo lưu cùng phiếu trong máy
     * ({@link #getCreator()}). Họ tên server không có thì tra {@code users} (danh sách người
     * dùng lưu trong máy, chạy offline). Không rõ người tạo thì để trống, không đoán.
     */
    public void resolveSellerIdentity(List<UserModel> users) {
        int userId = 0;
        String code = null;
        String fullName = null;
        if (creatorUserId != null && creatorUserId > 0) {
            userId = creatorUserId;
            code = creatorUserName;
            fullName = creatorFullName;
        } else if (user != null && user.getUserId() > 0) {
            userId = user.getUserId();
            code = user.getUserName();
        }
        if (userId <= 0) {
            setSellerIdentity(null, null);
            return;
        }
        if (users != null)
            for (UserModel item : users)
                if (item != null && item.getId() != null && item.getId() == userId) {
                    if (isBlank(fullName)) fullName = item.getName();
                    // Người ký được chọn không phải tài khoản đăng nhập: mã NV lấy từ danh sách.
                    if (isBlank(code)) code = item.getUserName();
                    break;
                }
        setSellerIdentity(fullName, code);
    }

    public String getPdfPath() {
        return pdfPath;
    }

    public void setPdfPath(String pdfPath) {
        this.pdfPath = pdfPath;
    }

    public String getSignaturePath() {
        return signaturePath;
    }

    public void setSignaturePath(String signaturePath) {
        this.signaturePath = signaturePath;
    }

    public String getSellerSignaturePath() {
        return sellerSignaturePath;
    }

    public void setSellerSignaturePath(String sellerSignaturePath) {
        this.sellerSignaturePath = sellerSignaturePath;
    }

    private String signImageString;

    public String getSignImageString() {
        return signImageString;
    }

    public void setSignImageString(String signImageString) {
        this.signImageString = signImageString;
    }
    private String sellerImageString;

    public String getSellerImageString() {
        return sellerImageString;
    }

    public void setSellerImageString(String sellerImageString) {
        this.sellerImageString = sellerImageString;
    }

    private boolean printed = false;

    private boolean captured = false;

    public boolean isPrinted() {
        return printed;
    }

    public void setPrinted(boolean printed) {
        this.printed = printed;
    }

    public boolean isCaptured() {
        return captured;
    }

    public void setCaptured(boolean captured) {
        this.captured = captured;
    }

    private REFUEL_METHOD refuelMethod;

    public REFUEL_METHOD getRefuelMethod() {
        return refuelMethod;
    }

    public void setRefuelMethod(REFUEL_METHOD refuelMethod) {
        this.refuelMethod = refuelMethod;
    }

    public enum REFUEL_METHOD {
        REFUELER,
        FHS
    }

    private boolean isThermal;

    public boolean isThermal() {
        return isThermal;
    }

    public void setThermal(boolean thermal) {
        isThermal = thermal;
    }

    private boolean isFHS;

    public boolean isFHS() {
        return isFHS;
    }

    public void setFHS(boolean FHS) {
        isFHS = FHS;
    }

    private boolean isReturn;

    public boolean isReturn() {
        return isReturn;
    }

    public void setReturn(boolean aReturn) {
        isReturn = aReturn;
    }

    private boolean isCancelled;
    private String cancelReason;

    public boolean isCancelled() {
        return isCancelled;
    }

    public void setCancelled(boolean cancelled) {
        isCancelled = cancelled;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public void setCancelReason(String cancelReason) {
        this.cancelReason = cancelReason;
    }

    private double techLog;

    public double getTechLog() {
        return techLog;
    }

    public void setTechLog(double techLog) {
        this.techLog = techLog;
    }

    private boolean isReuse;

    public boolean isReuse() {
        return isReuse;
    }

    public void setReuse(boolean reuse) {
        isReuse = reuse;
    }

    private String[] replacedId;

    public String[] getReplacedId() {
        return replacedId;
    }

    public void setReplacedId(String[] replacedId) {
        this.replacedId = replacedId;
    }

    private Integer signType = 1; // 1 = ký luôn, 3 = chờ ký

    public Integer getSignType() {
        return signType;
    }

    public void setSignType(Integer signType) {
        if (signType != null && signType != 1 && signType != 3) {
            throw new IllegalArgumentException("SignType chỉ nhận giá trị 1 (ký luôn) hoặc 3 (chờ ký)");
        }
        this.signType = signType;
    }

    private static String formatBatchInfo(RefuelItemData item) {
        String truckNo = item.getTruckNo() == null || item.getTruckNo().trim().isEmpty()
                ? "Không rõ xe"
                : item.getTruckNo().trim();

        return String.format(Locale.US, "Xe %s - mẻ %,.0f GL", truckNo, item.getGallon());
    }

    private static InvalidRefuelTimeException buildItemException(RefuelItemData item, String reason) {
        return new InvalidRefuelTimeException(formatBatchInfo(item) + ": " + reason);
    }
}
