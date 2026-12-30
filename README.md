<p align="center">
  <img src="fabric/src/main/resources/assets/upshift/icon.png" width="88" height="88" alt="">
</p>

<h1 align="center">Upshift</h1>

<p align="center">
  Upscaling and frame generation for Minecraft Java Edition’s native Vulkan renderer<br>
  <strong>26.4</strong> · Java 25 · Fabric &amp; NeoForge
</p>

<p align="center">
  <a href="https://www.curseforge.com/minecraft/mc-mods/upshift">CurseForge</a> ·
  <a href="#quick-start">Quick start</a> ·
  <a href="#sodium-settings">Sodium settings</a> ·
  <a href="#image-quality">Image quality</a> ·
  <a href="#benchmarks">Benchmarks</a> ·
  <a href="#build-from-source">Build from source</a>
</p>

## Quick start

1. Pick the Upshift JAR for your loader and put it in your `mods` folder. Fabric also needs Fabric API. Install Sodium 0.9.4 for Minecraft 26.4 if you want to change settings in the game.
2. Select **Prefer Vulkan** in Minecraft, or keep **Default** if the game already uses Vulkan. Upshift uses Minecraft’s own renderer. You don’t need VulkanMod or vendor DLLs.
3. Open **Options → Video Settings → Upshift → Upscaling**. Try **SGSR 2** with **Quality** and leave frame generation off while you compare it with native resolution.

Without Sodium, close the game and edit `config/upshift.json` after the first launch.

## Sodium settings

| Page | What you can change |
| --- | --- |
| Performance preset | Apply a performance profile before you fine-tune individual settings. |
| Upscaling | Choose the upscaler, quality preset or internal resolution. Adjust SMAA, sharpening and the performance overlay. |
| Frame generation | Choose the frame generator and multiplier. |
| Optimizations | Set distance limits for entities and particles, adjust texture animations, cache HUD text or reduce how often distant mobs run their AI. |

### Which mode should I use?

If a native frame already takes less than 5 ms, try **SGSR 2** or **FSR 1** first. On our GTX 750 Ti, SGSR 2 saved just 0.07 ms per frame in a quiet forest. If jagged edges bother you more than frame rate, keep the resolution at 100% and turn on SMAA.

| Goal | Settings |
| --- | --- |
| Smooth edges at native resolution | Turn the upscaler off and choose SMAA 1x or T2x. T2x alternates between two sample positions and uses the previous frame. |
| Upscale a single frame | Pick FSR 1, NIS or SGSR 1. You can apply SMAA before upscaling. Enable **Full EASU upscale** for the full FSR 1 path with EASU and RCAS. |
| Reconstruct detail across frames | Choose TAAU, FSR 2.2.1, FSR 3.1.4 or SGSR 2. Each handles its own anti-aliasing. |
| Sharpen the result | Adjust **AMD CAS sharpness** at native resolution or after any upscaler. Set it to 0 to skip the pass. RCAS also works at native resolution. |

### Frame generation

The built-in generator can insert up to one frame at 2×, two at 3× or three at 4× between rendered frames. The actual count depends on frame pacing and how much frame history is available.

Upshift captures the world before Minecraft draws the hand and HUD. It then copies changed pixels from the finished frame to keep the interface out of the interpolation. Fast-moving entities can still leave trails because Upshift estimates their motion from the image. This build doesn’t include the DLSS, FSR FG or XeSS FG SDKs.

## Image quality

### Native 1080p vs. FSR 3.1.4 at 67%

[![Matching forest crops at 1:1, with native 1080p on the left and FSR 3.1.4 at 67% on the right](docs/1080p/detail.png)](docs/1080p/detail.png)

[Full native frame](docs/1080p/native.png) · [Full FSR 3.1.4 frame](docs/1080p/quality.png) · [Open the crops at full size](docs/1080p/detail.png)

At normal viewing size, the two frames look much alike. Look at the gaps between the distant leaves in the top row. FSR smooths the jagged edges there. In the bottom row, the edge of the birch trunk looks a little softer on the right.

> [!NOTE]
> Both settings show **67%** in the menu. For these tests we set `customScale` to `0.67`, which gives **1286 × 724** at 1080p. The **Quality** preset uses exactly two thirds (66.7%), which gives **1280 × 720**.

## Benchmarks

**GeForce GTX 750 Ti · 1920 × 1080 · 10 chunks · No shader pack · Frame generation off**

In the first run, rendering the forest at a lower resolution saved less time than FSR spent reconstructing the image. The **6.7 ms** difference is the change in total client frame time. It includes CPU work and waiting, so it can’t tell us how much GPU time the FSR passes took in isolation.

| Mode | Internal resolution | Mean FPS | Mean frame time | P95 frame time |
| --- | ---: | ---: | ---: | ---: |
| Native | 1920 × 1080 | 236.8 | 4.22 ms | 4.53 ms |
| FSR 3.1.4 at 67% | 1286 × 724 | 91.2 | 10.96 ms | 11.18 ms |

### How the lighter modes compare

We ran the same scene again with three more upscalers. Each used 67% internal resolution. The FPS changes use the native result from this second run.

| Mode | Mean FPS | Change vs. native | Mean frame time | P95 frame time |
| --- | ---: | ---: | ---: | ---: |
| Native | 238.7 | — | 4.19 ms | 4.49 ms |
| SGSR 2 | **242.7** | **+1.6%** | 4.12 ms | 4.43 ms |
| FSR 1 | 239.4 | +0.3% | 4.18 ms | 4.45 ms |
| NIS | 200.0 | −16.2% | 5.00 ms | 5.28 ms |
| FSR 3.1.4 | 91.4 | −61.7% | 10.94 ms | 11.20 ms |

FSR 1 finished within one FPS of native. SGSR 2 had a small lead, while NIS ran slower. A few FPS can vary between runs, so check the difference on your own hardware.

FSR 3.1.4 is worth another look if your GPU spends most of its time drawing the world. Higher output resolutions such as 1440p or 4K, a longer render distance or demanding shaders can change the balance. We didn’t test those workloads here.

<details>
<summary>Test setup, methodology and raw frame times</summary>

- Minecraft Java Edition 26.4, Fabric Loader 0.20.1, Sodium 0.9.4 and Java 25. NVIDIA GeForce GTX 750 Ti with 2 GB of VRAM, driver 560.94 and Vulkan 1.3.280.
- The server tick manager froze the world. The camera stayed at `(-40.5, 88, 65.5)` with 60° yaw and 17° pitch. We capped the client at 260 FPS and disabled VSync, frame generation, dynamic scaling, the HUD, SMAA and extra CAS sharpening.
- FSR 3.1.4 used its built-in RCAS pass with sharpness set to 0. FSR 1 ran with `fastUpscale` disabled.
- [Run 1 · 480 intervals](docs/1080p/frame-times.csv) — Native, FSR 3.1.4, FSR 3.1.4, Native.
- [Run 2 · 1,200 intervals](docs/1080p/light-frame-times.csv) — Native, SGSR 2, FSR 1, NIS, FSR 3.1.4, then the same sequence in reverse.
- Each pass started with 60 warm-up frames. We then timed 120 intervals between successive returns from `Minecraft.renderFrame`, for 240 samples per mode per run. Mean FPS equals total frames divided by elapsed seconds. P95 uses the nearest-rank method.
- The two native screenshots within each run were byte-for-byte identical. A still camera can’t show foliage shimmer or ghosting in motion.

</details>

## Build from source

Use JDK 25 and run the command for your loader from the repository root.

```powershell
.\fabric\gradlew.bat -p fabric build
.\neoforge\gradlew.bat -p neoforge build
```

| Loader | Build dependencies | Output |
| --- | --- | --- |
| Fabric | Fabric Loader 0.20.1, Fabric API 0.169.4+26.4 | `fabric/build/libs/upshift-1.9.1.jar` |
| NeoForge | NeoForge 26.4.0.34-beta | `neoforge/build/libs/upshift-1.9.1.jar` |

Both builds target Sodium `0.9.4+mc26.4`. The two JARs have the same filename. Install only the one for your loader. The separate `upshift-vr-edition` projects still target Minecraft 26.2.

Gradle compiles the GLSL compute shaders into SPIR-V. NIS reads its coefficient tables from the mod’s resources. TAAU uses depth, motion and subpixel projection jitter to align frames. See the [renderer and dependency map](PORT-26.4.md) for implementation details.

<details>
<summary>Publishing to CurseForge</summary>

[Upshift](https://www.curseforge.com/minecraft/mc-mods/upshift) uses project ID `1759097`. [Upshift VR Edition](https://www.curseforge.com/minecraft/mc-mods/upshift-vr-edition) uses `1797892`. See [CurseForge project and file IDs](.curseforge_ids.md).

Set `CF_API_TOKEN` in your environment. From the repository root, run only the script for the build you intend to publish.

```powershell
$env:CF_API_TOKEN = "<token>"

# Fabric
.\fabric\scripts\publish.ps1

# NeoForge
.\neoforge\scripts\publish.ps1

# VR Edition for NeoForge (Minecraft 26.2)
.\neoforge\upshift-vr-edition\scripts\publish.ps1
```

</details>

## License

Copyright © 2026 XunKal1. [All rights reserved](LICENSE).
