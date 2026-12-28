"""Field's GPU prelude for Mojo boxes: kernels that run over Field's shared buffers.

A box asks for it with `from field_gpu import *`. It is a module of its own because it needs
Modular's `max` package beside Mojo, and on a Mac Apple's Metal Toolchain, which a box that
stays on the CPU should not have to have.

    from field_gpu import *

    def step(points: Floats, speed: Float32):
        var i = global_idx.x
        points[unsafe_offset=i] += speed

    def update(dt: Float64) raises:
        gpu_run[step](1000, gpu_buffer("points", 1000), Float32(dt))

- `gpu_buffer(name, count)` is the same memory as `buffer(name, count)`, as a kernel takes it.
- `gpu_run[kernel](count, ...)` runs `kernel` for `count` indices and waits for them.
- `gpu()` is the `DeviceContext` underneath, for the rest of Modular's GPU API.
"""

from field import buffer
from max.gpu import global_idx
from max.gpu.host import DeviceBuffer, DeviceContext
from std.builtin.device_passable import DevicePassable
from std.ffi import _Global

comptime Floats = Pointer[Float32, MutUntrackedOrigin]
"""What a kernel takes for a `gpu_buffer`: a pointer to its floats."""

# Shared memory is handed over in whole pages: `MojoBuffer.PAGE_BYTES` on the Kotlin side.
comptime _PAGE_FLOATS = 16384 // 4

comptime _LARGEST_BLOCK = 256


def _no_context() -> Optional[DeviceContext[]]:
    return None


# One context for the process. Making one a frame is slow, and one dropped without having
# done any work is never freed (37 kB or more each, max 26.8).
comptime _CONTEXT = _Global["_FIELD_MOJO_GPU_CONTEXT", _no_context]


def gpu() raises -> DeviceContext[]:
    """The GPU: Modular's `DeviceContext`, one for the whole of Field."""
    var slot = _CONTEXT.get_or_create_ptr()
    if not slot[]:
        slot[] = DeviceContext()
    return slot[].value()


def gpu_buffer(name: String, count: Int) raises -> DeviceBuffer[DType.float32]:
    """The shared Float32 buffer `name`, for a kernel to read and write in place.

    It is the memory `buffer(name, count)` and a Kotlin box's `mojoBuffer(name)` see: nothing is
    copied. Ask for it each time you run a kernel, as asking is what waits for a frame that is
    still drawing it. The buffer is rounded up to whole pages, so its own length can exceed `count`.
    """
    var shared = buffer(name, count)
    var whole = (max(count, 1) + _PAGE_FLOATS - 1) // _PAGE_FLOATS * _PAGE_FLOATS
    return gpu().wrap_host_memory(shared.ptr(), whole)


def _block(count: Int) -> Int:
    # The GPU starts threads in whole blocks, so the block has to divide `count` for a kernel
    # never to run past it. Speed is flat from 16 up; a prime count gets 1, about four times slower.
    for size in range(min(count, _LARGEST_BLOCK), 1, -1):
        if count % size == 0:
            return size
    return 1


def gpu_run[
    declared: TypeList[Trait=AnyType, ...], //, kernel: def(*args: *declared) thin -> None, *Ts: DevicePassable
](count: Int, *args: *Ts, wait: Bool = True) raises:
    """Run `kernel` on the GPU for `count` indices, `global_idx.x` from 0 to `count - 1`.

    The arguments after `count` are the kernel's own: a `gpu_buffer` for a `Floats`, and numbers of
    a fixed width (`Int32`, `Float32`), as a kernel cannot take an `Int`, nor on a Mac a `Float64`.
    It waits for the kernel to finish. To run several in a row, pass `wait=False` to all but the last.
    """
    if count <= 0:
        return
    var context = gpu()
    var block = _block(count)
    context.enqueue_function[kernel](*args, grid_dim=count // block, block_dim=block)
    if wait:
        context.synchronize()
