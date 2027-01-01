<p align="center">
  <img src="docs/1.21.1/banner.png" width="100%" alt="UpShift for Minecraft Java Edition on Fabric and NeoForge">
</p>

<p align="center">
  <strong>Keep the world sharp at native resolution or render fewer pixels for more FPS.</strong><br>
  Try both in your own world with a 12-second test.
</p>

<p align="center">
  <a href="https://github.com/Hinderchik/upshift/releases/latest"><b>Download</b></a>　·　<a href="https://www.curseforge.com/minecraft/mc-mods/upshift">CurseForge</a>　·　
  <a href="#quick-start">Install</a>　·　
  <a href="#gallery">Screenshots</a>　·　
  <a href="#settings">Settings</a>　·　
  <a href="#benchmarks">Benchmarks</a>　·　
  <a href="#build-from-source">Build</a>
</p>

## Quick start

1. Choose your **Minecraft version** and **loader**. Put one matching base JAR in the client’s `mods` folder. Install Fabric API for the Fabric 26.x builds.
2. Enter a world and find a safe place to stand. Run **Auto setup** or skip it and open the menu later with <kbd>F8</kbd>.
3. Use <kbd>F9</kbd> to pause or resume upscaling. The world keeps its own render scale while the interface stays at display resolution.

| Minecraft | Java | Fabric | NeoForge | Renderer |
| :--- | :---: | :---: | :---: | :--- |
| **1.21.1** | 21 | [Base + VR](fabric/1.21.1) | [Base + VR](neoforge/1.21.1) | OpenGL · Fast or Fancy |
| **26.2** | 25 | [Base + VR](fabric/26.2) | [Base + VR](neoforge/26.2) | Original 26.2 graphics backend |
| **26.4** | 25 | [Base](fabric/26.4) | [Base](neoforge/26.4) | Prefer Vulkan |
| **26.4.1** | 25 | [Base](fabric/26.4.1) | [Base](neoforge/26.4.1) | Prefer Vulkan |

The table links to source projects. [GitHub Actions](https://github.com/Hinderchik/upshift/actions/workflows/nightly.yml) packages builds by loader and Minecraft version. Sodium is optional.

## Gallery

### Minecraft 1.21.1　·　Native vs TAAU

[![One-to-one crops of birch trees and the riverbank at native 1080p and with TAAU at 67 percent](docs/1.21.1/comparison.png)](docs/1.21.1/comparison.png)

<p align="center">
  <b>1920 × 1080</b>　·　Fabric　·　OpenGL　·　9 chunks　·　Frame generation off<br>
  <a href="docs/1.21.1/native.png">Native</a>　/　
  <a href="docs/1.21.1/native-taa.png">Native TAA</a>　/　
  <a href="docs/1.21.1/taau-67.png">TAAU</a>　/　
  <a href="docs/1.21.1/fsr1-67.png">FSR 1</a>　/　
  <a href="docs/1.21.1/sgsr2-67.png">SGSR 2</a>
</p>

Follow the birch trunks down to the water. TAAU smooths the steps along the shore, with softer detail in the leaves. Click any comparison to inspect the crops at 1:1, or open a full-resolution PNG above.

<details>
<summary><b>Native TAA at 100%</b> · same resolution, temporal filtering on the right</summary>

![Native beside Native TAA at full resolution](docs/1.21.1/aa.png)

</details>

<details>
<summary><b>FSR 1 vs SGSR 2</b> · spatial and temporal reconstruction at 67%</summary>

![FSR 1 and SGSR 2 from the same camera](docs/1.21.1/spatial-temporal.png)

</details>

<details>
<summary>How we matched the screenshots</summary>

The Fabric 1.21.1 client ran with UpShift and no other gameplay or graphics mods. We froze the single-player world and held the player at `(-40.5, 84, 65.5)`, yaw 240°, pitch 15°. Each mode had 84 frames to settle. The [first](docs/1.21.1/native.png) and [last](docs/1.21.1/native-repeat.png) native PNGs matched byte for byte.

Native and Native TAA rendered at **1920 × 1080**. TAAU, FSR 1 and SGSR 2 rendered at **1286 × 724** and output 1080p. Dynamic resolution, sharpening, SMAA, the HUD and frame generation were off. The comparison panels use the same 600 × 390 region starting at pixel (787, 300). The gradient and lettering on the header are separate from the comparison images.

</details>

## Settings

| <kbd>F8</kbd>　Graphics settings | Auto setup　·　12 seconds |
| :---: | :---: |
| [![UpShift graphics menu](docs/1.21.1/settings-crop.png)](docs/1.21.1/settings.png) | [![First-run setup wizard](docs/1.21.1/wizard-crop.png)](docs/1.21.1/wizard.png) |

Choose how close to native you want the image to look, your display refresh rate or 60 FPS, and whether to tune world settings. The camera moves while the game keeps running. <kbd>Esc</kbd> cancels the test.

| 0–3 s | 3–6 s | 6–9 s | 9–12 s |
| :--- | :--- | :--- | :--- |
| Warm up shaders | Measure native FPS | Test a candidate | Verify the result or try another scale |

The result shows FPS, mean frame time and the 95th percentile frame time (P95). P95 is the time within which 95% of sampled frames finished. Select **Apply and save** to keep the profile. Experimental frame generation is a manual setting and stays out of the test.

<details>
<summary>See the results screen on Fabric 1.21.1</summary>

![Auto setup comparing native rendering and Native TAA at a 60 Hz target](docs/1.21.1/result.png)

The wizard chose Native TAA because both trials met the 60 Hz target. This is one short run in a frozen world. It does not establish a performance advantage for Native TAA.

</details>

### Choose a mode

| Goal | Start here | Available on |
| --- | --- | --- |
| Smooth edges at full resolution | **Native TAA**. On 26.2, set TAAU to 100%. | All builds |
| Keep more FPS on a modest GPU | Try **FSR 1** or **NIS** at 67% and compare with native. | All builds |
| Use previous frames to smooth a reduced-resolution image | **TAAU** | All builds |
| Try a lighter spatial or temporal filter | **SGSR 1** or **SGSR 2** | 1.21.1, 26.4 and 26.4.1 |
| Smooth edges before spatial upscaling | **SMAA 1x** or **T2x** | 1.21.1, 26.4 and 26.4.1 |
| Add contrast to fine textures | **AMD CAS** after the upscale | 1.21.1, 26.4 and 26.4.1 |
| Reconstruct detail in GPU-heavy scenes | **FSR 2.2.1** or **FSR 3.1.4** | 26.4 and 26.4.1 with Vulkan |

<details>
<summary><b>1.21.1</b> · OpenGL and Vivecraft</summary>

Use **Fast** or **Fancy** graphics. Fabulous uses separate transparency targets, so UpShift leaves that mode alone. Open **F8 → Advanced** for filters, animation intervals, text caching and distant mob AI. The F8 and F9 shortcuts are fixed. The backport uses its own menu and FPS counter. Sodium settings and hardware sensor polling are absent.

For VR, install Vivecraft 1.3.19 and the matching **UpShift VR Edition** JAR alongside the base mod. **F8 → VR settings** controls the refresh target, shared adaptive scale and temporal filtering. Each eye has its own history. Desktop interpolation, the overlay and the setup test stay out of headset rendering.

Both loaders were tested with Vivecraft’s NullVR simulator. Physical headset latency and comfort still need hardware testing.

Settings live in `config/upshift-1.21.1.json` and `config/upshift-vr-1.21.1.json`.

</details>

<details>
<summary><b>26.4 and 26.4.1</b> · Vulkan and Sodium</summary>

Select **Prefer Vulkan** for all modes. If Minecraft falls back to OpenGL, Native TAA remains available. Scaled upscalers and compute filters require Vulkan.

The built-in menu saves changes to `config/upshift.json`. Rebind F8 and F9 in Controls. With Sodium installed, open **Video Settings → UpShift** to adjust presets, scaling, sharpening, frame generation and world optimizations.

</details>

### Experimental frame generation

Desktop interpolation can insert one, two or three frames at 2×, 3× or 4×. UpShift captures the world before the hand and HUD, then preserves changed interface pixels. Moving entities can leave trails, and VSync may reduce the base frame rate. The game's FPS counter only counts rendered frames. No vendor frame-generation SDK is bundled.

### Minecraft 26.4　·　Native 1080p vs FSR 3.1.4 at 67%

[![Matching forest crops at 1:1, with native 1080p on the left and FSR 3.1.4 at 67% on the right](docs/1080p/detail.png)](docs/1080p/detail.png)

[Full native frame](docs/1080p/native.png) · [Full FSR 3.1.4 frame](docs/1080p/quality.png) · [Open the crops at full size](docs/1080p/detail.png)

At normal viewing size, the two frames look much alike. Look at the gaps between the distant leaves in the top row. FSR smooths the jagged edges there. In the bottom row, the edge of the birch trunk looks a little softer on the right.

> [!NOTE]
> Both settings show **67%** in the menu. For these tests we set `customScale` to `0.67`, which gives **1286 × 724** at 1080p. The **Quality** preset uses exactly two thirds (66.7%), which gives **1280 × 720**.

## Benchmarks

[Diagnosing low FPS in vanilla Minecraft](docs/vanilla-fps.md)

These results apply to the **26.4 build with Sodium**. The 1.21.1 screenshots above are a separate image-quality test.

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

Run Gradle with JDK 25. Install JDK 21 as a second toolchain for Minecraft 1.21.1. Run these commands from the repository root in PowerShell.

```powershell
# Pick fabric or neoforge and one of the versions in the table above.
$project = "fabric/1.21.1"
& "./$project/gradlew.bat" -p $project build --max-workers=1 --no-parallel
```

Find the base JAR in `<loader>/<version>/build/libs/`. Skip files ending in `-sources.jar`. The 1.21.1 build also produces the add-on in `upshift-vr-edition/build/libs/` under that project. Use `runClient -PwithVr` for Vivecraft development. On 26.2, build the base first and then run the same wrapper with `-p "$project/upshift-vr-edition" build`.

The two 26.4 releases share Java sources and shaders. Their loader manifests and game dependencies are version-specific. On these versions Gradle compiles the GLSL compute shaders into SPIR-V. NIS reads its coefficient tables from the mod’s resources. TAAU uses depth, motion and subpixel projection jitter to align frames. See the [renderer and dependency map](PORT-26.4.md) for implementation details.

<details>
<summary>Publishing to CurseForge</summary>

[UpShift](https://www.curseforge.com/minecraft/mc-mods/upshift) uses project ID `1759097`. [UpShift VR Edition](https://www.curseforge.com/minecraft/mc-mods/upshift-vr-edition) uses `1797892`. See [CurseForge project and file IDs](.curseforge_ids.md).

Set `CF_API_TOKEN` in your environment. From the repository root, run only the script for the build you intend to publish.

```powershell
$env:CF_API_TOKEN = "<token>"

# Fabric
.\fabric\26.4.1\scripts\publish.ps1

# NeoForge
.\neoforge\26.4.1\scripts\publish.ps1

# VR Edition for NeoForge (Minecraft 26.2)
.\neoforge\26.2\upshift-vr-edition\scripts\publish.ps1
```

</details>

## License

Copyright © 2026 XunKal1. [All rights reserved](LICENSE).
