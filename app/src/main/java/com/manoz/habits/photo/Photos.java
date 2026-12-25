package com.manoz.habits.photo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Base64;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.regex.Pattern;

/**
 * Prescription photos for the health log and receipt photos for spends: files/photos/<id>.jpg in the
 * app's private storage. They never go into the JSON data; an entry only keeps {id, w, h, b}. Each
 * picked or taken picture is turned upright and shrunk so its longer side is at most 2000 px (readable,
 * about half a megabyte), or for a receipt 1800 px and, where the picture allows, at most 350 KB.
 */
public final class Photos {
    private Photos() { }

    private static final Pattern ID = Pattern.compile("ph_[A-Za-z0-9_-]{4,44}");
    private static final int MAX_SIDE = 2000, RECEIPT_SIDE = 1800, RECEIPT_BYTES = 350 * 1024;

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "photos");
        if (!d.exists()) //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        return d;
    }

    public static File file(Context c, String id) {
        return id != null && ID.matcher(id).matches() ? new File(dir(c), id + ".jpg") : null;
    }

    private static File part(Context c, String id) { return new File(dir(c), id + ".jpg.part"); }

    /** Where the camera app writes the full-size picture before add() shrinks it. */
    public static File shot(Context c) { return new File(c.getCacheDir(), "camera-shot.jpg"); }

    /** Saves a shrunk, upright copy of the picture. Returns {id, w, h, b}, or null if it can't be read. */
    public static JSONObject add(Context c, Uri uri, String id, boolean receipt) {
        File out = file(c, id);
        if (out == null) return null;
        File tmp = part(c, id);
        int maxSide = receipt ? RECEIPT_SIDE : MAX_SIDE;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
            int longest = Math.max(o.outWidth, o.outHeight);
            if (longest <= 0) return null;
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (longest / (o.inSampleSize * 2) >= maxSide) o.inSampleSize *= 2;
            Bitmap b;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in, null, o); }
            if (b == null) return null;
            Matrix m = new Matrix();
            float f = Math.min(1f, maxSide / (float) Math.max(b.getWidth(), b.getHeight()));
            m.postScale(f, f);
            m.postRotate(rotation(c, uri));
            Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            for (int q : receipt ? new int[] { 80, 70, 60, 50 } : new int[] { 84 }) {
                try (FileOutputStream s = new FileOutputStream(tmp)) {
                    if (!r.compress(Bitmap.CompressFormat.JPEG, q, s)) return null;
                    s.getFD().sync();
                }
                if (tmp.length() <= RECEIPT_BYTES) break;
            }
            if (!tmp.renameTo(out)) return null;
            return new JSONObject().put("id", id).put("w", r.getWidth()).put("h", r.getHeight()).put("b", out.length());
        } catch (Exception | OutOfMemoryError e) {
            return null;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static int rotation(Context c, Uri uri) {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            switch (new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                case ExifInterface.ORIENTATION_ROTATE_90: return 90;
                case ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (Exception e) { return 0; }
    }

    /** Saves a JPEG the laptop sent (already shrunk by the page). Never replaces an existing photo. */
    public static boolean saveNew(Context c, String id, byte[] jpg) {
        File f = file(c, id);
        if (f == null || f.exists() || jpg.length < 4 || (jpg[0] & 255) != 0xFF || (jpg[1] & 255) != 0xD8) return false;
        File tmp = part(c, id);
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(jpg); o.getFD().sync(); }
        catch (Exception e) { //noinspection ResultOfMethodCallIgnored
            tmp.delete(); return false; }
        return tmp.renameTo(f);
    }

    public static long size(Context c, String id) {
        File f = file(c, id);
        return f != null && f.isFile() ? f.length() : -1;
    }

    public static boolean delete(Context c, String id) {
        File f = file(c, id);
        return f != null && f.delete();
    }

    // ---- pieces, for the encrypted Drive copy (same shape as Recorder's) ----

    public static String read(Context c, String id, long offset, int len) {
        File f = file(c, id);
        if (f == null || !f.isFile() || offset < 0 || len <= 0 || len > 8 * 1024 * 1024) return "";
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long left = r.length() - offset;
            if (left <= 0) return "";
            byte[] b = new byte[(int) Math.min(len, left)];
            r.seek(offset);
            r.readFully(b);
            return Base64.encodeToString(b, Base64.NO_WRAP);
        } catch (Exception e) { return ""; }
    }

    public static boolean writePart(Context c, String id, String b64, boolean first) {
        if (file(c, id) == null) return false;
        try (FileOutputStream o = new FileOutputStream(part(c, id), !first)) {
            o.write(Base64.decode(b64, Base64.DEFAULT));
            return true;
        } catch (Exception e) { return false; }
    }

    public static boolean finishPart(Context c, String id, boolean keep) {
        File f = file(c, id);
        if (f == null) return false;
        File p = part(c, id);
        if (!keep) { //noinspection ResultOfMethodCallIgnored
            p.delete(); return true; }
        return p.isFile() && p.renameTo(f);
    }
}
