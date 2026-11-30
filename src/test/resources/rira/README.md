# Dados exclusivamente sintéticos

appointment-synthetic.json é uma fixture do teste, não o contrato de cadastro da API.
Identificadores de pessoas/instituições/solicitante são fictícios, não verificados e não
devem ser enviados à RNDS. Os códigos de catálogo foram escolhidos para o pacote local.

preview-missing-date.json é uma resposta HTTP 200 completa, comparada pelo teste do fluxo.
O teste também grava uma resposta completa de prévia válida em target/rira-preview-valid.json,
com os mesmos dados sintéticos. UUID e data de geração variam a cada execução.
