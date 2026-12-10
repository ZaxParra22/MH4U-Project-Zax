// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** Resolution is represented by quarter steps; the percentage is relative to the selected profile. */
final class ZaxRender {
    static native int read(String key);
    static native boolean write(String key,int value);
    /** Where the eyes are against the screen (right and down, -1 to 1), for the 3D relief: ZaxTilt. */
    static native void tilt(float x,float y);
    private ZaxRender() {}
}
