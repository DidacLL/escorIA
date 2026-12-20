# Documentació acadèmica del TFG

La documentació acadèmica recull el projecte i les evidències disponibles en el moment de redactar-la. La revisió de treball de la PAC3 recupera la recerca, el disseny i les contribucions d'enginyeria de l'etapa inicial, i incorpora l'estat a 20 de desembre de 2026. Per a les decisions vigents, vegeu l’[arquitectura](../ARCHITECTURE.md) i els [compromisos de les dues etapes](../../STAGE-1.md).

La base de treball recuperada és la [instantània del 9 de desembre, anterior al 10 de desembre](https://github.com/DidacLL/escorIA/tree/df859359faa16886b34af455451edc1d6d015282/documentation/tex), amb la PAC0, la PAC1 revisada, la PAC2 revisada i la memòria acumulativa, el preàmbul, la bibliografia i el context de compilació corresponents.

| Document | Font de treball | Referència històrica |
|---|---|---|
| PAC0, proposta | [PAC0](PAC0/DidacLlorens_TFG_PAC0.tex) | [Font conservada a `main`](https://github.com/DidacLL/escorIA/tree/559f51e14fc77a3974282a4affab8897455d61bf/documentation/tex). |
| PAC1, pla de treball | [PAC1 revisada abans del 10 de desembre](PAC1/DidacLlorens_TFG_PAC1.tex) | [Font de referència del lliurament](https://github.com/DidacLL/escorIA/tree/319cbbb38cdc46bc74c32245ab9a22d0a8e529b0/documentation/tex). |
| PAC2, informe de seguiment | [PAC2 revisada abans del 10 de desembre](PAC2/DidacLlorens_TFG_PAC2.tex) | [Font de referència del lliurament, preàmbul, bibliografia i annexos](https://github.com/DidacLL/escorIA/tree/18a5bbf885d5f742eaeb4e4fec0214920cd6f823/documentation/tex). |
| Memòria acumulativa | [Memòria en elaboració](Mem%C3%B2ria/DidacLlorens_TFG_Mem%C3%B2ria.tex) | [Versió anterior a la rectificació](https://github.com/DidacLL/escorIA/blob/df859359faa16886b34af455451edc1d6d015282/documentation/tex/Mem%C3%B2ria/DidacLlorens_TFG_Mem%C3%B2ria.tex). |
| Revisions posteriors de la PAC1 i la PAC2 | Conservades a Git | [Branca acadèmica posterior al 10 de desembre](https://github.com/DidacLL/escorIA/tree/5afcf66a068f5d4ed925ce988ab67ca514a01ac0/documentation/tex). |
| Informes de suport | Conservats a Git | [Fonts i annexos històrics](https://github.com/DidacLL/escorIA/tree/12ffdaf3c6ce0cd8fe565ff81a8ec1c277e4b1e0/documentation/tex). |

La PAC0, la PAC1 i la PAC2 recuperades mantenen el text exacte de la instantània. La memòria incorpora la rectificació del 12 de desembre, amb les precisions necessàries per distingir els resultats anteriors, el disseny retirat i la realització pendent. Els cinc annexos de la memòria de la PAC3 desenvolupen les investigacions i l'evidència. Els seus fitxers de contingut són comuns amb les versions PDF autònomes, de manera que les dues formes de consulta recullen la mateixa documentació.

Els documents comparteixen el [preàmbul](TFGPreamble.tex) i la [bibliografia](references.bib) recuperats. Per compilar localment des de l'arrel, feu servir `./documentation/tex/build.ps1 -Document 'Memòria/DidacLlorens_TFG_Memòria.tex'` o indiqueu la ruta de l'altre document.

La [recepta històrica de compilació](https://github.com/DidacLL/escorIA/blob/df859359faa16886b34af455451edc1d6d015282/.github/workflows/latex.yml) apuntava a la branca principal de P3CTeX i a una etiqueta variable de la imatge TeX Live. Els registres de les sis execucions de sota identifiquen la revisió i l’empremta de la imatge que es van fer servir. El [flux de CI d’aquesta branca](../../.github/workflows/latex.yml) fixa aquests mateixos valors.

Els PDF de [GitHub Pages](https://didacll.github.io/escorIA/documentation/) poden variar quan es publica una revisió. S’han desat localment sis fitxers ZIP de les execucions de GitHub Actions de tres revisions, amb sumes SHA-256 dels fitxers i dels PDF.

- Edició de la memòria del 8 de desembre. [Branca acadèmica](https://github.com/DidacLL/escorIA/actions/runs/48139003870), [comprovació de la PR](https://github.com/DidacLL/escorIA/actions/runs/48139026087).
- Instantània anterior al 10 de desembre. [Branca acadèmica](https://github.com/DidacLL/escorIA/actions/runs/48193065600), [comprovació de la PR](https://github.com/DidacLL/escorIA/actions/runs/48193072373).
- Revisió del 10 de desembre. [Branca acadèmica](https://github.com/DidacLL/escorIA/actions/runs/48638867981), [comprovació de la PR](https://github.com/DidacLL/escorIA/actions/runs/48638882350).

## PAC3 — conjunt de treball a 20 de desembre de 2026

- [Memòria acumulativa](Mem%C3%B2ria/DidacLlorens_TFG_Mem%C3%B2ria.tex).
- [Informe PAC3](PAC3/DidacLlorens_TFG_PAC3.tex), amb l’annex [Observació de l’aplicació en execució](PAC3/ObservacioAplicacio.tex) i [l’evidència original](PAC3/evidencia-execucio/).

La memòria conté els annexos A--E, amb numeració pròpia i referències internes. Els enllaços següents també permeten compilar els informes per separat:
- Annex A. [Investigació computacional](research/InformeInvestigacioComputacional.tex).
- Annex B. [Disseny i verificació](architecture/InformeDissenyEscorIA.tex).
- Annex C. [Arquitectura detallada de la base realitzada](architecture/ArquitecturaEscorIA.tex).
- Annex D. [Desenvolupament assistit per IA](development/InformeEntornDesenvolupament.tex).
- Annex E. [Evolució de la concepció, disseny i abast](development/EvolucioDissenyEscorIA.tex).
- [Instantània de l'etapa 1 (d787c12)](https://github.com/DidacLL/escorIA/archive/d787c1235e7bbb9be7c3b35f49526a57b062bef7.zip): primera part integrada, segona en curs. Consulteu el [manifest](PAC3/MANIFEST.md) per al conjunt de fitxers i l'estat de compilació.

### Procedència de les publicacions

- El 8 de novembre de 2026, la [PR #5](https://github.com/DidacLL/escorIA/pull/5) es va integrar a `main` al [commit 5df450c](https://github.com/DidacLL/escorIA/commit/5df450cc40b91ef19f768c08ca6e87a878345354). Els fitxers font de la PAC0 i la PAC1, el preàmbul i la bibliografia són idèntics als de la referència de la PAC1 del 7 de novembre. L’[execució 42506936348](https://github.com/DidacLL/escorIA/actions/runs/42506936348) va generar el ZIP de PDF, identificador d’artefacte `13627369714`.
- El 8 de desembre, el [commit 1de8afd](https://github.com/DidacLL/escorIA/commit/1de8afdcd3fc1f8ba14d7848999fe5f52b031a05) va habilitar la publicació des de la branca acadèmica i la seva branca d’integració. L’[execució 48124275213](https://github.com/DidacLL/escorIA/actions/runs/48124275213) va publicar amb èxit els PDF de la branca `plan/tfg-documentation` a GitHub Pages; artefacte `16195994891`. Aquesta revisió ja contenia versions de treball de la PAC1, la PAC2 i la memòria, no idèntiques a les referències anteriors dels lliuraments.
- El mateix dia, el [commit a4fe3e9](https://github.com/DidacLL/escorIA/commit/a4fe3e969e5d8f56db92105773f352f44092a0cc) va precisar que la memòria no es va adjuntar al lliurament original de la PAC2 i acompanyava la revisió. L’[execució 48146844760](https://github.com/DidacLL/escorIA/actions/runs/48146844760) va publicar aquesta revisió; artefacte `16209100530`.
- El 10 de desembre, la [PR #103](https://github.com/DidacLL/escorIA/pull/103) va integrar la CI selectiva a `main`. Les revisions i execucions de la branca acadèmica es conserven com a evidència històrica.

Els tres artefactes identificats més amunt constaven com a disponibles a GitHub Actions el 12 de desembre de 2026. La identificació prové dels registres d’execució i dels objectes Git; no acredita el contingut exacte dels fitxers lliurats a la UOC. Els PDF i annexos lliurats s’han d’identificar amb els originals del repositori acadèmic de l’autor.

La [CI actual](../../.github/README.md) publica automàticament des de `main` i permet publicar deliberadament una altra branca mitjançant una execució manual del flux actualitzat. L’índex publicat identifica la revisió de les fonts. Una publicació a Pages és una còpia accessible de la documentació, no una confirmació de lliurament acadèmic.

Els [apunts històrics de metodologia de la branca acadèmica](https://github.com/DidacLL/escorIA/blob/5afcf66a068f5d4ed925ce988ab67ca514a01ac0/documentation/.agents/latex-expert/AI-ASSISTED-DEVELOPMENT.md) conserven les observacions del 10 de desembre sobre la CI i les limitacions dels enfocaments centrats en prompts.

La PAC3 explica l’evolució del projecte i distingeix els compromisos del pla original, els lliuraments efectius i els resultats verificats. Els lliuraments anteriors i la memòria anterior a la rectificació es conserven a les revisions històriques indicades.

