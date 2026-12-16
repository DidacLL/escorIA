# escorIA — Delivery stages

## Stage 1

### Part 1 — The application

Build the resident Core and Dashboard described in [PRODUCT-MAP](documentation/PRODUCT-MAP.md) and [ARCHITECTURE](documentation/ARCHITECTURE.md).

Develop and verify the complete Core and Dashboard independently of their eventual computational functionality. Simple Operations can exercise the application; the Routine editor allows Routines to be created and tested. No particular Operation, predefined Routine, family, selection strategy, computational technique or model is required.

The application must be working before development of its actual assistance and computational functionality begins. Demonstrate its behaviour using simple Java code: direct execution, Routine authoring and composition, concurrent work, continued execution across frontend disconnection, access to intermediate outputs during execution, continuation from explicit checkpoints across normal Core restarts with the original Run IDs and explicitly retained values, interaction with the owner while unrelated work continues, execution inspection including recorded Runs and their available ordinary inputs and outputs across sessions, configuration, retained information and experimentation. Check that concurrent computation and live output access do not wait for recording, and that inspecting history does not require loading its complete contents. Evaluate actual application resource use on ordinary hardware. Verification code is not a commitment to particular application functionality.

Windows is the first implementation and verification platform.

### Part 2 — Functionality and experimentation

Develop useful Operations, alternative implementations and Routines using the working application.

Investigate and experiment with computational techniques and compositions. Develop family selection methods where applicable, drawing on the example strategies described in [ARCHITECTURE](documentation/ARCHITECTURE.md). Use escorIA's Dashboard for experimentation and comparison.

Complete Stage 1 with a sufficiently versatile selection of useful system functionality and computational contributions to begin Stage 2 development and experimentation directly.

## Stage 2

Develop the Companion and everyday assistance functionality using the Stage 1 application.

Explore and evaluate useful behaviour through Operations and Routines.

Design and refine the product UI.
