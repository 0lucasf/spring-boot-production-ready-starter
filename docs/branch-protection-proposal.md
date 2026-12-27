# Branch protection proposal — solo maintainer (not yet enforced)

Proposal for the maintainer to enable in GitHub Settings → Branches (or a
ruleset) for `main`. **Nothing here is active until the maintainer applies
it in settings; this file changes no permissions.** It is written for a
repository with one maintainer, so every rule is checked against two
failure modes: locking the maintainer out of their own repository, and
making Dependabot unusable.

## Recommended settings for `main`

| Setting | Value | Why |
|---|---|---|
| Require a pull request before merging | On | Every change gets CI on the exact merge result and a reviewable diff; no direct pushes to `main`. |
| Required approvals | **0** (see "Review" below) | A solo maintainer cannot approve their own PR; requiring 1 approval deadlocks every self-authored change. |
| Require status checks to pass | On, the 4 CI jobs (exact names below) | Green CI is the real gate for a solo repo. |
| Require branches to be up to date | On | Checks run against current `main`, so a stale Dependabot branch cannot merge on old evidence. Cost: branches need "Update branch" after each merge to `main` (one click, or `@dependabot rebase`). |
| Require conversation resolution | On | Review threads cannot be silently ignored. |
| Block force pushes | On | History of `main` is never rewritten. |
| Block branch deletion | On | `main` cannot be deleted by accident or by a compromised token with push access. |
| Require linear history | Off (optional) | Merge commits from "Update branch" on Dependabot PRs are fine; turning this on forces rebase/squash workflows for no safety gain here. |
| Require signed commits | Off (optional) | Dependabot commits are signed by GitHub, but the maintainer would need signing set up on every machine; revisit if a second maintainer joins. |
| Include administrators ("Do not allow bypassing") | **Off** | The maintainer (admin) keeps an emergency bypass: if CI itself breaks (e.g. a bad workflow change merged), the fix can still land. This is the recovery path — see below. |
| Restrict who can push | Maintainer only (default for a personal repo) | No other accounts or apps get write access by default. |

Required status checks (must match the job names in
`.github/workflows/ci.yml` exactly, or the check never reports and every
PR blocks forever):

- `Integration tests (real PostgreSQL, TCP)`
- `Docker and Docker Compose`
- `Recovery after abrupt PostgreSQL shutdown`
- `Vulnerability audit (Trivy)`

## Review with one maintainer

GitHub does not let an author approve their own pull request, so
"1 required approval" would make the maintainer's own PRs unmergeable
except through the admin bypass — which trains bypassing as the normal
path and defeats the rule. For a solo repository the honest equivalent
is: PR required + 4 green checks + conversation resolution, with the
maintainer reviewing the diff before merging. When a second maintainer
or regular contributor appears, raise required approvals to 1 and enable
"Dismiss stale approvals when new commits are pushed" at the same time.

External contributor PRs still get maintainer review in practice, because
only the maintainer can merge.

## Dependabot compatibility

- Dependabot PRs are ordinary PRs: they need the same 4 green checks on
  an up-to-date branch and a maintainer merge click. No auto-merge is
  configured (`.github/dependabot.yml`), and none should be added while
  updates include major version bumps of actions/tooling.
- "Require branches to be up to date" means after each merge to `main`,
  remaining Dependabot PRs show "Update branch". Updating re-runs CI on
  the new base — that is the point (evidence on current code), at the
  cost of a few minutes per PR.
- Known gap: `dependabot.yml` requests labels (`dependencies`, `java`,
  `docker`, `ci`) that do not exist in the repository yet, so PRs arrive
  unlabeled. Creating those four labels in Issues → Labels fixes it;
  branch protection does not depend on labels.
- Java platform rule stays in `dependabot.yml`: major updates of
  `eclipse-temurin` are ignored, so Dependabot never proposes leaving
  Java 21 LTS. Branch protection must not be used to force such updates
  through; a Java major is a deliberate, separate decision.

## Consequences and recovery

- **Day to day:** no more direct pushes to `main`; every change is a
  branch + PR + green CI + merge. Slightly slower, and the PR/CI record
  is the audit trail.
- **CI broken by a merged change:** because administrators are not
  included in the rule, the maintainer can still push a fix directly or
  merge a red PR in an emergency. Use sparingly and note it in the
  commit/PR; if this starts happening routinely, the checks — not the
  bypass — need fixing.
- **A required check renamed in `ci.yml`:** PRs block on a check that
  never reports. Fix by updating the required-check names in settings
  to the new job names (admin access is preserved, so this is always
  possible).
- **Maintainer locked out:** not possible with this configuration —
  admin bypass is retained and no rule requires another person's
  approval. Force push and branch deletion are blocked through the
  UI/API, but the admin can temporarily disable the rule in settings if
  history ever truly must be rewritten (e.g. a leaked secret in a
  commit — rotate the secret first; rewriting history is not a
  substitute).
- **What this does not do:** it does not review code quality, does not
  stop the maintainer merging a bad-but-green PR, and does not protect
  other branches or tags. Tag protection for release tags (e.g. `v*`)
  can be added separately when releases start being tagged.

## Applying it (maintainer, ~2 minutes)

Settings → Branches → Add branch protection rule → branch name pattern
`main` → set the table above → Create. Then open a trivial PR and
confirm: direct push to `main` is refused, the 4 checks are required
and report, and "Update branch" appears on a stale Dependabot PR.
