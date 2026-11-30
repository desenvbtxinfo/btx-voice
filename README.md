# BTX Voice

App Android que clona uma voz a partir de uma gravação e lê textos com ela, no próprio celular.

## Recursos

- Gravação de voz no app (até 15 segundos) ou importação de WAV
- Leitura de texto em português com a voz escolhida
- Opção de salvar o áudio em WAV
- Geração sem internet depois de baixar e importar o modelo

**Requisitos:** Android 8 ou mais novo, celular ARM64.

## Baixar o APK

1. Entre na sua conta do GitHub e abra a aba [Actions](https://github.com/desenvbtxinfo/btx-voice/actions).
2. Abra a execução concluída mais recente da branch `main`.
3. Em **Artifacts**, baixe `BTX-Voice-apk`, extraia o ZIP e abra o APK no celular.

Os artefatos do GitHub Actions expiram. Se não houver nenhum disponível, é preciso gerar o APK novamente.

É um APK de teste (debug). Cada compilação usa uma assinatura nova: para atualizar, desinstale a versão anterior. **Isso apaga o modelo e as vozes do app.**

## Primeiro uso

1. Instale o `BTX-Voice.apk` e permita a instalação por essa fonte.
2. Toque em **Baixar modelo** e depois em **Importar o ZIP do modelo** (não descompacte).
3. Marque a autorização e grave de 5 a 15 segundos (ou importe um WAV).
4. Digite o texto e toque em **Ouvir** ou **Salvar áudio**.

Para melhor qualidade, grave sem ruído, eco ou música.

## Como o projeto funciona

Este repositório é a "receita" do APK. O GitHub Actions baixa uma versão fixa do código-base, aplica as alterações de [`overlay/`](overlay) e compila.

## Uso responsável

Clone somente a sua voz ou a de quem autorizou. Avise que o áudio é gerado por IA.

## Créditos e licenças

- [Pocket TTS Android Engine](https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine) (MIT)
- [PocketTTS.cpp](https://github.com/VolgaGerm/PocketTTS.cpp) (MIT)
- Pocket TTS, modelo da Kyutai (CC BY 4.0, exige crédito)

Antes de vender ou publicar o app, revise as licenças de todos os componentes.
