# Alan AdBlocker

Bloqueador de anúncios para Android usando **VPN local + filtro DNS**.

Ele não mexe no FilmeTela nem em nenhum outro APK. Ele cria uma VPN local no próprio aparelho e bloqueia domínios conhecidos de anúncios/rastreadores.

## Recursos

- Não precisa de root.
- Tela simples em português.
- Botão ligar/desligar.
- Lista de bloqueio em `app/src/main/assets/blocked_domains.txt`.
- Encaminha DNS permitido para AdGuard DNS IPv4 `94.140.14.14`.
- Usa `VpnService`, API oficial do Android para VPN local.

## Limitações

Não bloqueia 100% dos anúncios. Alguns anúncios podem continuar em:

- YouTube
- TikTok
- Instagram
- Facebook
- Alguns jogos grandes
- Apps que usam DNS criptografado, IP fixo ou anúncio vindo do mesmo servidor do conteúdo

## Como gerar o APK no Android Studio

1. Abra a pasta `AlanAdBlocker` no Android Studio.
2. Aguarde sincronizar o Gradle.
3. Clique em `Build > Build Bundle(s) / APK(s) > Build APK(s)`.
4. O APK fica em:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Como gerar APK pelo GitHub Actions

1. Crie um repositório no GitHub.
2. Envie todos os arquivos deste projeto.
3. Vá na aba `Actions`.
4. Rode o workflow `Build APK`.
5. Baixe o artefato `AlanAdBlocker-debug-apk`.

## Como usar no Android

1. Instale o APK.
2. Abra o app.
3. Toque em `Ligar bloqueador`.
4. Aceite a permissão de VPN.
5. Deixe o app ativo.

## Dica importante

Se o Android estiver usando DNS privado, deixe em `Automático` ou `Desativado` enquanto usa este app.

## Editar a lista de anúncios

Abra:

```text
app/src/main/assets/blocked_domains.txt
```

Adicione domínios, um por linha, por exemplo:

```text
exemplo-ads.com
ads.exemplo.com
```


## v3 compatível

Esta versão usa DNS upstream Cloudflare/Google/Quad9 e uma lista mais leve. Ela evita o erro de aplicativo sem conexão com servidor quando um DNS bloqueador externo bloqueia demais.
