# Manual acceptance test plan

A single-pass, click-through checklist that exercises every user-facing feature
of the tool. It is meant to be run by hand before a release or a deployment: work
top to bottom, tick each box, and note anything that looks wrong.

The automated checks (`scripts/smoke_test.py`, `scripts/uvl_check.py` and the
ground-truth regression) already prove the engine and the packaging. This plan
covers what they cannot: the interface, the graphs, and the paths a person
actually clicks.

## Where to run it

Run it in both places; they answer different questions.

1. **Local jar, the whole plan, before pushing.** This is where a failure is
   cheap to fix. Start the jar with Ganak (see below) so section K can be run.
2. **Deployed URL, the cases marked ★, after each deployment.** The deployed
   tool is a different build (the Docker image, with its own Ganak and UniGen)
   on a small machine, so the model counter, the UniGen sampler and the large
   models have to be seen working there too. Run the automated check first:
   `python3 scripts/smoke_test.py <url> --require-ganak`.

Fill in one run record per place.

## Test inputs

The files for the cases below are in the repository:

| Files | Used in |
|-------|---------|
| `docs/test-inputs/CoffeeMachine.uvl` + `CoffeeMachine_ESGFx.mxe` | J1–J4 |
| `docs/test-inputs/CoffeeMachine_groups.uvl` (same ESG-Fx) | J5 |
| `docs/test-inputs/CoffeeMachine_typed.uvl` (same ESG-Fx) | J6 |
| `docs/test-inputs/OrRoot.xml` + `OrRoot_ESGFx.mxe` | H4, I3, I4 |
| `docs/test-inputs/NotAModel.xml`, `NotAModel.uvl` | I3 |
| `docs/test-inputs/Doctype.xml` | I4 |
| `docs/test-inputs/OrRoot_ESGFx_unknownFeature.mxe` (one feature misspelt), `CoffeeMachine_ESGFx.mxe` | I6 |
| `lib/esg-core/files/Cases/StudentAttendanceSystem/configs/model.xml` + `SAS_ESGFx.mxe` | K2 |
| `lib/esg-core/files/Cases/Tesla/configs/model.xml` + `Te_ESGFx.mxe` | K3, K4 |
| `lib/esg-core/files/Cases/HockertyShirts/configs/model.xml` + `HS_ESGFx.mxe` | K5 |

## How to run the app for testing

Local (needs JDK 17 and Maven; the UniGen sampler is optional):

```
mvn -DskipTests package
java -jar target/esgfx-web-0.1.0-SNAPSHOT.jar
# then open http://localhost:8080/
```

With Ganak for exact product counts (optional; the README says where to get the
binary), start it as:

```
ESGFX_GANAK_COMMAND=/path/to/ganak java -jar target/esgfx-web-0.1.0-SNAPSHOT.jar
```

Container (needs Docker; this is the reviewer-facing path, UniGen included):

```
docker build -t esgfx-web .
docker run --rm -p 8080:8080 esgfx-web
# then open http://localhost:8080/
```

Test in a fresh browser tab (or a private window) so a stale cached script never
stands in for the current build.

## Run record

| Field | Value |
|-------|-------|
| Date tested | 07.12.2026 |
| Tested by | Dilek Öztürk |
| Build / commit | `e03fe81` with the changes listed under "Unreleased" in `CHANGELOG.md`, which were committed after the run as `10bd1a7` (engine submodule `c6f0d4e`); `esgfx-web-0.1.0-SNAPSHOT.jar` built on 7 December 2026 |
| Where | ☑ local jar ☐ Docker image ☐ deployed URL |
| Browser | Google Chrome 158.0.8127.108 (Official Build) (arm64), incognito window |
| UniGen available | ☑ yes ☐ no (enumeration only) |
| Ganak available | ☑ yes ☐ no (counts above 5,000 shown as 5,000+) |

## Progress

| Section | Cases | Passed |
|---------|:-----:|:------:|
| A. Case studies and rendering | 6 | 6 |
| B. Graph controls | 5 | 5 |
| C. Single-product generation | 4 | 4 |
| D. Coverage criteria | 5 | 5 |
| E. Multi-product, all-products, sampled | 6 | 6 |
| F. Results and export | 4 | 4 |
| G. Draw / model editor | 10 | 10 |
| H. Import (inside Draw) | 4 | 4 |
| I. Validation and safety | 6 | 6 |
| J. UVL feature models | 7 | 7 |
| K. Product counts and large models | 6 | 6 |
| **Total** | **63** | **63** |

Legend: tick the box when a case passes. If it fails, leave it unticked and write
what happened on the **Notes** line. A case marked ★ is also run on the deployed
URL.

Two counts appear on the page and both are right. The **ESG-Fx** panel counts
**vertices**, the pseudo start `[` and pseudo end `]` included. The line under
the **Model editor** counts **features** (abstract ones and the root included)
and **events**, and gives the vertex count in brackets: SVM is *13 events
(15 vertices with [ and ])*. The **Feature model** panel counts **concrete
features**, the root excluded.

---

## A. Case studies and rendering

- [x] **A1 — Tab order.** Above the model area the tabs read, left to right:
  **Draw**, **Built-in Models**. The active tab is underlined. There is no separate
  Upload tab — importing a model happens inside **Draw**.
  <br>Notes:

- [x] **A2 ★ — SVM loads and renders.** Open **Built-in Models**; in the
  **Software Product Line** list pick **Soda Vending Machine (SVM)**.
  The feature-model tree and the ESG-Fx graph both draw. The counts read
  **15 vertices, 21 edges, 12 valid configurations, 4 concrete features**. SVM
  has no cross-tree constraints, so no constraint list shows under the tree.
  <br>Notes: Passed on the deployed tool. Yes.


- [x] **A3 ★ — eM loads and renders.** Pick **e-Mail (eM)**. Both graphs redraw.
  Counts read **19 vertices, 35 edges, 24 valid configurations** (24, not 23:
  the product with only the root feature is a valid product). Under the tree:
  **Cross-tree constraints (1)**, `encrypt ⇒ ¬forward`.
  <br>Notes: Passed on the deployed tool. Yes

- [x] **A4 ★ — El (Elevator) loads and renders.** Pick **Elevator (El)**. Both
  graphs redraw. Counts read **21 vertices, 80 edges, 42 valid configurations**.
  Under the tree: **Cross-tree constraints (2)**,
  `ExecutiveFloor ⇒ (CardReader ∨ MobileKey ∨ PinPad)` and
  `(CardReader ∨ MobileKey ∨ PinPad) ⇔ ¬FirefighterService`.
  <br>Notes: Passed on the deployed tool. Yes.
 
- [x] **A5 — First selection renders immediately.** Reload the page. It opens
  on **Built-in Models** with the first model in the list (SVM), whatever was
  loaded before the reload, and SVM draws on its own, without having to switch
  to another model and back.
  <br>Notes: 

- [x] **A6 — Counts sit with the graph.** The vertex / edge counts are visible in
  the graph panel itself, not only in a summary far above it.
  <br>Notes:

## B. Graph controls

- [x] **B1 — Fit to view.** With a model loaded, click the **fit** button (the
  corner-frame icon) on the feature-model panel. The whole tree is framed within
  the panel. Repeat on the ESG-Fx panel.
  <br>Notes: Passed on the deployed tool.

- [x] **B2 — Zoom in / out.** Click **+** a few times on a graph: it magnifies and
  what was in the middle stays roughly centred. Click **−**: it shrinks back.
  <br>Notes:

- [x] **B3 — Sequence highlight.** Generate a test (see C1), then click a row in
  the results table. The matching path lights up on the ESG-Fx graph and a
  highlight status appears (*7 events highlighted*). Each vertex reads as the
  event on one line and `/ feature expression` on the next (`soda` over
  `/ soda`, `pay` over `/ !free`), so an event and a feature with the same name
  are told apart.
  <br>Notes: Passed.

- [x] **B4 — Clear highlight.** With a path highlighted, click **Clear highlight**.
  The graph returns to normal and the button disables.
  <br>Notes:

- [x] **B5 — Model dialog.** Click the **Event Sequence Graphs with Feature
  Expressions** link (the **?** mark). A dialog opens explaining the model, with
  the labelled example and the citation footer. In the example each box has the
  event in white and, under it, a slash and the feature expression in amber
  (`soda` over `/ Soda`, `pay` over `/ !FreeDrinks`). **Close** dismisses it.
  <br>Notes: Passed.

## C. Single-product generation

- [x] **C1 ★ — Reference case (exact).** Load **SVM**. In **Product configuration**
  leave generation on the single-product setting, select **only** the feature
  **s** (Soda). Coverage = **Event coverage**. Click **Generate tests**. Expect
  one sequence, **100% event coverage**:
  <br>`pay → change → soda → serveSoda → open → take → close`
  <br>Notes: Passed but Event coverage
100%
Test sequences
1
Total events
7
Generation time
100 ms -> this is was <1 ms before O dont know is there is smthign wrong?

- [x] **C2 — Result summary.** After C1, the summary shows the product, its
  feature selection, the coverage percentage, the sequence count, the total event
  count, and a generation time. A product generated in under a millisecond
  reads **< 1 ms**, not 0 ms.
  <br>Notes: Passed.

- [x] **C3 — Different selection, different suite.** Load SVM, select **t** (Tea)
  instead of **s**. Generate. The suite differs from C1 (serveTea instead of
  serveSoda) and still reaches 100% event coverage.
  <br>Notes: Again the generation time is 0 ms.

- [x] **C4 — Order independence.** Generate C1, then C3, then C1 again. The third
  run reproduces the first run's suite exactly — a selection is not carried over
  from the previous run.
  <br>Notes: 

## D. Coverage criteria

Load **SVM**, feature **s**, single product. Run once per criterion. At every
criterion a test sequence is shown as the events a tester runs, separated by
arrows — never as pairs or triples joined by a colon — and **Total events**
counts those events. This product's ESG is a single path, so all four criteria
give the same one sequence of 7 events,
`pay → change → soda → serveSoda → open → take → close`; D5 is where the
criteria differ.

- [x] **D1 — Event coverage** (length 1) produces a suite at 100%.
  <br>Notes: Passed.

- [x] **D2 — Event-couple coverage** (length 2) produces a suite at 100%.
  <br>Notes: Passed.

- [x] **D3 — Event-triple coverage** (length 3) produces a suite at 100%.
  <br>Notes:

- [x] **D4 — Event-quadruple coverage** (length 4) produces a suite at 100%.
  <br>Notes: Passed.

- [x] **D5 — The criteria differ on a larger product.** Load **Elevator (El)**,
  specific product, tick **Alarm** and **FirefighterService** (ControlButtons is
  already ticked). Generate once per criterion; every run is at 100%:

  | Criterion | Test sequences | Total events |
  |-----------|:--------------:|:------------:|
  | Event | 4 | 13 |
  | Event-couple | 12 | 47 |
  | Event-triple | 40 | 146 |
  | Event-quadruple | 60 | 250 |

  Clicking a row at event-triple or event-quadruple highlights its path on the
  ESG-Fx.
  <br>Notes: Passed.

## E. Multi-product, all-products, sampled

- [x] **E1 — Add a product.** Load **El**. Click **+ Add product**. A second
  product configuration row appears with its own feature selection. With only
  **Intercom** ticked the row says *Configuration does not satisfy the feature
  model. Not satisfied: (CardReader ∨ MobileKey ∨ PinPad) ⇔ ¬FirefighterService.*
  `⇔` reads "if and only if": the two sides must have the same truth value, so
  the rule works in both directions (the line under the constraint list says
  so). Left to right: a product with CardReader, MobileKey or PinPad has no
  FirefighterService. Right to left: a product without FirefighterService has
  one of the three. Only Intercom has neither side, so it is refused. Adding
  **MobileKey** makes it valid; so does **FirefighterService** instead of
  MobileKey; both together are refused again.
  <br>Notes: Passed.

- [x] **E2 — Multi-product generation.** With two different product configurations
  set, generate. The results carry both products, each with its own coverage.
  <br>Notes: 

- [x] **E3 ★ — All products (exact).** Load **El**, switch to **All products**,
  coverage **Event-couple**. Generate. Expect **42 products**, every one at
  **100% coverage**.
  <br>Notes: Event-couple coverage
100%
Test sequences
14
Total events
43
Total time (42 products)
3.55 s
This product: 99 ms

- [x] **E4 — All-products guard.** The guard is on the number of features, not
  of products: a model with more than **25 features** cannot be run with **All
  products**. Covered with real models in K2 (allowed) and K3 (blocked); tick
  this when both pass.
  <br>Notes: 

- [x] **E5 ★ — Sampled, enumeration (exact).** Load **El**, choose **Sampled**,
  sampler **Enumeration**, sample size **4**, seed **42**, coverage
  **Event-couple**. Generate. Expect products **7, 9, 34, 39**.
  <br>Notes: Passed on the deployed tool. Yes.

- [x] **E6 ★ — Sampled, UniGen.** Same as E5 but sampler **UniGen** (only if UniGen
  is available — the option is disabled otherwise). It returns up to 4 valid
  products, each at 100% coverage. Selecting UniGen when it is unavailable is not
  possible.
  <br>Notes: Passed on the deployed tool. Yes.
  Event-couple coverage
100%
Test sequences
15
Total events
39
Total time (4 products)
600 ms
This product: 95 ms, other products were 1 ms

## F. Results and export

- [x] **F1 — Product navigation.** After a multi-product or all-products run, use
  the product picker to move between products; the table and highlight follow the
  selected product.
  <br>Notes:

- [x] **F2 — CSV download.** Click **Download CSV**. A file downloads and opens in
  a spreadsheet with one row per test sequence, carrying the product and the
  sequence. The file is named after the line, the scope and the criterion:
  after E5 `Elevator_Esample4_eventcouple.csv`, after E6
  `Elevator_Usample4_eventcouple.csv` (E for enumeration, U for UniGen), after
  E3 `Elevator_allProducts_eventcouple.csv`, after C1 `SodaVendingMachine_P1_event.csv`.
  <br>Notes: Passed.

- [x] **F3 — Empty state.** Before any generation, the results area shows an empty
  state rather than a broken table.
  <br>Notes:

- [x] **F4 — Feature list on the result.** The result names which features the
  product has, matching what was selected.
  <br>Notes:

## G. Draw / model editor

- [x] **G1 — Start from a preset.** Open **Draw**. In **Start from…** choose
  **Soda Vending Machine**. The editor fills with that model's features, events
  and edges. The line under the editor reads *6 features, 13 events (15 vertices
  with [ and ]), 21 edges, 0 constraints. Valid — …* and the product panel
  shows 12 valid configurations.
  <br>Notes:Passed.

- [x] **G2 — Minimal model.** Choose **Start from… → Minimal model**. A tiny valid
  model appears (a root and one child).
  <br>Notes:

- [x] **G3 — Add a feature.** Click **+ Feature**, give it a name, set its parent
  and group. The row is complete and does not wrap onto a confusing second line.
  <br>Notes:

- [x] **G4 — Renaming, and the group kind is set on the parent.** Start from the
  **Minimal model**. A feature is renamed by typing the new name and leaving the
  field (Tab or a click elsewhere).
  1. Clear the root's name and type **Example**; clear **A** and type **F1**.
     The tree shows Example with F1 under it and nothing else (no edge from the
     root to itself), the event `e1` now has the expression F1, and the product
     panel lists **F1 — required**.
  2. Clear F1's name and leave the field: the name comes back and the line under
     the editor says a feature needs a name. Type **Example** as F1's name: it
     comes back as F1, with a message that the name is taken.
  3. Add **F2** and **F3** under Example: F2 mandatory and abstract; F3 optional
     and abstract, with *children* set to **alternative-group**. Set F1's
     *children* to **or-group**. Add **F4, F5, F6** under F1 and **F7, F8** under
     F3. The rows of F4–F8 show *in or-group* / *in alternative-group* instead
     of a mandatory/optional choice: the group is the parent's, so two children
     of one parent cannot be in different kinds of group.
  4. Each feature row has a list, after the word *under*, that picks the
     feature's parent. Open that list in F1's row: it offers Example, F2, F3,
     F7 and F8, and does not offer F1 itself or F4, F5, F6, which are below F1.
     A feature therefore cannot be made a child of itself or of its own
     children.
  5. Add events `e2`…`e6` with the expressions F4…F8, each with an edge from `[`
     and an edge to `]`. An edge cannot be drawn twice: **+ Edge** adds an
     edge that is not there yet, and setting a row to an edge that already
     exists (a second `[ → e2`) puts the row back and says *There is already
     an edge from [ to e2; the edge was left as it was.* A vertex cannot be
     there twice either: renaming another event to `e2` while its expression
     is F4 is refused with *There is already a vertex e2 / F4; the event was
     left as …*, and so is choosing F4 for a second event named `e2`. The same
     event under another expression (`e2 / !F4`) is accepted; set it back
     before going on. The line under the editor reads *9 features, 6 events
     (8 vertices with [ and ]), 12 edges, 0 constraints. Valid*, the product
     panel lists F1 (required), F4, F5, F6, F7, F8 and shows **21 valid
     configurations**.
  <br>Notes: 1. Passed. 2. Passed. When F1 is cleared "A feature needs a name; it was left as F1.", when typed Example "There is already a feature named Example; the name was left as F1.". 3. Passed, but in my version F2 was F4, F5 and F6's or-grouping parent. 4. Passed. 5. Passed. Added 2 edges from [ to e2 "There is already an edge from [ to e2; the edge was left as it was.". Added e2/F4 "There is already a vertex e2 / F4; the feature expression was left as F8."

  
- [x] **G5 — Add an event and an edge.** Add an event with a feature expression,
  then an edge between two events. `[` is the start and `]` is the end.
  <br>Notes: 

- [x] **G6 — Add a constraint.** On the model of G4 click **+ Constraint** and
  set it to **F7 requires F8**. It is listed under the feature model as
  **Cross-tree constraints (1)**, `F7 ⇒ F8`, and the valid configurations drop
  from 21 to **14**. Change it to **excludes**: the list reads `F7 ⇒ ¬F8` and the
  count is back at **21** (F7 and F8 are alternatives, so they already exclude
  each other).
  <br>Notes: Passed.

- [x] **G7 — Apply the model.** A valid drawing is applied as it is edited, and
  **Apply model** applies it on demand: the product panel lists the drawing's
  concrete features and its number of valid configurations, and tests can be
  generated from it. On the model of G4: **All products**, **Event-couple**
  generates for every valid configuration, all at 100%.
  <br>Notes: Passed.

- [x] **G8 — Edit on the graph.** On the feature-model graph, double-click empty
  space to add a feature, and drag one feature onto another to reparent it.
  Click a feature and **Delete selected** removes it (the root cannot be
  removed). On the ESG-Fx graph, click a vertex: it gets an orange border and
  **Delete selected** becomes available and removes it with its edges; clicking
  an edge and **Delete selected** removes the edge. `[` and `]` cannot be
  removed.
  <br>Notes: Passed. It would be great if there were undo and redo in the model editor, the visual editor where ve select or double click on the feature model editor and the event-based graph editor. 

- [x] **G9 — Download the drawn model.** With a model in the editor, use the
  **Download…** menu. **FM.xml** and **ESG-Fx.xml** each download the drawn
  model as XML (**FM.uvl** is case J3); **PNG**, **JPG** and **PDF** each download an image of the
  chosen graph. The files are named after the root feature: on the model of G4
  `Example_FM.xml`, `Example_ESG-Fx.xml`, `Example_FeatureModel.png`,
  `Example_ESG-Fx.pdf`. Re-importing the downloaded FM.xml + ESG-Fx.xml
  reproduces the same model. Run it on the model of G4.
  <br>Notes: Passed.

- [x] **G10 — Undo and redo.** **Undo** and **Redo** are at the top of the model
  editor; both are greyed out until there is something to undo or redo. Reload
  the page, open **Draw** and choose **Start from… → Minimal model**: the
  editor already holds the minimal model, so nothing changed and **Undo** stays
  greyed out. Then: **+ Feature**, **+ Event**, double-click the
  empty ESG-Fx canvas (a second new event), drag from `[` to one of the new
  events (an edge). **Undo** four times takes these back one by one, last
  first, in the rows and on both graphs; **Redo** four times brings them back.
  Ctrl/Cmd+Z and Ctrl/Cmd+Shift+Z do the same when the cursor is not in a text
  field. A rename and a delete are undone the same way. So are **Start from…**
  and **Import into editor** when they replace the model with a different one:
  one Undo brings the earlier drawing back. After an undo, a new change
  empties Redo.
  <br>Notes: Passed.

## H. Import (inside Draw)

- [x] **H1 — Import a valid pair.** Open **Draw**. In the import row provide a
  feature-model XML and an ESG-Fx file, then click **Import into editor**. The
  model renders and its features, events, edges and constraints fill the editor
  rows. The ESG-Fx field is labelled **ESG-Fx (.mxe or .xml)** and takes both a
  Test Suite Designer `.mxe` and an **ESG-Fx.xml** downloaded from this tool: do
  the import once with each. For the `.mxe`, use `OrRoot.xml` +
  `OrRoot_ESGFx.mxe` from `docs/test-inputs/` (nothing has to be drawn in Test
  Suite Designer). For the `.xml`, draw a model and download its FM.xml +
  ESG-Fx.xml.
  <br>Notes: Passed for the Example_FM.xml and Example_ESG-Fx.xml. Passed for the `OrRoot.xml` + `OrRoot_ESGFx.mxe`

- [x] **H2 — Edit an imported model.** After H1, change something (rename a
  feature, add an event), click **Apply model**, and generate — the imported
  model was fully editable, not read-only.
  <br>Notes: Passed.

- [x] **H3 — Import button gating.** The import button stays disabled until both
  files are chosen.
  <br>Notes: Passed.

- [x] **H4 — Feature model whose root is a group.** Import `OrRoot.xml` +
  `OrRoot_ESGFx.mxe`. The root **Media** is an or-group itself. The model loads
  (it used to fail), the counts read **5 vertices, 9 edges, 7 configurations**,
  and **All products** with **Event-couple** gives **7 products**, all at 100%.
  The line under the editor reads *4 features, 3 events (5 vertices with [ and
  ]), 9 edges*; the feature model panel reads 3 concrete features.
  <br>Notes:

## I. Validation and safety

- [x] **I1 — Mandatory features are locked.** In a product configuration,
  mandatory features appear already ticked and cannot be unticked; hovering shows
  they are mandatory in the feature model.
  <br>Notes:

- [x] **I2 — Unused feature is refused.** Import or draw a model with a concrete
  feature that labels no event. Loading it returns a clear message naming that
  feature, not a server error.
  <br>Notes: I see this error "Could not import the model: These features label no event: A. Every concrete feature must appear in at least one event's feature expression, or be marked abstract."

- [x] **I3 — A file that is not a model.** "Not a model" is   about the content,
  not the file name. Three imports, each refused with a message that names the
  file at fault, after which importing `OrRoot.xml` + `OrRoot_ESGFx.mxe` still
  works:
  1. Feature model `NotAModel.xml` (well-formed XML, but not a feature model) +
     `OrRoot_ESGFx.mxe`: *Feature model file is not a FeatureIDE feature model:
     its outermost element is \<notes>, where \<featureModel> is expected.*
  2. Feature model `NotAModel.uvl` (plain text under a `.uvl` name; the file
     chooser offers only `.xml` and `.uvl`, and anything that is not XML is
     read as UVL) + `OrRoot_ESGFx.mxe`: *The UVL file could not be read:
     line 1: …*
  3. Feature model `OrRoot.xml` + ESG-Fx `NotAModel.xml`: *ESG-Fx file is not an
     ESG-Fx …: its outermost element is \<notes>, where \<mxGraphModel> is
     expected.*
  <br>Notes: 1. "Could not import the model: Feature model file is not a FeatureIDE feature model: its outermost element is <notes>, where <featureModel> is expected." 2. Passed "Could not import the model: The UVL file could not be read: line 1: failed to parse at line 1:0 due to mismatched input 'This' expecting {<EOF>, 'include', 'namespace', 'imports', 'features', 'constraints', NEWLINE}" 3. "Could not import the model: ESG-Fx file is not an ESG-Fx (a Test Suite Designer .mxe file, or an ESG-Fx.xml downloaded from this tool): its outermost element is <notes>, where <mxGraphModel> is expected."

- [x] **I4 — DOCTYPE is rejected (security).** Import `Doctype.xml` +
  `OrRoot_ESGFx.mxe`. The feature model declares a document type,
  <br>`<!DOCTYPE featureModel [ <!ENTITY x SYSTEM "file:///etc/hostname"> ]>`
  <br>before the `<featureModel>` element. Loading is refused with *Feature
  model must not declare a document type (\<!DOCTYPE ...>). …* — the file the
  declaration points at is never read.
  <br>Notes: "Could not import the model: Feature model must not declare a document type (<!DOCTYPE ...>). It is not needed for a feature model or an ESG-Fx, and it is a common vehicle for reading files off the server."

- [x] **I5 — Oversized import.** A file well over ~1 MB is refused with a size
  message rather than being processed.
  <br>Notes: "Could not import the model: Feature model file is larger than the 1024 KB limit." error is seen. 

- [x] **I6 — Feature model and ESG-Fx that do not agree.** Added on 9 December
  2026, after the run recorded above. In **Draw**, import each pair; neither is
  loaded, and the model that was shown before stays.
  1. `OrRoot.xml` + `OrRoot_ESGFx_unknownFeature.mxe`: *Could not import the
     model: The feature model and the ESG-Fx do not agree: the ESG-Fx names a
     feature that is not in the feature model: Vidoe (event play video). …*
  2. `OrRoot.xml` + `CoffeeMachine_ESGFx.mxe` (another product line): *… do not
     belong to the same product line: none of the features the events of the
     ESG-Fx name (…) is a feature of the feature model. …*
  3. `OrRoot.xml` + `OrRoot_ESGFx.mxe` still loads.
  <br>Notes: Passed. "Could not import the model: The feature model and the ESG-Fx do not agree: the ESG-Fx names a feature that is not in the feature model: Vidoe (event play video). The feature expression of every event must name a feature of the feature model; check the spelling, upper and lower case included."

## J. UVL feature models

The tool reads Boolean UVL. The ESG-Fx is `CoffeeMachine_ESGFx.mxe` throughout.

- [x] **J1 ★ — Import a UVL model.** In **Draw**, the feature model field is
  labelled **Feature model (.xml or .uvl)**. Choose `CoffeeMachine.uvl` and the
  ESG-Fx, click **Import into editor**. The tree draws with **CoffeeMachine** as
  root, an or-group under **Beverage**, alternative groups under **Payment** and
  **Display**. The ESG-Fx panel reads **14 vertices · 27 edges**, the feature
  model panel **9 concrete features**, the product panel **90 valid
  configurations**, and the line under the editor *13 features, 12 events
  (14 vertices with [ and ]), 27 edges, 2 constraints. Valid*. Under the tree:
  **Cross-tree constraints (2)**, `Latte ⇒ MilkFrother` and `Receipt ⇒ Card`.
  No notice appears.
  <br>Notes: Passed on the deployed tool. Yes.

- [x] **J2 ★ — Generate from a UVL model.** After J1: **All products**,
  **Event-couple**. Expect **90 products**, every one at 100% coverage. Then a
  single product with **Espresso** and **Coin** only, **Event coverage**: one
  sequence, `power_on → select_espresso → insert_coin → brew → take_cup`.
  <br>Notes: Passed on the deployed tool. Yes.

- [x] **J3 — Download as UVL.** After J1, **Download… → Feature model — FM.uvl**.
  The file is named `CoffeeMachine_FM.uvl`, opens as text and has the same tree and constraints as
  `CoffeeMachine.uvl`. Importing the downloaded file again gives 90
  configurations.
  <br>Notes: Passed.

- [x] **J4 — The UVL is valid elsewhere.** Open the file downloaded in J3 in
  another UVL tool (for example flamapy IDE). It is accepted without errors.
  Do the same for a bundled model: **Start from… → Elevator**, download FM.uvl.
  <br>Notes:

- [x] **J5 — Import notice.** Import `CoffeeMachine_groups.uvl` (an alternative
  group directly under the root next to other groups, and `price` attributes).
  The model loads with **90 configurations** and a notice lists what was
  changed: the groups under **CoffeeMachine** were read as optional features
  with constraints, and the `price` attributes were left out. The constraints
  under the tree are now four: `CoffeeMachine ⇒ (Coin ∨ Card)`, `Coin ⇒ ¬Card`,
  `Latte ⇒ MilkFrother`, `Receipt ⇒ Card`.
  All products at Event-couple still gives 90 products at 100%.
  <br>Notes: 90 configurations is shown. When I imported the models, this message appears "The model was imported. Note:

A feature here has one kind of group. The or and alternative groups under CoffeeMachine, which has several groups, were read as optional features with constraints. The products are the same.
Attributes other than abstract are not used and were left out: price of Espresso, price of Americano, price of Latte. They will not be in a model downloaded from here.
Comments and the namespace of the UVL file are not kept either; keep the original file..

- [x] **J6 — Unsupported UVL is refused.** Import `CoffeeMachine_typed.uvl`.
  It is refused with *The feature "CupSize" has the type INT. Only Boolean
  features are supported.* and the tool stays usable.
  <br>Notes: "Could not import the model: The feature "CupSize" has the type INT. Only Boolean features are supported." message is shown.

- [x] **J7 — Edit an imported UVL model.** After J1, add a feature and an event
  for it, **Apply model**, generate, then download FM.uvl: the new feature is in
  the file.
  <br>Notes:

## K. Product counts and large models

K1 and K3–K5 give different results with and without Ganak; the run record says
which applies. On the deployed URL Ganak must be available.

- [x] **K1 ★ — Counter in use.** Load **SVM**, **eM**, **El**: 12, 24, 42
  configurations, the same with and without Ganak.
  <br>Notes: Passed on the deployed tool. Yes.

- [x] **K2 — Student Attendance System.** Import its `model.xml` +
  `SAS_ESGFx.mxe`. **2,664 configurations**. **All products** is available
  (the model is under 25 features).
  <br>Notes:

- [x] **K3 ★ — Tesla.** Import its `model.xml` + `Te_ESGFx.mxe`. The model loads
  in a few seconds. With Ganak: **428,544 configurations**. Without Ganak:
  **5,000+**. **All products** is disabled and the hint says the model has 54
  features, above the 25 that all-products allows.
  <br>Notes: Passed on the deployed tool. Yes.

- [x] **K4 ★ — Tesla, sampled by enumeration (exact).** After K3: **Sampled**,
  **Enumeration**, sample size **10**, seed **42**, **Event-couple**. Expect
  products **12403, 61280, 98325, 179895, 202434, 273486, 305137, 359846,
  388251, 400252**, each at 100%. The first product (12403) shows **4 test
  sequences** and **104 total events**; over the ten products there are 71
  sequences. The CSV downloads as `T_Esample10_eventcouple.csv`. It takes
  about half a minute with Ganak and about a minute without; the page stays
  responsive and the run ends on its own.
  On a host with a fraction of a processor (the free hosted instance has 0.1
  CPU) this run passes the limit of 300 seconds and is answered with
  *Generation timed out after 300 seconds*; that is the expected outcome
  there. The same sample with **UniGen** took 4.7 s on the hosted instance
  (9 December 2026).
  <br>Notes: Could not generate tests: Generation timed out after 300 seconds. The enumeration-based sampler lists the valid products first, which is slow on a large model: choose UniGen as the sampler, or run the tool on a faster machine.
  Samplingle test ürettikten sonra sayfayı yenilemezsen generate test deaktif kalıyor. Sampler değiştirsem de deaktif, yenilersem ya da specific product'a geçer geri dönersem aktif. 

- [x] **K5 ★ — Hockerty Shirts.** Import its `model.xml` + `HS_ESGFx.mxe`. With
  Ganak: **124,201,479,600 valid configurations**, shown in full (no rounding).
  Without Ganak: **5,000+**. The **All products** choice cannot be selected,
  and the hint under the modes says the model has 236 features, above the 25
  that all-products allows.
  <br>Notes: Passed on the deployed tool. Yes, this time is was much more fast to deploy. 

- [x] **K6 — Sample size ceiling.** With Tesla loaded and **Sampled products**
  chosen, type **401** as the sample size and leave the field: it becomes
  **400** and *At most 400 here.* shows under it; no error banner appears. With
  SVM loaded, typing 13 gives **12**.
  <br>Notes: "At most 400 here." message has shown under the Sample size input box.

---

## Sign-off

- [x] All sections pass, or every failure has a note and a follow-up.

> Reference values (SVM/eM/El counts, the SVM reference sequence, the 42-product
> Elevator run, and the enumeration sample `7, 9, 34, 39`) are the same fixed
> values the automated `scripts/smoke_test.py` asserts, so a mismatch here is a
> real regression, not a matter of interpretation. The values in sections J and
> K were read from the tool's API on the build this plan was written for.

## Follow-up to the first run of this plan

What the first run found, and what was done. The ticks and notes above are as
the tester left them; the cases in the last column are to be run again.

| Found in | Finding | What was done | Run again |
|----------|---------|---------------|-----------|
| A1, A2, A5 | The plan said **Case studies**; the tab is **Built-in Models** and the list is **Software Product Line**. | Plan corrected. | — |
| B3, B5 | On the graph an event and a feature of the same name read as a repetition. | The expression is drawn on its own line after a slash (`/ soda`). | B3, B5 |
| C2, C3, E2–E6 | A generation time of 0 ms. | Times are whole milliseconds; under one now reads **< 1 ms**. | C2 |
| D3, D4 | Triple and quadruple sequences were shown as tuples (`pay:change → change:soda`) and counted as 6 and 5 events. | Every sequence is shown, counted and exported as the events it runs. Checked on all products of SVM, eM and El at all four criteria: all 8,206 sequences are paths on the ESG-Fx. | D3, D4, D5 |
| E1, G6 | Constraints were not shown, so a refused configuration could not be understood. | Constraints are listed under the feature model. The refusal in E1 was correct. | E1, G6 |
| F2 | CSV names did not tell UniGen from enumeration and used L1/L2. | Named after the line, the sampler and the criterion. | F2 |
| G1, H4, J1 | 13 events in the editor against 15 vertices on the graph. | The editor line gives both; the legend above explains the three counts. | G1 |
| G4, G7, G8, G9 | After renaming the minimal model's features: a loop on the root, only **A — required** in the product panel, and *Maximum call stack size exceeded* on download. One cause: the rename was applied letter by letter, and once the field was empty the next letter renamed everything with an empty name, the root's parent among them, so the root became its own parent. | A rename is applied when the field is left; an empty or taken name is refused; a feature cannot be put under itself or its own subtree; a tree with a loop is reported instead of written out. | G4, G7, G8, G9, H1–H3 |
| G8 | An ESG-Fx vertex could not be selected, so not deleted. | A click on a vertex selects it. | G8 |
| I3 | "Not a valid model" was not defined. A well-formed XML file of another kind gave an internal error, or blamed the other file. | Test inputs and expected messages added; the file at fault is named. | I3 |
| I4 | Refused, but with *Scanner State 24 not Recognized*. | A document type is refused with a message that says so. | I4 |
| K5 | Passed as observed; the plan did not say where to look for the disabled choice. | Plan corrected. | K5 |
| K6 | 401 was accepted in the field and refused by the server. | The field brings the number back to the limit and says so. | K6, E4 |

## Follow-up to the second run

| Found in | Note | What was done | Run again |
|----------|------|---------------|-----------|
| B5 | The example in the model dialog still had no slash between event and feature expression. | The dialog's example now writes `/ Soda`, `/ !FreeDrinks` under the events, and the text beside it says so. | B5 |
| C3, E2, E3, E5, E6 | 0 ms. | These notes are from the first run; the times now read **< 1 ms**. | — |
| E1 | The `⇔` constraint was read as working in one direction only. | The tool was right: `⇔` holds in both directions. A refused configuration now names the constraint it breaks, and a line under the constraint list says what each symbol means. Case reworded. | E1 |
| G4 (4) | The step could not be understood. | Reworded. | G4 |
| G4 (5) | The same edge could be added twice. | A repeated edge is refused in the rows (on the canvas it already was); **+ Edge** starts from an edge that is not there yet; repeated edges in an imported file are read once. | G4 |
| G7 | Note says passed, box not ticked. | Left as the tester left it. | — |
| G8 | Undo and redo asked for. | Added, for the rows and both canvases. New case G10. | G10 |
| G9 | File names should carry the name of the product line. | Downloads are named after the root feature (`Example_FM.xml`, `Example_FM.uvl`, `Example_ESG-Fx.xml`, images too). | G9, J3 |
| H1 | No `.mxe` at hand. | The case now names the `.mxe` pair in `docs/test-inputs/`. | H1 |
| I3 | `NotAModel.txt` could not be chosen; a UVL file that is not a model was asked for. | The input is now `NotAModel.uvl`. | I3 (2) |

## Follow-up to the third run

| Found in | Note | What was done | Run again |
|----------|------|---------------|-----------|
| G4 | A second vertex `e2 / F4` could be made; `e2 / !F4` should stay possible. | An event cannot be given the name and feature expression of another vertex, by renaming or by changing the expression; the same event under another expression is accepted. An event name is now taken when the field is left. A model imported with such a repetition (Hockerty Shirts has some) still loads. | G4 (5) |
| G10 | After a reload, **Start from… → Minimal model** enabled Undo although nothing had changed. | Loading the model the editor already holds is no longer a step. Loading a different one still is, so a drawing replaced by mistake can be brought back. | G10 |
| G4, G7, G10 | Notes say passed, boxes not ticked. | Left as the tester left them. | — |

## Follow-up to the run on the hosted instance (9 December 2026)

The starred cases were repeated on the deployed URL at commit `c61bb9a`.

| Found in | Note | What was done | Run again |
|----------|------|---------------|-----------|
| K4 | After a generation for a sample, **Generate** stayed disabled until the page was reloaded or the mode was changed. | A fault of `2ee23e1`: after a run the button was set by the state of the product blocks, which a sample does not use. It now depends on them only for chosen products. | K4, E4 |
| C1, E3, E5 | The first product read about 100 ms where it had read **< 1 ms**. | Not a change in the generation: the first generation after the server starts, or wakes, includes loading and compiling the engine's classes, which takes that long on the tenth of a processor of the free instance. Twelve requests afterwards each read 0 ms on the hosted instance. | — |
| K4 | Time-out after 300 seconds by enumeration on Tesla. | As expected on the free instance; the message now says what to try. | — |
