// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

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
 * (0.0.4, Zax with a player's capture: «Actualizar a 0.0.4… Instalación cancelada» on a Xiaomi) The downloaded update,
 * read-only, for Android's own installer screen: some systems (Xiaomi's among them) end the app's install session
 * without asking, and the classic installer screen, handed this file, is the way they install it. Only the update the
 * app fetched and checked (ZaxOficial.actualizar) is served, and only to the installer it is granted to.
 */
public final class ZaxApkProvider extends ContentProvider {
    static final String AUTORIDAD = "com.mh4u.projectzax.actualizacion";
    private static final String TIPO = "application/vnd.android.package-archive";

    static Uri uri(File apk) {
        return new Uri.Builder().scheme("content").authority(AUTORIDAD).appendPath(apk.getName()).build();
    }

    @Override public boolean onCreate() { return true; }

    private File archivo(Uri u) {
        String n = u == null ? null : u.getLastPathSegment();
        if (n == null || !n.matches("MH4U-Project-Zax-[0-9]{1,9}\\.apk") || getContext() == null) return null;
        File f = new File(new File(getContext().getCacheDir(), "actualizacion"), n);
        return f.isFile() ? f : null;
    }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (mode == null || !mode.startsWith("r") || mode.contains("w")) throw new FileNotFoundException("read only");
        File f = archivo(u);
        if (f == null) throw new FileNotFoundException("no update");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri u) { return archivo(u) == null ? null : TIPO; }

    @Override public Cursor query(Uri u, String[] columnas, String seleccion, String[] args, String orden) {
        File f = archivo(u);
        if (f == null) return null;
        MatrixCursor c = new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[] {f.getName(), f.length()});
        return c;
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
