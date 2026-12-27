<p align="center"><img src="docs/banner.svg" width="100%" alt="BTX Voice"></p>

<p align="center"><strong>BTX Voice</strong><br>
Android 8+ &nbsp; · &nbsp; ARM64 &nbsp; · &nbsp; Português incluído</p>

<p align="center">
  <a href="https://github.com/desenvbtxinfo/btx-voice/actions/workflows/apk.yml"><img src="https://github.com/desenvbtxinfo/btx-voice/actions/workflows/apk.yml/badge.svg?branch=main" alt="Build do APK"></a>
  <a href="https://github.com/desenvbtxinfo/btx-voice/commits/main"><img src="https://img.shields.io/github/last-commit/desenvbtxinfo/btx-voice?label=atualizado&labelColor=161D25&color=35D0A5&style=flat" alt="Último commit"></a>
  <a href="https://github.com/desenvbtxinfo/btx-voice"><img src="https://img.shields.io/github/stars/desenvbtxinfo/btx-voice?label=estrelas&labelColor=161D25&color=35D0A5&style=flat" alt="Estrelas"></a>
</p>

<p align="center"><a href="#primeiros-passos">Primeiros passos</a> &nbsp; · &nbsp; <a href="#novidades">Novidades</a> &nbsp; · &nbsp; <a href="#funções">Funções</a> &nbsp; · &nbsp; <a href="#durante-o-uso">Durante o uso</a></p>

<p align="center"><strong><a href="https://github.com/desenvbtxinfo/btx-voice/actions/workflows/apk.yml">Baixar o APK</a></strong></p>

Clona uma voz a partir de uma gravação e lê textos com ela, dentro do próprio celular. Este repositório é a receita do APK: o GitHub baixa o código-base em uma versão fixa, aplica o BTX Voice (pasta `overlay`) e compila.

|  | O que você precisa |
| --- | --- |
| **Celular** | Android 8 ou mais novo, ARM64 |
| **Espaço** | Cerca de 1 GB para instalar e preparar; 700 MB livres por pacote novo |
| **Voz** | A sua, ou a de quem autorizou |

## Primeiros passos

1. Entre na sua conta do GitHub e abra o **[build do APK](../../actions/workflows/apk.yml)**.
2. Abra a execução mais recente com o selo verde e, em **Artifacts**, baixe `BTX-Voice-apk`. O GitHub guarda o arquivo por tempo limitado (90 dias por padrão).
3. Extraia o ZIP, copie o APK para o celular e instale, permitindo apps de fontes desconhecidas.
4. Na primeira abertura, aguarde **Português instalado**.

**Atualizando:** sem o segredo `ANDROID_DEBUG_KEYSTORE_B64` configurado no repositório, cada build sai com uma assinatura nova. Desinstalar a versão anterior apaga o modelo e as vozes do app.

## Novidades

- Layout novo com **Estúdio**, **Scripts**, **Voices** e **Pacotes**
- Pacote em português já incluído no APK
- Textos de até 15.000 caracteres

## Funções

- Clonagem de voz a partir de uma gravação (sem ruído, eco ou música, para melhor qualidade)
- Scripts salvos para criar, editar e reutilizar
- Áudios para tocar, compartilhar, baixar, renomear e apagar
- Pacotes de inglês, espanhol, italiano e alemão (cerca de 208 MB cada, baixados pela internet)

## Durante o uso

| Aba | O que faz |
| --- | --- |
| **Estúdio** | Escolher ou clonar a voz, digitar o texto e gerar o áudio |
| **Scripts** | Textos salvos |
| **Voices** | Áudios gerados |
| **Pacotes** | Idiomas |

## Contribuir

| O que você quer fazer? | Onde ir |
| --- | --- |
| Relatar um erro | [Abrir uma issue](https://github.com/desenvbtxinfo/btx-voice/issues/new) |
| Sugerir uma função | [Abrir uma issue](https://github.com/desenvbtxinfo/btx-voice/issues/new) |
| Ver o código | [Arquivos](https://github.com/desenvbtxinfo/btx-voice/tree/main) · [Histórico](https://github.com/desenvbtxinfo/btx-voice/commits/main) |

## Licença e avisos

Clone somente a sua voz ou a de quem autorizou, e avise que o áudio é gerado por IA.

- [Pocket TTS Android Engine](https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine) (MIT)
- [PocketTTS.cpp](https://github.com/VolgaGerm/PocketTTS.cpp) (MIT)
- Pocket TTS, modelo da Kyutai (CC BY 4.0, exige crédito)

Antes de vender ou publicar o app, revise as licenças de todos os componentes.

Este repositório ainda não tem um arquivo de licença.
