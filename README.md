# Test Generation Tool for Software Product Lines

Model-based test generation for software product lines using **Event Sequence
Graphs with Feature Expressions (ESG-Fx)** — a single behavioural model that
captures every product in a line. Pick or draw a model, choose which products to
cover and how thoroughly, and generate test suites in the browser.

**Live demo:** https://test-generation-tool-for-spls.onrender.com

![The tool showing the Soda Vending Machine feature model and product configuration](docs/screenshot.jpg)

## What it does

- Loads an ESG-Fx model — a feature model plus an event graph whose events carry
  Boolean feature expressions over the features.
- Derives the behaviour of a single product, a sample of products, or every
  product of the line.
- Generates test suites for four coverage criteria: **event**, **event-couple**,
  **event-triple** and **event-quadruple** coverage.
- Samples product configurations by exact **enumeration**, or by **UniGen**
  (almost-uniform SAT sampling) for lines too large to enumerate.
- Lets you **draw or import** a model, edit it live, **highlight** a test on the
  graph, and export the model (XML / PNG / JPG / PDF) or the suite (CSV).

## Running it

### Use the live demo

Open the URL above. It runs on a free instance, so the first request after a
period of inactivity may take about a minute to wake.

The free instance has a tenth of a processor and 512 MB of memory. It is there
to try the tool, not to measure it: the times in `results/` are from a local
run, and the container below reproduces them. On a large model (the Tesla
configurator, Hockerty Shirts) choose **UniGen** as the sampler on the live
demo; the enumeration-based sampler lists the valid products first and passes
the limit of 300 seconds there (ten products of Tesla: time-out by enumeration,
4.7 s with UniGen, 9 December 2026). The page says so when enumeration is
chosen on such a model.

### Run the container

Reproduces the exact environment, UniGen included, and is the quickest way for a
reviewer to run the tool. Needs nothing on the host but Docker.

```bash
git clone --recurse-submodules https://github.com/dilekozturk93/esg-with-feature-expressions-web
cd esg-with-feature-expressions-web
docker build -t esgfx-web .
docker run --rm -p 8080:8080 esgfx-web
# then open http://localhost:8080/
```

The three bundled models travel inside the jar and UniGen is set up in the
image, so nothing else needs installing.

### Build from source

Needs JDK 17 and Maven 3.9+.

```bash
git clone --recurse-submodules https://github.com/dilekozturk93/esg-with-feature-expressions-web
cd esg-with-feature-expressions-web
./build.sh          # installs the engine submodule, then packages the web app
java -jar target/esgfx-web-0.1.0-SNAPSHOT.jar
# then open http://localhost:8080/
```

`./build.sh` is only needed when the submodule changes; afterwards
`mvn spring-boot:run` works on its own. The jar carries the three bundled models
and every front-end library, so it runs from any directory; only the UniGen
bridge is looked for beside it (`scripts/unigen_bridge.py`, a path relative to
the working directory), so start it from the repository, or give the full path
in `ESGFX_UNIGEN_COMMAND`.

The engine lives in the `lib/esg-core` submodule and is not on a public Maven
repository, so the clone must include it. A build that stops with
`lib/esg-core is empty` was cloned without submodules — run
`git submodule update --init --recursive`.

### Optional: UniGen sampling

Sampled generation offers two samplers. Enumeration is always available. UniGen,
a SAT-based almost-uniform sampler, keeps working on lines too large to
enumerate; it is a native tool run through a small bridge script and needs
`pyunigen` for the Python the app invokes:

```bash
python3 -m pip install pyunigen
```

Without it the tool reports UniGen as unavailable and falls back to enumeration.
`pyunigen` ships wheels for Linux and Intel macOS; point `ESGFX_UNIGEN_COMMAND`
at an interpreter that has it — for example a virtualenv — if the default
`python3` does not:

```bash
ESGFX_UNIGEN_COMMAND=/path/to/venv/bin/python,scripts/unigen_bridge.py \
  java -jar target/esgfx-web-0.1.0-SNAPSHOT.jar
```

### Optional: exact product counts with Ganak

The number of products shown next to a model is counted by walking them, which
is exact for small lines and reported as `5000+` beyond that. With
[Ganak](https://github.com/meelgroup/ganak), an exact model counter, the count
is exact for a line of any size, and enumeration sampling no longer walks the
products once just to count them. Ganak is used rather than a plain #SAT solver
because the count is projected onto the concrete features: configurations that
differ only in an abstract feature are one product.

Download the binary for your platform from Ganak's releases and point
`ESGFX_GANAK_COMMAND` at it (the Docker image already carries it):

```bash
ESGFX_GANAK_COMMAND=/path/to/ganak \
  java -jar target/esgfx-web-0.1.0-SNAPSHOT.jar
```

Without it the tool works as before. The samples it draws are the same with
and without Ganak.

## Using it

1. **Choose a model** — a bundled example under *Built-in Models*, or *Draw* to
   build one from scratch or import your own feature model + `ESG-Fx.mxe`. The
   feature model can be FeatureIDE XML (`FM.xml`) or a model in the Universal
   Variability Language (`FM.uvl`); see *Feature model formats* below.
2. **Pick what to generate** — a specific product, a sample, or all products.
3. **Choose a coverage criterion.**
4. **Generate** — read the suite on the right, click a row to highlight its path
   on the ESG-Fx graph, and export it as CSV.

Inside the app, the **How to use** button and the **?** beside *Event Sequence
Graphs with Feature Expressions* explain the workflow and the model itself.

## How it is built

Spring Boot 3 / Java 17 serving a Thymeleaf and vanilla-JavaScript front end,
with [Cytoscape.js](https://js.cytoscape.org/) for the graphs. The
test-generation engine is a separate research codebase, included as the
`lib/esg-core` submodule; the web layer calls its API and does not reimplement
generation. What the web layer adds is the checks on the files it is given, the
translation of UVL feature models, the limits of a shared server, and the page.
Its packages are `controller` (the HTTP addresses, the time limits and the one
place where errors become answers) and `service` (loading and checking models,
UVL, the generation modes and their limits). The libraries bundled with the
page are listed with their licences in `THIRD_PARTY_NOTICES.md`. All front-end libraries are served from the
application, so it runs without internet access.

## Feature model formats

A feature model is read from FeatureIDE XML or from the
[Universal Variability Language](https://universal-variability-language.github.io)
(UVL), and a model drawn or imported in the editor can be downloaded in either.
UVL is translated to FeatureIDE XML as it comes in, by the UVL project's own
parser, so the rest of the tool sees one format; the API accepts UVL wherever
it accepts a feature model.

What is supported is UVL's Boolean level, which is what a FeatureIDE model can
say: mandatory, optional, or and alternative groups, the `abstract` attribute,
and constraints over features built from `!`, `&`, `|`, `=>` and `<=>`. Group
cardinalities are read when they amount to one of the four group kinds
(`[1..*]`, `[1..1]`, `[0..*]`, all of *n*). Typed features, feature
cardinalities, arithmetic and aggregate constraints, other group cardinalities
and imports are refused with a message that names the construct. Other
attributes are ignored.

Two notes on the translation:

- A FeatureIDE feature has one kind of group. For a UVL feature with several
  groups, of which one is an or or an alternative group, the members of that
  group are read as optional children and the group's rule (at least one of
  them, or exactly one) as constraints. The features and the products are the
  same; the tree no longer shows them as a group.
- UVL does not allow a dot in a feature name, so a model with such a name cannot
  be downloaded as UVL until the feature is renamed.

An import keeps the features and the products of the UVL model, not its text.
When it leaves something out or rewrites it (attributes, groups read as
constraints, group cardinalities), the page says so after the import, and the
answer of `/api/model` lists it under `importNotes`. Comments and the namespace
are not kept, so keep the original file.

`scripts/uvl_check.py` checks all of this against a running instance.

## Verification

### Automated tests

```bash
./build.sh && mvn test
```

The tests (`src/test`) cover what the web layer itself decides: a feature model
and an ESG-Fx that do not agree, empty and malformed files, the refusal of a
document type declaration, the limit of 1 MB for a file, UVL (what is read, what
is left out and reported, what is refused), the limit of 25 features for a run
over every product and of 400 products for a sample, the time limits, and the
event sequences the page shows. They need neither Ganak nor UniGen, and they run
in the `unit-tests` job of the workflow.

### Checks against a running instance

Generated suites are checked against the per-product test sequences the
research pipeline of the engine recorded, so the web tool can be shown to
reproduce them rather than merely to run: **312 of 312 suites agree**, sequence
for sequence, across the three built-in lines, their 78 products and the four
coverage criteria.

  ```bash
  python3 scripts/compare_with_recorded_suites.py http://localhost:8080 <records>
  ```

  `<records>` is a collected run of the engine's experiment drivers (the check
  above used the run of engine commit `70c34e6`). `docs/PROGRESS.md` records the
  earlier checks, made against the suites of the earlier engine encoding
  (308 cases, 77 products).

The measurements of the tool (generation time and suite size per product, for
all products and for samples) are reproduced with `scripts/experiment.py`,
`scripts/experiment_tesla400.py` and `scripts/suite_sizes.py`; the files of the
last run are in `results/`. Two columns of these files count different things:
`total_events` of `experiment-*.csv` is the engine's number of steps, which at
event-triple and event-quadruple coverage are tuples of events, while
`suite-sizes-*.csv` has the events a tester executes, which is what the page
shows and exports (in the API: `totalEventCount` and `eventCount`).
`CHANGELOG.md` lists what changed between versions.

- **Against a running instance**, end to end (bundled models, single/all/sampled
  generation, and UniGen):

  ```bash
  python3 scripts/smoke_test.py http://localhost:8080
  python3 scripts/smoke_test.py https://<your-deployment> --require-unigen
  ```

  This is what CI runs against the container image on every push. Without
  `--require-unigen`, a missing UniGen is reported and skipped rather than
  failing.

- **`docs/TEST_PLAN.md`** is a manual acceptance checklist covering the
  interface — the paths a person actually clicks. The files it uses are in
  `docs/test-inputs/`.

## Archiving as an artifact

For a submission that wants a citable, reviewer-runnable artifact:

1. Tag the release in both this repository and the engine submodule, so the
   artifact pins an exact engine commit.
2. Export the image, which is the whole tool with its dependencies:
   ```bash
   docker build -t esgfx-web:<version> .
   docker save esgfx-web:<version> | gzip > esgfx-web-<version>.tar.gz
   ```
   A reviewer then needs only `docker load < esgfx-web-<version>.tar.gz`.
3. Upload that tarball together with a copy of this README to Zenodo and mint a
   DOI. The engine's raw experimental data is archived the same way, at
   <https://doi.org/10.5281/zenodo.20027555>.
4. Cite the DOI in the paper's artifact section and add it here.

## License

MIT — see [LICENSE](LICENSE).

## Citation

> Öztürk, Tuğlular and Belli, "Software Product Line Testing based on Event
> Sequence Graphs with Feature Expressions," 8th International Conference on
> Computer Science and Engineering, 2023.
