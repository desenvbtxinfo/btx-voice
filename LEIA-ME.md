# BTX Voice (Android)

Clona uma voz a partir de uma gravação e lê textos com ela, dentro do próprio celular.
Requisitos: Android 8 ou mais novo, celular ARM64.

Esta pasta é a "receita" do APK. O GitHub baixa o código-base, aplica o BTX Voice e compila.

## Gerar o APK (pelo computador, no navegador)
1. Crie uma conta em github.com e um repositório novo (marque "Add a README").
2. Extraia este ZIP. No repositório, use **Add file > Upload files**, arraste a pasta `overlay` e confirme (Commit changes).
3. Use **Add file > Create new file**. No nome, digite `.github/workflows/apk.yml`.
   Cole o conteúdo do arquivo de mesmo nome deste ZIP (a pasta `.github` pode estar oculta) e confirme.
4. Abra a aba **Actions** e aguarde "Gerar APK BTX Voice" terminar.
5. Abra a execução e, em **Artifacts**, baixe `BTX-Voice-apk`. Dentro está o `BTX-Voice.apk`.

Se aparecer um X vermelho, abra o passo que falhou, copie o erro e envie para o Claude.

## No celular
1. Abra o `BTX-Voice.apk` e permita a instalação por essa fonte.
2. Toque em **Baixar modelo** e depois em **Importar o ZIP do modelo** (não descompacte).
3. Marque a autorização e grave de 5 a 15 segundos (ou importe um WAV).
4. Digite o texto e toque em **Ouvir** ou **Salvar áudio**.

Depois de baixar o modelo, a geração funciona sem internet.

## Bom saber
- Este é um APK de teste (debug). Cada compilação usa uma assinatura nova: para atualizar,
  desinstale a versão anterior. Isso apaga o modelo e as vozes do app.
- Para qualidade melhor: sem ruído, eco ou música na gravação.
- Clone somente a sua voz ou a de quem autorizou. Avise que o áudio é gerado por IA.

## Créditos e licenças
- Pocket TTS Android Engine (MIT): github.com/The-unknown-Shadowman/PocketTTS-Android-Engine
- PocketTTS.cpp (MIT): github.com/VolgaGerm/PocketTTS.cpp
- Pocket TTS, modelo da Kyutai (CC BY 4.0, exige crédito)
- Antes de vender ou publicar o app, revise as licenças de todos os componentes.
