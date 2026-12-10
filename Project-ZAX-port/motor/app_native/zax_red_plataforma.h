// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (PC): what the room (zax_sala.cpp) and the Wi-Fi's search (zax_lan.cpp) need of the system's network,
// the same on the phone (POSIX sockets, getifaddrs) and on Windows (Winsock 2, GetAdaptersAddresses).
#pragma once

#include <cstdint>
#include <vector>

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <winsock2.h>
#include <ws2tcpip.h>
#include <iphlpapi.h>
#include <windows.h>
using zax_socket_t = SOCKET;
inline constexpr zax_socket_t kZaxSinSocket = INVALID_SOCKET;
using ssize_t_zax = int;
inline void zax_cerrar_socket(zax_socket_t s) { closesocket(s); }
inline int zax_poll(pollfd* p, unsigned long n, int ms) { return WSAPoll(p, n, ms); }
inline void zax_red_iniciar() {  // (Winsock counts its starts: one more is harmless)
    static const bool hecho = [] {
        WSADATA d;
        return WSAStartup(MAKEWORD(2, 2), &d) == 0;
    }();
    (void)hecho;
}
#define ZAX_SOCK_CLOEXEC 0
#else
#include <arpa/inet.h>
#include <ifaddrs.h>
#include <net/if.h>
#include <netinet/in.h>
#include <poll.h>
#include <sys/socket.h>
#include <unistd.h>
using zax_socket_t = int;
inline constexpr zax_socket_t kZaxSinSocket = -1;
using ssize_t_zax = ssize_t;
inline void zax_cerrar_socket(zax_socket_t s) { close(s); }
inline int zax_poll(pollfd* p, unsigned long n, int ms) { return poll(p, static_cast<nfds_t>(n), ms); }
inline void zax_red_iniciar() {}
#define ZAX_SOCK_CLOEXEC SOCK_CLOEXEC
#endif

// This machine's IPv4 addresses that are up and not the loopback, each with its network's broadcast address (0 when
// the network has none)
struct ZaxInterfaz {
    in_addr direccion{}, difusion{};
};
inline std::vector<ZaxInterfaz> zax_interfaces() {
    std::vector<ZaxInterfaz> v;
#ifdef _WIN32
    ULONG largo = 16 * 1024;
    std::vector<unsigned char> memoria;
    ULONG r = ERROR_BUFFER_OVERFLOW;
    for (int i = 0; i < 3 && r == ERROR_BUFFER_OVERFLOW; ++i) {
        memoria.resize(largo);
        r = GetAdaptersAddresses(AF_INET, GAA_FLAG_SKIP_ANYCAST | GAA_FLAG_SKIP_MULTICAST | GAA_FLAG_SKIP_DNS_SERVER, nullptr,
                                 reinterpret_cast<IP_ADAPTER_ADDRESSES*>(memoria.data()), &largo);
    }
    if (r != NO_ERROR) return v;
    for (auto* a = reinterpret_cast<IP_ADAPTER_ADDRESSES*>(memoria.data()); a != nullptr; a = a->Next) {
        if (a->OperStatus != IfOperStatusUp || a->IfType == IF_TYPE_SOFTWARE_LOOPBACK) continue;
        for (auto* u = a->FirstUnicastAddress; u != nullptr; u = u->Next) {
            if (u->Address.lpSockaddr == nullptr || u->Address.lpSockaddr->sa_family != AF_INET) continue;
            ZaxInterfaz i;
            i.direccion = reinterpret_cast<sockaddr_in*>(u->Address.lpSockaddr)->sin_addr;
            const unsigned bits = u->OnLinkPrefixLength;
            if (bits > 0 && bits < 31) {
                const std::uint32_t mascara = bits >= 32 ? 0xffffffffu : ~(0xffffffffu >> bits);
                i.difusion.s_addr = htonl(ntohl(i.direccion.s_addr) | ~mascara);
            }
            v.push_back(i);
        }
    }
#else
    ifaddrs* todas = nullptr;
    if (getifaddrs(&todas) != 0) return v;
    for (ifaddrs* i = todas; i != nullptr; i = i->ifa_next) {
        if (i->ifa_addr == nullptr || i->ifa_addr->sa_family != AF_INET) continue;
        if (!(i->ifa_flags & IFF_UP) || (i->ifa_flags & IFF_LOOPBACK)) continue;
        ZaxInterfaz z;
        z.direccion = reinterpret_cast<sockaddr_in*>(i->ifa_addr)->sin_addr;
        if ((i->ifa_flags & IFF_BROADCAST) && i->ifa_broadaddr != nullptr) z.difusion = reinterpret_cast<sockaddr_in*>(i->ifa_broadaddr)->sin_addr;
        v.push_back(z);
    }
    freeifaddrs(todas);
#endif
    return v;
}
