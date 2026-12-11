# GitHub Projects Setup

## Project name

`E-Commerce MA Backend — Delivery Roadmap`

## Recommended views

### Roadmap
Group by **Milestone** and sort by **Priority**.

### Current sprint
Filter to Status = Ready or In Progress and the active milestone. Group by Status.

### Agent work queue
Show Issue ID, Title, Area, Priority, Assignee, Status, Dependencies, and PR link.

### Blocked work
Filter Status = Blocked. Every blocked issue must include the reason and the dependency/person it is waiting on.

## Suggested labels

### Priority
- `priority:P0`
- `priority:P1`
- `priority:P2`
- `priority:P3`

### Type
- `type:feature`
- `type:bug`
- `type:security`
- `type:documentation`
- `type:technical-debt`
- `type:testing`

### Area
- `area:infrastructure`
- `area:identity`
- `area:database`
- `area:catalog`
- `area:cart`
- `area:inventory`
- `area:checkout`
- `area:orders`
- `area:payment`
- `area:delivery`
- `area:tracking`
- `area:admin`
- `area:integrations`
- `area:quality`

## Issue lifecycle

`Backlog → Ready → In Progress → In Review → Done`

Use `Blocked` when an external decision or dependency prevents progress.

Do not move an issue to Done until its PR is merged into `development` and acceptance criteria have evidence.
