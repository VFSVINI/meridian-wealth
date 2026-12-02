package dev.meridianwealth.application.port;

import dev.meridianwealth.domain.rag.Bm25Index;
import java.util.List;

/** Porta de saída do material próprio que a busca lê: capítulos da Academia e glossário. Só texto público e versionado no repositório. */
public interface CorpusPort {
    List<Bm25Index.Passage> passages();
}
