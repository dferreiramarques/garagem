# Garagem

App Android pessoal para o Mégane Sport Tourer 1.3 TCe 140. Quando o telemóvel liga ao Bluetooth do carro, a app grava a viagem com o GPS e mede a distância encaixando o trajeto nas estradas do OpenStreetMap. Com isso mantém um conta-quilómetros estimado e avisa quando chega a altura de cada manutenção e de cada cuidado com pintura e plásticos.

Não precisa de ficha OBD nem de ligação à Renault.

## O que faz

- **Deteção automática:** começa a gravar ao ligar ao Bluetooth do carro e termina 90 s depois de desligar. Os cortes curtos de ligação não partem a viagem.
- **Distância real:** o GPS é filtrado (pontos imprecisos, saltos, paragens) e a distância é depois afinada com map-matching no OSM (servidor público OSRM).
- **Conta-quilómetros estimado:** soma as viagens à última leitura do painel. Sempre que corriges com o valor do painel, a app recalcula o fator de correção do GPS.
- **Análise do uso:** percentagem de viagens curtas, km por mês, e aviso de "volta longa" quando há muitas viagens curtas seguidas (para o filtro de partículas e a bateria).
- **Plano de manutenção:** por km e/ou data, ajustado a uso severo. Inclui IPO e IUC a partir da data da matrícula.
- **Cuidados:** lavagem, cera, plásticos exteriores e interiores, borrachas, faróis, calhas.
- **Antes de arrancar:** ao ligar ao carro, uma notificação de prioridade alta lembra o que convém ver com o motor frio (nível do óleo, pressão dos pneus) e sugere a volta longa, se fizer falta. No máximo de 6 em 6 horas.
- **Painel por ações, num só ecrã:** as 1–2 coisas mais urgentes em destaque, as 3 seguintes em tamanho menor e o conta-quilómetros em baixo, tudo sem scroll. Os restantes separadores (Viagens, Tarefas, Leitura, Definições) têm scroll.
- **Modo OBD-II (opcional):** com uma ficha Bluetooth, no separador *Leitura* tocas em *Ler carro* e a app lê bateria, temperatura do motor, correções de combustível, códigos de avaria (guardados e pendentes), VIN e, se o carro o suportar, o conta-quilómetros. Cada leitura vira tarefas "Detetado (OBD)" no Painel: avarias com descrição em português, bateria fraca, carga do alternador, mistura fora do normal e avarias apagadas recentemente. A app só lê; nunca apaga códigos nem altera nada no carro.
- **Avisos:** resumo no fim de cada viagem e uma revisão diária (as tarefas por data avisam mesmo sem conduzir). Cada aviso repete no máximo uma vez por semana.

## Compilar

### Opção A: GitHub (sem instalar nada)

1. Cria um repositório no GitHub e envia esta pasta (`git init`, `git add .`, `git commit`, `git push`).
2. O workflow `Build APK` corre sozinho. No separador **Actions**, abre a execução e descarrega o artefacto `garagem-apk`.
3. Copia o `app-debug.apk` para o telemóvel e instala-o (é preciso permitir a instalação de apps desta origem).

### Opção B: Android Studio

Abre a pasta em *File → Open*, espera pelo Gradle sync e carrega em ▶ com o telemóvel ligado por USB.

## Primeira configuração (no ecrã Definições)

1. **Permissões:**
   - Localização, e depois **"Permitir sempre"**. Sem isto a viagem não arranca com a app fechada.
   - Notificações e aparelhos próximos.
   - **Sem restrição de bateria**, para o Android não matar a app.
2. **Bluetooth do carro:** escolhe o sistema multimédia na lista de aparelhos emparelhados.
3. **Conta-quilómetros:** introduz os km do painel.
4. **Data da primeira matrícula:** está no campo B do livrete.
5. Em **Tarefas**, marca como feito o que veio feito na entrega (por exemplo, a revisão do stand).

Para testar sem ir ao carro, usa *Viagem manual → Iniciar viagem* e dá uma volta a pé.

## Ficha OBD-II

- Usa uma ficha de **Bluetooth clássico** (perfil série), por exemplo OBDLink MX+ ou LX. As fichas só BLE ainda não são suportadas.
- Emparelha-a nas definições de Bluetooth do telemóvel (PIN costuma ser 1234 ou 0000) e escolhe-a em *Definições → Ficha OBD-II*.
- Para ler: ignição ligada (ou motor a trabalhar) e separador *Leitura → Ler carro*. Demora 10–20 s. O separador mostra também todos os valores da última leitura e o histórico.
- Com o motor a trabalhar e quente, a leitura avalia também a carga do alternador e a mistura.
- Desliga a ficha depois de ler: o carro fica na rua e a ficha gasta bateria.
- Dados específicos da Renault (carga do filtro de partículas, nível do óleo, contador de revisão) ficam para uma fase seguinte.

## Ajustar o plano

Os intervalos estão em `app/src/main/java/io/monco/garagem/rules/Plan.kt`. Confirma-os no plano oficial do carro (app My Renault ou oficina Renault, pelo VIN) e altera o que for preciso.

## Estrutura

```
data/   Model.kt (viagem, registos, definições) · Store.kt (JSON local)
trip/   CarReceiver.kt (Bluetooth) · TripService.kt (GPS) · Geo.kt (distância + OSRM)
obd/    Elm.kt (ligação e interpretação) · ObdReader.kt (leitura) · Dtc.kt (códigos em PT)
rules/  Plan.kt (tarefas) · Rules.kt (estado, IPO/IUC, uso) · Detect.kt (OBD → tarefas) · Notifier.kt · CheckWorker.kt
ui/     MainActivity.kt · Screens.kt · ObdScreen.kt · SettingsScreen.kt · Format.kt
```

## Próximas ideias

- Ao estacionar, consultar o OSM (Overpass) para avisar se o carro ficou debaixo de árvores (resina e pássaros).
- Usar a meteorologia (Open-Meteo) para sugerir lavagem depois de chuva com poeira e lembrar o protetor de plásticos com UV alto.
- Registo de abastecimentos e consumo por tipo de estrada.
- Exportar e importar os dados.

## Notas

- O servidor público OSRM é de demonstração. Para uso pessoal, com uma consulta por viagem, chega. Se falhar, a app usa a distância do GPS.
- Os dados ficam só no telemóvel, em `garagem.json`.
