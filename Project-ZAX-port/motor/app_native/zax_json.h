// MH4U-Project Zax (Zax, 0.4.67): a string as JSON text, for what the engine hands the port's Java panels
// (zax_network.inc's snapshot). Quotes around it; the quote, the backslash and the control characters escaped; the
// rest (UTF-8 included) as it is.
#pragma once
#include <cstdio>
#include <string>

inline std::string zax_json_text(const std::string& s) {
    std::string out;
    out.reserve(s.size() + 2);
    out += '"';
    for (const unsigned char c : s) {
        switch (c) {
        case '"': out += "\\\""; break;
        case '\\': out += "\\\\"; break;
        case '\n': out += "\\n"; break;
        case '\r': out += "\\r"; break;
        case '\t': out += "\\t"; break;
        case '\b': out += "\\b"; break;
        case '\f': out += "\\f"; break;
        default:
            if (c < 0x20) {
                char hex[8];
                std::snprintf(hex, sizeof hex, "\\u%04x", c);
                out += hex;
            } else {
                out += static_cast<char>(c);
            }
        }
    }
    out += '"';
    return out;
}
