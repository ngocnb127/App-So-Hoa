package com.megatech.fms.helpers;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Ảnh chữ ký và ảnh phiếu của phiếu 2502 (in BM 78.08 / BM 25.02).
 *
 * <p>Mỗi phiếu một thư mục riêng trong vùng nhớ riêng của app, như chữ ký BM 75.01:
 * {@code getFilesDir()/bm2502/<DocumentKey>/<slot>.jpg}. Không dồn vào thư mục Pictures dùng
 * chung, nơi mỗi lần quét/dọn phải duyệt hàng nghìn file.
 *
 * <p>Chống tràn RAM/CPU:
 * <ul>
 *   <li>Mọi hàm ở đây đọc/ghi đĩa và giải mã ảnh, chỉ gọi trên luồng nền.</li>
 *   <li>Ảnh ghi ra đã thu nhỏ (chữ ký tối đa {@value #SIGNATURE_MAX_WIDTH} px, ảnh phiếu tối đa
 *   {@value #FORM_IMAGE_MAX_WIDTH} px), dùng RGB_565, giải phóng bitmap ngay sau khi ghi.</li>
 *   <li>Xem trước chỉ giải mã đúng cỡ khung hiển thị ({@code inSampleSize}), không đọc ảnh gốc.</li>
 * </ul>
 * Dọn theo hạn lưu ở {@code DataRetention}.
 */
public final class B2502Files {

    private B2502Files() {
    }

    public static final String ROOT = "bm2502";

    public static final String SLOT_DELIVERER = "nguoi-giao";
    public static final String SLOT_RECEIVER = "nguoi-nhan";
    public static final String FORM_IMAGE_7808 = "phieu-7808";

    static final int SIGNATURE_MAX_WIDTH = 600;
    static final int FORM_IMAGE_MAX_WIDTH = 1200;
    private static final int JPEG_QUALITY = 85;

    public static File root(Context context) {
        return new File(context.getFilesDir(), ROOT);
    }

    public static File directory(Context context, String documentKey) {
        return new File(root(context), safeName(documentKey));
    }

    /** Đường dẫn chữ ký đã lưu; {@code null} khi chưa ký. */
    public static String signaturePath(Context context, String documentKey, String slot) {
        if (context == null || isBlank(documentKey)) return null;
        File f = new File(directory(context, documentKey), slot + ".jpg");
        return f.isFile() ? f.getAbsolutePath() : null;
    }

    /**
     * Chép chữ ký từ file tạm của màn ký vào thư mục của phiếu, thu nhỏ, rồi xoá file tạm.
     *
     * @return đường dẫn đã lưu, {@code null} khi không đọc được ảnh nguồn
     */
    public static String storeSignature(Context context, String documentKey, String slot,
                                        String sourcePath) throws IOException {
        if (context == null || isBlank(documentKey) || slot == null || sourcePath == null) return null;
        File source = new File(sourcePath);
        if (!source.isFile()) return null;

        Bitmap bitmap = decodeScaled(sourcePath, SIGNATURE_MAX_WIDTH, SIGNATURE_MAX_WIDTH);
        if (bitmap == null) return null;
        File dest;
        Bitmap scaled = null;
        try {
            dest = new File(ensureDir(context, documentKey), slot + ".jpg");
            scaled = fitWidth(bitmap, SIGNATURE_MAX_WIDTH);
            writeJpeg(scaled, dest);
        } finally {
            if (scaled != null && scaled != bitmap) scaled.recycle();
            bitmap.recycle();
        }
        if (!source.delete())
            Logger.appendLog("B2502", "Không xoá được file chữ ký tạm: " + sourcePath);
        return dest.getAbsolutePath();
    }

    /**
     * Chụp nội dung phiếu đang hiển thị thành ảnh lưu kèm phiếu. Vẽ view trên luồng giao diện
     * (bắt buộc), phần nén và ghi file gọi {@link #writeFormImage} trên luồng nền.
     */
    public static Bitmap captureView(View view) {
        if (view == null || view.getWidth() <= 0 || view.getHeight() <= 0) return null;
        float scale = Math.min(1f, FORM_IMAGE_MAX_WIDTH / (float) view.getWidth());
        int w = Math.max(1, Math.round(view.getWidth() * scale));
        int h = Math.max(1, Math.round(view.getHeight() * scale));
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);
        canvas.scale(scale, scale);
        view.draw(canvas);
        return bitmap;
    }

    /** Ghi ảnh phiếu rồi giải phóng bitmap. */
    public static String writeFormImage(Context context, String documentKey, String name,
                                        Bitmap bitmap) throws IOException {
        if (bitmap == null) return null;
        try {
            File dest = new File(ensureDir(context, documentKey), name + ".jpg");
            writeJpeg(bitmap, dest);
            return dest.getAbsolutePath();
        } finally {
            bitmap.recycle();
        }
    }

    /** Giải mã ảnh vừa đủ khung {@code reqWidth × reqHeight}; {@code null} khi lỗi. */
    public static Bitmap decodeScaled(String path, int reqWidth, int reqHeight) {
        if (path == null) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight);
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeFile(path, options);
    }

    /** Luỹ thừa của 2 lớn nhất mà ảnh giải mã vẫn không nhỏ hơn khung. */
    static int sampleSize(int width, int height, int reqWidth, int reqHeight) {
        int sample = 1;
        if (reqWidth <= 0 || reqHeight <= 0) return sample;
        while (width / (sample * 2) >= reqWidth && height / (sample * 2) >= reqHeight)
            sample *= 2;
        return sample;
    }

    /** Khoá thư mục chỉ gồm chữ, số, '-' và '_' (UUID), không cho đi ra ngoài thư mục gốc. */
    static String safeName(String key) {
        String s = key == null ? "" : key.replaceAll("[^A-Za-z0-9_-]", "_");
        return s.isEmpty() ? "_" : s;
    }

    private static File ensureDir(Context context, String documentKey) throws IOException {
        File dir = directory(context, documentKey);
        if (!dir.isDirectory() && !dir.mkdirs())
            throw new IOException("Không tạo được thư mục " + dir.getAbsolutePath());
        // Thư mục cha cập nhật giờ sửa để lượt dọn tính hạn theo lần ghi gần nhất.
        dir.setLastModified(System.currentTimeMillis());
        return dir;
    }

    private static Bitmap fitWidth(Bitmap bitmap, int maxWidth) {
        if (bitmap.getWidth() <= maxWidth) return bitmap;
        int h = Math.max(1, Math.round(bitmap.getHeight() * (maxWidth / (float) bitmap.getWidth())));
        return Bitmap.createScaledBitmap(bitmap, maxWidth, h, true);
    }

    private static void writeJpeg(Bitmap bitmap, File dest) throws IOException {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".part");
        try (OutputStream out = new FileOutputStream(tmp)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out))
                throw new IOException("Không nén được ảnh " + dest.getName());
        }
        if (dest.exists() && !dest.delete())
            throw new IOException("Không ghi đè được " + dest.getName());
        if (!tmp.renameTo(dest))
            throw new IOException("Không đổi tên được " + tmp.getName());
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
