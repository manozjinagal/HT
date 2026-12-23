package com.manoz.habits.photo;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Lets the camera app write one picture into this app's private cache, so a prescription photo
 * doesn't have to pass through shared storage. Not exported: the camera only gets in through the
 * one-time permission on the intent, and only to this one file.
 */
public class ShotProvider extends ContentProvider {
    private static final String PATH = "/shot.jpg";

    public static Uri uri(Context c) { return Uri.parse("content://" + c.getPackageName() + ".shot" + PATH); }

    @Override
    public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!PATH.equals(uri.getPath())) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(Photos.shot(getContext()), ParcelFileDescriptor.parseMode(mode));
    }

    @Override
    public String getType(Uri uri) { return "image/jpeg"; }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        File f = Photos.shot(getContext());
        MatrixCursor c = new MatrixCursor(new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE });
        c.addRow(new Object[] { "shot.jpg", f.length() });
        return c;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) { return null; }

    @Override
    public int delete(Uri uri, String selection, String[] args) { return 0; }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
}
