# Core response template

For a material request, create .agents/stage2/core/responses/<requesting-area>-<short-id>.md on the Core branch and link it to the request.

- Request, source PR and reviewed revision.
- Disposition: accepted, declined, clarification needed, or engineer decision needed.
- Reasoning tied to the actual need, accepted boundaries and current implementation; an existing alternative where applicable.
- For an accepted change: concrete API/DTO/behaviour and responsibility; timing, concurrency, failure, lifecycle and compatibility only where relevant; affected consumers.
- Implementation revision, verification and integration revision once each actually exists; limitations and next dependency.

Core can accept, decline or refine ordinary in-scope proposals. Only the engineer decides product or consequential accepted-architecture changes. The response is a handoff, not permission to bypass integration or mutate an accepted shared source.
