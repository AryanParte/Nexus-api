# Nexus working rules

Read `outputs/PROJECT_STATE.md` and the current phase report before changing code.

- Development stays local by default. The original no-Git/publication restriction was superseded by the user's explicit instruction after Phase 8 to commit and push the current project to https://github.com/AryanParte/Nexus-api.
- That authorization covers initial repository setup, staging, committing, and pushing this snapshot. Future publication or unrelated remote changes require applicable user authorization. Never commit private `.env` files, credentials, caches, or generated build output.
- The user authorized Phase 10 implementation and a local commit of the completed Phase 9/10 changes. This does not request a new push.
- The user authorized Phase 11 final acceptance/documentation and a local commit. No new push is requested.
- The final portfolio-readiness clarification explicitly authorizes committing and pushing completed changes to https://github.com/AryanParte/Nexus-api. It supersedes the conflicting no-Git paragraph in that request.
- Work within the phase currently authorized by the user. Record completed checks and remaining work accurately; a roadmap is not a claim of completion.
- The final portfolio-readiness request authorizes a short product demo guide and evidence-backed resume accomplishments. Broader interview preparation remains outside scope.
- Do not touch unrelated Docker projects. Verification must use its own project/container names and clean only its own disposable resources.
- Use workspace-local tool and package caches. Prefer `scripts/mvn-local.sh`, `scripts/npm-local.sh`, and the documented verification command.
- Keep Spring Boot dependency management scoped to backend modules. Pact/SDK modules retain their independently verified dependency sets.
- Do not silently treat failed, missing, or stale compatibility/contract evidence as success.

Update the project state and relevant documentation at the end of each phase. Preserve the planning and verification artifacts under `outputs/`.
