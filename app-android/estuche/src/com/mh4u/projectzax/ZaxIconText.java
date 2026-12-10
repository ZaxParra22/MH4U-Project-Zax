// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ImageSpan;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * (0.4.46) A text that names the port's buttons by their pictures: each {name} becomes that button of the port, at the
 * text's height, never a console letter (Zax: «descripciones por los iconos del port»). The pictures are the buttons' own
 * art in the assets (gran-espada/portada/zax-gs-name.png; the kick's gran-espada/combate/patada.png), the same the
 * player sees on the screen. Used by the menu's Funciones (its descriptions and pages) and by their screens.
 */
final class ZaxIconText {
    private ZaxIconText() {}

    private static final Map<String, Bitmap> ART = new HashMap<>();

    /** `text` with its {name}s as pictures `lineHeight` × 1.35 tall; a text without braces comes back as it is. */
    static CharSequence spans(Context c, String text, int lineHeight) {
        if (text == null || text.indexOf('{') < 0) return text;
        SpannableStringBuilder out = new SpannableStringBuilder();
        int size = Math.max(1, Math.round(lineHeight * 1.35f));
        int at = 0;
        while (at < text.length()) {
            int open = text.indexOf('{', at), close = open < 0 ? -1 : text.indexOf('}', open);
            if (open < 0 || close < 0) { out.append(text.substring(at)); break; }
            out.append(text, at, open);
            String name = text.substring(open + 1, close);
            Bitmap picture = picture(c, name);
            int start = out.length();
            out.append(name);
            if (picture != null) {
                BitmapDrawable d = new BitmapDrawable(c.getResources(), picture);
                d.setBounds(0, 0, size, size);
                out.setSpan(new ImageSpan(d, ImageSpan.ALIGN_BOTTOM), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            at = close + 1;
        }
        return out;
    }

    /** The button's picture (kept once read), or null when the APK has none by that name. */
    static synchronized Bitmap picture(Context c, String name) {
        if (ART.containsKey(name)) return ART.get(name);
        String path = name.equals("patada") ? "gran-espada/combate/patada.png" : "gran-espada/portada/zax-gs-" + name + ".png";
        Bitmap b = null;
        try (InputStream in = c.getAssets().open(path)) { b = BitmapFactory.decodeStream(in); }
        catch (java.io.IOException missing) { android.util.Log.w("ZaxIconText", "falta " + path); }
        ART.put(name, b);
        return b;
    }
}
