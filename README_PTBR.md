# Alan AdBlocker v5 DNS Only

Versão corrigida para não derrubar a internet inteira.

Mudanças:
- Não usa rota 0.0.0.0/0.
- Intercepta só DNS para 1.1.1.1 e 8.8.8.8.
- Repassa DNS permitido para internet usando socket protegido.
- Bloqueia domínios da lista com resposta DNS vazia.
- Lista ultraleve para não derrubar servidor dos apps.

Antes de usar:
- Desinstale versões antigas do AlanAdBlocker.
- Se o celular estiver com DNS privado ativo, deixe em Automático/Desativado para testar esta VPN.
- Se qualquer app ficar sem internet, desligue a VPN em Configurações > VPN.
