// (0.4.44, Project Zax) Native functions the game's own code can call, at addresses where the game has no code.
//
// The recompiled code reaches a function through a register (a virtual call, a function pointer) by asking the host
// (rc_call / rc_call_ic): the code library looks the address up in its own table and, when it is not there, hands it
// to the code host (CodeHost::Call, and on the Azahar build ARM_Recomp::Call). An address of this block is never the
// game's (it is past the 3DS's user memory), so the host runs the native function registered at it instead of failing
// or interpreting. The port writes such an address where the game keeps a function pointer of its own (a slot of a
// virtual table: port/src/zax_mod_port.h), and the native function does its work and then calls the function that was
// there: the game's code is left as it is, and nothing has to be recompiled.
//
// The function is called as a recompiled one is: the guest's registers in the context (arguments in r0-r3, the return
// address in r14), and it must leave the context as a guest function would (its results in r0-r1; it returns to r14,
// which the original function it calls does for it).
#pragma once

#include <array>
#include <atomic>
#include <cstdint>

struct RCtx;

namespace mh4n {

using NativeCall = void (*)(RCtx*);

constexpr std::uint32_t kNativeCallBase = 0xFFF80000u;  // never the game's: past the user memory of the 3DS
constexpr std::uint32_t kNativeCallCount = 64;

inline std::array<std::atomic<NativeCall>, kNativeCallCount>& NativeCalls() {
    static std::array<std::atomic<NativeCall>, kNativeCallCount> calls{};
    return calls;
}

// The address of native call `index` (0 .. kNativeCallCount - 1), ARM state.
constexpr std::uint32_t NativeCallAddress(std::uint32_t index) { return kNativeCallBase + 4 * index; }

// Registers `function` at `index`; returns its address.
inline std::uint32_t RegisterNativeCall(std::uint32_t index, NativeCall function) {
    NativeCalls()[index].store(function, std::memory_order_release);
    return NativeCallAddress(index);
}

// The native function at `target`, or nullptr (not one of this block's addresses, or none registered there).
inline NativeCall NativeCallAt(std::uint32_t target) {
    if (target < kNativeCallBase || (target & 3) != 0) return nullptr;
    const std::uint32_t index = (target - kNativeCallBase) / 4;
    return index < kNativeCallCount ? NativeCalls()[index].load(std::memory_order_acquire) : nullptr;
}

}  // namespace mh4n
