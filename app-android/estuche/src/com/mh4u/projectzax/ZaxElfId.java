// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;

/**
 * Motor Zax: the text a 64-bit little-endian ELF library keeps at one of its dynamic symbols; for the code library,
 * rc_library_id, the build it was made from (ValHabarRuntime.prepare). The file is mapped, never loaded: the symbol is
 * found in .dynsym by name, then its address is placed in the file through the loadable segment that holds it, so the
 * answer does not depend on the section the linker put it in. Anything out of place (not ELF64 LE, no such symbol, an
 * undefined one, a table running past the end of the file) gives "".
 */
final class ZaxElfId {
    private ZaxElfId() {}

    private static final int MAGIC = 0x464C457F;  // "\177ELF", read little-endian
    private static final int PT_LOAD = 1, SHT_DYNSYM = 11, SHN_UNDEF = 0, SHN_LORESERVE = 0xFF00;
    private static final int MOST = 64;           // the longest text read at the symbol

    static String text(File library, String symbol) throws IOException {
        try (FileChannel ch = FileChannel.open(library.toPath(), StandardOpenOption.READ)) {
            final long size = ch.size();
            if (size < 64 || size > Integer.MAX_VALUE) return "";
            return find(ch.map(FileChannel.MapMode.READ_ONLY, 0, size).order(ByteOrder.LITTLE_ENDIAN), symbol);
        } catch (RuntimeException broken) {  // (a header or a table pointing outside the file)
            return "";
        }
    }

    static String find(ByteBuffer elf, String symbol) {
        if (elf.limit() < 64 || elf.getInt(0) != MAGIC || elf.get(4) != 2 || elf.get(5) != 1) return "";
        final Table sections = new Table(elf, elf.getLong(0x28), elf.getShort(0x3A) & 0xFFFF, elf.getShort(0x3C) & 0xFFFF, 64);
        final byte[] wanted = (symbol + '\0').getBytes(StandardCharsets.US_ASCII);
        for (int s = 0; s < sections.count; s++) {
            final int at = sections.entry(s);
            if (elf.getInt(at + 4) != SHT_DYNSYM) continue;
            final long names = elf.getInt(at + 0x28) & 0xFFFFFFFFL;  // sh_link: the symbols' string table
            if (names == 0 || names >= sections.count) return "";
            final int strtab = sections.entry((int) names);
            final long entry = elf.getLong(at + 0x38);
            final Table symbols = new Table(elf, elf.getLong(at + 0x18), entry, entry > 0 ? elf.getLong(at + 0x20) / entry : 0, 24);
            final long strings = elf.getLong(strtab + 0x18), stringsEnd = strings + elf.getLong(strtab + 0x20);
            if (!fits(elf, strings, stringsEnd - strings)) return "";
            for (int k = 0; k < symbols.count; k++) {
                final int sym = symbols.entry(k);
                final long name = strings + (elf.getInt(sym) & 0xFFFFFFFFL);
                final int section = elf.getShort(sym + 6) & 0xFFFF;
                if (name + wanted.length > stringsEnd || section == SHN_UNDEF || section >= SHN_LORESERVE) continue;
                if (!same(elf, (int) name, wanted)) continue;
                final long where = inFile(elf, elf.getLong(sym + 8));
                return where < 0 ? "" : ascii(elf, (int) where);
            }
            return "";
        }
        return "";
    }

    /** A run of fixed-size records in the file (headers, symbols); empty when it does not fit in the file. */
    private static final class Table {
        final int first, size, count;
        Table(ByteBuffer elf, long offset, long entrySize, long entries, int smallest) {
            final boolean ok = entrySize >= smallest && entries >= 0 && entries <= Integer.MAX_VALUE / entrySize
                    && fits(elf, offset, entrySize * entries);
            first = ok ? (int) offset : 0;
            size = ok ? (int) entrySize : 0;
            count = ok ? (int) entries : 0;
        }
        int entry(int i) { return first + i * size; }
    }

    private static boolean fits(ByteBuffer elf, long offset, long bytes) {
        return offset >= 0 && bytes >= 0 && offset + bytes <= elf.limit();
    }

    private static boolean same(ByteBuffer elf, int at, byte[] wanted) {
        for (int i = 0; i < wanted.length; i++) if (elf.get(at + i) != wanted[i]) return false;
        return true;
    }

    /** The file offset of a virtual address, through the PT_LOAD segment whose file bytes hold it; -1 when none does. */
    private static long inFile(ByteBuffer elf, long address) {
        final Table segments = new Table(elf, elf.getLong(0x20), elf.getShort(0x36) & 0xFFFF, elf.getShort(0x38) & 0xFFFF, 56);
        for (int i = 0; i < segments.count; i++) {
            final int ph = segments.entry(i);
            if (elf.getInt(ph) != PT_LOAD) continue;
            final long offset = elf.getLong(ph + 0x08), start = elf.getLong(ph + 0x10), length = elf.getLong(ph + 0x20);
            if (address >= start && address - start < length) return offset + (address - start);
        }
        return -1;
    }

    private static String ascii(ByteBuffer elf, int at) {
        final int end = (int) Math.min(elf.limit(), (long) at + MOST);
        int n = 0;
        while (at + n < end && elf.get(at + n) != 0) n++;
        final byte[] text = new byte[n];
        for (int i = 0; i < n; i++) text[i] = elf.get(at + i);
        return new String(text, StandardCharsets.US_ASCII).trim();
    }
}
