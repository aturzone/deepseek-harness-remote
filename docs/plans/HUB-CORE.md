# Hub core: the machine owns harnesses, agents and sessions

Status: **owner direction D-150, 2027-01-01. G00 passed independent review and G01 is authorized under D-154/D-157; implementation in progress on the G01 review branch; #189–#193 stay open under `status/deep-review`.**
Epic [#189](https://github.com/aturzone/openhub/issues/189). Child issues:
[#190 HUB-MODEL](https://github.com/aturzone/openhub/issues/190) ·
[#191 HUB-UI](https://github.com/aturzone/openhub/issues/191) ·
[#192 HUB-MULTI](https://github.com/aturzone/openhub/issues/192) ·
[#193 HUB-REMOTE](https://github.com/aturzone/openhub/issues/193).
G01 child issues: #194 DSH execution settings, #195 session readiness, #196 selection/readback/default
side effect, #197 remote stop/local forget, #198 verified gateway lifecycle, #199 creation correlation.
G01 is limited to these six issues; G02+ remain separate review stops.

**Deep-review hold (2027-01-01):** issues #189-#193 carry the `status/deep-review` label and must not be
deleted or closed when any slice or phase lands. They stay open for a later complete, point-by-point review
by a stronger AI model against the owner's prompt, this plan, D-150 and the invariants. Each issue has the
hold note and its review focus in the latest comment.

This document corrects the source-centric reading of the current model. It does not lower any gate, change
the monochrome design, or relax I-6/I-7/I-9/I-10/I-11/I-16. Every screen change still needs a recorded
decision and a phone check. The existing direct adapters (DSH, OpenCode, Pi through pi-web) stay as
single-harness connections until #190–#193 replace their model underneath.

## 1. Owner direction: what a hub is

A **hub is the hardware/server**: the computer the user owns that can run agents and harnesses. When the
user connects a harness to OpenHub (for example by scanning a barcode), that connection creates a **hub**
with at least that harness/agent available. The agents that already exist on that computer run and are set
up through it. **On the same hub the user must be able to create/use other agents and, when other harnesses
are there, add those harnesses too.** Hubs are the servers/hardware; harnesses, agents, sessions and the
relationships with the hub are what OpenHub manages. The hub must make it easy to see and manage **which
harness an agent or session belongs to, even inside one hub**.

The remote setup part is equally explicit: when a computer is connected through one agent/harness,
**OpenHub is set up on that system through that harness** and gives the user management of the hub. Through
that same remote connection the user must be able to **add other kinds of harnesses** for other agents.
OpenHub, with its Blood core, is the integration layer that manages them. This is the professional
engineering and UX standard for the hub model.

Terms used below:

| Term | Meaning | Not to confuse with |
| --- | --- | --- |
| **Hub** | One user-owned computer/server, with identity, addresses, connection state, permissions and a set of harness bindings and agents | A dashboard screen or a single adapter endpoint |
| **Harness** | A kind of coding-agent product that can run on a hub (OpenCode, DSH, Pi, …), described by a registry kind/descriptor and mark | One connection instance; one harness kind can have several instances/bindings on a hub |
| **Harness binding** | One installed/reachable instance of a harness kind on a hub, with its own connection, sealed credential, capabilities, version, health and agents | The harness kind; a session |
| **Agent** | An agent offered by a harness binding, qualified by hub+binding+agent id, with display name, role/defaults/availability and optional user alias | A session; a harness kind |
| **Session** | One conversation/run under one hub, harness binding and (where known) agent, with transcript, queue, approvals, files and workspace | An agent; a hub |
| **Hub gateway** | `openhubd` on a hub, paired with the phone, that manages harnesses/agents and carries neutral events/commands | A direct harness HTTP server |

## 2. Current implementation audit

The review below was done in the tree at `main` after D-147/D-149 (Pi through pi-web) and wave 11
(`D-145`, `D-146`); file paths are the evidence for each gap.

### 2.1 Model and identity

| Where | Today | Gap for the hub model |
| --- | --- | --- |
| `core/model/source.blood` | `Source { id, name, adapter, sample }`, `State` idle/connecting/live/stale/needs-sign-in/refused | A `Source` is both the machine connection and the single harness. No hub id/name/identity, no harness kind separate from adapter, no multiple bindings, no hub-level state/capabilities |
| `core/model/session.blood` | `Session { id, project, title, state, unread, last_activity, folder, parent, copy_of, pinned }` | No hub, harness binding, agent or model. Identity is only `(source, id)`; a session cannot say which harness/agent it runs on once several share a hub |
| `core/model/project.blood` | `Project` id/title/last_activity, unique within a source | Projects are per binding; same folder on one hub under two harnesses appears twice without a hub/project layer |
| `core/adapter/contract.blood` | `Descriptor` is the adapter (id, name, mark, hints, default capabilities); `Setup` is one endpoint credential; commands include `Create{model,agent,allowed}`, `SetAgent`, `ReadChoices`, `SetModel` | No harness-kind metadata separate from transport; no hub descriptor, no harness install/management commands, no agent catalog across bindings, no hub identity/key |
| `core/model/scan.blood` + `registry.read_code` | `Reading { name, addresses, secret }`; codes recognize DSH, OpenCode and Pi-web links | A scan can only identify one adapter/endpoint; no hub vs add-harness result, no hub identity, no bootstrap/setup payload, no harness kind for a management QR |
| `core/adapter/pi/*` + `registry.blood` | Pi through pi-web is a direct adapter: one `pi-web` endpoint = one source = one harness binding; DSH/OpenCode likewise | Interim single-harness connection; must become bindings under a hub without breaking its working paths (D-147..D-149). Pi cannot manage/add other harnesses on its computer |

### 2.2 State, runner and storage

| Where | Today | Gap |
| --- | --- | --- |
| `core/state/source.blood` | `State.entries: Vec<Entry>` keyed by source id; one adapter/capabilities/state per entry | No hubs collection, no bindings under a hub, no hub-scoped capabilities/health, no add-harness operation; credentials and settings are per source |
| `core/state/session.blood` | Sessions/projects/transcripts/outputs keyed by `source` (+ session id); ordering/tally over all sessions | No hub/harness/agent grouping or filtering; global counts cannot answer "how many agents/sessions on this hub/harness"; links/personas/drafts keyed by source/session |
| `core/state/hub.blood` | Central state has `sources`, `sessions`, `catalog`, `tally`, `connect`, `scan`, `settings`; commands take `source` | A screen/model cannot name a hub or a binding inside a hub; `allow_access` and per-source permissions have no hub level |
| `core/state/connect.blood` | One probe/sign-in flow with one `source`, `adapter`, `address`, `step`, `fields` | Cannot connect "to this hub" (add harness) vs create a new hub; no hub identity proof or duplicate/binding choice; no remote bootstrap/setup step |
| `core/app/runner.blood` | `same_source` dedupes by `adapter` + address; new id `s${now.wall}`; one runtime per source; `keep` stores `Setup` per source; starts each source independently | No hub runtime/grouping; adding a second harness to one machine creates a second independent source/hub and cannot share hub identity; no hub-level credential/gateway; no migration path from source ids |
| `core/store/schema.blood` | `sources` (id/name/adapter/capabilities/alert_mode/last_contact/credential), `projects(source,id)`, `sessions(source,id,...)`, `addresses(source,pos)`, `transcripts/drafts/requests/looks/links` keyed by source | No `hubs`, no binding/harness-kind/agent tables, no `hub_id`/`agent` columns; migration must preserve existing data and stable ids; `sessions` has no harness/agent index for filtering/sorting |
| `core/state/catalog.blood` | Choices/items stored per source (`source`, models/agents/commands) | No qualified agent catalog `(hub,binding,agent)`; same-named agents on one hub under two harnesses would collide in any global list |
| `core/state/persona.blood`, `handoff.blood` | Persona keyed by `(source, session)`; handoff links `from_source/from_session` to `to_source/to_session` | Keys and display names need hub/harness/agent context; cross-harness handoff must stay explicit and migrate cleanly |

### 2.3 Hub UI, flows and information architecture

| Where | Today | Gap |
| --- | --- | --- |
| `core/screen/hub.blood` | Hub screen shows global Needs-you cards, a global tally donut, all sessions mixed, and a flat `Sources` island (`sources()`); header shows app mark/name; `reader` picks first working session across all sources | There is no **Hub** object on the screen: no hub list/selector, no hub identity, no harness list inside a hub, no per-hub counts or "add harness" action. A user with OpenCode + DSH + Pi on one computer sees three unrelated "sources" titled by address/host |
| Session rows (`hub.blood`) | Title, note = source name (often `127.0.0.1`), state word, mark from source state, persona figure | Harness mark/name and agent attribution are missing; same host under multiple harnesses is indistinguishable except by icon; no grouping/filtering by hub/harness/agent; source label is often an address rather than a meaningful machine/harness |
| Session header (`core/screen/session.blood`) | Source emblem/name, session title/state, persona, `source line`, details action; `has_details` gated by capabilities | Shows connection source, not "Hub · Harness · Agent"; no way to see/change agent (only details form where adapter supports); no hub context; `source_line` wording uses source name (address) |
| Hub detail / source page (`core/screen/source.blood`) | One page per source: state/version, search/tools/items, phone permissions, persona, source settings/forms, remove source | There is no **hub page**. Per-source pages cannot show a hub's several harnesses, add a harness, show hub-level agents/settings, or manage a gateway. Removing a source is not framed as removing one harness from a hub |
| New session (`core/screen/start.blood`) | If >1 source with `create`, pick source (name+mark); then known folders, model/agent choices (per source), allowed, name, Start | Order is Source → Folder → Model/Agent, not **Hub → Harness → Agent → Folder/Model/Allowed → Name**. "Source" is a connection, so the user must know which endpoint is which harness; there is no hub choice; `able()` mixes all connections |
| Connect (`core/screen/connect.blood`, `core/state/connect.blood`) | One address field → probe → adapter recognition → sign-in/form → Done; scan is a separate way to fill the address | Single outcome: one new/reused source. No "which hub is this / add to which hub", no destination preview ("Add Pi harness to Hub ‘Studio’"), no hub creation vs harness addition distinction, no setup/bootstrap of OpenHub on the computer |
| Scan (`core/screen/scan.blood`, `core/state/scan.blood`) | Reads a code into `Reading{name, addresses, secret}`, shows user decision, then goes to Connect address flow | Cannot represent a hub identity/management invitation or an add-harness invitation; no `openhubd` pairing QR path yet (OGP §8.1 is draft) |
| Settings (`core/screen/settings.blood`) | `Sources` section lists flat sources with marks, Add source; Look/Language/Colour/About | Needs "Hubs & harnesses" grouped by hub or a hub list with harnesses and add/manage entry; current mental model is connections, not hardware |
| Widget/surface (`core/surface/attention.blood`) | Attention summary aggregates sources/sessions; shows source names | Must stay honest about hub/harness attribution if shown; widget wording/limits must not name harnesses in shared layers (I-6) and must survive migration; check after model change |
| Design docs (`docs/ARCHITECTURE.md §1`, `ADAPTERS.md`, `ECOSYSTEM.md §6/§7`) | "A source is one connected server: DSH, OpenCode or a gateway; one gateway source can carry several harnesses"; ECOSYSTEM §7 has no row for managing harnesses on a hub | Source-centric wording conflicts with the owner model; D-150 supersedes it. A new surface row is needed for hub-level harness inventory/install/configure/remove (C-52, below); agent aggregation/multi-agent needs explicit rows/coverage |

### 2.4 Remote setup / gateway

- `gateway/` is empty. D-93 allows only the design text and throwaway spikes until the M5 gate.
- `docs/plans/OGP-V1.md` is a draft: it already says one gateway is one source and can carry several harnesses,
  and `welcome` has a `harnesses` list; but it has **no hub entity**, no harness add/install/configure/remove
  commands, no agent catalog/management, no defined session snapshot carrying hub/harness/agent, no install
  or bootstrap flow, and no code.
- No path lets a phone that connected through one harness install or start `openhubd` on that computer,
  discover installed harnesses, or add another harness kind through the hub. A user must manually install
  each harness server (DSH, OpenCode, pi-web) and connect each as a separate source.
- Consequently the owner's remote setup requirement is absent, not just hidden: nothing in the current app
  can set up OpenHub on the computer through the first harness or add a second harness from the phone.

### 2.5 Agents and multi-agent

- Agents exist only as `openhub.model.item.Choice` entries returned by a single source's `ReadChoices`
  (`agents` capability) or `Create.agent`/`SetAgent`; sessions do not store the agent or model.
- There is no hub-level agent registry, no aggregation of agents across harnesses, no user aliases/defaults
  per hub/project, no visibility of an agent's harness on session rows/headers, and no way to tell two
  same-named agents apart on one hub.
- Multi-agent support is limited to: multiple sessions anywhere in the flattened global list, per-session
  persona, text handoff between two `(source, session)` pairs, and per-source agent/model pickers where an
  adapter implements them. DSH/OpenCode/Pi capability coverage for agents differs and must be shown honestly.
- Creating/editing agent definitions is only a per-source `Item`/`Form` path where the harness supports it
  (C-25); there is no hub agent management or creation across harnesses.

### 2.6 Security, storage and trust

- Credentials are sealed per source; a hub grouping needs per-binding credential isolation preserved and
  hub-level identity keys/tokens stored sealed (I-9). Existing source permission switches (`AllowTerminal`,
  `AllowChanges`) are per source; hub-level adding/installing harnesses needs a **new explicit change/install
  permission**, exact previews where commands run, and clear consent. No silent install or default-on scope.
- Adding a harness to an existing hub must not let an unrelated server claim the same hub or receive another
  binding's credentials. Hub identity must be proven (gateway key/pinned identity or explicit verified attach),
  not guessed from hostname. Untrusted hub/harness payloads stay decoded at the adapter boundary (AGENTS §5.5).
- Removing a hub/binding must cascade deliberately: removing one harness binding must not delete other
  bindings/sessions on the hub; removing a hub removes its bindings/credentials/cache only after confirmation;
  links/handoffs/personas refer to stable hub/binding keys.

### 2.4 Foundation landed on `team/hub-model` (2027-01-01)

The first core/backend slice of #190 is implemented on `team/hub-model` (no UI change): schema version **9** and its
forward migration from a real v8 database, hub/binding/agent model, hub-aware state and runner compatibility, and
tests. Exact architecture decisions of this slice:

- **IDs and compatibility:** an existing source id stays the **binding id**. Its direct one-binding hub gets the stable
  id `h:<source-id>` (never rewritten). `sources` keeps its columns and gains `hub`, `kind`, `manage_mode`; old
  `put_source`/`list_sources` remain as compatibility queries while runner load/save uses new `list_bindings` /
  `put_binding`. A binding is attached to another hub only through explicit `set_binding_hub` (no merge by hostname).
- **Tables:** `hubs (id, name, sample)`, `hub_agents (hub, binding, agent, alias, is_default)` for hub-level aliases and
  defaults (the agent itself remains owned by its binding), and `sessions` gains `hub`, `binding`, `agent`, `model`.
  SQLite 3.22 rules respected (no ALTER of constraints, one ADD COLUMN per statement). Indexes `sources_by_hub` and
  `sessions_by_hub`.
- **Migration v8 → v9:** creates the tables/columns/indexes, inserts one hub per existing source (`h:` || id, name from
  source, sample when the source is the sample adapter), sets `sources.hub/kind`, and backfills `sessions.hub/binding`
  from their source. Links/looks/drafts/requests/access tables keep source ids unchanged because binding ids are
  preserved; no table is rebuilt and nothing is lost. `remove_hub` deletes bindings then hub; forgetting a binding
  deletes its hub only when no other binding remains (`remove_orphan_hub`). Saving a binding uses `insert_hub` and never
  renames an existing hub.
- **Model/state:** `core/model/hub.blood` (`Hub`, `Binding`, `AgentRef`, `Manage`, stable id helpers) and defaulted
  hub/kind/manage fields on `Source`, defaulted hub/binding/agent/model on `Session`. `state.source` holds `hubs` and
  entries with their hub/kind/manage, helper queries (`hub_of`, `bindings_of`, `hub`), and removes an empty hub with its
  last binding. `state.hub.apply_fact` stamps sessions that come from an adapter with their binding's hub and binding
  id while keeping every agent/model value the source reported (I-10).
- **Runner:** loads/stores hubs and bindings through the new queries, creates a missing direct hub with insert-only
  name, preserves hub/kind/manage on saved sources, carries session attribution to/from the store, and cleans orphan
  hubs on forget. All existing adapters and commands work unchanged through the binding id.
- **Tests:** `core/test/hub_model_tests.blood`, `core/test/store_tests.blood`, `core/test/runner_tests.blood`,
  `core/test/persona_tests.blood` and app frame boot fixtures updated. `tools/check fast` passes: guards, Java
  159/159, Blood 646/646, component frames 275/275, app frames 82/82, SQL 95 statements, debug build.
- **Still to do in #190 (next steps):** hub-level state/catalog aggregation and agent catalog per binding; connect/scan
  flows for new hub vs attach binding with identity confirmation; adding/removing hub/binding through runner messages;
  UI attribution/filters/new-session hierarchy (#191), multi-agent (#192), gateway (#193). No UI or gate changed by
  this slice.

### 2.5 Implementation landed (2027-01-02)

The first full core/UI/gateway slice is in `team/hub-model` (unreleased; issues stay open for deep review):

- **Model/store (#190):** schema v9 tables and migration; hub/source/binding/agent/session attribution; runner loads and
  saves hubs/bindings, sessions carry agent/model where reported (OpenCode and DSH agent/model, Pi model);
  `hub_name` never renamed by binding saves; orphan hubs cleaned on forget. Recorded OpenCode/DSH/Pi fixtures were
  updated for the new attributed session JSON and the extra `IndexDelta` when opening a session fills agent/model.
- **Gateway (#193):** `gateway/` Blood program `openhubd` (pairing, provider discovery/start via OpenCode password,
  pi-web bearer token, DSH token URL → cookie, stop/remove including pid-file fallback after a gateway restart,
  HTTP `/v1/*` with bearer auth and browser-header refusal); `core/adapter/gateway/` with pairing JSON parser,
  probe/sign-in/keep, `GatewayCatalog`, `GatewayAdd`, `GatewayRemove`, `Need.Attach`; `tools/build-gateway` builds
  `dist/openhubd` and joins provider descriptors from `core/adapter/*/host-provider.json`.
- **Remote through a user-run tunnel:** `--public-base` gives the onboarding URL and every harness address as
  `<base>/<port>`; the phone signs in at the gate (normal Connect form), seals the `ra_session` cookie and refreshes
  it, injects the cookie only for that host on the gateway and all bindings under the hub, and never shows the path
  secret in the address. Verified through a gated path proxy on the phone and through the real HTTPS edge for the
  gateway endpoint (D-152).
- **Remote through OpenTunnel:** `--opentunnel-profile` uses an external user-provisioned `opentunnel` CLI (never
  bundled/downloaded), prepares routes for the gateway and all configured provider ports at startup, and adds
  `pin` (leaf certificate SHA-256) and `pin_host` to pairing. The phone seals both in the gateway credential and
  enforces the pin on every request under the tunnel hostname (gateway and harness routes); TLS still verifies the
  hostname. Verified host-side on a real profile and through fake-CLI/Blood/Java tests; see D-153. Still **no
  relay and no OGP Noise sealing**.
- **Lifecycle:** `tools/install-gateway.sh` is published in `hub-gateway-0.1.0`; **Set up hub on this computer**
  starts a harness session that runs it and parses the pairing JSON between `<<<OPENHUB-PAIRING` markers, then
  attaches the gateway to the same hub. Hub detail has **Remove harness** (confirmed gateway stop + forget) and
  **Attach an existing harness** (confirmed move of a live direct binding; sessions follow; empty old hub removed).
  Attached credentials wait for their vault open before the adapter starts, and a re-paired gateway moves its
  binding and cached session hub.
- **UI (#191):** Hub screen shows Hubs (aggregate state, harness count) and hub-filtered session list with
  `Hub · Harness · Agent` attribution; Hub detail shows harnesses, agents and gateway management; Add harness has
  explicit consent and allow-changes gate; New session chooses Hub → Harness → Agent (hub collapsed when only one);
  Settings groups Hubs & harnesses; session header shows Hub · Harness · Agent; copy uses hub-first wording.
- **Phone QA:** release APK on Xiaomi 2209116AG; gateway pairing by pasted JSON and by code detected from a setup
  session; edge sign-in form; DSH and OpenCode under one hub through a gated path proxy (with cookie injection on
  both HTTP and WebSocket); remove harness stops the process; attach existing moves a direct OpenCode binding and
  its session; Hub detail, Settings and session screens checked upright and on their side, dark/light and
  English/Persian, large text; full tests/checks recorded in `docs/acceptance/2027-01-02-hub-qa.md`.
- **Open:** OGP sealed channel/relay (TLS certificate pinning covers the OpenTunnel operator-certificate gap but is
  not OGP); non-Linux prebuilt gateway (the bootstrap script is Linux x86_64); physical camera QR aim, full
  TalkBack speech pass and a dedicated performance measurement of the new screens; hub-level agent alias/default
  editing (table exists, no editing UI yet); deep review (#189–#193 stay open).

## 3. Target architecture

### 3.1 Core model (Blood, `core/model/`)

```text
Hub
  id, name, kind/identity, addresses, connection (state, gateway key/token sealed, capabilities)
  harnesses: Vec<HarnessBinding>   // one or more
  agents: aggregate view (qualified ids) + user aliases/defaults
  state: live / stale / offline / needs sign-in / refused; last contact
HarnessBinding
  id (stable; existing source ids migrate), hub_id, harness_kind (registry descriptor id), name
  adapter (transport implementation), addresses, credential (sealed), state, version
  capabilities, health, manage_mode (direct linked | gateway managed), items/tools/agents
AgentRef  (hub_id, binding_id, agent_id)
  name, role/description, source (harness), defaults/model, available, user alias
Session
  hub_id, binding_id, agent_id?, model?, id, project, title, state, unread, last_activity,
  folder, parent, copy_of, pinned
```

- `HarnessKind` (registry) is separate from adapter: kind id (`opencode`, `dsh`, `pi`, …), proper name, mark,
  hints, default capabilities, available adapters/connectors, host operations (detect/install/...) where
  provided. Existing `Descriptor` fields move to `HarnessKind` + adapter metadata; screens read only
  capability flags, marks and neutral names (I-6/I-7).
- Stable keys: a hub id; a binding id; `AgentRef`; session identity `(hub_id, binding_id, session_id)`.
  Where external systems already use a source/session key, the migration maps old `source` to one binding
  under a new hub and preserves old ids in references (links, looks, drafts, cache) so nothing is lost.
- An existing `Source` becomes a **binding** (and its adapter/connection internals stay close to today's
  runtime, reducing risk). A hub may have one or many bindings. A direct harness connection creates a hub
  with one binding; adding another direct endpoint to that hub requires explicit attachment to the hub
  (with identity confirmation), otherwise it creates a separate hub. No silent merge by hostname.
- Agents are owned by a binding/harness; a hub aggregates them under qualified ids and stores only user
  aliases/defaults as hub-level data. A session always records its binding and agent when known; switching
  agent/model is only offered when the harness allows it; changing harness is not silent (new session or
  explicit handoff).

### 3.2 State and storage

- New Blood domains: `state/hub` owns hubs/bindings/agents/selection and hub-scoped capabilities; session
  state keys become `(hub, binding, session)` internally; keep thin helpers so existing adapters/screens
  migrate without harness name leaks.
- Selectors: sessions by hub, binding, agent/state; counts/tally global and per hub/harness/agent; search
  across hub/harness/agent; hub-level health/problem summaries.
- SQLite migration (new schema version): add `hubs`, `hub_bindings` (or extend sources with hub_id/kind/
  manage_mode), `hub_agents`/aliases, and session `hub_id`/`binding_id`/`agent`/`model` columns; keep
  source ids as binding ids; create one hub per existing source during migration; backfill session
  hub/binding; migrate links/looks/drafts/caches/requests/terminal/change access/tables; add indexes for
  hub/binding/agent. Migration is tested from a real v8 database with sources and sessions, idempotent, and
  reversible in the migration framework. SQL guard updates and query tests required.
- Runner: runtime table keyed by binding id; `Hub` groups bindings; connect/keep creates or attaches to hub;
  hub-level operations (gateway) and per-binding adapter ops; dedupe/identity rules; offline stale data per
  binding/hub; remove binding/hub semantics; all existing adapter contract commands keep working through a
  binding wrapper until extended.
- `state/catalog` items/agents become keyed by `(hub, binding)`, with hub aggregate helpers; `handoff` and
  `persona` keys carry hub/binding/session; widget/summary reads neutral hub/binding/agent data.

### 3.3 UX and UI design (Blood, monochrome)

All dimensions/colours from tokens; states by shape/weight/pose/words; no new raw values; English and
Persian strings in `core/text/{en,fa}.blood`; harness marks only via registry; no harness names in shared
screens (I-6). Decisions and phone QA for visual changes.

**Information architecture (phone first)**

1. **Hub screen** — keeps requests/needs-you first. Below/around it: **Hubs** as first-class objects (each
   hub row/card: name, state, harness marks inside, session/attention summary; tap opens hub detail), and
   sessions grouped/filterable by hub, harness and agent. A flat "Sources" list is replaced by Hubs and
   their harnesses; Settings shows the same grouping. Global tally remains useful but can be filtered by
   hub/harness/agent; no hidden/invented grouping.
2. **Hub detail** — title/name (editable where supported), connection/identity/state, **Harnesses** list
   (mark, harness name, version/state/health, manage, add harness) and **Agents** (aggregated; harness
   attribution, defaults/aliases, create where supported), hub settings/permissions, remove harness/hub
   with confirmation. Offline/refused/sign-in states per binding and hub are explicit.
3. **Session row** — title, hub name, harness mark + neutral harness descriptor name, agent name when
   known, state word/signal, time/persona. On narrow/200% the row stacks or keeps the harness mark + agent
   with accessible label rather than dropping identity. No address as the primary "whose" label.
4. **Session header/details** — `Hub · Harness · Agent` in header or details, harness mark, model/agent
   pickers only when capabilities allow; details link to hub/binding; existing actions remain capability-
   gated; no harness-specific UI in shared screens.
5. **New session** — ordered and collapsed where possible:
   `Hub → Harness (binding) → Agent (where known/available) → Folder → Model/Allowed → Name → Start`.
   Only capable options shown; last-used/default per hub/binding/agent; if one option it is preselected
   with context visible; no flat source picker.
6. **Add hub / Add harness** — from first-run/Hub: "Add hub" enters address/scan; from Hub detail: "Add
   harness" offers (a) link an existing endpoint (address/scan, then adds a binding to this hub with
   identity confirmation), (b) set up/manage on this hub through the gateway (`openhubd`) where supported.
   Connect/scan result screens name the destination ("Add Pi harness to hub ‘Studio’") and never silently
   create a second hub or reuse a credential across hubs.
7. **Agents across a hub** — hub detail lists aggregated agents with harness attribution; choose/default
   per project/session; create/configure where harness supports; same name across harnesses stays separate
   and clearly attributed; multi-agent filters in session lists; handoff targets show hub/harness/agent.
8. **Settings** — "Hubs & harnesses" grouped by hub; connection states, add/remove/manage; existing look,
   language, colour, about unchanged. Source-level phone permissions become binding-level and hub install/
   manage permission is separate and explicit.

**Design requirements for #191**

- Strict monochrome r4-refined; marks from registry; hub mark/neutral geometry; reuse existing islands,
  rows, chips, sheets, item rows, notices, donut/tally, action pairs; new components only with design cases
  (tokens, RTL, 200%, TalkBack, reduced motion, light/dark, phone/tablet) and no WebView/JS.
- All labels through `en.blood`/`fa.blood` (Persian natural, digits/plural via format helpers); hub/harness/
  agent names are data, not hard-coded user-facing strings.
- RTL/Persian, 200% text, narrow 360dp, landscape/tablet, TalkBack labels/order, focus, reduced motion,
  color contrast; no visual change without a decision record and phone screenshots; verify with
  `/home/atur/Workspace/openhub-teams/reports/...` evidence.
- Idle P-7 remains 0 frames; scrolling performance budgets unchanged; hub screen must not regress P-5
  (avoid unbounded lists — lists stay virtual/windowed per AGENTS; hub/harness lists are small).

### 3.4 Remote setup and harness management (#193)

**Bootstrap.** When the first harness connection succeeds (direct or via scan), offer an explicit,
consented setup of OpenHub on that computer: install/start/attach `openhubd` through an operation the
harness actually offers (shell/command/file write after exact preview and confirmation, or a user-run
command/QR shown on the phone/computer), or link it if already there. No automatic install, no hidden
command, no credentials in URLs/logs. If the harness offers no way to run/setup, show what must be done on
the computer (I-10) and still let the direct hub work as a linked, unmanaged hub.

**Gateway protocol extension (OGP v2/extension, design gate needed).** Hub identity (key/device pairing),
capability-scoped management:
- `hub.describe`/welcome: hub id/name, harness catalog with installed/detected/available/installable,
  versions, health, agents, permissions.
- `harness.add`/`install`/`configure`/`sign_in`/`start`/`stop`/`update`/`remove` (explicit previews,
  scoped, audited, exact commands/operations, confirmation where state changes a computer).
- `agent.list` (qualified), `agent.create/configure` where supported; session index includes hub/binding/
  agent/model; all neutral events carry qualified ids.
- Security: `change`/install scope off by default, per-operation confirmation on phone, no secrets outside
  sealed channel, gateway only on computer, local/tunnel separation, pairing per OGP §8, audit, no arbitrary
  PTY hidden as install; failure classes honest; offline/retry idempotency; untrusted data bounded.
- `openhubd` on Linux first (GW-01 proves Blood can run subprocess/socket/ws); harness connectors detect/
  configure/run each harness (OpenCode, DSH, Pi/pi-web, then others). Keep `gateway/` Blood-only; no JS in
  repo (I-2), no third-party runtime in Java.

**Flow:** Hub detail → Add harness → choose kind → if managed: gateway detects installed/config or offers
install/configure/sign-in with preview/consent → probe → binding appears under the hub with its agents and
sessions; if direct: enter/copy endpoint address and token/link → verify → add binding to this hub (identity
confirmation) → source existing endpoint or create hub if none. Remove/update/sign out per binding; hub
removal with confirmation; direct vs managed clearly labelled; no fake "installed" state.

**Security/UX review:** explicit consent for remote install/change (no default allow), exact action text
before Allow, readable progress, cancel/timeout, offline state, no secrets in UI/logs/QR, rate limits,
per-hub/file/folder scopes, signed/scoped gateway pairing, revocation, audit; no ability for one hub or
harness to read another hub's credentials.

### 3.5 Multi-agent behavior (#192)

- Qualified agent identity and catalog; agents from different harnesses never merge by name; user aliases
  and defaults are hub-level data with clear target.
- Session creation/selection records harness binding + agent + model; row/header/details show attribution;
  filter/search/order by hub/harness/agent; tally counts.
- Agent switching within a session only where the harness exposes it; harness switching never implicit;
  handoff to another harness/agent explicit (text/files/choice), preserving source attribution and keys.
- Create/configure agents where harness offers `items`/forms; otherwise show what is not available and why;
  no fake agent controls.
- Concurrent agents/harnesses: approvals show hub/harness/agent/path; queue/stop/scoped per session; counts
  and notifications remain truthful; offline cached sessions retain their hub/harness/agent labels.
- Tests: multi-binding fixtures, same-named agents, agent defaults/aliases, switching, handoff, migration,
  capability refusal, UI filters and TalkBack labels, phone QA with ≥2 harnesses/agents on one hub.

## 4. Engineering rules and invariants for implementation

- **Blood owns model/state/adapters/screens.** Java stays transport/platform shim; C only JNI. No new
  top-level directory without a decision. New files under `core/model/`, `core/state/`, `core/store/`,
  `core/adapter/`, `core/screen/`, `docs/`.
- **I-6/I-7:** no harness ids/names in `core/ui`, `core/screen`, `core/state`, `core/surface`; use
  descriptors, marks and neutral text keys. Harness/agent vocabulary is data. `registry` and
  `core/adapter/<id>/` are the only places naming harness implementations.
- **I-10:** no fake hubs/harnesses/agents or invented state; linked vs managed, installed vs detected,
  online/stale/offline must reflect real adapters/gateway; unsupported controls absent with reason.
- **I-11/I-16:** tokens only, strict monochrome default, user accent rules unchanged; no vendor colour/logo.
- **I-12/PERFORMANCE:** hub lists virtualized; no extra timers/frames; model selectors cached; widget and
  Summary performance safe; P-5/P-7/P-9 gates unchanged.
- **I-9/SECURITY:** sealed credentials per binding/hub; no secrets in QR text shown to others/logs/widgets;
  installation/change confirmation; untrusted input decoded at boundary; no arbitrary command without scope.
- **I-14/I-2:** no JS/TS in repo; vendored Blood untouched (staged patches only per D-136/D-139); gateway in
  Blood; no third-party runtime in Java.
- **Migrations:** schema version bump, forward-only migration tested from real v8 DB; existing source ids
  become binding ids; old session keys map to one hub+one binding; links/personas/drafts/cache/requests/
  access tables migrate; all old tests updated/preserved; rollback/backup documented.
- **Contract/adapters:** add hub/binding/agent types and operations in Blood with contract tests; existing
  DSH/OpenCode/Pi adapters wrapped as bindings; capability flags added only with implementing adapter;
  registry harness descriptors; fixtures/recordings updated; no screen naming harnesses.
- **Issue/decision discipline:** each phase updates issue #189/child issues, DECISIONS, ADAPTERS, ECOSYSTEM
  coverage, docs and evidence; no gate lowered; phone QA recorded with device/build/date and untested list.

## 5. Delivery plan and checklists

| Phase | Issue | Scope | Exit check |
| --- | --- | --- | --- |
| 0 | #189 | Owner model recorded, audit, this plan, child issues; no behaviour change | Decisions/docs committed; issue list updated |
| 1 | #190 | Blood model/state/store migration; hub+bindings+agents+session keys; runner wrapper; old data migrates; tests | Full checks + migration tests; old apps/adapters still work through compatibility layer; no UI change yet |
| 2 | #191 | Hub-first UI: Hub screen, hub detail, harness list/add entry, session attribution, new-session hierarchy, settings grouping, connect/scan destination; en/fa/light/dark/200%/TalkBack | Design decisions + phone QA screenshots and flows; P-5/P-7 unchanged |
| 3 | #192 | Multi-harness per hub and agent catalog/attribution/multi-agent flows; DSH/OpenCode/Pi under hubs; filters/handoff | Full checks, fixtures/replays, phone QA with ≥2 harnesses/agents |
| 4 | #193 | Hub gateway bootstrap and OGP extension: remote setup, add/install/configure/remove harness, agents, security, phone/computer flows | Security review, fixtures, gateway tests, phone QA; direct fallback documented |

**Acceptance matrix (minimum for epic close):**

| Scenario | Expected |
| --- | --- |
| Fresh release, connect one harness via barcode/address | One Hub created with one binding; existing agents/sessions appear; hub visible with name/state |
| Add a second harness of another kind to same hub | Binding added to same hub after identity confirmation/gateway; agents/sessions show under same hub; no duplicate hub |
| Add same harness kind twice/profiles | Distinct bindings/names; sessions attributed correctly; remove one keeps other |
| Hub detail | Harnesses, agents, states/health, add/manage/remove; offline/refusal/sign-in honest; no invented menu |
| Create session | Hub → Harness → Agent → folder/model/allowed → name; defaults collapse correctly; only capable options |
| Session attribution | Row/header/details show Hub, Harness mark+name, Agent (where known), state; filter/search works; 200%/RTL/TalkBack |
| Agent same name in two harnesses | Two qualified agents, no merge; choose/default target clear; create/config only where supported |
| Multi-agent actions | Concurrent sessions on ≥2 harnesses/agents; approvals show hub/harness/agent; handoff explicit across harness/agent |
| Remove/manage | Remove harness keeps hub/others; remove hub confirms cascade; credentials sealed; migration preserves data |
| Remote setup | First connection offers consented `openhubd` setup; after pairing add/configure/remove another harness from phone; no silent install; secrets never shown; direct fallback works |
| Offline/reconnect/stale | Cached hub/bindings/sessions show stale age/source; no fake live; retry/backoff; no duplicate commands |
| Verification | Full checks/builds/guards; fixtures/replays; migration from real v8; light/dark/en/fa/200%/narrow/tablet/TalkBack/TalkBack order; phone QA recorded; docs/coverage updated |

## 6. Open owner decisions (defaults applied until changed)

1. **Hub identity for direct connections:** create a hub per verified direct endpoint; attaching another
   direct endpoint to the same hub needs explicit confirmation or gateway proof (no silent merge).
2. **Installation path:** `openhubd` gateway is required to install/add a harness that is not already
   running; direct links can attach an already-running harness endpoint to the hub. (Default: yes.)
3. **Session harness changes:** a session never changes harness implicitly; agent/model switching stays
   within the harness; cross-harness is an explicit handoff or a new session. (Default: yes.)
4. **Agent source of truth:** every agent belongs to a harness binding; hub view aggregates, stores user
   aliases/defaults only; same-named agents across harnesses remain distinct.
5. **Hub UI naming:** "Hub" means the machine/server; inside it "Harnesses" and "Agents"; direct endpoint
   addresses are details, not the primary label.
6. **Host platform first:** gateway/remote setup on Linux first; macOS/Windows follow as connectors are
   proven; no claim before tested.

## 7. Immediate follow-ups

- **Review hold:** #189-#193 (`status/deep-review`) are never closed merely because implementation lands.
  The remote-setup requirement in #193 — a harness connection sets up OpenHub on that computer and that
  connection can add other harness kinds for other agents on the same hub — is verified across Blood/core,
  UI/UX, multi-agent behavior and security in the final deep review.
- #190 can start first and is independent of UI refresh; #191 design review can proceed in parallel with
  #190, using the target model above and existing design system/components.
- #192 needs #190; #193 needs #190 and a gateway design gate (D-93/D-150) and should extend rather than
  duplicate GW-01..GW-12.
- Until #190–#193 land, keep Pi (D-147) as a documented interim single-harness connection and do not add
  more harness adapters in the old source-centric shape.

## 8. Evidence and related documents

- Issues: [#189](https://github.com/aturzone/openhub/issues/189) (epic),
  [#190](https://github.com/aturzone/openhub/issues/190), [#191](https://github.com/aturzone/openhub/issues/191),
  [#192](https://github.com/aturzone/openhub/issues/192), [#193](https://github.com/aturzone/openhub/issues/193).
- Current code references: `core/model/{source,session,project,scan}.blood`, `core/state/{hub,source,session,connect,scan,catalog,tally,persona,handoff}.blood`,
  `core/store/{schema,migrate,queries}.blood`, `core/app/runner.blood`, `core/adapter/{contract,registry}.blood`,
  `core/adapter/{dsh,opencode,pi}/`, `core/screen/{hub,source,session,start,connect,scan,settings}.blood`,
  `core/surface/attention.blood`.
- Protocol/design: `docs/plans/OGP-V1.md` (draft; superseded/extended), `docs/ARCHITECTURE.md`,
  `docs/ADAPTERS.md`, `docs/ECOSYSTEM.md`, `docs/DECISIONS.md` (D-150 and D-03 note).
- Related: D-03/D-04/D-24/D-25/D-93/D-139/D-147; existing gateway issues GW-01..GW-12; Pi phone QA
  `docs/acceptance/2027-01-01-pi-qa.md`.
