# ADR 050 — Alertas, Configurações e boas-vindas sem servidor novo

- **Status:** aceito
- **Data:** 2026-12-02
- **Issue:** #125 (fecha o item #56 do roadmap)

## Contexto

Faltavam as telas "Alertas e calendário" e "Configurações" (entradas "em breve" no menu), as boas-vindas e a releitura visual do Radar de relatórios. Alerta de verdade (e-mail ou push com o app fechado) exige servidor de envio, consentimento e armazenamento de contato: custo, risco de LGPD e dado pessoal novo.

## Decisão

1. **Alertas locais e honestos.** Ficam no navegador (`localStorage`, máximo de 30), conferem a nota do motor ou o preço contra `/api/assessment/{ativo}` a cada minuto **enquanto o app está aberto**, e a tela diz que não há e-mail nem aviso com o app fechado. Aviso do navegador só se o usuário permitir. Ativo sem dado vira "não informado", nunca zero; o alerta só é criado se o ativo existir.
2. **Calendário real.** Os prazos vêm de `/api/reports` (regra da CVM, dados abertos curados), ordenados, com os dias que faltam e a ressalva de que é o prazo máximo.
3. **Configurações só do aparelho.** Tema, movimento reduzido (`data-motion="reduce"`, além do `prefers-reduced-motion` que continua respeitado), lista do que está guardado com opção de apagar item a item ou tudo, e atalhos para Privacidade (LGPD) e Perfil. Nada vai ao servidor e não se duplica a exportação e a exclusão de conta, que já existem em Privacidade.
4. **Boas-vindas em três passos**, uma vez, com Esc e "Pular", foco devolvido ao fechar, reabrível em Configurações. Dizem o que o produto promete (dado real, "não informado", sem previsão) e levam ao perfil.
5. **Radar de relatórios no Cosmos:** próximo prazo em cartão de destaque; o resto herda os tokens e o Ivory.

## Consequências

- Alerta não dispara com o app fechado; é limite declarado, não defeito. Quando houver conta com consentimento para contato, o item pode evoluir para servidor sem mudar a tela.
- Limpar os dados do navegador apaga os alertas.
- Sem backend novo: nenhuma superfície de ataque ou dado pessoal a mais.
