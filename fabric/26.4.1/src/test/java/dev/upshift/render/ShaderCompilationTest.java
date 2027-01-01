package dev.upshift.render;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

class ShaderCompilationTest {
    @Test
    void allStagesProduceVulkanSpirv() throws Exception {
        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        try (var files = Files.list(Path.of(ShaderCompilationTest.class.getResource("/assets/upshift/shaders/core").toURI()))) {
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_2);
            var shaders = files.filter(path -> path.toString().endsWith("sh")).toList();
            assertEquals(8, shaders.size());
            for (Path path : shaders) {
                int type = path.toString().endsWith(".vsh") ? shaderc_vertex_shader : shaderc_fragment_shader;
                long result = shaderc_compile_into_spv(compiler, Files.readString(path), type,
                    path.getFileName().toString(), "main", options);
                assertNotEquals(0L, result);
                try {
                    assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                        () -> shaderc_result_get_error_message(result));
                    assertEquals(0x07230203, shaderc_result_get_bytes(result).getInt(0));
                } finally {
                    shaderc_result_release(result);
                }
            }
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
        }
    }
}
