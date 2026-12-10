// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
/*
 * MH4U-Project Zax (Zax, 0.4.74: «quiero mi base apk»): los dos lanzadores de la recompilación en el teléfono
 * (ZaxRecompilador.java), programas nuestros que van en el APK como librerías.
 *
 * Android solo deja correr programas desde la carpeta de librerías nativas de la app (la lib/arm64-v8a del APK, abierta
 * al instalar: android:extractNativeLibs), nunca desde los archivos de la app (W^X, Android 10 en adelante). Python y Zig
 * se bajan la primera vez a los archivos de la app (ZaxHerramientas), así que estos dos, que sí van en el APK, los corren
 * desde allí:
 *
 *   libzaxpy.so (ZAX_LANZA_PYTHON): «python3 ARGS...». El CPython para Android de python.org es una librería, sin
 *     programa python3: este abre $PYTHONHOME/lib/libpython3.N.so y llama a su Py_BytesMain. sys.executable es este
 *     programa, así que los subprocesos de Python lo corren otra vez.
 *
 *   libzaxzig.so (ZAX_LANZA_ZIG): «zig cc -fno-sanitize=undefined -g0 ARGS...», con el Zig estático de $ZAX_ZIG. Abrir
 *     un archivo de la app como código sí se puede (dlopen lo hace con la librería del juego), correrlo como programa
 *     no: así que este programa pone el ELF de Zig en su propia memoria, le arma la pila como lo haría el núcleo tras un
 *     execve y salta a su entrada. Zig se corre a sí mismo para clang y lld (/proc/self/exe, que es este programa): esas
 *     vueltas llegan con ZAX_ZIG_DENTRO puesto y pasan sus argumentos tal cual. Zig encuentra su lib en ZIG_LIB_DIR.
 *
 *     Sin direcciones al azar (sin_azar): con su memoria siempre en los mismos sitios, el clang de Zig 0.13 compila
 *     igual una y otra vez la función enorme del código del juego (con las direcciones al azar daba uno de varios
 *     objetos casi iguales).
 *
 * Los dos mueren con el proceso que los empezó (PR_SET_PDEATHSIG): una recompilación cancelada, o con la app cerrada,
 * no deja compiladores sueltos. Y los dos piden al «low-memory killer» de Android que los cierre antes que a la app (un
 * oom_score_adj más alto, que un proceso siempre puede subirse): con poca memoria se para la recompilación con un error
 * que la app puede mostrar, en vez de cerrarse la app entera.
 *
 * Se compila para arm64 (el teléfono) y también para x86_64, donde se prueba con el Zig de x86_64 (tests-c/lanzador).
 */
#include <dirent.h>
#include <dlfcn.h>
#include <elf.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/auxv.h>
#include <sys/mman.h>
#include <sys/personality.h>
#include <sys/prctl.h>
#include <sys/syscall.h>
#include <unistd.h>

#ifndef MAP_FIXED_NOREPLACE
#define MAP_FIXED_NOREPLACE 0x100000
#endif

static void morir(const char *que, const char *detalle) {
    int e = errno;
    dprintf(2, "zax-lanzador: %s%s%s%s%s\n", que, detalle ? ": " : "", detalle ? detalle : "", e ? ": " : "", e ? strerror(e) : "");
    _exit(127);
}

/* Muere con su padre; si el padre ya murió antes de pedirlo (un corte justo entre fork y aquí), se va ya. */
static void atado_al_padre(void) {
    pid_t padre = getppid();
    prctl(PR_SET_PDEATHSIG, SIGKILL);
    if (getppid() != padre) _exit(126);
}

/* Lo primero que cierra Android cuando falta memoria: los procesos de la recompilación antes que la app (una app delante
 * tiene 0, una perceptible 200). Si ya lo tiene igual o más alto (una vuelta de Zig dentro de otra), lo deja. */
static void primero_en_caer(void) {
    char ahora[16] = {0};
    int f = open("/proc/self/oom_score_adj", O_RDWR | O_CLOEXEC);
    if (f < 0) return;
    if (read(f, ahora, sizeof ahora - 1) > 0 && atoi(ahora) >= 700) {
        close(f);
        return;
    }
    if (lseek(f, 0, SEEK_SET) == 0) {
        ssize_t n = write(f, "700", 3);
        (void)n;
    }
    close(f);
}

#if defined(ZAX_LANZA_PYTHON)

/* La librería de Python de $PYTHONHOME/lib: libpython3.N.so (no el libpython3.so del ABI estable); la de N más alta. */
static int libpython(const char *casa, char *ruta, size_t tam) {
    char lib[2048];
    if (snprintf(lib, sizeof lib, "%s/lib", casa) >= (int)sizeof lib) return 0;
    DIR *d = opendir(lib);
    if (d == NULL) return 0;
    long mejor = -1;
    for (struct dirent *e; (e = readdir(d)) != NULL;) {
        const char *n = e->d_name;
        size_t largo = strlen(n);
        if (strncmp(n, "libpython3.", 11) != 0 || largo < 15 || strcmp(n + largo - 3, ".so") != 0) continue;
        char *fin = NULL;
        long menor = strtol(n + 11, &fin, 10);
        if (fin != n + largo - 3 || menor < 0 || menor <= mejor) continue;
        mejor = menor;
        snprintf(ruta, tam, "%s/%s", lib, n);
    }
    closedir(d);
    return mejor >= 0;
}

int main(int argc, char **argv) {
    atado_al_padre();
    primero_en_caer();
    errno = 0;
    const char *casa = getenv("PYTHONHOME");
    if (casa == NULL || *casa == 0) morir("falta PYTHONHOME", NULL);
    char ruta[4096];
    if (!libpython(casa, ruta, sizeof ruta)) morir("no hay libpython3.N.so en", casa);
    void *py = dlopen(ruta, RTLD_NOW | RTLD_GLOBAL);
    if (py == NULL) morir("dlopen", dlerror());
    int (*principal)(int, char **) = (int (*)(int, char **))dlsym(py, "Py_BytesMain");
    if (principal == NULL) morir("no está Py_BytesMain en", ruta);
    return principal(argc, argv);
}

#elif defined(ZAX_LANZA_ZIG)

#if defined(__aarch64__)
#define MAQUINA EM_AARCH64
#define PLATAFORMA "aarch64"
#elif defined(__x86_64__)
#define MAQUINA EM_X86_64
#define PLATAFORMA "x86_64"
#else
#error "zax_lanzador.c: para arm64 o x86_64"
#endif

/* ---- sin direcciones al azar: personality(ADDR_NO_RANDOMIZE) y correr otra vez este mismo programa. Un sistema que
 * no lo deja (un error, o el SIGSYS de un filtro seccomp, que aquí se atrapa) lo deja como estaba. */
static volatile sig_atomic_t g_vetado;
static void al_vetar(int s) {
    (void)s;
    g_vetado = 1;
}

static void sin_azar(char **argv) {
    struct sigaction atrapa, antes;
    memset(&atrapa, 0, sizeof atrapa);
    atrapa.sa_handler = al_vetar;
    sigemptyset(&atrapa.sa_mask);
    if (sigaction(SIGSYS, &atrapa, &antes) != 0) return;
    int era = personality(0xffffffff);
    int puesta = 0;
    if (!g_vetado && era != -1 && (era & ADDR_NO_RANDOMIZE) == 0)
        puesta = personality((unsigned long)era | ADDR_NO_RANDOMIZE) != -1 && !g_vetado;
    sigaction(SIGSYS, &antes, NULL);
    if (!puesta) return;
    execv("/proc/self/exe", argv);
    personality((unsigned long)era);  /* (no se pudo correr otra vez: como estaba) */
}

/* ---- el ELF de Zig en memoria */

typedef struct {
    uintptr_t entrada, cabeceras;  /* (con el desplazamiento ya sumado) */
    unsigned cuantas;
    size_t pila;                   /* 64 MB, o más si su PT_GNU_STACK pide más (hasta 512 MB) */
} Cargado;

static uintptr_t abajo(uintptr_t x, uintptr_t p) { return x & ~(p - 1); }
static uintptr_t arriba(uintptr_t x, uintptr_t p) { return (x + p - 1) & ~(p - 1); }

/* Un programa estático (ET_EXEC en sus propias direcciones, o ET_DYN —static-pie— donde quepa), sin intérprete. */
static Cargado cargar(const char *ruta) {
    int f = open(ruta, O_RDONLY | O_CLOEXEC);
    if (f < 0) morir("abrir", ruta);
    Elf64_Ehdr c;
    if (pread(f, &c, sizeof c, 0) != (ssize_t)sizeof c) morir("leer", ruta);
    if (memcmp(c.e_ident, ELFMAG, SELFMAG) != 0 || c.e_ident[EI_CLASS] != ELFCLASS64 || c.e_machine != MAQUINA)
        morir("no es un programa " PLATAFORMA " de 64 bits", ruta);
    if ((c.e_type != ET_EXEC && c.e_type != ET_DYN) || c.e_phentsize != sizeof(Elf64_Phdr) || c.e_phnum == 0 || c.e_phnum > 64)
        morir("no es un programa estático", ruta);
    Elf64_Phdr ph[64];
    size_t bytes = (size_t)c.e_phnum * sizeof(Elf64_Phdr);
    if (pread(f, ph, bytes, (off_t)c.e_phoff) != (ssize_t)bytes) morir("leer", ruta);
    const uintptr_t pagina = (uintptr_t)sysconf(_SC_PAGESIZE);
    uintptr_t bajo = UINTPTR_MAX, alto = 0;
    Cargado r = {0, 0, c.e_phnum, 64u << 20};
    for (unsigned i = 0; i < c.e_phnum; i++) {
        if (ph[i].p_type == PT_INTERP) morir("no es un programa estático (pide un intérprete)", ruta);
        if (ph[i].p_type == PT_GNU_STACK && ph[i].p_memsz > r.pila && ph[i].p_memsz <= (512u << 20)) r.pila = arriba(ph[i].p_memsz, 1u << 20);
        if (ph[i].p_type != PT_LOAD || ph[i].p_memsz == 0) continue;
        if ((ph[i].p_vaddr - ph[i].p_offset) % pagina) morir("un segmento no alineado a la página", ruta);
        if (ph[i].p_vaddr < bajo) bajo = ph[i].p_vaddr;
        if (ph[i].p_vaddr + ph[i].p_memsz > alto) alto = ph[i].p_vaddr + ph[i].p_memsz;
    }
    if (alto <= bajo) morir("no tiene nada que cargar", ruta);
    bajo = abajo(bajo, pagina);
    alto = arriba(alto, pagina);
    /* ET_EXEC: donde dice (sin pisar nada de este programa); ET_DYN: un hueco libre del tamaño de todo, y dentro */
    uintptr_t desp = 0;
    int fijo = MAP_FIXED_NOREPLACE;
    if (c.e_type == ET_DYN) {
        void *hueco = mmap(NULL, alto - bajo, PROT_NONE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_NORESERVE, -1, 0);
        if (hueco == MAP_FAILED) morir("mmap (el hueco del programa)", ruta);
        desp = (uintptr_t)hueco - bajo;
        fijo = MAP_FIXED;
    }
    for (unsigned i = 0; i < c.e_phnum; i++) {
        const Elf64_Phdr *p = &ph[i];
        if (p->p_type == PT_PHDR) r.cabeceras = desp + p->p_vaddr;
        if (p->p_type != PT_LOAD || p->p_memsz == 0) continue;
        int prot = (p->p_flags & PF_R ? PROT_READ : 0) | (p->p_flags & PF_W ? PROT_WRITE : 0) | (p->p_flags & PF_X ? PROT_EXEC : 0);
        uintptr_t inicio = desp + abajo(p->p_vaddr, pagina);
        uintptr_t fin_archivo = desp + p->p_vaddr + p->p_filesz, fin = desp + p->p_vaddr + p->p_memsz;
        uintptr_t hasta = inicio;  /* hasta dónde llega lo que viene del archivo, en páginas enteras */
        if (p->p_filesz) {
            void *m = mmap((void *)inicio, fin_archivo - inicio, prot, MAP_PRIVATE | fijo, f, (off_t)abajo(p->p_offset, pagina));
            if (m == MAP_FAILED) morir("mmap", ruta);
            if ((uintptr_t)m != inicio) morir("sus direcciones ya están ocupadas", ruta);
            hasta = arriba(fin_archivo, pagina);
            /* lo que queda de la última página del archivo es del principio de la parte a ceros (.bss) */
            if (fin > fin_archivo && (prot & PROT_WRITE)) memset((void *)fin_archivo, 0, hasta - fin_archivo);
        }
        uintptr_t final = arriba(fin, pagina);
        if (final > hasta) {
            void *m = mmap((void *)hasta, final - hasta, prot, MAP_PRIVATE | MAP_ANONYMOUS | fijo, -1, 0);
            if (m == MAP_FAILED || (uintptr_t)m != hasta) morir("mmap (la parte a ceros)", ruta);
        }
        if (r.cabeceras == 0 && p->p_offset <= c.e_phoff && c.e_phoff + bytes <= p->p_offset + p->p_filesz)
            r.cabeceras = desp + p->p_vaddr + (c.e_phoff - p->p_offset);
    }
    close(f);
    if (r.cabeceras == 0) morir("sus cabeceras no quedan en memoria", ruta);
    r.entrada = desp + c.e_entry;
    return r;
}

/* ---- su pila, como la deja el núcleo: argc, argv, NULL, envp, NULL, auxv, AT_NULL; y arriba, los textos */

typedef struct {
    char *techo, *suelo;
} Pila;

static char *empujar(Pila *p, const void *datos, size_t tam) {
    if ((size_t)(p->techo - p->suelo) < tam + 4096) morir("los argumentos no caben en la pila", NULL);
    p->techo -= tam;
    memcpy(p->techo, datos, tam);
    return p->techo;
}

/* Lo que bionic dejó puesto para este programa y que la libc de Zig (musl) no espera: sus manejadores de señales (los
 * de debuggerd), señales bloqueadas y una pila alternativa. Con llamadas directas: el sigaction de bionic no deja tocar
 * las señales que se guarda. */
struct accion_nucleo {
    void *manejador;
    unsigned long banderas;
    void *restaurador;
    uint64_t mascara;
};

static void senales_limpias(void) {
    struct accion_nucleo nada = {SIG_DFL, 0, NULL, 0};
    for (int s = 1; s <= 64; s++)
        if (s != SIGKILL && s != SIGSTOP) syscall(SYS_rt_sigaction, s, &nada, NULL, sizeof(uint64_t));
    uint64_t ninguna = 0;
    syscall(SYS_rt_sigprocmask, SIG_SETMASK, &ninguna, NULL, sizeof(uint64_t));
    stack_t sin = {.ss_sp = NULL, .ss_flags = SS_DISABLE, .ss_size = 0};
    sigaltstack(&sin, NULL);
}

extern char **environ;

int main(int argc, char **argv) {
    sin_azar(argv);
    atado_al_padre();
    primero_en_caer();
    errno = 0;
    const char *zig = getenv("ZAX_ZIG");
    if (zig == NULL || *zig == 0) morir("falta ZAX_ZIG", NULL);
    /* la primera vuelta es el compilador de C que llama el recompilador: «zig cc» con las banderas de las herramientas
     * de PC; las de Zig dentro de sí mismo (clang, lld) llegan con la variable puesta y conservan sus argumentos */
    int dentro = getenv("ZAX_ZIG_DENTRO") != NULL;
    if (!dentro) setenv("ZAX_ZIG_DENTRO", "1", 1);
    static const char *const delante[] = {"cc", "-fno-sanitize=undefined", "-g0"};
    const int ndelante = dentro ? 0 : 3;
    const int nargs = 1 + ndelante + (argc - 1);
    int nenv = 0;
    while (environ[nenv] != NULL) nenv++;

    Cargado z = cargar(zig);
    char *base = mmap(NULL, z.pila, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_NORESERVE, -1, 0);
    if (base == MAP_FAILED) morir("mmap (la pila)", NULL);
    Pila p = {base + z.pila, base};
    char **args = calloc((size_t)nargs, sizeof(char *)), **env = calloc((size_t)nenv + 1, sizeof(char *));
    if (args == NULL || env == NULL) morir("sin memoria", NULL);
    args[0] = empujar(&p, argv[0], strlen(argv[0]) + 1);
    for (int i = 0; i < ndelante; i++) args[1 + i] = empujar(&p, delante[i], strlen(delante[i]) + 1);
    for (int i = 1; i < argc; i++) args[ndelante + i] = empujar(&p, argv[i], strlen(argv[i]) + 1);
    for (int i = 0; i < nenv; i++) env[i] = empujar(&p, environ[i], strlen(environ[i]) + 1);
    char *nombre = empujar(&p, zig, strlen(zig) + 1);
    char *plataforma = empujar(&p, PLATAFORMA, sizeof PLATAFORMA);
    unsigned char azar[16];
    if (getentropy(azar, sizeof azar) != 0)
        for (size_t i = 0; i < sizeof azar; i++) azar[i] = (unsigned char)(i * 167u + (uintptr_t)&azar);
    char *semilla = empujar(&p, azar, sizeof azar);

    const uint64_t aux[][2] = {
        {AT_PHDR, z.cabeceras}, {AT_PHENT, sizeof(Elf64_Phdr)}, {AT_PHNUM, z.cuantas},
        {AT_PAGESZ, (uint64_t)sysconf(_SC_PAGESIZE)}, {AT_BASE, 0}, {AT_FLAGS, 0}, {AT_ENTRY, z.entrada},
        {AT_UID, getuid()}, {AT_EUID, geteuid()}, {AT_GID, getgid()}, {AT_EGID, getegid()}, {AT_SECURE, 0},
        {AT_RANDOM, (uint64_t)(uintptr_t)semilla}, {AT_HWCAP, getauxval(AT_HWCAP)}, {AT_HWCAP2, getauxval(AT_HWCAP2)},
        {AT_CLKTCK, getauxval(AT_CLKTCK) ? getauxval(AT_CLKTCK) : 100}, {AT_SYSINFO_EHDR, getauxval(AT_SYSINFO_EHDR)},
        {AT_PLATFORM, (uint64_t)(uintptr_t)plataforma}, {AT_EXECFN, (uint64_t)(uintptr_t)nombre}, {AT_NULL, 0},
    };
    const size_t naux = sizeof aux / sizeof aux[0];
    const size_t palabras = 1 + (size_t)nargs + 1 + (size_t)nenv + 1 + 2 * naux;
    uint64_t *sp = (uint64_t *)abajo((uintptr_t)p.techo - palabras * 8, 16);
    if ((char *)sp < p.suelo + 4096) morir("los argumentos no caben en la pila", NULL);
    uint64_t *w = sp;
    *w++ = (uint64_t)nargs;
    for (int i = 0; i < nargs; i++) *w++ = (uint64_t)(uintptr_t)args[i];
    *w++ = 0;
    for (int i = 0; i < nenv; i++) *w++ = (uint64_t)(uintptr_t)env[i];
    *w++ = 0;
    memcpy(w, aux, sizeof aux); /* (the auxiliary vector as it is: each pair, its type and its value) */

    senales_limpias();
    /* a la entrada, como tras un execve: la pila nueva, sin marco anterior, y sin función de salida del intérprete */
#if defined(__aarch64__)
    register uint64_t pila __asm__("x1") = (uint64_t)(uintptr_t)sp;
    register uint64_t salto __asm__("x2") = z.entrada;
    __asm__ volatile("mov sp, x1\n\tmov x0, xzr\n\tmov x1, xzr\n\tmov x29, xzr\n\tmov x30, xzr\n\tbr x2\n"
                     : : "r"(pila), "r"(salto) : "memory");
#else
    __asm__ volatile("mov %0, %%rsp\n\txor %%edx, %%edx\n\txor %%ebp, %%ebp\n\tjmp *%1\n"
                     : : "r"((uint64_t)(uintptr_t)sp), "r"(z.entrada) : "memory");
#endif
    __builtin_unreachable();
}

#else
#error "zax_lanzador.c: con -DZAX_LANZA_PYTHON o -DZAX_LANZA_ZIG"
#endif
