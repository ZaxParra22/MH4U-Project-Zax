// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** (0.2.0-beta 137, Zax: «que no tengan todo lleno de negro, tapan la visibilidad; como las filas del menú, y aplica para
 *  todos») A panel's page as the menu's rows: the page itself translucent, each row of its lists a dark band fading at
 *  its ends (ZaxMenuSurface), the texts with a shadow. A row is a child of a vertical list with no background of its own;
 *  what is inside a band gets no band again. Rows added later (the panels rebuild their lists) get theirs as they come. */
final class ZaxVeil {
    private ZaxVeil() {}

    /** (138, Zax: «hay ajustes que desaparecen; que no sea degradado en ciertas partes, que sea acorde a las descripciones
     *  y a los cuadros») A row's box: an even dark fill with round corners, as wide as what it holds; no fade at its ends,
     *  so a text over a bright scene stays readable to its last letter. */
    static GradientDrawable card(Context c, boolean strong) {
        GradientDrawable g = new GradientDrawable();
        float d = c.getResources().getDisplayMetrics().density;
        g.setCornerRadius(0);  // (0.0.5c, Zax: «todo filo»)
        g.setColor(strong ? 0xe0000000 : 0xb8000000);
        return g;
    }

    static void watch(ViewGroup page) {
        if (page == null) return;
        page.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) { dress(page, child); }
            @Override public void onChildViewRemoved(View parent, View child) {}
        });
        for (int i = 0; i < page.getChildCount(); i++) dress(page, page.getChildAt(i));
    }

    /** One child of a list: a band when it is a row (a line of views, or a text) with no background; a list inside a
     *  list (or a scroll) is looked into, and watched too. */
    private static void dress(ViewGroup parent, View v) {
        if (v instanceof ScrollView) {
            View inner = ((ScrollView) v).getChildCount() > 0 ? ((ScrollView) v).getChildAt(0) : null;
            if (inner instanceof ViewGroup) watch((ViewGroup) inner);
            return;
        }
        boolean list = v instanceof LinearLayout && ((LinearLayout) v).getOrientation() == LinearLayout.VERTICAL
            && ((LinearLayout) v).getChildCount() > 2 && v.getBackground() == null;
        if (list) {
            watch((ViewGroup) v);
            return;
        }
        shade(v);  // (138: the page is painted whole, ZaxPageFade; the rows keep their own look)
    }

    /** A text's box as wide as its text (not the whole page). */
    static void fit(View v) {
        if (!(v instanceof TextView) || v instanceof android.widget.Button) return;
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams && ((LinearLayout.LayoutParams) lp).weight == 0) {
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            v.setLayoutParams(lp);
        }
    }

    static void shade(View v) {
        if (v instanceof TextView) {
            float d = v.getResources().getDisplayMetrics().density;
            ((TextView) v).setShadowLayer(2 * d, 0, d, 0xcc000000);
        }
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) shade(((ViewGroup) v).getChildAt(i));
    }
}
