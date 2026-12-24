# Worktrees: starting and merging a change

For the main session.

Separate worktrees let several changes run side by side without affecting each other until they merge. Only a one-line edit to docs or these rules may be made directly in the main checkout.

## Start
From the main checkout:
```bash
git worktree add .claude/worktrees/<slug> -b feature/<slug> main && cp local.properties .claude/worktrees/<slug>/
```
A worktree holds only committed work. If the change needs something still uncommitted in the main checkout, tell the user before starting.

The builder, reviewer and tester of one change all use that same worktree. Don't use `isolation: "worktree"`: it gives each agent a separate copy.

## Merge
You do this, not an agent, once review and tests have passed:
1. If `main` has moved, merge `main` into the branch in the worktree. Rerun the build and unit tests, and retest on the emulator whatever the two changes both touch. A conflict goes to that change's builder.
2. Check that the main checkout is on `main` and has no uncommitted changes to the same files. If it has, stop and ask; never stash or discard them.
3. `git merge --no-ff feature/<slug>`, then `git worktree remove .claude/worktrees/<slug>` and `git branch -d feature/<slug>`. If either refuses, find out why; don't force it.

Merge one change at a time. If a check failed or was not tested, ask the user before merging.
