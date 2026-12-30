import java.nio.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

public final class ShaderCompiler {
    private static Path root;
    private static final Pattern INCLUDE = Pattern.compile("(?m)^\\s*#include\\s+\"([^\"]+)\"");

    private static String expand(Path path) throws Exception {
        var matcher = INCLUDE.matcher(Files.readString(path));
        var result = new StringBuilder();
        while (matcher.find()) {
            var name = matcher.group(1);
            var file = path.resolveSibling(name);
            if (!Files.exists(file)) file = root.resolve("include").resolve(name);
            if (!Files.exists(file)) continue; // shaderc handles references in inactive branches
            matcher.appendReplacement(result, Matcher.quoteReplacement("\n" + expand(file) + "\n"));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String source(Path path, String id) throws Exception {
        String source = expand(path);
        if (!id.startsWith("fsr")) return source;
        String prefix = id.startsWith("fsr2") ? "FFX_FSR2_OPTION_" : "FFX_FSR3UPSCALER_OPTION_";
        String defines = """
            #define FFX_GPU 1
            #define FFX_GLSL 1
            #define FFX_HALF 0
            #define FFX_SPD_NO_WAVE_OPERATIONS 1
            #define SPD_NO_WAVE_OPERATIONS 1
            #define OPTION_LOW_RESOLUTION_MOTION_VECTORS 1
            #define OPTION_INVERTED_DEPTH 1
            #define OPTION_APPLY_SHARPENING 1
            #define OPTION_UPSAMPLE_USE_LANCZOS_TYPE 2
            #define OPTION_REPROJECT_USE_LANCZOS_TYPE 0
            #define OPTION_HDR_COLOR_INPUT 0
            #define OPTION_JITTERED_MOTION_VECTORS 0
            #define OPTION_UPSAMPLE_SAMPLERS_USE_DATA_HALF 0
            #define OPTION_ACCUMULATE_SAMPLERS_USE_DATA_HALF 0
            #define OPTION_REPROJECT_SAMPLERS_USE_DATA_HALF 0
            #define OPTION_POSTPROCESSLOCKSTATUS_SAMPLERS_USE_DATA_HALF 0
            """.replace("OPTION_", prefix);
        // Keep only core Vulkan storage formats, including on devices without
        // shaderStorageImageExtendedFormats or unformatted storage writes.
        return source.replace("#version 450", "#version 450\n" + defines)
            .replace("/* app controlled format */", ", rgba8")
            .replaceAll(",\\s*(r16f|rg16f|rgba16|rg32f)\\s*\\)", ", rgba16f)")
            .replaceAll(",\\s*(r8|rg8)\\s*\\)", ", rgba8)");
    }

    // Read OpName and OpDecorate Binding from the exact module shipped to the driver.
    private static String bindings(ByteBuffer spv) {
        var data = spv.asIntBuffer();
        var names = new HashMap<Integer,String>();
        var ids = new TreeMap<Integer,Integer>();
        for (int i = 5; i < data.limit();) {
            int header = data.get(i), op = header & 65535, count = header >>> 16;
            if (count < 1) throw new IllegalStateException("Invalid SPIR-V");
            if (op == 5) {
                int start = (i + 2) * 4, end = start;
                while (spv.get(end) != 0) end++;
                var bytes = new byte[end - start];
                spv.get(start, bytes);
                names.put(data.get(i + 1), new String(bytes, StandardCharsets.UTF_8));
            }
            if (op == 71 && data.get(i+2) == 34 && data.get(i+3) != 0)
                throw new IllegalStateException("All compute descriptors must belong to set zero");
            if (op == 71 && data.get(i+2) == 33) {
                if (ids.put(data.get(i+3), data.get(i+1)) != null)
                    throw new IllegalStateException("Duplicate binding " + data.get(i+3));
            }
            i += count;
        }
        var result = new StringBuilder();
        ids.forEach((binding, id) -> {
            String name = Objects.requireNonNull(names.get(id));
            if (name.isBlank()) throw new IllegalStateException("Unnamed descriptor " + binding);
            result.append(binding).append(' ').append(name).append('\n');
        });
        return result.toString();
    }

    public static void main(String[] args) throws Exception {
        root = Path.of(args[0]);
        long compiler = shaderc_compiler_initialize(), options = shaderc_compile_options_initialize();
        try (var files = Files.walk(root)) {
            shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_2);
            int errors = 0;
            for (var path : files.filter(p -> p.toString().endsWith(".comp")).sorted().toList()) {
                var id = root.relativize(path).toString().replace('\\','/').replace(".comp","");
                var output = Path.of(args[1], "assets/upshift/compute", id);
                Files.createDirectories(output.getParent());
                long result = shaderc_compile_into_spv(compiler, source(path, id), shaderc_compute_shader, id, "main", options);
                try {
                    if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) {
                        System.err.println(shaderc_result_get_error_message(result).lines().limit(5).toList());
                        errors++;
                        continue;
                    }
                    var spv = shaderc_result_get_bytes(result).order(ByteOrder.LITTLE_ENDIAN);
                    Files.writeString(Path.of(output + ".bindings"), bindings(spv));
                    byte[] bytes = new byte[spv.remaining()];
                    spv.get(bytes);
                    Files.write(Path.of(output + ".spv"), bytes);
                } finally { shaderc_result_release(result); }
            }
            if (errors != 0) throw new IllegalStateException(errors + " compute stages failed");
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
        }
    }
}
