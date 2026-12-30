package dev.upshift.render;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ComputeResourcesTest {
    private static byte[] read(String path) throws IOException {
        try (var stream = ComputeResourcesTest.class.getResourceAsStream("/assets/upshift/" + path)) {
            assertNotNull(stream, path);
            return stream.readAllBytes();
        }
    }

    @Test void lookupDimensions() throws IOException {
        assertEquals(160 * 560 * 2, read("smaa/Area.bin").length);
        assertEquals(64 * 16, read("smaa/Search.bin").length);
        assertEquals(16 * 16 * 2, read("fsr2/bias.bin").length);
    }

    @Test void validateComputeResources() throws IOException {
        for (String id : """
            fsr2/accumulate fsr2/compute_luminance_pyramid fsr2/depth_clip fsr2/lock
            fsr2/rcas fsr2/reconstruct_previous_depth
            fsr3/accumulate fsr3/luma_instability fsr3/luma_pyramid fsr3/prepare_inputs
            fsr3/prepare_reactivity fsr3/rcas fsr3/shading_change fsr3/shading_change_pyramid
            smaa/edge smaa/weights smaa/blend smaa/resolve cas sgsr1 sgsr2/convert sgsr2/upscale
            """.strip().split("\\s+")) {
            var words = ByteBuffer.wrap(read("compute/" + id + ".spv")).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
            assertEquals(0x07230203, words.get(0), id);
            var expected = new HashSet<Integer>();
            for (int i = 5; i < words.limit();) {
                int count = words.get(i) >>> 16, op = words.get(i) & 65535;
                assertTrue(count > 0 && i + count <= words.limit(), id);
                if (op == 71 && words.get(i+2) == 34) assertEquals(0, words.get(i+3), id);
                if (op == 71 && words.get(i+2) == 33) assertTrue(expected.add(words.get(i+3)), id);
                i += count;
            }
            String bindings = new String(read("compute/" + id + ".bindings"), StandardCharsets.UTF_8);
            for (String line : bindings.lines().toList()) {
                var parts = line.split(" ");
                assertEquals(2, parts.length, id);
                assertTrue(expected.remove(Integer.valueOf(parts[0])), id);
            }
            assertTrue(expected.isEmpty(), id);
        }
    }
}
