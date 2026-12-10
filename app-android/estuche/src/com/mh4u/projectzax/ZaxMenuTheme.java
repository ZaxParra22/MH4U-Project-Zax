// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.widget.SeekBar;

/** Mirrors the launcher palette. Its activity intent carries the selected theme into the game process. */
public final class ZaxMenuTheme {
    public final boolean dark;
    public final int background, panel, foreground, secondary, line, ripple, page;
    private static final ZaxMenuTheme LIGHT=new ZaxMenuTheme(false), DARK=new ZaxMenuTheme(true);

    private ZaxMenuTheme(boolean dark) {
        this.dark=dark;
        // (0.2.0-beta 137, Zax: «que no tengan todo lleno de negro, tapan la visibilidad… aplica para todos») the panels'
        // page lets the game show through; its rows and cards keep their own darker bands
        background=dark?0xff080808:0xffffffff;
        page=dark?0x9e000000:0xccffffff;
        panel=dark?0xff191919:0xfff4f4f4;
        foreground=dark?0xfff5f5f5:0xff121212;
        secondary=dark?0xffcccccc:0xff484848;
        line=dark?0xff666666:0xffaaaaaa;
        ripple=dark?0x44ffffff:0x33000000;
    }
    /** (0.2.0-beta 135, Zax: «solo el tema oscuro se queda para todo, dentro o fuera») the dark one, always. */
    public static ZaxMenuTheme from(Context context) {
        return DARK;
    }
    public void tint(SeekBar bar) {
        ColorStateList ink=ColorStateList.valueOf(foreground);
        bar.setProgressTintList(ink);
        bar.setThumbTintList(ink);
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(line));
    }
}
