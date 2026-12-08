# Abacatudo Receitas

Aplicativo Android nativo (Kotlin, Jetpack Compose, Material 3) offline-first para diário alimentar, receitas saudáveis com base nutricional brasileira (TACO 4ª edição NEPA/UNICAMP) e assistente multimodal opcional via API do Google Gemini.

## Instalação e autoatualização

- Baixe a versão mais recente na página de [Releases](https://github.com/tiagoseiboth/abacatudo-receitas/releases).
- A partir da **v2.1.0**, o aplicativo verifica automaticamente se há novas versões toda vez que é aberto (via `update.json` publicado no último GitHub Release), exibe as novidades, baixa o APK com verificação de integridade **SHA-256** e inicia a atualização sem apagar seus dados, receitas ou histórico.
- Você também pode verificar manualmente em **Perfil → Atualizações do app**.

## Privacidade e arquitetura

- **Offline-first local:** seus registros diários, água, metas, medidas e receitas ficam armazenados localmente via Room e Jetpack DataStore.
- **Chave Gemini opcional:** nenhuma chave de API é embutida no APK público (`release`). Quando informada pelo usuário na aba **Perfil**, a chave é cifrada localmente via Android Keystore (AES/GCM) e excluída do backup em nuvem.
- **4 abas principais:** `Hoje`, `Receitas`, `Histórico` e `Perfil`.

## Publicação de novas versões

Após finalizar qualquer alteração no app, execute na raiz do projeto (PowerShell 5.1):

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\publish-release.ps1 `
  -Changelog "Descrição da melhoria ou correção" `
  -CommitMessage "feat: descrição da alteração"
```

O script executa `testDebugUnitTest`, gera `assembleRelease`, valida o certificado de assinatura, atualiza `update.json`, envia o commit + tag para `main` e publica o GitHub Release correspondente.
