# Singularidade

Launcher minimalista para Android com foco em comandos de voz (**"Sexta-feira"**), controle por gestos e integração com **Home Assistant** (incluindo Tuya e IA).

> **Repositório:** [leonardovoliveira/Singularidade](https://github.com/leonardovoliveira/Singularidade)

## Sumário

- [Instalação e build (APK)](#instalação-e-build-apk)
- [Definir como launcher padrão](#definir-como-launcher-padrão)
- [Como usar e gestos](#como-usar-e-gestos)
- [Comandos de voz e roteamento](#comandos-de-voz-e-roteamento)
- [Home Assistant e Tuya](#home-assistant-e-tuya)
- [IA (opcional via Home Assistant)](#ia-opcional-via-home-assistant)
- [Player, agenda, voz e legendas](#player-agenda-voz-e-legendas)
- [Clima, rede e segurança](#clima-rede-e-segurança)
- [Limitações desta versão](#limitações-desta-versão)

---

## Instalação e build (APK)

### Opção 1: Android Studio (local)
1. Abra a pasta `singularidade` no Android Studio e aguarde a sincronização.
2. Conecte o celular com **depuração USB** ativada.
3. Clique em **Run**.

### Opção 2: GitHub Actions (sem Android Studio)
> ⚠️ **Atenção:** mantenha este repositório **privado**, pois a chave de assinatura (`app/debug.keystore`) fica nele.

1. Crie um repositório **privado** e envie o conteúdo do projeto, incluindo `.github/` e `app/debug.keystore`.
2. Acesse a aba **Actions** e execute o fluxo **Gerar APK**.
3. Baixe o artefato `singularidade-apk`, extraia e instale o `app-release.apk`.
4. Autorize a instalação de fontes desconhecidas quando o Android solicitar.

---

## Definir como launcher padrão

1. Abra **Configurações > Aplicativos > Escolher aplicativos padrão > Aplicativo de início**.
2. Selecione **Singularidade**.

> *Nota:* os nomes dos menus podem variar conforme a fabricante (ex.: One UI).

---

## Como usar e gestos

| Ação | Comportamento |
| :--- | :--- |
| **Toque na Singularidade** ou dizer **"Sexta-feira"** | Aguarda a resposta e ouve o comando. |
| **Pressionar e segurar na Singularidade** | Abre configurações de Home Assistant, voz e palavra de ativação. |
| **Arrastar para cima** | Abre a gaveta de aplicativos. |
| **Arrastar para baixo** ou **Voltar** | Fecha a gaveta de aplicativos. |
| **Pressionar e segurar um app** | Abre as informações do aplicativo. |

- **Apelidos de apps:** se um aplicativo não for encontrado pelo nome dito, escolha-o na lista; o apelido fica salvo.
- **Escuta contínua:** após ativar, não é preciso repetir *"Sexta-feira"* — ela volta a ouvir após cada resposta até a tela bloquear ou você dizer *"parar"*. Funciona apenas com a launcher visível na tela.

---

## Comandos de voz e roteamento

A launcher avalia primeiro o **celular**. O **Home Assistant** só é acionado quando a frase cita um objeto/cômodo, usa verbos como *ligar/desligar/abrir/fechar* ou é uma pergunta.

### No celular
- **Apps e chamadas:** `"abrir câmera"`, `"liga para Fulano"` (usa contatos; números ditados abrem o discador).
- **Mídia:** `"toca música no celular"`, `"toca Legião Urbana no Deezer"`, `"pausa"`, `"próxima música"`.
- **Sistema e utilidades:** `"aumenta o volume"`, `"liga a lanterna"`, `"timer de 10 minutos"`, `"alarme para as 7 e meia"`, `"liga o bluetooth"` *(abre a tela)*.
- **Consultas rápidas:** `"que horas são"`, `"que dia é hoje"`, `"quanto é 15 por cento de 200"`, `"pesquise receita de bolo"`.

### Na casa (Home Assistant)
- `"ligar a luz da sala"`
- `"toca música na Alexa"`

---

## Home Assistant e Tuya

1. No Home Assistant, adicione a integração oficial **Tuya** e faça login com sua conta do **Tuya / Smart Life**.
2. Vá em **Configurações > Assistentes de voz** e exponha ao Assist apenas as entidades desejadas.
   > 🔒 Evite expor **fechaduras, portões e alarmes**.
3. No seu perfil do Home Assistant, gere um **token de acesso de longa duração**.
4. Na launcher, segure a Singularidade e informe a **URL** e o **token**.

### Perguntas livres
Perguntas gerais (ex.: *"quem descobriu o Brasil?"*) também são enviadas ao Assist. Para obter respostas, configure um agente de conversa com IA como o assistente preferido.

---

## IA (opcional via Home Assistant)

- Com a integração **Google Gemini**, habilite o controle do Home Assistant nas opções do agente.
- Frases que o Assist local não compreender são encaminhadas a ele (e, portanto, enviadas ao Google).

---

## Player, agenda, voz e legendas

- **Mini player e música automática:** nas configurações da launcher, toque em **Ativar player e música automática**.
  - Se o Android bloquear o botão, vá em **Informações do app > menu ⋮ > Permitir configurações restritas** e tente novamente.
  - O app **não lê suas notificações**.
- **Agenda:** exibida apenas em telas grandes; toque nela para conceder permissão ao calendário.
- **Voz e legendas:** a fala utiliza o mecanismo TTS nativo do Android. Legendas começam desativadas e podem ser ligadas nas configurações.

---

## Clima, rede e segurança

- **Clima:** o widget lê a primeira entidade `weather.*` disponível no seu Home Assistant.
- **HTTPS vs. HTTP:**
  - Fora de casa, use **HTTPS** (ex.: Nabu Casa).
  - `http://` é aceito apenas em endereços de **rede local** ou **Tailscale** (em `http://`, o token trafega sem criptografia).
  - Em redes Wi-Fi de terceiros, prefira **Tailscale** ou **HTTPS** para evitar colisões de IP local.
- **Repositório:** mantenha-o **privado** enquanto `app/debug.keystore` estiver versionado.

---

## Limitações desta versão

- A detecção de *"Sexta-feira"* funciona apenas com a launcher na tela (tem impacto na bateria; pode ser desativada).
- *"Pesquisar"* abre o navegador, mas não lê os resultados em voz alta.
- Sem suporte a widgets genéricos, pastas ou contagem de notificações.
