// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the phone's GPU, asked once (zax_gpu.h): one Vulkan instance, the first time something
// needs it (until 0.4.72 it was asked for twice at every start, each time a whole instance), and the answer is logged.
#include "zax_gpu.h"

#define VK_NO_PROTOTYPES
#include <vulkan/vulkan.h>

#include <dlfcn.h>

#include <algorithm>
#include <cctype>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>

#include "zax_driver.h"

namespace {

struct Gpu {
    std::string nombre;
    uint32_t api = 0, imagen_max = 0;
};

// The system's driver, through the system's loader (a player's own is the game's business: zax_driver.cpp). The library
// stays loaded: not every driver survives being unloaded, and the game opens it again.
Gpu Preguntar() {
    Gpu g;
    void* vulkan = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    if (vulkan == nullptr) return g;
    const auto proc = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(vulkan, "vkGetInstanceProcAddr"));
    if (proc == nullptr) return g;
    const auto crear = reinterpret_cast<PFN_vkCreateInstance>(proc(VK_NULL_HANDLE, "vkCreateInstance"));
    if (crear == nullptr) return g;
    VkApplicationInfo app{};
    app.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    app.pApplicationName = "MH4U-Project Zax: GPU";
    app.apiVersion = VK_API_VERSION_1_0;
    VkInstanceCreateInfo pedido{};
    pedido.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    pedido.pApplicationInfo = &app;
    VkInstance instancia = VK_NULL_HANDLE;
    if (crear(&pedido, nullptr, &instancia) != VK_SUCCESS) return g;
    const auto listar = reinterpret_cast<PFN_vkEnumeratePhysicalDevices>(proc(instancia, "vkEnumeratePhysicalDevices"));
    const auto datos = reinterpret_cast<PFN_vkGetPhysicalDeviceProperties>(proc(instancia, "vkGetPhysicalDeviceProperties"));
    const auto destruir = reinterpret_cast<PFN_vkDestroyInstance>(proc(instancia, "vkDestroyInstance"));
    uint32_t cuantos = 0;
    if (listar != nullptr && datos != nullptr && listar(instancia, &cuantos, nullptr) == VK_SUCCESS && cuantos > 0) {
        std::vector<VkPhysicalDevice> todos(cuantos);
        if (listar(instancia, &cuantos, todos.data()) == VK_SUCCESS && cuantos > 0) {
            VkPhysicalDeviceProperties p{};
            datos(todos[0], &p);  // (the first: the phone's only one)
            g.nombre = p.deviceName;
            g.api = p.apiVersion;
            g.imagen_max = std::min({p.limits.maxImageDimension2D, p.limits.maxFramebufferWidth, p.limits.maxFramebufferHeight});
        }
    }
    if (destruir != nullptr) destruir(instancia, nullptr);
    return g;
}

const Gpu& LaGpu() {
    static const Gpu gpu = [] {
        Gpu g = Preguntar();
        if (const char* e = std::getenv("MH4U_GPU_NAME"); e != nullptr && *e != 0) {
            g.nombre = e;
            std::replace(g.nombre.begin(), g.nombre.end(), '_', ' ');
        }
        if (const char* e = std::getenv("MH4U_GPU_API"); e != nullptr && *e != 0) {
            unsigned mayor = 0, menor = 0, parche = 0;
            if (std::sscanf(e, "%u.%u.%u", &mayor, &menor, &parche) >= 2) g.api = VK_MAKE_API_VERSION(0, mayor, menor, parche);
        }
        if (const char* e = std::getenv("MH4U_GPU_MAX_IMAGE"); e != nullptr && std::atoi(e) > 0)
            g.imagen_max = static_cast<uint32_t>(std::atoi(e));
        std::fprintf(stderr, "[Info] Zax: GPU %s, Vulkan %u.%u.%u, images up to %u\n",
                     g.nombre.empty() ? "(none answered)" : g.nombre.c_str(), VK_API_VERSION_MAJOR(g.api),
                     VK_API_VERSION_MINOR(g.api), VK_API_VERSION_PATCH(g.api), g.imagen_max);
        return g;
    }();
    return gpu;
}

// The model's number after "Adreno" ("Adreno (TM) 619": 619), or -1
int NumeroAdreno(const std::string& nombre) {
    std::string bajo = nombre;
    for (char& c : bajo) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    size_t i = bajo.find("adreno");
    if (i == std::string::npos) return -1;
    i += 6;
    for (;;) {  // (a space, a dash, and the trademark every Adreno puts before its number)
        if (i < bajo.size() && (bajo[i] == ' ' || bajo[i] == '-')) ++i;
        else if (bajo.compare(i, 4, "(tm)") == 0) i += 4;
        else break;
    }
    if (i >= bajo.size() || !std::isdigit(static_cast<unsigned char>(bajo[i]))) return -1;
    return std::atoi(bajo.c_str() + i);
}

}  // namespace

std::string zax_gpu_nombre() { return LaGpu().nombre; }
uint32_t zax_gpu_api() { return LaGpu().api; }
uint32_t zax_gpu_imagen_max() { return LaGpu().imagen_max; }

int zax_gpu_escala_max() {
    const uint32_t lado = LaGpu().imagen_max;
    return lado >= 1024 ? static_cast<int>(lado / 1024) : 0;
}

bool zax_adreno_bandas() {
    const Gpu& g = LaGpu();
    if (g.api == 0 || g.nombre.find("Adreno") == std::string::npos) return false;
    const bool antiguo = g.api < VK_MAKE_API_VERSION(0, 1, 1, 128);
    const bool el_619 = NumeroAdreno(g.nombre) == 619 && g.api < VK_MAKE_API_VERSION(0, 1, 2, 0);
    return (antiguo || el_619) && !zax_driver_propio();
}

int zax_adreno_escala(int veces, bool pedido) {
    return pedido && veces < 3 && zax_adreno_bandas() ? 3 : veces;
}

namespace {
// The number after `marca` in `bajo` (lower case: "mali-g57 mc2", "g57"), skipping '-', ' ' and a letter prefix given
std::string Bajo(const std::string& t) { std::string b = t; for (char& c : b) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c))); return b; }
int NumeroTras(const std::string& bajo, const char* marca) {
    size_t i = bajo.find(marca);
    if (i == std::string::npos) return -1;
    i += std::strlen(marca);
    while (i < bajo.size() && (bajo[i] == ' ' || bajo[i] == '-')) ++i;
    if (i >= bajo.size() || !std::isdigit(static_cast<unsigned char>(bajo[i]))) return -1;
    return std::atoi(bajo.c_str() + i);
}
// The cores a Mali or an Immortalis says it has ("mc2", "mp1"), 0 when the name does not say
int NucleosMali(const std::string& bajo) {
    for (const char* m : {" mc", " mp", "-mc", "-mp"}) {
        const size_t i = bajo.find(m);
        if (i != std::string::npos && i + 3 < bajo.size() + 1 && std::isdigit(static_cast<unsigned char>(bajo[i + 3])))
            return std::atoi(bajo.c_str() + i + 3);
    }
    return 0;
}
int TopeAdreno(int n) {
    if (n >= 700) return 7;                 // 7xx (Snapdragon 8 Gen 1 and after)
    if (n >= 650) return 6;                 // 650, 660, 680, 690
    if (n >= 640) return 5;                 // 640, 642L, 643, 644
    if (n >= 616) return 4;                 // 616, 618, 619, 620, 630
    if (n >= 600) return 3;                 // 605, 610, 612, 613
    if (n >= 530) return 3;                 // 530, 540
    if (n >= 500) return 2;                 // 505, 506, 508, 509, 510, 512
    return 1;                               // 3xx, 4xx
}
int TopeMali(const std::string& bajo) {
    if (bajo.find("immortalis") != std::string::npos) return 7;
    int n = NumeroTras(bajo, "mali-g");
    if (n < 0) n = NumeroTras(bajo, "mali g");
    const int nucleos = NucleosMali(bajo);
    int tope;
    if (n < 0) tope = 1;                                    // Mali-T, Mali-400/450: the oldest
    else if (n >= 900) tope = 7;                            // G925 and after
    else if (n >= 710 && n < 800) tope = 6;                 // G710, G715, G720
    else if (n >= 610 && n < 700) tope = 5;                 // G610, G615, G620
    else if (n == 77 || n == 78) tope = 5;
    else if (n == 68 || n == 76) tope = 5;
    else if (n == 57) tope = 3;                             // Dimensity 700/6020, Unisoc T606/T616/T820, Exynos 850
    else if (n == 72 || n == 71) tope = 2;
    else if (n == 52) tope = 2;                             // Helio G35…G99's MC2
    else tope = 1;                                          // G51, G31 and the like
    if (nucleos == 1) tope = std::max(1, tope - 1);         // one core alone: a step under its family (T606's MP1)
    else if (nucleos >= 9 && tope < 7) tope += 1;           // many cores: a step over
    return tope;
}
}  // namespace

int zax_gpu_nivel_tope() {
    const std::string bajo = Bajo(LaGpu().nombre);
    if (bajo.empty()) return 7;
    if (const int n = NumeroAdreno(LaGpu().nombre); n >= 0) return TopeAdreno(n);
    if (bajo.find("adreno") != std::string::npos) return 3;          // an Adreno without its number
    if (bajo.find("mali") != std::string::npos || bajo.find("immortalis") != std::string::npos) return TopeMali(bajo);
    if (bajo.find("powervr") != std::string::npos) {
        if (bajo.find("bxm") != std::string::npos || bajo.find("dxt") != std::string::npos) return 3;  // newer Rogues
        return 1;                                                    // GE8100…GE8322, GM9446: the low ones
    }
    if (bajo.find("xclipse") != std::string::npos) return 6;
    if (bajo.find("maleoon") != std::string::npos) return 5;
    return 7;
}

