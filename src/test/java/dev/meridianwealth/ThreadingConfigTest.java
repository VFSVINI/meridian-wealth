package dev.meridianwealth;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** As requisições rodam em threads comuns: com threads virtuais, um cálculo pesado deixava o teste de saúde do Render passar de 5 s (medido: 6,8 s com 1 CPU). */
class ThreadingConfigTest {
    @Test void requestThreadsAreNotVirtual() throws IOException {
        String yml = Files.readString(Path.of("src", "main", "resources", "application.yml"), StandardCharsets.UTF_8);
        assertThat(yml).containsPattern("(?s)threads:\\s*virtual:.*?enabled:\\s*false");
        assertThat(yml).doesNotContainPattern("(?s)threads:\\s*virtual:[^a-z]*?enabled:\\s*true");
    }
}
