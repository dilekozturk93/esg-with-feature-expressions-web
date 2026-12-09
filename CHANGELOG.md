# Changelog

What changed in the tool, newest first. Each entry says what a user sees and,
where it matters, why. The manual acceptance test plan (`docs/TEST_PLAN.md`)
has a case for every item of the first entry.

## Unreleased (December 2026, after `e03fe81`)

### Code quality (after `b9c6923`)

No change to what is generated: 312 of 312 suites still agree with the records.

- **Tests.** `mvn test` runs the checks of the web layer (model files, UVL,
  limits, time limits, event sequences); they also run in the workflow.
- **Event sequences come from the server.** A result carries `eventSequences`
  and `eventCount`, the events a tester executes, beside the engine's
  `testSequences` and `totalEventCount`; the page shows and exports the former
  and no longer unfolds the tuples itself.
- **A request that cannot be served is answered with a message**, never with an
  internal error: a list of products with a gap, a constraint element without
  its operands, a body that is not JSON. All errors are turned into answers in
  one place.
- **A UVL file whose translation passes 1 MB** is refused with a message about
  the translation; before, the message said the file was larger than the limit
  when it was not.
- **One generation at a time.** Two generations that ran together failed now
  and then, or did not end, because the engine keeps working data they share;
  none returned a wrong suite in the trials, but the requests were lost. They
  now run one after the other. A request waits up to 30 seconds for its turn
  and is otherwise told that the server is busy; the time limit of a
  generation starts when it starts. Loading a model and checking a
  configuration do not wait behind a generation.
- **Bounds for each address:** at most 3 generations running or waiting, and
  1,200 requests to the API in a minute; beyond that the answer is 429 with a
  message. Checking a configuration and writing a model as UVL have a time
  limit of 60 seconds.
- **Bounds for a shared server:** the body of a request (8 MB), a list of
  products (400, as a sample), the number of generations running at once, the
  time a model may take to load (300 s), and an alternative group that has to
  be rewritten as constraints (200 features).
- **Page:** a feature named like a built-in name of JavaScript (`toString`,
  `constructor`), which the graph library cannot hold, is refused with a
  message instead of breaking the drawing; a
  change in one product no longer cancels the check of another; deleting
  several features is one step to undo.
- One hardened XML parser, one conversion of results, one description of a
  loaded model; the web layer logs why Ganak or UniGen is not available; the
  second logging backend is no longer packaged; `THIRD_PARTY_NOTICES.md`.
- In the answer that refuses a run over every product, the number of features
  is now called `featureCount` (it was `configurationCount`).

Found and decided during three runs of the manual acceptance test plan, which
now has 63 cases in eleven groups.

### Feature models

- **UVL.** A feature model can be imported as FeatureIDE XML or as a Boolean
  model in the Universal Variability Language (`.uvl`), and a model in the
  editor can be downloaded in either format. A UVL model with typed features is
  refused with a message that names the feature. What an import changes (a
  feature with several groups, attributes other than `abstract`) is reported in
  a notice; the products stay the same. `scripts/uvl_check.py` checks this
  against a running instance.
- **A root that is itself a group.** A feature model whose root is an or-group
  or an alternative-group failed to load; it now loads (engine,
  `FeatureModelParser`).
- **Cross-tree constraints are shown.** They are listed under the feature model
  as formulas (`ExecutiveFloor ⇒ (CardReader ∨ MobileKey ∨ PinPad)`), with a
  line that says what each symbol means. Without them the tree alone did not
  say why a configuration was refused.
- **A refused configuration names the constraint it breaks**
  (`Not satisfied: (CardReader ∨ MobileKey ∨ PinPad) ⇔ ¬FirefighterService`).

### ESG-Fx

- **A vertex is written as event and feature expression.** On the graph, and
  in the example of the model dialog, the feature expression is on its own line
  after a slash (`soda` over `/ soda`), so an event and a feature with the same
  name do not read as a repetition.
- **The ESG-Fx can be imported as `.mxe` or `.xml`.** The file the tool itself
  downloads (`…_ESG-Fx.xml`) has the same format as a Test Suite Designer
  `.mxe` and is accepted as such.

### Model editor

- **No repeated edge.** An ESG-Fx has at most one edge from one vertex to
  another. A row set to an edge that already exists is put back, with a
  message; **+ Edge** starts from an edge that is not there yet; repeated edges
  in an imported file are read once.
- **No repeated vertex.** An event cannot be given both the name and the
  feature expression of another vertex, by renaming or by changing the
  expression. The same event under another expression (`e2 / F4` and
  `e2 / !F4`) is allowed. This is checked where a vertex is edited: a model
  imported with such a repetition (Hockerty Shirts has some) still loads.
- **Renaming.** A feature or event name is taken when the field is left, not
  letter by letter. An empty or already used feature name is refused. Applied
  letter by letter, a rename passed through an empty name and made the root its
  own parent; the model could then not be applied or downloaded.
- **Parent choice.** A feature cannot be placed under itself or under one of
  its own descendants; a tree that is not connected to the root is reported.
- **Undo and redo**, for the form and both canvases (buttons, Ctrl/Cmd+Z,
  Ctrl/Cmd+Shift+Z). Loading the model the editor already holds is not a step;
  loading a different one is, so a drawing replaced by mistake can be brought
  back.
- **Selecting a vertex** on the ESG-Fx canvas works, so it can be deleted.
- **Download names** carry the name of the root feature: `Elevator_FM.xml`,
  `Elevator_FM.uvl`, `Elevator_ESG-Fx.xml`, and the images likewise.
- **One line a feature.** A feature's row stays on one line: the name and the
  parent give way when the column is narrow, and the events have a column of
  fixed width beside the features from a window width of 1024 px. Before, the
  end of every feature row wrapped onto a second line in a window of about
  1200 px.
- The line under the editor gives events and vertices together
  (*13 events (15 vertices with [ and ])*), so it no longer seems to disagree
  with the count on the graph.

### Results and export

- **Test sequences are shown as the events a tester runs at every coverage
  criterion.** At event-triple and event-quadruple coverage they were shown as
  the engine's tuples (`pay:change → change:soda`) and counted as such. The
  table, the event count and the CSV now all use the event sequence.
- **CSV names** say the product line, the scope and the criterion:
  `Elevator_allProducts_eventcouple.csv`, `Elevator_Esample4_eventcouple.csv`
  (enumeration), `Elevator_Usample4_eventcouple.csv` (UniGen),
  `SodaVendingMachine_P1_event.csv`.
- A generation time under one millisecond reads **< 1 ms**, not 0 ms.
- A sample size above the limit is brought back to the limit in the field,
  with a note, instead of being refused by the server.

### Input checks

- A file with a document type declaration is refused with a message that says
  so (it was refused before, with a parser error).
- A well-formed XML file that is not a feature model, or not an ESG-Fx, is
  refused with a message that names the file at fault and its outermost
  element.

- **A feature model and an ESG-Fx that do not agree are refused with a message
  that says where.** When an event's feature expression names a feature that
  is not in the feature model (the files of two product lines, or a feature
  renamed in one file only), the message lists the features and the events:
  `the ESG-Fx names a feature that is not in the feature model: Vidoe (event
  play video)`. An event without a feature expression is named likewise.
  Before, such a pair was refused with an internal error about a null name.
  (The other direction, a concrete feature that labels no event, was already
  reported.)

- **Enumeration on a large model is announced.** When the enumeration-based
  sampler is chosen on a model with more than 5,000 valid products and UniGen
  is available, the hint under the sampler says that the products are listed
  first and that this can take minutes on a small server. A run that reaches
  the time limit says what to try next (UniGen, a smaller sample, a faster
  machine) after *Generation timed out after … seconds*.

### Measurements and documentation

- `scripts/experiment_tesla400.py`: samples of 400 products on Tesla with each
  sampler, same protocol as `scripts/experiment.py`.
- `docs/test-inputs/`: the model files the test plan uses.

## `e03fe81` (26 November 2026)

- Products are those of the feature model's standard semantics. The earlier
  engine encoding required at least one optional feature, so eMail has 24
  products now, not 23, and the three built-in models have 78 in all.
- The corrected event-coverage generation and sequence transformation of the
  engine.
- The number of products is exact for a product line of any size when the
  Ganak model counter is installed (`ESGFX_GANAK_COMMAND`; the Docker image
  carries it). Without Ganak the tool counts by enumeration, exactly up to
  5,000 and as `5,000+` beyond.

## `0b32c84` (26 November 2026)

- The time limits (60 s for one product, 300 s for the other modes) now end
  the work; before, a request that timed out kept running on the server.
- Memory is released between requests: repeated enumeration requests on Tesla
  no longer exhaust the heap.
