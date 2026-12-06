package com.mh4u.projectzax;

/** Resolution is represented by quarter steps; the percentage is relative to the selected profile. */
final class ZaxRender {
    static native int read(String key);
    static native boolean write(String key,int value);
    /** Where the eyes are against the screen (right and down, -1 to 1), for the 3D relief: ZaxTilt. */
    static native void tilt(float x,float y);
    private ZaxRender() {}
}
