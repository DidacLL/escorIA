# Definició del producte — Assistent personal AI-native

**TFG · Enginyeria Informàtica · Definició funcional consolidada**  
**Estat:** document de treball. Recull la visió del producte i els casos d'ús plantejats; **no aprova cap arquitectura, tecnologia, MVP ni compromís d'implementació**.

## 1. Producte i finalitat

Un **assistent personal AI-native, local-first i extensible** que acompanya l'ús quotidià de l'ordinador. Permet al propietari utilitzar funcionalitats, conservar i recuperar informació, establir activitats reutilitzables i rebre assistència, tant a petició pròpia com per iniciativa del sistema.

La seva proposta no és reproduir un gran assistent generalista. Consisteix a **compondre petites contribucions computacionals amb programari convencional** per obtenir ajudes pràctiques. Una operació útil pot requerir només reconèixer una intenció entre alternatives, relacionar dos elements, recuperar un valor, seleccionar una acció existent o proposar una frase curta. No cal que un model entengui tot l'entorn de l'usuari ni produeixi respostes equiparables a les d'una persona.

L'assistent és una unitat des de la perspectiva del propietari, **no una intel·ligència central que ho conegui o decideixi tot**. El comportament real prové de dades, operacions, rutines, algoritmes i computacions disponibles.

El producte s'adreça a persones amb diferents nivells de coneixement tècnic. Les activitats útils han de ser accessibles sense exigir coneixements sobre models, prompts, scripts o arquitectura interna.

## 2. Principis que orienten el producte

- **Sobirania del propietari.** Les dades, configuracions i activitats establertes romanen sota control efectiu de l'usuari. La computació remota pot ser complementària, però no indispensable per a l'estat, la continuïtat o el govern del producte.
- **Utilitat incremental.** Les ajudes petites tenen valor propi. Una funció limitada no ha d'esperar que existeixin capacitats més sofisticades per ser utilitzable.
- **Composició.** Les activitats poden combinar funcions ordinàries, informació conservada, rutines i computacions modestes, sense que tota lògica hagi de delegar-se a un model generatiu.
- **Adaptabilitat.** L'assistent aprofita les capacitats disponibles en cada ordinador; una instal·lació modesta pot oferir menys sofisticació, però mantenir funcionalitats útils.
- **Informació independent dels models.** La persistència pot ser rica i completa. La dificultat d'un model petit és recuperar i utilitzar la informació adequada, no reduir artificialment tot el coneixement persistent a la mida del seu context.
- **Transparència operativa.** Les dades, els paràmetres, les activitats i els resultats rellevants han de poder ser consultats i modificats pel propietari. Les aportacions automàtiques no han de quedar amagades en un estat inacessible.

## 3. Experiència d'ús i interacció

### 3.1. Propietari → assistent

Una petició pot arribar per **xat, veu amb push-to-talk, drecera de teclat, menú contextual o interfície específica**. Les referències a «dir» o «demanar» una acció en els exemples d'aquest document inclouen qualsevol d'aquestes formes.

La mateixa funcionalitat pot estar disponible per diferents vies: seleccionar text i prémer una drecera, indicar una ordre de veu o escollir una acció a la interfície no han d'implicar tres implementacions funcionals diferents.

El producte ha de poder aprofitar **context immediat i ordinari**, com una selecció, el fitxer indicat, la finestra activa, la pestanya disponible o un tema de treball ja establert. No es pressuposa cap subsistema de comprensió global de l'escriptori.

### 3.2. Assistent → propietari

L'assistent pot **notificar, suggerir, preguntar, oferir opcions, sol·licitar confirmacions o presentar controls**. Algunes interaccions poden quedar pendents fins que el propietari decideixi respondre. La iniciativa no requereix que el sistema estigui constantment conversant.

### 3.3. Conversa i ús experimental

El xat ha de permetre **intercanvis curts, naturals i àgils**, amb continuïtat quan sigui possible. No és necessari que resolgui preguntes obertes ni que inventi respostes quan no disposa de capacitat o informació suficient. La identificació d'una petició executable pot ser independent de la generació de la resposta conversacional.

També es contemplen **modes experimentals o lúdics**, clarament diferenciats dels comportaments fiables: conversa especulativa, generació lliure i accés directe a capacitats computacionals per provar-les. Les funcions prou útils o consistents poden incorporar-se posteriorment a les funcionalitats ordinàries.

### 3.4. Interfície de gestió

El propietari ha de poder accedir a les mateixes dades i actuacions disponibles per a l'automatització: **consultar i editar configuracions, paràmetres, artefactes i resultats intermedis; examinar activitats completades o en curs; i crear, editar, consultar i executar rutines**. La definició d'una rutina és accessible i modificable mitjançant la interfície, sense haver d'escriure codi nou per a cada rutina.

La interfície habitual pot mostrar només la informació necessària per a cada activitat. Una vista avançada o de desenvolupament permet inspeccionar amb més profunditat les definicions, dependències, resultats i registres de diagnòstic, sense traslladar tot aquest detall a les pantalles d'ús quotidià. La interfície pot ser lleugera; una consola avançada accessible des del navegador local és una possibilitat, no una arquitectura de presentació obligatòria.

## 4. Informació, operacions i activitats

### Informació

L'assistent pot conservar registres de qualsevol àmbit o tema, llistes, textos, enllaços, fitxers relacionats, definicions, preferències, històrics, configuracions i resultats computacionals. **El punt difícil no és emmagatzemar-ho tot, sinó recuperar el fragment pertinent** quan una funcionalitat o un model limitat el necessita.

Les consultes literals, els identificadors, les associacions acceptades, les regles i les operacions de base de dades són mecanismes suficients en molts casos. Una interpretació probabilística només s'afegeix si contribueix a resoldre una ambigüitat o relació que els mecanismes ordinaris no resolen.

### Funcionalitat

Una `Operation` és una acció funcional reutilitzable, sigui convencional o computacional. Exposa funcionalitat que pot tenir una implementació ordinària; no cal exposar separadament totes les funcions internes que la fan possible. Les operacions i rutines disponibles es poden descobrir i indexar mitjançant programari convencional: el sistema no necessita comprendre-les de manera intel·ligent per conèixer-ne la disponibilitat.

Una `Routine` també és una `Operation` i defineix una composició d'operacions i altres rutines. **La composició es conserva en una definició lleugera, portable, inspeccionable i editable**, que l'aplicació pot carregar i executar sense haver de programar expressament cada rutina nova. Tant el propietari com les funcionalitats automatitzades que eventualment puguin construir rutines han de treballar sobre aquestes mateixes definicions. El format concret de representació continua obert.

Les entrades i els resultats corresponen a cada operació i al comportament de la rutina que els utilitza. Les rutines poden executar-se per petició, per activació establerta o independentment les unes de les altres, aprofitant informació compartida en diferents moments.

La computació pot ser determinista, estadística, especialitzada o generativa. No hi ha un catàleg tancat de verbs intel·ligents ni una exigència que totes les operacions passin per un model. El sistema tampoc necessita convertir-se en una aplicació de macros completa: **reconèixer una petició i relacionar-la amb una operació, ordre o script ja disponible** pot aportar el valor suficient.

### Autonomia i adaptació

Les activitats establertes poden reaccionar a hores aproximades, esdeveniments o observacions de l'entorn; acumular resultats i interactuar amb el propietari quan convingui. És una **aspiració destacada del producte**, però la seva extensió i viabilitat s'han de comprovar progressivament.

Les correccions i els resultats d'ús poden conservar-se com a dades: un àlies acceptat, una correspondència entre camps, una sugestió rebutjada o la preferència per una implementació. Això pot millorar comportaments futurs amb consultes, regles o tècniques estadístiques convencionals, **sense identificar aprenentatge amb entrenament de models**.

## 5. Catàleg de situacions d'ús

Els casos següents són **idees il·lustratives, no un backlog aprovat ni requisits obligatoris del primer MVP**. Defineixen el tipus d'ajuda que el producte hauria de poder oferir progressivament i orienten la selecció de funcionalitats realistes.

### 5.1. Captura de material de treball o estudi

Mentre estudia al navegador, el propietari pot demanar **«desa això»** referint-se al text seleccionat, a la pestanya oberta o a un contingut procedent d'una aplicació coneguda, com NotebookLM. L'assistent conserva l'element original dins d'un tema de treball, amb la naturalesa que correspongui: text, marcador, material potencialment generat amb IA, etc. El títol de la finestra pot ajudar a inferir-ne la procedència, però les inferències incertes han de poder corregir-se.

Més endavant, quan es reprèn el mateix tema, el propietari pot recuperar el material o rebre una proposta discreta per obrir pestanyes i referències relacionades.

### 5.2. Glossari personal i consulta fonamentada

En estudiar xarxes, el propietari selecciona sigles i conserva definicions. En una lectura posterior, **«què és això?»** recupera la definició guardada, amb el seu context o origen, en comptes d'improvisar coneixement. Si no existeix un valor identificable, l'assistent pot indicar-ho o demanar una desambiguació.

### 5.3. Detecció de possibles errors de lectura o escriptura

En seleccionar una frase com **«God morning to all»**, una computació modesta pot assenyalar un terme sospitós de no correspondre a la intenció. És una ajuda per revisar, no un corrector que garanteixi encertar sempre ni una reescriptura obligatòria.

### 5.4. Respostes breus amb preferències editables

El propietari selecciona un missatge curt de WhatsApp, Telegram o correu i demana una possible resposta. L'assistent proposa un text breu, amb regles de to o contingut **visibles i modificables**. No es planteja com a generador de correspondència extensa ni com a resposta automàtica universal.

### 5.5. Carpetes gestionades i documents en evolució

Una carpeta ordinària conté fitxers font d'un treball que evoluciona. El propietari pot declarar-la *gestionada*. L'assistent hi manté un fitxer llegible i editable, per exemple **`INDEX.md`**, amb la relació de fitxers i **una frase breu sobre el contingut de cadascun**. És un resultat suficient i útil: no es requereix comprendre globalment el projecte ni produir una síntesi narrativa fiable.

Una activitat diferida pot revisar periòdicament els fitxers i actualitzar-ne l'índex segons els canvis. Quan falti inferència, encara pot conservar la llista de fitxers i informació literal. La carpeta continua essent una carpeta normal; els fitxers originals i l'índex són accessibles i editables pel propietari.

La carpeta també pot quedar associada a un tema recuperable: quan l'assistent disposa d'una pista rellevant en un navegador o una activitat, podria proposar un fitxer relacionat, i el propietari podria marcar l'associació com a incorrecta. Els índexs i descripcions són **ajudes de navegació**, no veritats certificades sobre les fonts.

### 5.6. Emplenament de formularis

Davant d'un formulari no necessàriament ben etiquetat, l'assistent pot associar camps amb dades que el propietari ja ha conservat. Quan una correspondència sigui dubtosa, pot preguntar-la i **recordar l'assignació acceptada** per a ocasions futures. El valor es recupera de les dades disponibles; la petita contribució intel·ligent és identificar què demana un camp i quina dada hi correspon.

### 5.7. Extracció de dades i col·lectors personals

El propietari selecciona un text o fitxer i demana extreure'n valors concrets. També pot preparar un **col·lector semblant a un formulari**, amb camps que l'assistent intenta omplir a partir de la font i conservar en una col·lecció estructurada consultable. És el recorregut invers de l'emplenament de formularis.

### 5.8. Recordatoris aproximats i agrupats

Una petició com **«recorda-m'ho demà al matí»** no exigeix configurar una hora exacta. Una activitat pot consultar la data, els recordatoris pendents i la presència de l'usuari; quan sigui oportú, presenta **el conjunt de recordatoris rellevants** per al matí, no necessàriament avisos independents amb precisió de minut.

### 5.9. Llistes i equivalències apreses

**«Desa això a la llista de la compra»** registra un element sense exigir definir un tema nou. Posteriorment, **«envia la llista del súper al correu»** pot referir-se a la mateixa llista. Si l'equivalència entre noms és incerta, l'assistent pot preguntar i conservar la resposta per a usos posteriors. L'enviament pot aprofitar funcions, scripts o eines ja disponibles: no cal desenvolupar un client de correu ni un gestor de llistes complet.

### 5.10. Organització flexible d'una carpeta

El propietari selecciona una carpeta desordenada i demana **«ordena-la per temes»** o **«són pràctiques de la universitat; ordena-les per semestre»**. Una rutina pot proposar o aplicar una distribució en subcarpetes amb la qualitat que permetin les dades i els recursos disponibles. L'objectiu és aportar una mica d'ordre, **no garantir una classificació perfecta** de qualsevol arxiu desconegut. El grau de revisió o control concret dependrà de la funcionalitat.

### 5.11. Suggeriments de noms

Quan cal posar nom a un fitxer, carpeta o grup sense especial transcendència, l'assistent pot aprofitar una selecció, un títol, una imatge o altre context accessible per suggerir un nom ràpid. No necessita trobar el nom òptim: **desbloquejar una decisió trivial** ja és una utilitat.

### 5.12. Comandes per a operacions disponibles

Peticions com **«obre Firefox»**, **«obre el correu»** o **«maximitza la finestra»** poden resoldre's identificant l'ordre i executant una operació o script existent. El producte no pretén competir amb eines de macros com VoiceMacro; la contribució distintiva és **relacionar peticions flexibles amb accions disponibles** i fer-les reutilitzables en altres rutines.

### 5.13. Conversa breu i resposta adaptada a recursos

El propietari pot parlar informalment amb l'assistent i rebre respostes curtes i coherents dins de les capacitats locals. L'assistent pot rebutjar preguntes que no pot resoldre. Quan els recursos no permetin generar text, pot continuar funcionant amb **respostes prèviament preparades**, recuperades o seleccionades per correspondència; rutines independents podrien preparar variants personalitzades en moments de menys càrrega.

### 5.14. Experiments accessibles a l'usuari

Les capacitats en desenvolupament poden exposar-se com a eines lúdiques o experimentals: **escollir entre opcions, generar text lliure, provar variants conversacionals o explorar una operació computacional directament**. Han de distingir-se de les funcionalitats ordinàries per no crear expectatives de fiabilitat no demostrades.

### 5.15. Supervisió, intervenció i correcció

El propietari pot consultar rutines en curs o acabades, paràmetres, dades, fitxers intermedis i artefactes; també pot aportar-ne o editar-ne directament. Una mateixa informació **ha de poder intervenir en el sistema tant si l'ha introduïda una persona com si l'ha aportada una rutina**, d'acord amb el significat i les condicions de la funcionalitat.

### 5.16. Preferències derivades de l'experiència

Les associacions correctes, els errors i les correccions poden registrar-se. Si hi ha diverses rutines o implementacions aptes per a una tasca semblant, el sistema podria preferir progressivament les que han funcionat millor en situacions comparables. És **adaptació basada en evidència d'ús**, amb dades i mecanismes convencionals quan siguin suficients, no entrenament obligatori ni una garantia d'aprenentatge automàtic.

## 6. Quina utilitat s'espera de les computacions modestes

| Necessitat | Contribució mínima que ja pot ser útil |
|---|---|
| Desar una selecció | Associar-la amb una destinació probable o demanar-la |
| Recuperar informació | Trobar una entrada guardada i mostrar-la, sense inventar |
| Executar una ordre | Escollir entre operacions conegudes |
| Gestionar una carpeta | Enumerar fitxers i descriure cadascun amb una frase |
| Revisar una frase | Assenyalar un possible terme anòmal |
| Emplenar un camp | Relacionar la pregunta amb una dada existent |
| Crear un nom | Proposar una opció acceptable ràpidament |
| Respondre amb pocs recursos | Recuperar o seleccionar una resposta curta preparada |

Aquest llindar de valor **no exigeix qualitat de model de frontera**. La utilitat es valora pel resultat concret que rep el propietari, el cost i la possibilitat de continuar treballant, no per la semblança del sistema amb una intel·ligència humana.

## 7. Límits i expectatives

- **No és un coneixedor universal.** Les respostes basades en informació personal han d'utilitzar les fonts existents; les interaccions especulatives s'han de distingir.
- **No és un editor documental ni un motor de macros exhaustiu.** Pot reutilitzar eines convencionals per donar accés pràctic a accions existents.
- **La qualitat és gradual i variable.** Una funció de suggeriment o d'organització pot ser útil encara que sigui imperfecta; les funcionalitats amb conseqüències diferents poden requerir tractaments diferents.
- **La manca d'inferència no ha de paralitzar el producte.** L'accés a registres, regles, llistes, comandes conegudes i interfícies continua tenint valor.
- **Les activitats autònomes són un objectiu a desenvolupar amb prudència.** Els exemples indiquen l'experiència desitjada, no en certifiquen encara la viabilitat.
- **Les diferents fonts de context no són universals.** Accedir a seleccions, pestanyes o controls de terceres aplicacions pot dependre del sistema i de les integracions disponibles.

## 8. Relació amb el TFG i decisió del primer MVP

La definició anterior descriu **el producte complet que es vol explorar progressivament**, no el treball que s'ha d'implementar íntegrament durant el TFG.

El PAC1 compromet una **prova de concepte funcional i acotada**: una necessitat realista, una contribució local identificable d'inferència, una contribució diferenciada de programari convencional, un resultat útil i persistent sota control del propietari, i una comparació amb una resolució local més directa. La prova de concepte no requereix completar totes les funcionalitats ni demostrar autonomia general.

A partir dels exemples hi ha, entre d'altres, dos candidats concrets a examinar: **captura contextual i recuperació fonamentada** i **carpetes gestionades amb indexació incremental de fitxers**. Cap dels dos queda aprovat com a MVP per aquest document. La decisió ha de basar-se en utilitat, viabilitat, contribució computacional mesurable i esforç compatible amb el TFG.

## 9. Estat de les decisions

**Establert com a visió del producte:** assistent local-first i governat pel propietari; composició d'operacions i rutines; informació persistent reutilitzable; interacció en dues direccions; disponibilitat resident; possibilitat de comportament autònom i adaptació progressiva; aprofitament de computacions modestes sense fer-les responsables de tot el sistema.

**Recollit com a ideari funcional, no com a compromís:** els setze casos d'ús de l'apartat 5, les formes concretes d'integració amb aplicacions externes i els mecanismes de personalització i aprenentatge.

**Pendent:** prioritzar funcionalitats, seleccionar el primer MVP, concretar-ne el recorregut d'ús i les proves, i derivar o revisar els components arquitectònics segons les necessitats reals. No es fixa aquí cap stack, esquema universal de dades, mecanisme d'IPC, motor d'agents ni jerarquia de serveis.
