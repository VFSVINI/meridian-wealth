package dev.meridianwealth.infrastructure.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.meridianwealth.application.port.CorpusPort;
import dev.meridianwealth.domain.glossary.Glossary;
import dev.meridianwealth.domain.rag.Bm25Index.Passage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Os 26 capítulos da Academia (o mesmo JSON que a tela lê) e as entradas do glossário. Cada capítulo vira um trecho com os blocos, o exemplo e o "por que importa". */
@Component
public class ClasspathAcademyCorpus implements CorpusPort {
    static final String RESOURCE = "static/data/academia.json";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public List<Passage> passages() {
        List<Passage> out = new ArrayList<>(chapters());
        for (Glossary.Entry e : Glossary.all()) {
            out.add(new Passage("g:" + e.id(), "GLOSSARY", e.term(), String.join(" ", e.what(), e.howToRead(), e.whenToWorry()), "g:" + e.id()));
        }
        return out;
    }

    static List<Passage> chapters() {
        try (InputStream in = ClasspathAcademyCorpus.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IOException("Sem " + RESOURCE);
            return parse(JSON.readTree(in));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<Passage> parse(JsonNode root) {
        List<Passage> out = new ArrayList<>();
        for (JsonNode m : root.path("modulos")) {
            for (JsonNode c : m.path("capitulos")) {
                StringBuilder text = new StringBuilder();
                for (JsonNode b : c.path("blocos")) text.append(b.path("t").asText("")).append(". ").append(b.path("p").asText("")).append(' ');
                text.append(c.path("exemplo").path("texto").asText("")).append(' ').append(c.path("importa").asText(""));
                String id = c.path("id").asText();
                out.add(new Passage(id, "CHAPTER", c.path("titulo").asText(), text.toString().replaceAll("\\s+", " ").strip(), "#/academia/" + m.path("id").asText() + "/" + id));
            }
        }
        return out;
    }
}
