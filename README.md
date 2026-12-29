# Singularidade: launcher minimalista para o Galaxy Z Fold 8

## Gerar o APK

**Android Studio (computador):** abra a pasta `singularidade`, aguarde a sincronização
e use Run com o celular conectado (depuração USB ativada).

**GitHub (sem Android Studio):**
1. Crie um repositório **privado** e envie o conteúdo desta pasta, incluindo `.github`
   e `app/debug.keystore`.
2. Abra a aba Actions, fluxo "Gerar APK".
3. Baixe o artefato `singularidade-apk`, extraia e instale o `app-release.apk`.
   O Android vai pedir para permitir a instalação dessa origem.

## Definir como launcher
Configurações > Aplicativos > Escolher aplicativos padrão > Aplicativo de início.
(Os nomes dos menus podem variar na One UI.)

## Usar
- Toque na singularidade ou diga "Sexta-feira", espere a resposta e fale o comando.
- Segure o dedo nela: Home Assistant, voz e palavra de ativação.
- Arraste para cima: gaveta de apps. Para baixo ou voltar: fechar.
- Segure um app: informações do app.

Exemplos: "abrir câmera", "quanto é 15 por cento de 200",
"pesquise receita de bolo", "que horas são", "ligar a luz da sala".

Também: "liga para Fernando" (telefone, usa seus contatos) e "toca música no celular".
Se um app não for encontrado, escolha na lista: o apelido fica salvo.

Com a escuta contínua, depois de ativar não é preciso repetir "Sexta-feira": ela volta a ouvir
após cada resposta, até a tela ser bloqueada ou você dizer "parar". Vale só com a launcher na tela.

## Home Assistant e Tuya
1. No Home Assistant, adicione a integração oficial **Tuya** e entre com sua conta
   do app Tuya/Smart Life.
2. Em Configurações > Assistentes de voz, exponha ao Assist só o que quer controlar.
   Evite expor fechaduras, portões e alarmes.
3. No seu perfil do Home Assistant, crie um **token de acesso de longa duração**.
4. Na launcher, segure a singularidade e informe URL e token.

Fora de casa, use um endereço https (Nabu Casa, por exemplo). Em `http://` o token
trafega sem criptografia, então use apenas na sua rede local.

Perguntas livres ("quem descobriu o Brasil?") também vão para o Assist. Para que ele
responda, configure um agente de conversa com IA como o assistente preferido.

## Ordem dos comandos
Primeiro o celular; a casa só quando a frase cita um objeto ou cômodo, usa "ligar/desligar/abrir/fechar"
ou é uma pergunta.

No celular: abrir apps, ligar, "toca Legião Urbana no Deezer", "pausa", "próxima música",
"aumenta o volume", "liga a lanterna", "timer de 10 minutos", "alarme para as 7 e meia",
"liga o bluetooth" (abre a tela), "que dia é hoje".
Para a casa: "ligar a luz da sala", "toca música na Alexa".

## Player e agenda
- Mini player e música automática: nas configurações, toque em **Ativar player e música automática**.
  Se o botão do Android estiver bloqueado, abra as informações do app > menu ⋮ >
  "Permitir configurações restritas" e tente de novo. O app não lê suas notificações.
- Agenda: aparece na 2ª tela (deslizando para a esquerda) ou ao lado da esfera em tela grande/paisagem; toque nela para permitir o acesso ao calendário.

## IA (opcional, via Home Assistant)
Com a integração **Google Gemini**, permita o controle do Home Assistant nas opções do agente.
Frases que o Assist local não entende são repassadas a ele (e enviadas ao Google).

A fala usa as vozes online do Google (o texto da resposta é enviado a ele); sem internet, a do celular.
Na gaveta, segure um app para selecionar e toque em outros para marcar mais; segure e arraste para soltá-los
sobre um app (cria pasta) ou uma pasta. Segure a pasta para renomear ou desfazer.
Comandos para portão, porta, fechadura e alarme só são enviados depois de "confirmar".
Para interromper uma resposta, fale por cima (ex.: "espera", "Sexta-feira") ou toque na esfera. Legendas ficam desligadas; ative nas configurações.

## Clima e segurança
- O widget usa a primeira entidade `weather.*` do seu Home Assistant.
- `http://` só é aceito em endereços de rede local ou Tailscale. Fora disso, use `https://`.
  Em Wi-Fi de terceiros, um IP local pode pertencer a outro aparelho: prefira Tailscale ou https.
- Número ditado abre o discador; a ligação direta vale para contatos.
- Mantenha o repositório privado: a chave de assinatura fica nele.

## Limites desta versão
- "Sexta-feira" só é ouvida com a launcher aberta na tela (gasta bateria; dá para desligar).
- "Pesquisar" abre o navegador; não lê os resultados.
- Sem widgets, pastas ou contagem de notificações.
