# Minha TV: arquitetura

Derivado do Tiviate 0.9.28 (GPL-3.0). O motor, o banco e a sincronização são os do Tiviate; a tela inicial de TV e o cliente Xtream são novos.

```
:core  Kotlin puro, sem Android
  xtream/   modelos, links e leitores JSON em fluxo (listas de 100 mil itens sem encher a memória)
  m3u/ xmltv/ catchup/ drm/ qr/

:app
  AppGraph.kt        dependências, ligadas à mão (sem Hilt)
  data/
    xtream/          XtreamClient: Retrofit sobre player_api.php        [NOVO]
    sync/            playlist, guia (EPG) e biblioteca de filmes/séries
    db/              Room: playlists, canais, filmes, séries, progresso, favoritos
    Settings.kt      DataStore
    PhoneLink.kt     servidor local do QR Code (porta 8765, código na TV)
  player/            Media3/ExoPlayer, FFmpeg para AC3/E-AC3/DTS, DRM
  ui/
    stream/          menu no topo, destaque e fileiras                   [NOVO]
    library/         página do filme/série, episódios, player VOD
    guide/           TV ao vivo: grade EPG com prévia
    player/          zapping, faixas de áudio e legendas
    welcome/         login Xtream, M3U e pareamento pelo celular
```

## Caminho dos dados

Provedor → `XtreamClient` → leitores do `:core` → Room → `Flow` → Compose.
A tela inicial lê as listas só do Room e abre mesmo com o provedor fora do ar. A rede entra em `get_vod_info` (sinopse e imagem do
filme em destaque, guardadas por 7 dias) e em `get_series_info` (episódios).

Com uma chave gratuita do TMDB (Configurações → Chaves de API) aparecem o logo do título, a imagem horizontal dos filmes e as
fileiras "em destaque hoje". Sem ela, a tela usa o nome do título, o pôster e o que o provedor envia.

## Navegação na TV

- Abertura: Início. "Ao vivo" abre o último canal em tela cheia; "EPG" abre o guia.
- A aba "Jogos" aparece quando a lista tem um grupo como "Jogos do Dia"; ao abri-la, o app consulta os placares públicos da ESPN.
- Esquerda no primeiro card de uma fileira volta ao menu do topo.
- Voltar: player → guia → Início → menu do topo → sair (dois toques).
- Perfil infantil, celular e tablet mantêm as telas do Tiviate.

## Próximas etapas

1. Testar foco e fluidez numa TV real e corrigir.
2. Página do filme/série e grade do guia no mesmo visual.
3. Cifrar a senha do provedor no banco com o Android Keystore (hoje ela fica em texto no armazenamento privado do app).
4. Ícone e banner próprios; servidor próprio, ou remoção, do "Sync com código", que ainda aponta para o do autor do Tiviate.
5. Atualizar os testes de interface, que esperam o guia como tela de abertura.
