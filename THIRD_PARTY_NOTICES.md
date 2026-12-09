# Third-party software

The page is served with the following libraries, which are kept in
`src/main/resources/static/vendor/` so that the tool runs without internet
access. Each is under the MIT licence; the copyright notices are those of the
projects.

| Library | Version | File | Licence | Source |
|---------|---------|------|---------|--------|
| Cytoscape.js | 3.30.2 | `cytoscape-3.30.2.min.js` | MIT | https://github.com/cytoscape/cytoscape.js |
| cytoscape-dagre | 2.5.0 | `cytoscape-dagre-2.5.0.js` | MIT | https://github.com/cytoscape/cytoscape.js-dagre |
| dagre | 0.8.5 | `dagre-0.8.5.min.js` | MIT | https://github.com/dagrejs/dagre |
| jsPDF | 2.5.2 | `jspdf-2.5.2.umd.min.js` | MIT | https://github.com/parallax/jsPDF |
| Tailwind CSS (in-browser build) | 3.4.16 | `tailwindcss-3.4.16.js` | MIT | https://github.com/tailwindlabs/tailwindcss |

The Java libraries are not kept in this repository; Maven fetches them as
`pom.xml` declares them: Spring Boot (Apache License 2.0), the test generation
engine in `lib/esg-core`, and the UVL metamodel of the Universal Variability
Language project (`io.github.universal-variability-language:uvl-metamodel`, MIT).

Two external tools are run as separate programs when they are installed, and
are not part of this repository: the UniGen sampler (through `pyunigen`) and
the Ganak model counter. The container image downloads them when it is built
(`Dockerfile`).
