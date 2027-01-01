# Diagnosing low FPS in vanilla Minecraft

## What the interrupted run showed

The Minecraft 26.4 test client loaded the same forest at 1920 × 1080 with no mod loader, Upshift or Sodium. The client logged a Vulkan initialization failure mentioning `VK_KHR_surface`, then selected OpenGL on a GTX 750 Ti. The render distance reported by the running client was 16 chunks. During the first 14 seconds of sampling, the renderer expanded its chunk section buffers from 512 to 1,024 and then 2,048 entries. This coincided with uneven FPS while the world was loading.

The run ended before the steady-state sample. No 26.4.1 comparison was collected. The 26.4 results in the main README used Vulkan, Sodium and 10 chunks. Comparing them directly would mix the effects of the backend, chunk count, mods and warm-up.

## What to isolate first

1. **Renderer selection.** Check the actual backend in the client log after each launch. A preference for Vulkan can still lead to OpenGL. Check the Vulkan runtime and driver if the required surface extension is unavailable. Upshift's Vulkan passes stay inactive on OpenGL.
2. **Chunk loading.** Compare 10 and 16 chunks at the same camera position. Measure the first minute separately from a stationary scene after chunks have settled. A drop mostly during travel points toward chunk building, uploads or world generation. Test a shorter render distance before changing resolution.
3. **Pixel cost.** With the same backend and view distance, compare 1080p, 720p and 1080p again. If lower resolution helps consistently, try cheaper clouds, fewer particles or a shorter shadow distance where available. If it barely changes FPS, look at the CPU render thread and simulation distance.
4. **Memory pressure.** Record committed memory, hard page faults, disk activity and dedicated GPU memory during a stutter. A snapshot of free disk space after reboot cannot establish memory exhaustion.
5. **Version comparison.** Run each version separately with the same Java 25 runtime, heap, driver, world copy and graphics options. Close build workers first. Verify the backend, window size, distance and frame cap in each run. Repeat in reverse order and compare median and P95 frame times. Do not mix startup and steady-state samples.

## Upshift work to evaluate separately

Profile the full-resolution copy after compute upscaling and the extra sharpen pass. Check whether the destination texture supports storage writes before attempting to remove a copy. Measure VRAM retained by cached render targets when resolution changes frequently. Keep frame generation off until the cost of each real frame is understood.
