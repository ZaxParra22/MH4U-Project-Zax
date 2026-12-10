// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.regex.Pattern;

/** Follows complete keyboard lifecycle records from the motor's own stderr file. */
final class ZaxNameWatch {
    private static final String PREFIX = "[Info] Frontend: keyboard: ";
    private static final Pattern OPEN = Pattern.compile(
            "the game asks for a text \\(up to [0-9]{1,5} characters(?:, numbers)?, [0-3] button\\(s\\), rule [0-9]{1,10}\\)");
    private final byte[] block = new byte[16384];
    private final StringBuilder marker = new StringBuilder(100);
    private long device = -1, inode = -1, cursor;
    private int prefixPosition;
    private boolean skip, open, published;

    static boolean sameFile(long aDev, long aIno, long bDev, long bIno) {
        return aDev == bDev && aIno == bIno;
    }

    Boolean read(RandomAccessFile source, long dev, long ino) throws IOException {
        long end = source.length();
        if (!sameFile(dev, ino, device, inode) || cursor > end) {
            device = dev;
            inode = ino;
            cursor = 0;
            open = false;
            newLine();
        }
        source.seek(cursor);
        long limit = Math.min(end, cursor + 131072L);
        while (cursor < limit) {
            int got = source.read(block, 0, (int)Math.min(block.length, limit - cursor));
            if (got <= 0) return null;
            for (int n = 0; n < got; n++) feed(block[n] & 255);
            cursor += got;
        }
        if (cursor < end || published == open) return null;
        published = open;
        return open;
    }

    private void newLine() {
        prefixPosition = 0;
        skip = false;
        marker.setLength(0);
    }

    private void feed(int c) {
        if (c == '\n') {
            if (!skip && prefixPosition == PREFIX.length()) {
                if (OPEN.matcher(marker).matches()) open = true;
                else if ("closed".contentEquals(marker)) open = false;
            }
            newLine();
        } else if (!skip && c != '\r') {
            if (prefixPosition < PREFIX.length()) {
                skip = c != PREFIX.charAt(prefixPosition++);
            } else if (marker.length() < 100) marker.append((char)c);
            else skip = true;
        }
    }

    /** Owns the automatic panel change until the user explicitly changes it. */
    static final class Panel {
        private boolean owned;
        Boolean observe(boolean open, boolean alreadyVisible) {
            if (open && !alreadyVisible) { owned = true; return true; }
            if (!open && owned) { owned = false; return alreadyVisible ? Boolean.FALSE : null; }
            return null;
        }
        void manual() { owned = false; }
    }
}
