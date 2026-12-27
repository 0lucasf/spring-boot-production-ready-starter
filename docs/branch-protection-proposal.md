# Branch protection proposal (not yet enforced)

Proposal for the maintainer to enable in GitHub Settings → Branches for
`main`. Nothing here is active until a maintainer applies it; this file
changes no permissions.

- Require a pull request before merging (no direct pushes to `main`).
- Require status checks to pass, all four CI jobs:
  - Integration tests (real PostgreSQL, TCP)
  - Docker and Docker Compose
  - Recovery after abrupt PostgreSQL shutdown
  - Vulnerability audit (Trivy)
- Require branches to be up to date before merging (Dependabot PRs rebase
  and re-run CI on the current base).
- Require at least one approving review for human PRs; Dependabot PRs need
  maintainer review plus green CI (no auto-merge).
- Dismiss stale approvals when new commits are pushed.
- Block force pushes and branch deletion.
- Require conversation resolution before merging.

Trade-off: a solo maintainer cannot approve their own PRs, so either allow
maintainer self-merge after green CI (documented exception) or keep direct
pushes for the maintainer and require PRs only for external contributors.
