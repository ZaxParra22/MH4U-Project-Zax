// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Saves only the game's rendering surface, optionally including its own touch controls. */
final class ZaxGameCapture {
    private static final AtomicBoolean busy = new AtomicBoolean();

    static boolean include(Activity game) {
        return game.getSharedPreferences("capture", 0).getBoolean("controls", false);
    }
    static void setInclude(Activity game, boolean value) {
        game.getSharedPreferences("capture", 0).edit().putBoolean("controls", value).apply();
    }
    private static <T extends View> T find(View view, Class<T> cls) {
        if (cls.isInstance(view)) return cls.cast(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = 0; i < group.getChildCount(); i++) {
                T hit = find(group.getChildAt(i), cls);
                if (hit != null) return hit;
            }
        }
        return null;
    }
    private static void message(Activity game, String text) {
        if (!game.isDestroyed()) Toast.makeText(game, ZaxLang.t(text), Toast.LENGTH_SHORT).show();
    }
    static void take(Activity game) {
        View root = game.getWindow().getDecorView();
        SurfaceView surface = find(root, SurfaceView.class);
        if (surface == null || !surface.getHolder().getSurface().isValid() ||
            surface.getWidth() <= 0 || surface.getHeight() <= 0) {
            message(game, "Espera a que aparezca la escena."); return;
        }
        if (!busy.compareAndSet(false, true)) return;
        try {
            Bitmap pic = Bitmap.createBitmap(surface.getWidth(), surface.getHeight(), Bitmap.Config.ARGB_8888);
            boolean controls = include(game);
            PixelCopy.request(surface, pic, result -> {
                if (result != PixelCopy.SUCCESS || game.isDestroyed()) {
                    pic.recycle(); busy.set(false); message(game, "La escena todavía no tiene imagen."); return;
                }
                ZaxMotorControls overlay = find(root, ZaxMotorControls.class);
                if (controls && overlay != null && !ZaxMotorControls.cleanView(game)) {
                    int[] scene = new int[2], buttons = new int[2];
                    surface.getLocationInWindow(scene); overlay.getLocationInWindow(buttons);
                    Canvas canvas = new Canvas(pic);
                    canvas.translate(buttons[0] - scene[0], buttons[1] - scene[1]);
                    overlay.draw(canvas);
                }
                new Thread(() -> save(game, pic), "ZaxCapture").start();
            }, new Handler(Looper.getMainLooper()));
        } catch (IllegalArgumentException | OutOfMemoryError ex) {
            busy.set(false); message(game, "No se pudo capturar la escena.");
        }
    }
    /**
     * (0.4.35, Partidas) The scene as it is now, small (480 pixels wide, the game alone: no controls nor menus), into
     * `target` as a PNG; then `done` on the UI thread, with true when it was written. For a save's icon.
     */
    static void sceneThumbnail(Activity game, File target, java.util.function.Consumer<Boolean> done) {
        View root = game.getWindow().getDecorView();
        SurfaceView surface = find(root, SurfaceView.class);
        if (surface == null || !surface.getHolder().getSurface().isValid() || surface.getWidth() <= 0 || surface.getHeight() <= 0) {
            done.accept(false); return;
        }
        int w = 480, h = Math.max(1, Math.round(480f * surface.getHeight() / surface.getWidth()));
        try {
            Bitmap pic = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            PixelCopy.request(surface, pic, result -> {
                if (result != PixelCopy.SUCCESS || game.isDestroyed()) { pic.recycle(); done.accept(false); return; }
                new Thread(() -> {
                    boolean ok = false;
                    File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
                    try {
                        File dir = target.getParentFile();
                        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException();
                        try (FileOutputStream out = new FileOutputStream(tmp)) {
                            if (!pic.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException();
                        }
                        ok = tmp.renameTo(target) || (target.delete() && tmp.renameTo(target));
                    } catch (IOException | SecurityException failed) {
                        ok = false;
                    } finally {
                        tmp.delete();
                        pic.recycle();
                    }
                    boolean written = ok;
                    game.runOnUiThread(() -> done.accept(written));
                }, "ZaxSceneThumb").start();
            }, new Handler(Looper.getMainLooper()));
        } catch (IllegalArgumentException | OutOfMemoryError ex) {
            done.accept(false);
        }
    }
    /** The captures taken with Captura de pantalla (Pictures/Capturas), newest first. */
    static File[] captures(Activity game) {
        File base = game.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        File[] list = base == null ? null : new File(base, "Capturas").listFiles(f -> f.isFile() && f.getName().endsWith(".png"));
        if (list == null) return new File[0];
        java.util.Arrays.sort(list, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return list;
    }
    private static void save(Activity game, Bitmap pic) {
        File target = null;
        try {
            File base = game.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
            if (base == null) throw new IOException();
            File dir = new File(base, "Capturas");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
            target = File.createTempFile("MH4U-", ".png", dir);
            try (FileOutputStream out = new FileOutputStream(target)) {
                if (!pic.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException();
            }
            String label = "Captura guardada en Pictures/Capturas/" + target.getName();
            game.runOnUiThread(() -> message(game, label));
        } catch (IOException | SecurityException failed) {
            if (target != null) target.delete();
            game.runOnUiThread(() -> message(game, "No se pudo guardar la captura."));
        } finally {
            pic.recycle(); busy.set(false);
        }
    }
}
