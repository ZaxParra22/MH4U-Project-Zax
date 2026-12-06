package com.mh4u.projectzax;

/** Geometry and paging shared by touch, keyboard and accessibility actions. */
final class ZaxRadialPages {
    static final int SECTORS = 3;
    static final int SETTINGS_PER_PAGE = 3;
    private final int count;
    private int first;
    private int settingPage;
    ZaxRadialPages(int count) {
        if (count < SECTORS) throw new IllegalArgumentException("At least three sectors required");
        this.count = count;
    }
    int categoryAt(int slot) { return Math.floorMod(first + slot, count); }
    int slotOf(int category) { return Math.floorMod(category - first, count); }
    void rotate(int step) { first = Math.floorMod(first + Integer.signum(step), count); }
    int categoryAtAngle(double radians) {
        double angle = Math.max(-Math.PI, Math.min(0, radians));
        int slot = Math.min(SECTORS - 1, (int)((angle + Math.PI) * SECTORS / Math.PI));
        return categoryAt(slot);
    }
    int page() { return settingPage; }
    int pages(int settings) { return Math.max(1,(settings + SETTINGS_PER_PAGE - 1) / SETTINGS_PER_PAGE); }
    void openPage(int requested, int settings) {
        settingPage = Math.max(0, Math.min(pages(settings) - 1, requested));
    }
    boolean shows(int ordinal) { return ordinal / SETTINGS_PER_PAGE == settingPage; }
}
