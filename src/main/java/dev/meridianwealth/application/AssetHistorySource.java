package dev.meridianwealth.application;

import java.util.List;

/** De onde a validação do motor tira os históricos: os ativos que o sistema acompanha, com as barras reais que ele tem agora. */
public interface AssetHistorySource {
    List<AssetHistory> histories();
}
