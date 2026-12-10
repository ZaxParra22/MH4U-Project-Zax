// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/** (0.0.7 prueba 424, Zax: «un botón Donar en el menú de ajustes y en el inicio») ProjectZax's Ko-fi page. */
final class ZaxDonar {
    static final String URL = "https://ko-fi.com/projectzax";
    private ZaxDonar() {}
    static void abrir(Context c) {
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException none) {
            Toast.makeText(c, ZaxLang.t("No hay un navegador en este teléfono."), Toast.LENGTH_LONG).show();
        }
    }
}
