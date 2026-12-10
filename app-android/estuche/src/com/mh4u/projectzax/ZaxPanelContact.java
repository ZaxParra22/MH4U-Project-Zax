// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

/** Observes the initial contact without changing how the menu dispatches input. */
final class ZaxPanelContact {
    static void onDown(ViewGroup panel, MotionEvent event) {
        int action = event.getActionMasked();
        if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_POINTER_DOWN) return;
        int index = event.getActionIndex();
        int[] window = new int[2];
        panel.getLocationOnScreen(window);
        int x = window[0] + Math.round(event.getX(index));
        int y = window[1] + Math.round(event.getY(index));
        panel.getRootView().getLocationOnScreen(window);
        View button = hit(panel, x-window[0], y-window[1], new Rect());
        if (button == null) return;
        button.getLocationOnScreen(window);
        ZaxTouchBurst.emit(button, x - window[0], y - window[1]);
    }

    private static View hit(View view, int x, int y, Rect box) {
        if (!view.isShown() || !view.isEnabled() || !view.getGlobalVisibleRect(box) || !box.contains(x,y)) return null;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = group.getChildCount()-1; i >= 0; i--) {
                View button = hit(group.getChildAt(i), x, y, box);
                if (button != null) return button;
            }
        }
        return view.isClickable() && !(view instanceof ViewGroup) ? view : null;
    }
    private ZaxPanelContact() {}
}
