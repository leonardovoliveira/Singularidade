# Singularidade: launcher minimalista para o Galaxy Z Fold 8

## Gerar o APK

**Android Studio (computador):** abra a pasta `singularidade`, aguarde a sincronização
e use Run com o celular conectado (depuração USB ativada).

**GitHub (sem Android Studio):**
1. Crie um repositório **privado** e envie o conteúdo desta pasta, incluindo `.github`
   e `app/debug.keystore`.
2. Abra a aba Actions, fluxo "Gerar APK".
3. Baixe o artefato `singularidade-apk`, extraia e instale o `app-debug.apk`.
   O Android vai pedir para permitir a instalação dessa origem.

## Definir como launcher
Configurações > Aplicativos > Escolher aplicativos padrão > Aplicativo de início.
(Os nomes dos menus podem variar na One UI.)

## Usar
- Toque na singularidade: falar.
- Segure o dedo nela: configurar o Home Assistant.
- Arraste para cima: gaveta de apps. Para baixo ou voltar: fechar.
- Segure um app: informações do app.

Exemplos: "abrir câmera", "quanto é 15 por cento de 200",
"pesquise receita de bolo", "que horas são", "ligar a luz da sala".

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

## Limites desta versão
- Não há palavra de ativação ("Jarvis") com escuta contínua: é preciso tocar.
- "Pesquisar" abre o navegador; não lê os resultados.
- Sem widgets, pastas ou contagem de notificações.
