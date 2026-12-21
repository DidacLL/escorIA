# Companion — proposed work plan

Status: proposal within Stage 2, for engineer review. PR #123 targets stage2. The engineer clarified the Companion is a desktop pet; its normal presence is the pet, and a form opens only when needed. The current temporary drawing and generic activity panel are a prototype, not an accepted visual identity, workflow or full Stage 2 plan.

## Discover the experience

Investigate with the engineer how a pet should inhabit the desktop: appearance, personality, scale, motion, placement, visibility, interaction and the degree of attention it demands. A simple temporary character is permitted while exploring; do not turn it into the final identity by assumption. Consider the owner's ability to move, configure and dismiss it. Maintain configurable transparency and always-on-top behaviour.

Explore how the pet provides convenient access to selected functionality, supplies available context, presents results, offers controls and makes questions or notifications accessible. The owner need not understand class names or computational contracts. Forms or other surfaces should open for a real interaction, not become the pet's default state. Do not invent a mandatory chatbot, central intelligence or global confirmation process. Appearance and behaviour should be shaped by actual assistance and use.

## Relationship to the application

The pet and Dashboard are independent frontends to the resident Core, not dependencies of each other. Operations and Routines remain ordinary application functionality and can obtain information or use OS resources directly. The pet may convey contextual information and interact with work; it should not own Core lifetimes or require the Dashboard to stay open. Investigate triggers, context and owner interaction as actual features emerge; coordinate Core needs with #125, Dashboard needs with #124, and capabilities with #126.

## Work and verification

Examine the current PR prototype honestly: it demonstrates basic transparent presentation, protocol access and notifications, but generic forms and a static placeholder do not establish the intended product experience. Experiment with visual and interaction alternatives before committing to a design; discuss consequential product choices with the engineer. Deliver small useful improvements guided by direct Windows use. Verify desktop presence, positioning and opacity, appropriate interaction surfaces, connection/reconnection, notifications/questions and independent frontend lifecycles where affected. Check packaging and real display scaling when changed. Record what was actually observed, preserve owner preferences and other app data, and do not claim universal accessibility or final visual acceptance from a smoke test.

## Working with other areas

Read [the role-specific boundaries](BOUNDARIES.md) before implementing or requesting a shared change. It identifies the Core request route, what the contributor can decide directly and the accepted boundaries relevant to this area. Check the current Stage 2 coordination document and actual PR heads for responses and integrated revisions.
