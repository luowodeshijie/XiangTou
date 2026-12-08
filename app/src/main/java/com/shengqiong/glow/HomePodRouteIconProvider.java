package com.shengqiong.glow;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;

public final class HomePodRouteIconProvider extends ContentProvider {

    public static final String AUTHORITY = "com.shengqiong.glow.oss.routeicons";
    public static final String PATH_HOMEPOD = "homepod";
    public static final String PATH_HOMEPOD_MINI = "homepod-mini";

    private static final int ICON_SIZE = 192;

    public static Uri iconUri(boolean mini) {
        return Uri.parse("content://" + AUTHORITY + "/"
                + (mini ? PATH_HOMEPOD_MINI : PATH_HOMEPOD));
    }

    @Override
    public boolean onCreate() {
        return getContext() != null;
    }

    @Override
    public String getType(Uri uri) {
        return "image/png";
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        if (uri == null) {
            throw new FileNotFoundException("null icon uri");
        }
        String path = uri.getLastPathSegment();
        boolean mini = PATH_HOMEPOD_MINI.equals(path);
        boolean night = (getContext().getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        File file = iconFile(mini, night);
        synchronized (HomePodRouteIconProvider.class) {
            if (!file.exists() || file.length() == 0) {
                renderIcon(file, mini, night ? Color.WHITE : 0xFF1C1C1E);
            }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private File iconFile(boolean mini, boolean night) {
        String name = mini ? "homepod_route_mini" : "homepod_route";
        return new File(getContext().getCacheDir(),
                name + (night ? "_night" : "_light") + ".png");
    }

    private void renderIcon(File out, boolean mini, int color) {
        Bitmap bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        Resources res = getContext().getResources();
        int resource = mini ? R.drawable.homepod_mini_glyph : R.drawable.homepod_glyph;
        Bitmap source = BitmapFactory.decodeResource(res, resource);
        if (source != null) {

            Bitmap tinted = Bitmap.createBitmap(source.getWidth(), source.getHeight(),
                    Bitmap.Config.ARGB_8888);
            int[] pixels = new int[source.getWidth() * source.getHeight()];
            source.getPixels(pixels, 0, source.getWidth(), 0, 0,
                    source.getWidth(), source.getHeight());
            int rgb = color & 0x00FFFFFF;
            for (int i = 0; i < pixels.length; i++) {
                pixels[i] = (pixels[i] & 0xFF000000) | rgb;
            }
            tinted.setPixels(pixels, 0, source.getWidth(), 0, 0,
                    source.getWidth(), source.getHeight());
            float scale = Math.min(ICON_SIZE * 0.86f / tinted.getWidth(),
                    ICON_SIZE * 0.86f / tinted.getHeight());
            float w = tinted.getWidth() * scale;
            float h = tinted.getHeight() * scale;
            RectF dst = new RectF((ICON_SIZE - w) / 2f, (ICON_SIZE - h) / 2f,
                    (ICON_SIZE + w) / 2f, (ICON_SIZE + h) / 2f);
            canvas.drawBitmap(tinted, null, dst, paint);
            source.recycle();
            tinted.recycle();
        } else {

            android.graphics.drawable.Drawable d = res.getDrawable(R.drawable.ic_homepod, null);
            if (d != null) {
                d.setBounds(18, 18, ICON_SIZE - 18, ICON_SIZE - 18);
                d.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                d.draw(canvas);
            }
        }
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(out);
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.flush();
        } catch (Exception ignored) {
        } finally {
            if (fos != null) {
                try {
                    fos.close();
                } catch (Exception ignored) {
                }
            }
            bitmap.recycle();
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection,
                      String[] selectionArgs) {
        return 0;
    }
}
