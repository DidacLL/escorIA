# Documentació acadèmica del TFG

La documentació acadèmica recull el projecte i les evidències disponibles en el moment de redactar-la. La memòria inclou el disseny i la feina anteriors a la reconciliació del 12 de desembre de 2026. Per a les decisions vigents, vegeu l’[arquitectura](../ARCHITECTURE.md) i els [compromisos de les dues etapes](../../STAGE-1.md).

| Document | Referència i estat |
|---|---|
| PAC0, proposta | [Font conservada a `main`](https://github.com/DidacLL/escorIA/tree/559f51e14fc77a3974282a4affab8897455d61bf/documentation/tex). El PDF lliurat s’ha de contrastar amb l’original del lliurament. |
| PAC1, pla de treball | [Font de referència del lliurament](https://github.com/DidacLL/escorIA/tree/319cbbb38cdc46bc74c32245ab9a22d0a8e529b0/documentation/tex). La còpia de `main` conserva el mateix text de la PAC1 amb un preàmbul diferent. El PDF lliurat s’ha de contrastar amb l’original. |
| PAC2, informe de seguiment | [Font de referència del lliurament, preàmbul, bibliografia i annexos](https://github.com/DidacLL/escorIA/tree/18a5bbf885d5f742eaeb4e4fec0214920cd6f823/documentation/tex). Cal confirmar els PDF i annexos lliurats amb els originals. |
| Memòria acumulativa | [Font de treball conservada](working/Mem%C3%B2ria/DidacLlorens_TFG_Mem%C3%B2ria.tex), idèntica a la de la [instantània anterior al 10 de desembre](https://github.com/DidacLL/escorIA/tree/df859359faa16886b34af455451edc1d6d015282/documentation/tex). La darrera edició del text és del [8 de desembre](https://github.com/DidacLL/escorIA/commit/8475eb064391ba00f0f9470b69236bebca6b7af0). |
| PAC1 i PAC2 revisades | Versions de treball a la [instantània anterior al 10 de desembre](https://github.com/DidacLL/escorIA/tree/df859359faa16886b34af455451edc1d6d015282/documentation/tex) i a la [instantània posterior de la branca acadèmica](https://github.com/DidacLL/escorIA/tree/5afcf66a068f5d4ed925ce988ab67ca514a01ac0/documentation/tex). La [PAC2 revisada](working/PAC2/DidacLlorens_TFG_PAC2.tex) es conserva aquí com a còpia de treball. |
| Informes de suport | [Fonts i annexos històrics](https://github.com/DidacLL/escorIA/tree/12ffdaf3c6ce0cd8fe565ff81a8ec1c277e4b1e0/documentation/tex). La memòria va incorporar el contingut dels informes d’arquitectura i entorn de desenvolupament. |

La memòria i la PAC2 de treball comparteixen el [preàmbul](working/TFGPreamble.tex) i la [bibliografia](working/references.bib) de la branca acadèmica. Les fonts heretades de `main` mantenen el seu context de compilació. Per compilar localment des de l’arrel, feu servir `./documentation/tex/build.ps1 -Document 'working/Memòria/DidacLlorens_TFG_Memòria.tex'` o indiqueu la ruta de l’altre document.

La [recepta històrica de compilació](https://github.com/DidacLL/escorIA/blob/df859359faa16886b34af455451edc1d6d015282/.github/workflows/latex.yml) apuntava a la branca principal de P3CTeX i a una etiqueta variable de la imatge TeX Live. Els registres de les sis execucions de sota identifiquen la revisió i l’empremta de la imatge que es van fer servir. El [flux de CI d’aquesta branca](../../.github/workflows/latex.yml) fixa aquests mateixos valors.

Els PDF de [GitHub Pages](https://didacll.github.io/escorIA/documentation/) poden variar quan es publica una revisió. S’han desat localment sis fitxers ZIP de les execucions de GitHub Actions de tres revisions, amb sumes SHA-256 dels fitxers i dels PDF.

- Edició de la memòria del 8 de desembre. [Branca acadèmica](https://github.com/DidacLL/escorIA/actions/runs/48139003870), [comprovació de la PR](https://github.com/DidacLL/escorIA/actions/runs/48139026087).
- Instantània anterior al 10 de desembre. [Branca acadèmica](https://github.com/DidacLL/escorIA/actions/runs/48193065600), [comprovació de la PR](https://github.com/DidacLL/escorIA/actions/runs/48193072373).
- Revisió del 10 de desembre. [Branca acadèmica](https://github.com/DidacLL/escorIA/actions/runs/48638867981), [comprovació de la PR](https://github.com/DidacLL/escorIA/actions/runs/48638882350).

Els PDF i annexos lliurats s’han d’identificar amb els originals del repositori acadèmic de l’autor.

Els [apunts de metodologia conservats amb la reconciliació](https://github.com/DidacLL/escorIA/blob/62e6aedfcb92898fa4cb7ea459baade3e63a5280/documentation/.agents/latex-expert/AI-ASSISTED-DEVELOPMENT.md) documenten la col·laboració amb IA durant el treball. Els [apunts històrics de metodologia de la branca acadèmica](https://github.com/DidacLL/escorIA/blob/5afcf66a068f5d4ed925ce988ab67ca514a01ac0/documentation/.agents/latex-expert/AI-ASSISTED-DEVELOPMENT.md) conserven les observacions del 10 de desembre sobre la CI i les limitacions dels enfocaments centrats en prompts.

La PAC3 haurà d’explicar l’evolució del projecte i distingir els compromisos del pla original, els lliuraments efectius i els resultats verificats. Els lliuraments anteriors i la memòria històrica conserven el seu text.
