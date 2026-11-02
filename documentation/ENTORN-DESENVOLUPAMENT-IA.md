# Entorn de desenvolupament i col·laboració assistida per IA

## 1. Motivació

El desenvolupament d'escorIA es duu a terme per un únic enginyer, amb el suport d'eines d'intel·ligència artificial que poden intervenir en l'anàlisi, el disseny, la programació, la revisió i la documentació.

L'ús de diverses converses independents permet distribuir treballs concrets entre diferents instàncies d'IA, però també introdueix limitacions: cada conversa disposa d'un context propi, les decisions no es comparteixen automàticament i les respostes generades poden contenir errors o afirmar que s'han completat actuacions que no s'han verificat.

La dependència exclusiva de l'historial conversacional dificultaria la continuïtat del projecte i obligaria l'enginyer a reconstruir repetidament el context. Alhora, desenvolupar un framework propi per coordinar agents desviaria recursos del propòsit principal del TFG: implementar escorIA.

Per aquest motiu s'ha establert un entorn de col·laboració lleuger, basat en les funcionalitats existents de GitHub, les instruccions contextuals dels assistents i els documents del projecte.

## 2. Objectiu i criteris de disseny

L'entorn té com a objectiu facilitar el desenvolupament d'escorIA mitjançant col·laboradors d'IA independents, mantenint la continuïtat del treball i la responsabilitat de l'enginyer sobre les decisions i els resultats.

El disseny respon als criteris següents:

- **Estat compartit recuperable:** la informació necessària per continuar una feina ha d'estar disponible fora de la conversa que l'ha originada.
- **Autoritat definida:** l'enginyer estableix l'abast, les decisions acceptades i la validació final.
- **Execució delegable:** les tasques delimitades poden ser executades per converses independents sense supervisió constant.
- **Verificació dels resultats:** les afirmacions dels agents es contrasten amb els artefactes, canvis i proves disponibles.
- **Context proporcional:** cada col·laborador consulta les instruccions i els fitxers pertinents, sense carregar tota la informació del projecte.
- **Infraestructura mínima:** s'aprofiten els mecanismes de desenvolupament existents sense construir serveis addicionals de coordinació.

Aquests criteris afecten l'entorn utilitzat per desenvolupar el projecte i no s'han de confondre amb els requisits funcionals de l'assistent escorIA.

## 3. Arquitectura implementada

L'entorn està format per converses d'IA independents, un repositori GitHub que proporciona estat compartit i un conjunt d'instruccions i documents versionats.

### 3.1. Interacció i execució

L'enginyer interactua amb assistents d'IA mitjançant converses. Aquestes poden desenvolupar discussions, executar tasques autoritzades o coordinar contribucions d'altres converses.

Les converses són independents i no comparteixen automàticament l'historial ni l'estat intern dels models. La continuïtat entre elles depèn de la informació conservada en el repositori i dels traspassos explícits.

La coordinació és una funció assumida per una conversa, no un procés de programari permanent.

### 3.2. Context del projecte

El repositori disposa de diferents fonts d'informació amb responsabilitats separades:

| Element | Funció |
| --- | --- |
| `AGENTS.md` | Instruccions operatives generals per als col·laboradors d'IA |
| `NORTHSTAR.md` | Criteris que orienten les decisions cap als objectius d'escorIA |
| `documentation/PRODUCT.md` | Definició funcional de referència |
| `documentation/ARCHITECTURE.md` | Definició arquitectònica de referència |
| `documentation/AGENTS.md` | Instruccions específiques per al treball documental |
| `.agents/` | Material provisional i investigacions que necessiten persistència |
| `.agents/DRIFT.md` | Observacions sobre supòsits importats pels agents que han desviat el treball |

Les instruccions no substitueixen les definicions tècniques. La consulta de documents s'ajusta a la tasca i a l'àmbit del repositori en què es treballa.

### 3.3. Persistència i coordinació amb GitHub

GitHub proporciona control de versions, branques, commits, incidències, pull requests, comentaris i comprovacions.

Aquestes funcionalitats permeten conservar canvis, reconstruir l'activitat registrada i fer accessibles els resultats a converses diferents.

Per als treballs coordinats, un únic pull request representa el Pla complet. La descripció conté l'objectiu, l'abast i els criteris d'acceptació. Les contribucions es conserven mitjançant commits i comentaris, sense utilitzar la descripció com un registre de progrés que es reescriu contínuament.

Els col·laboradors executen tasques delimitades sobre la branca del Pla. La conversa coordinadora inspecciona les aportacions i s'encarrega de la integració. L'acceptació del resultat conjunt correspon a l'enginyer.

### 3.4. Comprovacions i documentació

La verificació d'una contribució depèn del tipus de treball efectuat. Pot incloure inspecció de canvis, execució del programari, proves funcionals o comprovacions d'integració.

El repositori incorpora un workflow de GitHub Actions orientat a la compilació de documents LaTeX afectats per modificacions. Aquest procés utilitza P3CTeX i un entorn TeX Live en contenidor. No constitueix un sistema de verificació semàntica dels documents ni un mecanisme de control dels agents.

## 4. Funcionament de la col·laboració

### Discussió

La interacció ordinària permet examinar alternatives i revisar propostes sense modificar automàticament el repositori. Les conclusions proposades no adquireixen autoritat per haver estat formulades per un model.

### Execució directa

Una tasca autoritzada pot executar-se sense crear un Pla. El col·laborador consulta les fonts pertinents, realitza els canvis i proporciona el resultat, les comprovacions efectuades i la feina pendent.

### Treball coordinat

Quan una feina es distribueix entre diverses converses, una conversa coordinadora manté la visió conjunta i delega resultats concrets. Els col·laboradors executen les seves assignacions de manera independent i registren les aportacions al mateix Pla.

La coordinació no es limita a recopilar informes: ha de revisar els canvis reals, comprovar-ne la compatibilitat i identificar el treball que continua pendent abans de presentar una integració.

## 5. Fiabilitat i limitacions

El sistema parteix del fet que les sortides dels models poden ser incorrectes. Per tant, no considera una declaració de compliment com a prova suficient de la correcta execució d'una tasca.

La persistència externa permet recuperar informació encara que una conversa perdi context, però no garanteix que tots els treballs s'hagin registrat ni que les interpretacions dels agents siguin correctes.

El mecanisme tampoc ofereix execució contínua, sincronització automàtica entre converses o coordinació transaccional dels canvis concurrents. Aquestes capacitats no formen part de la infraestructura implementada.

La separació entre material provisional i contribucions acceptades és una qüestió especialment rellevant. Les instruccions del repositori estableixen que elaborar o revisar un esborrany no autoritza, per si mateix, la seva publicació; les tasques d'execució delegades poden modificar el repositori dins de l'abast autoritzat.

## 6. Implementació i evidències disponibles

La infraestructura documental i les instruccions operatives s'han incorporat al repositori `DidacLL/escorIA`.

El pull request **#2, Establish escorIA development foundation**, va permetre integrar les definicions de referència, les instruccions de col·laboració, el NorthStar i els mecanismes auxiliars del repositori.

Posteriorment es va revisar el registre de deriva per diferenciar els supòsits dels models que desvien el projecte de les correccions ordinàries.

Aquestes actuacions acrediten l'ús del repositori com a suport de treball i revisió amb IA. No constitueixen encara una demostració del rendiment de la col·laboració entre múltiples agents durant la implementació de programari.

## 7. Relació amb el desenvolupament d'escorIA

L'entorn de col·laboració és una eina de desenvolupament externa al producte. Les converses amb models de gran capacitat poden assistir en la construcció del programa, però les seves prestacions no són equivalents a les capacitats d'inferència local que executarà escorIA.

Aquesta distinció permet aprofitar eines d'IA en el procés d'enginyeria sense introduir les mateixes dependències en l'aplicació final.

La documentació de la col·laboració forma part de la descripció de l'entorn i la metodologia de desenvolupament. Els resultats funcionals i experimentals del TFG s'han de fonamentar en el programari efectivament implementat i les proves corresponents.
