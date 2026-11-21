# escorIA — Product map

Quick reference for [PRODUCT.md](PRODUCT.md). See [ARCHITECTURE.md](ARCHITECTURE.md) for system relationships.

## Identity and targets

| Dimension | Definition |
|---|---|
| Product | Open-source personal assistant on the owner’s computer. |
| Machine target | Commodity personal computers, including resource-constrained and CPU-only machines. Dedicated GPU availability is optional. |
| User target | Any owner, from non-technical users to engineers. |
| AI-native | Compose specific computational contributions with ordinary software, existing tools and retained information. |
| Model requirements | A complete installation can run without an LLM. |
| Engineering focus | Useful assistance through structured combinations on modest hardware under owner control. |

## Functionality

| Concept | Definition |
|---|---|
| Operation | Callable functionality exposed by escorIA. Built-in Operations can use owner files, retained information, OS facilities, installed applications and scripts. |
| Routine | An Operation composed of Operations, including other Routines. Owner-authored, saved, editable, directly callable and reusable in further Routines. |
| Direct action | Run a chosen built-in Operation or saved Routine with the applicable inputs. |
| Established activity | Run chosen functionality under a time, event or observed condition. The owner can change or disable it. |

## Owner experience

| Dimension | Definition |
|---|---|
| Ordinary interface | Use actions and receive their outcomes. Composition, computational technique and prompting are optional knowledge. |
| Entry points | Controls, shortcuts, menus, voice and text. Inputs may include the current selection, file or other available context. |
| Outcomes | An effect on the computer, information, a suggestion, a choice or a question. |
| Normal use | Established behaviour runs autonomously. The owner is not a routine participant in execution. |
| Owner input | Ask when the work genuinely needs input. Early interactions can establish reusable information and preferences so later activity needs fewer questions. Prompting is not the default response to an inadequate design. |
| Conversation | Conversational expression and interpretation of executable requests are distinct capabilities. |
| Advanced interface | Access the same Operations and data. Author and edit Routine code, inspect activity, intermediate results and execution measurements. |
| Reuse | A Routine built in the advanced interface can become an ordinary action or a constituent of another Routine. |

## Work over time

| Dimension | Definition |
|---|---|
| Resident work | Activity can continue while the interface is closed and without continuous owner supervision. |
| Preparation | Earlier work can prepare a retained result for a later interaction or independent activity. |
| Adaptation | Later functionality can reuse owner-supplied or activity-produced information, including editable associations, corrections and preferences. |

## Computation and authority

| Dimension | Definition |
|---|---|
| Ordinary software | Retrieve relevant information, narrow alternatives, use existing tools, retain results and combine contributions. |
| Computational contributions | Compare, select, extract, judge against a criterion, or reformulate. Implementations can use rules, algorithms, statistics or models. |
| Availability | Installed implementations and usable resources determine what can run on a given machine. |
| Owner authority | The owner controls the application, information, established behaviour and computational resources. |
| Implementation choice | Select an available implementation or set a preference and let escorIA choose. |
| Experimentation | Inspect what an implementation did and judge its usefulness. Imperfect techniques, mistakes and personal organisation are normal use. |
