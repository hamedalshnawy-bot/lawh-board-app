package com.lawh.board;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * مشاركة ملفات الدرس والفيديو بدون أي مكتبة خارجية (بديل FileProvider).
 * غير مُصدَّر، والوصول فقط بمنحة مؤقتة من Intent المشاركة، وللقراءة فقط،
 * ومسارات نسبية داخل مجلدات التطبيق حصرًا بعد تحقق canonical.
 */
public class ShareProvider extends ContentProvider {
    static final String AUTHORITY = "com.lawh.board.share";

    static Uri uriFor(android.content.Context ctx, File f) {
        try {
            String canon = f.getCanonicalPath();
            File[] roots = new File[]{ctx.getFilesDir(), ctx.getCacheDir()};
            for (int i = 0; i < roots.length; i++) {
                String root = roots[i].getCanonicalPath() + File.separator;
                if (canon.startsWith(root)) {
                    String rel = canon.substring(root.length()).replace(File.separatorChar, '/');
                    String tag = (i == 0) ? "files" : "cache";
                    return new Uri.Builder().scheme("content").authority(AUTHORITY)
                            .appendPath(tag).appendEncodedPath(Uri.encode(rel, "/")).build();
                }
            }
        } catch (Exception e) { }
        return null;
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        try {
            java.util.List<String> seg = uri.getPathSegments();
            if (seg.size() < 2) throw new FileNotFoundException("bad path");
            String tag = seg.get(0);
            File root = "cache".equals(tag) ? getContext().getCacheDir() : getContext().getFilesDir();
            StringBuilder rel = new StringBuilder();
            for (int i = 1; i < seg.size(); i++) {
                if (i > 1) rel.append('/');
                rel.append(seg.get(i));
            }
            if (!Limits.isSafeSharePath(rel.toString())) throw new FileNotFoundException("not shareable");
            File f = new File(root, rel.toString());
            String canon = f.getCanonicalPath();
            String rootCanon = root.getCanonicalPath() + File.separator;
            if (!canon.startsWith(rootCanon) || !f.isFile()) throw new FileNotFoundException("outside app files");
            return f;
        } catch (FileNotFoundException e) {
            throw e;
        } catch (Exception e) {
            throw new FileNotFoundException(String.valueOf(e.getMessage()));
        }
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode == null || !mode.startsWith("r")) throw new FileNotFoundException("read only");
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        try { return Limits.mimeFor(resolve(uri).getName()); }
        catch (Exception e) { return "application/octet-stream"; }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try {
            File f = resolve(uri);
            c.addRow(new Object[]{f.getName(), f.length()});
        } catch (Exception e) { }
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
