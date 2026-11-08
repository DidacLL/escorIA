# Assistent personal AI-native
## Definició del producte, capacitats i arquitectura de referència

**Projecte:** Treball Final de Grau — Enginyeria Informàtica, UOC  
**Versió:** 3.0 · 1 de novembre de 2026  
**Estat:** definició de treball consolidada; decisions arquitectòniques identificades i qüestions pendents diferenciades  
**Àmbit:** producte i arquitectura; no substitueix el pla de treball de la PAC1 ni fixa l'abast funcional complet de la prova de concepte.

---

## 1. Propòsit i plantejament

Es proposa un **assistent personal AI-native**, principalment local, persistent, modular i sota el control del seu propietari (`Owner`). Ha d'oferir formes accessibles d'interaccionar amb l'ordinador i de realitzar activitats útils, incloses activitats autònomes, sense exigir que tota la funcionalitat depengui d'un model generalista.

La idea central és **obtenir comportaments més elaborats mitjançant l'enginyeria i la composició de capacitats computacionals modestes amb programari convencional**. La intel·ligència no es pressuposa concentrada en una única inferència ni en un únic component. Pot resultar del treball conjunt d'operacions, rutines, dades i mecanismes computacionals diferents, distribuïts també en el temps.

«AI-native» descriu aquesta integració de la computació en el funcionament ordinari del programari. No significa que cada operació utilitzi IA, que el producte estigui governat per un LLM ni que la seva identitat sigui la d'un xatbot.

La **sobirania de l'usuari** consisteix a conservar la governança de l'aplicació, les seves dades, els comportaments establerts i els mitjans necessaris per continuar-ne l'ús. L'execució principalment local i el suport opcional de serveis externs són compatibles si els serveis externs no esdevenen indispensables per conservar aquest control.

### 1.1. Principis que guien el disseny

- **`Owner Sovereignty`**: les dades, els comportaments establerts i la gestió del producte resten sota el control del propietari. Les activitats habituals no requereixen confirmació reiterada si ja estan establertes i governades per aquest control.
- **`Capability Adaptability`**: la funcionalitat aprofita els mecanismes disponibles en cada instal·lació. Un dispositiu modest pot executar capacitats útils sense necessitar models de gran dimensió.
- **`Composability`**: les operacions ordinàries i computacionals poden combinar-se, reutilitzar-se i complementar-se sense que una tingui el monopoli de la lògica de l'aplicació.
- **`Incremental Utility`**: el producte ha de ser útil amb un conjunt reduït de funcionalitats i ampliar-se progressivament, sense convertir capacitats futures en requisits de les presents.

## 2. Comportament esperat del producte

L'assistent és una **aplicació personal resident** que pot interactuar amb el propietari, operar sobre informació i funcions accessibles de l'entorn i continuar treballant sense tenir una finestra de conversa oberta.

### 2.1. Interacció en dues direccions

L'`Owner` pot invocar funcionalitats mitjançant **xat, veu, dreceres, menús contextuals o interfícies específiques**. No cal que conegui els mecanismes computacionals interns ni que tota activitat comenci amb una instrucció redactada en llenguatge natural. Una mateixa operació pot ser accessible des de diverses interfícies.

La interfície també permet crear, examinar, modificar i executar definicions de rutines. Les funcionalitats per fer-ho són les mateixes que podran emprar els mecanismes automatitzats del sistema, si s'hi incorporen. L'ús ordinari no exigeix presentar tot el detall intern: una vista avançada o de desenvolupament pot exposar les definicions, dependències, estats, resultats i registres de diagnòstic en la profunditat que calgui.

L'assistent pot adreçar-se a l'`Owner` mitjançant **notificacions, preguntes, opcions, confirmacions, suggeriments o presentacions d'interfície**. Les interaccions poden deixar una activitat pendent de resposta sense bloquejar la resta del producte. El significat d'una interacció pertany a l'aplicació, no al frontend que la representa.

El **xat coherent i natural** és una funcionalitat esperada del producte: ha de poder mantenir un tracte conversacional amb continuïtat, no limitar-se a interpretar ordres. Això no pressuposa capacitat general per respondre correctament qualsevol pregunta, raonar sense límits o redactar documents llargs i fiables. La qualitat conversacional i les altres capacitats d'un model són propietats diferents que s'han d'avaluar separadament.

### 2.2. Informació, activitats i autonomia

L'assistent pot conservar registres, configuracions, decisions, resultats, preferències i altres dades útils; recuperar-los i modificar-los mitjançant operacions ordinàries; i aplicar computacions quan aportin valor. No totes les dades tenen significat semàntic ni requereixen representacions vectorials.

Les activitats poden iniciar-se per una petició directa, una altra operació, un esdeveniment o l'observació d'una condició temporal o ambiental. Per tant, el sistema pot actuar per iniciativa pròpia **dins dels comportaments establerts**, amb activitat consultable i controlable pel propietari.

Les funcionalitats poden ser incorporades per desenvolupament convencional, configurades per l'usuari o, eventualment, construïdes mitjançant composició automatitzada. Aquesta darrera possibilitat és compatible amb l'arquitectura, **però no és necessària per executar les rutines existents ni es considera una funció compromesa per al prototip**.

## 3. Nucli arquitectònic: `Operation` i `Routine`

### 3.1. Abstracció comuna

Una **`Operation`** és una funcionalitat invocable i reutilitzable per l'aplicació. Pot exposar una funció convencional, una computació o un comportament compost. La distinció respecte del codi intern no és tecnològica: una operació és funcionalitat exposada per al seu ús, i els mètodes auxiliars no necessiten una identitat pròpia al catàleg.

Una **`Routine` és una `Operation` composta per altres `Operations`, incloses altres `Routines`**. Aquesta és la relació del patró de disseny **Composite**: una rutina pot utilitzar-se allà on s'admet una operació i la composició pot ser recursiva. La composició de cada rutina es conserva com una **definició portable, persistent, inspeccionable i editable**, que pot ser creada o modificada des de la interfície sense programar expressament una nova rutina. No constitueix un nivell paral·lel d'agents ni requereix un supervisor intel·ligent.

La definició expressa com combinar les operacions disponibles; el programari ordinari executa aquesta composició i determina l'ús de resultats, dades i condicions. Les entrades i els resultats corresponen a cada operació, sense imposar una signatura genèrica universal. El format concret de la definició encara s'ha de seleccionar; disposar d'una representació editable no implica construir un llenguatge general de workflows ni un editor de programació complex.

La **composició estructural** d'una rutina queda definida pels elements que la constitueixen. En canvi, una **invocació** pot passar referències a altres operacions com a arguments, sense modificar la definició de l'operació receptora. Una operació condicional, per exemple, pot rebre una condició i dues operacions alternatives, i invocar-ne una segons la seva funcionalitat. Aquestes operacions rebudes com a paràmetres no passen a ser-ne components ni la converteixen en una `Routine`.

Les operacions poden oferir una semàntica pròpia de resultat, absència de valor, error i reintent, ja sigui mitjançant paràmetres o funcionalitats diferents. No cal imposar una política universal de recuperació a les rutines: una sortida que representa una fallada en una operació pot ser un resultat vàlid per a una altra.

Les operacions i rutines disponibles es **descobreixen i indexen** a partir de la funcionalitat existent i de les seves definicions. Aquesta disponibilitat no és coneixement intrínsec de l'assistent ni pressuposa inferència intel·ligent. La composició pot referenciar directament funcionalitat coneguda, i la indexació facilita l'accés des de la interfície i altres mecanismes d'interacció.

### 3.2. Composició vertical i cooperació horitzontal

La **composició vertical** és la relació entre una rutina i les operacions o altres rutines que formen part de la seva definició. En executar-la, pot invocar aquests components i combinar funcions del sistema, consultes, càlculs, inferències i lògica convencional. Els resultats poden circular com a dades ordinàries, sense convertir-se en text de conversa. Una invocació a una operació passada com a argument no estableix per si mateixa aquesta relació estructural.

La **cooperació horitzontal** apareix quan rutines independents, activades en moments diferents, utilitzen o milloren informació compartida. No és necessari que una rutina principal les invoqui o coordini. Una activitat pot beneficiar-se posteriorment del treball que una altra ha realitzat en un moment menys sensible a la latència.

Aquest segon mecanisme és important per a l'objectiu del projecte: **la capacitat de l'assistent pot millorar amb treball distribuït en el temps**, sense imposar tot el cost de còmput a cada interacció. La consolidació progressiva de context conversacional és un exemple il·lustratiu d'aquesta possibilitat, **no un subsistema obligatori ni un requisit de la prova de concepte**.

La cooperació no implica compartir indiscriminadament tots els registres. Les rutines operen sobre la informació que la seva funcionalitat necessita i que tenen disponible. La consistència de les lectures i escriptures concurrents es resol mitjançant mecanismes ordinaris adequats al sistema real.

### 3.3. Capacitats, implementacions i comportaments

Cal distingir tres conceptes:

1. **Capacitat computacional:** aptitud funcional elemental i reutilitzable que pot aportar una operació, amb una entrada i un resultat recognoscibles.
2. **Implementació:** procediment concret que intenta proporcionar aquella capacitat; pot emprar algoritmes, estadística, models especialitzats, models generatius o combinacions d'aquests mecanismes.
3. **Comportament de producte:** resultat útil per a l'usuari, generalment format per una rutina o per la cooperació de diverses rutines, i no necessàriament identificable amb una única capacitat.

Una implementació pot servir més d'una capacitat, i diverses implementacions poden oferir una mateixa capacitat amb rendiments i limitacions diferents. **Compartir una etiqueta funcional no garanteix intercanviabilitat.** La validesa depèn de la tasca concreta, dels resultats observats i del cost material de l'execució.

## 4. Catàleg inicial de capacitats computacionals

Es fixa el següent **catàleg inicial de treball**, derivat de les distincions funcionals identificades. És explícit per poder dissenyar i provar operacions; és **obert i revisable**, i no constitueix una jerarquia de classes ni un inventari obligatori de models. No es pressuposa que totes les capacitats s'hagin d'implementar en el TFG.

| Capacitat | Entrada funcional | Contribució proporcionada | Límit essencial |
|---|---|---|---|
| **`Bounded Interpretation`** | Una expressió o senyal, alternatives o referències conegudes i context pertinent. | Determinar una interpretació entre possibilitats delimitades, o deixar-la sense resoldre. | No és comprensió general ni interpretació oberta de qualsevol entrada. |
| **`Semantic Association`** | Elements o informació dels quals es vol investigar una relació de pertinència. | Produir associacions o candidats relacionats, si escau amb una ordenació. | La proximitat o rellevància no demostra identitat, equivalència ni veritat. |
| **`Information Extraction`** | Una font i la informació concreta que se'n necessita. | Obtenir valors o fragments, amb procedència quan sigui pertinent, i distingir dades absents. | No ha d'omplir amb invencions allò que la font no aporta. |
| **`Contextual Judgment`** | Una pregunta o criteri acotat i la informació necessària per aplicar-lo. | Proporcionar una valoració relativa al criteri; admetre un resultat indeterminat. | No equival a un raonador general ni garanteix decisions encertades fora del domini avaluat. |
| **`Conversational Expression`** | Una contribució comunicativa i el context d'interacció necessari. | Expressar-la com una intervenció natural i adequada al torn conversacional. | No assumeix, per si sola, la gestió completa de la conversa ni la correcció factual de qualsevol afirmació. |
| **`Textual Reformulation`** | Un contingut preexistent i les condicions de transformació lingüística. | Proposar-ne una formulació alternativa amb l'objectiu de preservar-ne el significat pertinent. | La preservació del significat és una propietat que cal comprovar, no una garantia implícita de la generació. |

Aquest catàleg **no és una taxonomia de la IA**. Una capacitat és allò que volem obtenir d'una operació al nostre entorn, no una arquitectura neuronal o una denominació acadèmica de tasca. Per exemple, una interpretació delimitada pot implementar-se amb regles, un classificador o inferència generativa; no es defineix una capacitat nova per cada tècnica utilitzada.

Tampoc no són primitives computacionals noves les dificultats que apareixen en una rutina complexa. La continuïtat conversacional, la selecció de context, el seguiment d'una activitat o la consolidació de dades **s'han d'examinar primer com a problemes de composició d'operacions, estat i algoritmes**. Només es justificarà revisar el catàleg si apareix una contribució elemental, realment reutilitzable, que no es pugui expressar adequadament amb els recursos existents.

Les operacions ordinàries de lectura, escriptura, consulta, ordenació, temporització o actualització d'estat continuen sent operacions útils; **no necessiten una etiqueta d'intel·ligència**. El producte tampoc exclou raonament avançat, generació extensa o altres capacitats quan siguin viables: simplement no les converteix en la base obligatòria del sistema ni atribueix aquesta competència automàticament a models petits.

## 5. Execució, temps i recursos

### 5.1. Activació i continuïtat

Les operacions poden ser invocades directament des de la interacció, des d'una rutina o per activacions derivades de l'estat del sistema. Les rutines d'observació poden consultar periòdicament dades conegudes, l'hora o altres condicions accessibles, i iniciar treball quan correspongui. Això permet autonomia sense exigir un planificador intel·ligent ni un servei d'orquestració propi.

La concurrència i l'execució diferida són possibilitats del programari convencional. **No totes les rutines necessiten executar-se en paral·lel**, i la cooperació horitzontal no pressuposa simultaneïtat constant. El treball que no és urgent pot realitzar-se en altres moments i deixar resultats persistents útils per a activitats futures.

### 5.2. Adaptació a recursos limitats

El disseny es dirigeix a maquinari personal d'ús general, inclosos equips sense una GPU potent. Cal distingir les operacions freqüents i sensibles a latència de les computacions costoses o ajornables. L'existència de diversos models disponibles **no obliga a mantenir-los carregats simultàniament** ni a executar diferents motors d'inferència alhora.

Els costos que cal considerar inclouen la memòria resident, la càrrega inicial, la latència, l'ús de CPU/GPU, la preparació d'entrades, la convivència entre components i els costos totals d'integració. Pot resultar més convenient conservar un model petit disponible, executar altres mecanismes sota demanda o evitar inferència quan una operació convencional resolgui el problema.

L'adaptació és una exigència de disseny, **no un compromís de construir un gestor universal de recursos o un selector automàtic de models**. Les polítiques concretes s'han de justificar mitjançant les funcionalitats i els mesuraments reals.

## 6. Informació compartida i persistència

La informació de l'assistent existeix **fora de la finestra de context dels models i de la vida d'una execució concreta**. Pot incloure dades literales, registres estructurats, estat d'activitats, relacions, resultats computats i configuracions. Les rutines poden recuperar-la i utilitzar-la posteriorment sense reconstruir-la a partir del relat d'una conversa.

L'organització de les dades respon al seu ús funcional. No s'imposa una «memòria semàntica» universal, una representació vectorial obligatòria ni un model únic d'objectes. Un fitxer, una consulta, un registre, un enllaç o una estructura ordinària poden ser suficients quan ofereixen les propietats requerides.

La informació **no és propietat exclusiva de la rutina que l'ha produïda**. Altres rutines poden utilitzar-la si la seva activitat ho requereix. Les modificacions han de tenir resultats recuperables i inspeccionables, i la coexistència de rutines s'ha de resoldre amb criteris ordinaris de consistència.

Les sortides d'inferència són dades o propostes de computació, **no ordres amb autoritat implícita**. La conversió d'una interpretació incerta en una acció potencialment irreversible ha de dependre de la lògica i les condicions establertes de l'aplicació, no de la mera producció de text per un model.

## 7. Processos, interfícies i integració amb el sistema

### 7.1. Nucli resident i frontend independent

Es distingeixen **dos processos**:

- Un **nucli resident** que manté la lògica funcional, les operacions, les rutines, la continuïtat i l'accés a les dades.
- Un **frontend separat** que presenta les interaccions i permet controlar l'aplicació.

La separació és una **decisió arquitectònica**, no només una possibilitat de futur: una incidència de la interfície no ha d'implicar necessàriament la pèrdua d'activitat del nucli, i el frontend ha de poder reconnectar-se a una instància resident. La gestió concreta dels errors i del reinici encara s'ha de definir.

La comunicació entre processos serà **IPC local**, no una API HTTP ni un servei web requerit per al funcionament de l'assistent. El mecanisme concret dependrà del runtime i del sistema operatiu seleccionats. Això no impedeix connectors de xarxa per a funcionalitats opcionals, però **la connexió local entre nucli i frontend no es planteja com un backend HTTP**.

### 7.2. Independència del sistema operatiu

L'arquitectura ha de ser **portable entre sistemes operatius**. La prova de concepte pot desenvolupar-se i comprovar-se primer sobre Windows, però no s'ha de definir com una aplicació dependent de les API privatives de Windows.

Les funcions ordinàries de fitxers, processos, rellotge, concurrència i sistema s'han d'obtenir preferentment a través de les abstraccions del runtime triat. Les integracions exclusives d'una plataforma poden existir quan aportin funcionalitats específiques, sense condicionar el nucli comú.

El frontend és substituïble en el sentit arquitectònic; això **no obliga a implementar diversos frontends** en la primera versió. Tampoc no es pressuposen serveis privilegiats, contenidors o processos de servidor addicionals.

## 8. Límits arquitectònics i criteris de simplicitat

L'arquitectura es delimita tant pel que vol permetre com pel que **no necessita introduir per avançar**:

- **Cap LLM central com a controlador universal.** Els models són recursos computacionals; la lògica i la governança pertanyen a l'aplicació.
- **Cap framework d'agents ni sistema d'orquestració propi com a prerequisit.** Les rutines i les seves activacions s'han de poder implementar amb programari convencional.
- **Cap jerarquia addicional de permisos per protegir el propietari de les seves pròpies operacions.** L'execució d'scripts i programes disponibles respecta els permisos existents del sistema operatiu i la configuració del propietari; no requereix una infraestructura de sandbox o autoritzacions paral·leles. La incertesa d'una inferència continua sent una qüestió diferent de l'autoritat de l'usuari.
- **Cap motor universal de workflows, llenguatge de programació propi o protocol únic per a operacions heterogènies** sense una necessitat demostrada. Les definicions portables de rutines només han d'expressar la composició que requereix la funcionalitat.
- **Cap base de coneixement semàntica obligatòria** ni necessitat de reconstruir l'estat del producte des d'un historial de conversa.
- **Cap model d'inferència, biblioteca, llenguatge o framework gràfic fixat per anticipat.** La tecnologia ha de respondre als requisits de l'arquitectura, no redefinir-los.
- **Cap promesa d'autogeneració de rutines, planificació oberta o competència generalista** per justificar la utilitat de la primera implementació.

Aquests límits **no prohibeixen** incorporar mecanismes més sofisticats quan una necessitat funcional i l'evidència tècnica els justifiquin. Eviten convertir possibilitats futures en dependències estructurals presents.

## 9. Relació amb la prova de concepte del TFG

La **visió del producte** és més àmplia que el que s'ha de lliurar acadèmicament. La PAC1 estableix una **prova de concepte executable i acotada**: una entrada o necessitat realista, una contribució identificable d'inferència local, una contribució del programari convencional, un resultat comprovable, persistència quan correspongui i possibilitat de consulta o represa sota el control de l'usuari.

La validació ha de contrastar, sobre una mateixa necessitat funcional, una **resolució directa mitjançant inferència local** amb una **resolució estructurada** que introdueixi només els mecanismes d'enginyeria justificats: descomposició, dades, context, eines o comprovacions. Cal mesurar la qualitat del resultat, els errors visibles, el cost d'execució i integració, els recursos, i la contribució efectiva de cada mecanisme; una arquitectura més elaborada no es considera millor per definició.

L'entorn experimental de referència inclou un ordinador personal amb CPU i **NVIDIA GTX 1050 Ti de 4 GB**; aquesta és una restricció de les proves disponibles, no el límit universal del producte. La prova s'ha de poder executar essencialment amb components locals. Els treballs previs **AAAAT** i **MADRE** serveixen com a antecedents i evidència exploratòria, no com a arquitectures que calgui reproduir.

L'assistent pot aspirar a conversació, interacció diversa, autonomia i cooperació entre rutines sense que **totes aquestes experiències s'hagin de demostrar íntegrament en la primera prova de concepte**. La funcionalitat concreta que permetrà avaluar la hipòtesi continua pendent de selecció.

## 10. Estat de decisions i qüestions obertes

### 10.1. Decisions incorporades a la base arquitectònica

| Assumpte | Decisió |
|---|---|
| Composició | `Operation` com a abstracció comuna; `Routine` com a `Operation` composta recursivament, segons el patró Composite. |
| Definició de rutines | Composicions portables, persistents, inspeccionables i editables des de la UI, sense codificar cada rutina nova. |
| Disponibilitat | Descobriment i indexació de funcionalitat; accés compartit per a rutines, propietari i possibles mecanismes automatitzats. |
| Inspecció | Funcionalitat i informació accessibles al propietari, amb detall avançat en una vista de desenvolupament quan calgui. |
| Capacitats | Catàleg inicial explícit de sis capacitats funcionals, ampliable i revisable; no equival a models, classes o funcionalitats completes. |
| Cooperació | Les rutines poden actuar independentment i beneficiar-se d'informació compartida, també mitjançant treball diferit. |
| Governança | Estat i dades de l'aplicació fora dels models; inferència sense autoritat implícita sobre canvis. |
| Autonomia | Activació possible per interacció, rutines, esdeveniments i observació temporal o ambiental amb mecanismes ordinaris. |
| Processos | Nucli resident i frontend en processos separats; comunicació local per IPC, sense HTTP com a connexió interna. |
| Portabilitat | Disseny independent del sistema operatiu; integracions específiques només on siguin útils. |
| Recursos | Computació heterogènia i adaptada al maquinari; cap dependència d'un LLM generalista ni càrrega simultània de tots els models. |
| Interacció | Xat coherent com a funcionalitat del producte, juntament amb mecanismes no conversacionals i interaccions iniciades per l'assistent. |

### 10.2. Decisions que requereixen avaluació posterior

| Assumpte pendent | Què cal establir |
|---|---|
| Entorn principal | Elecció fonamentada entre JVM i .NET, considerant aplicació resident, interfícies, inferència especialitzada, integració nativa i consum de recursos. |
| Contractes d'operacions | Descripció mínima de funcionalitat disponible, descobriment i indexació, entrades i resultats propis de cada operació i format portable de les definicions de rutina. |
| Fallades i continuació | Com expressa cada operació els seus resultats, les fallades, la indisponibilitat o els reintents, i com es conserva la continuïtat quan la funcionalitat ho requereix. No s'imposa una política global de reintents. |
| Comunicació local | Transport IPC, gestió de connexió, reconnexió i particularitats de cada sistema operatiu. |
| Persistència | Estructures i eines adequades a les primeres funcionalitats; garanties necessàries de consulta i consistència. |
| Inferència | Integració concreta de mecanismes especialitzats i generatius, càrrega de models, latència i disponibilitat per al maquinari de prova. |
| Activació i recursos | Solució convencional suficient per temporització, treball no immediat i convivència de computacions. |
| Primer increment | Funcionalitat realista que demostri un recorregut complet, una contribució útil de la inferència i el valor o límit de la composició. |

Aquestes decisions obertes **no anul·len les ja establertes**. Les eleccions tecnològiques posteriors hauran de respectar la definició arquitectònica i justificar explícitament qualsevol canvi que se'n proposi.

---

### Documents de referència del projecte

- **PAC0 — Proposta inicial:** plantejament, motivació, investigació prèvia i sobirania de l'usuari.
- **PAC1 — Pla de treball (22/10/2026):** objectius, abast compromès de la prova de concepte, metodologia, criteris de verificació i restriccions experimentals.
- **Definició del producte anterior:** antecedent per a les necessitats d'interacció, autonomia, control del propietari i utilitat incremental. Aquest text és una **reescriptura integral**, no una extensió subordinada a la seva estructura.
