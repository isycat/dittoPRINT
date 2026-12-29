// What the linker's --delayload calls when a function of a delayed library is first used. MinGW's own is empty.
// The program has loaded the library by then, from where it unpacked it, so its name alone finds it.
#include <stdint.h>
#include <windows.h>

typedef struct {
    DWORD attributes;
    DWORD name;
    DWORD module;
    DWORD addresses;
    DWORD names;
    DWORD boundAddresses;
    DWORD unloadAddresses;
    DWORD time;
} DelayedLibrary;

extern IMAGE_DOS_HEADER __ImageBase;

static void *at(uint64_t offset) { return (char *)&__ImageBase + offset; }

FARPROC WINAPI __delayLoadHelper2(const DelayedLibrary *library, FARPROC *slot) {
    const char *name = at(library->name);
    HMODULE module = GetModuleHandleA(name);
    if (!module) module = LoadLibraryA(name);
    uint64_t function = ((const uint64_t *)at(library->names))[slot - (FARPROC *)at(library->addresses)];
    FARPROC found = module
        ? GetProcAddress(module, function >> 63 ? (const char *)(function & 0xffff) : ((IMAGE_IMPORT_BY_NAME *)at(function))->Name)
        : NULL;
    // Nothing can be drawn without it. The crash report names this code.
    if (!found) RaiseException(ERROR_PROC_NOT_FOUND, EXCEPTION_NONCONTINUABLE, 0, NULL);
    *slot = found;
    return found;
}
