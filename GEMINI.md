# Regras do Workspace — Abacatudo Receitas

## Publicação obrigatória após alterações no app

- Toda vez que uma alteração de código, recursos ou catálogo do app for concluída e verificada, publique uma nova versão para manter a autoatualização do aplicativo ativa via GitHub:
  ```powershell
  powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\publish-release.ps1 -Changelog "<resumo da mudança>" -CommitMessage "<tipo>: <resumo>"
  ```
- O script incrementa `versionCode` e `versionName`, executa `testDebugUnitTest`, gera `assembleRelease` assinado, valida a assinatura `CN=Abacatudo Receitas`, calcula o SHA-256 em `update.json`, faz commit e push de `main` + tag `vX.Y.Z` para `https://github.com/tiagoseiboth/abacatudo-receitas` e publica o GitHub Release com `abacatudo-receitas-vX.Y.Z.apk` e `update.json`.

## Invariantes de segurança e dados

- **Nunca** leia, imprima ou commite `local.properties`, `keystore/`, `*.jks`, `*.keystore`, `*.apk` ou `*.aab`.
- Mantenha `DEFAULT_GEMINI_API_KEY = ""` no `buildType` `release` de `app/build.gradle.kts` e **nunca** embuta ou commite `SUPABASE_SECRET_KEY` / `service_role` (o app usa apenas `SUPABASE_URL` e chave pública `anon`/`sb_publishable_` protegida por RLS).
- **Nunca** use `fallbackToDestructiveMigration()` no Room; mantenha o schema exportado em `app/schemas/` e adicione `Migration(from, to)` explícita quando alterar entidades.
- **Nunca** deixe arquivos `.py` dentro do workspace (`E:\projetos\abacatudo-receitas`); scripts temporários ficam na pasta de scratch fora do projeto.
- Preserve exatamente as 5 abas inferiores (`Hoje`, `Receitas`, `Amigos`, `Histórico`, `Perfil`).

## Convenções de build e shell

- Shell do ambiente: **Windows PowerShell 5.1** (use `;` em vez de `&&`/`||`, `-UseBasicParsing` no `Invoke-WebRequest` e `[System.IO.File]::WriteAllText` com `UTF8Encoding($false)` para evitar BOM).
- Android SDK alvo: `compileSdk = 37` (`minorApiLevel = 2`), `buildToolsVersion = "37.0.0"`, `minSdk = 26`, `targetSdk = 37`.
