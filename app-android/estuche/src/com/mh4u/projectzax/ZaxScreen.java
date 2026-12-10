// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;
import android.app.Activity;
import android.os.Build;
import android.view.Window;
import android.view.WindowManager;

public final class ZaxScreen {
    private ZaxScreen() {}
    public static void expand(Activity activity) {
        Window window=activity.getWindow();
        WindowManager.LayoutParams attributes=window.getAttributes();
        attributes.layoutInDisplayCutoutMode=Build.VERSION.SDK_INT>=30
            ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        window.setAttributes(attributes);
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if(Build.VERSION.SDK_INT>=30) window.setDecorFitsSystemWindows(false);
        window.getDecorView().setSystemUiVisibility(5894);
    }
}