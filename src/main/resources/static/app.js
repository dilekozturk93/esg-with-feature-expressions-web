'use strict';

// Feature-model node colours by the group the feature belongs to. The engine
// reports these on the child, not on the parent group, so they are applied per
// node rather than drawn as arcs.
const FEATURE_TYPE_COLOURS = {
    root: '#1e293b',
    mandatory: '#0f766e',
    optional: '#0ea5e9',
    or: '#d97706',
    alternative: '#7c3aed'
};

const featureModelStyle = [
    {
        selector: 'node',
        style: {
            'label': 'data(displayLabel)',
            'background-color': (node) => FEATURE_TYPE_COLOURS[node.data('type')] || '#64748b',
            'shape': 'round-rectangle',
            'width': 'label',
            'height': 24,
            'padding': '8px',
            'color': '#ffffff',
            'font-size': 12,
            'text-valign': 'center',
            'text-halign': 'center',
            'border-width': 2,
            'border-color': '#0f172a',
            'border-opacity': 0.25
        }
    },
    {
        // Abstract features carry no implementation, so they are drawn hollow
        // in the same colour as their group.
        selector: 'node[?isAbstract]',
        style: {
            'background-color': '#ffffff',
            'color': (node) => FEATURE_TYPE_COLOURS[node.data('type')] || '#334155',
            'border-width': 2,
            'border-style': 'dashed',
            'border-opacity': 1,
            'border-color': (node) => FEATURE_TYPE_COLOURS[node.data('type')] || '#64748b'
        }
    },
    {
        // The root is commonly abstract, so it needs a marker that survives the
        // hollow abstract styling.
        selector: 'node[type = "root"]',
        style: {'border-width': 4, 'border-style': 'solid', 'border-color': FEATURE_TYPE_COLOURS.root}
    },
    {
        selector: 'edge',
        style: {
            'width': 1.5,
            'line-color': '#94a3b8',
            'curve-style': 'taxi',
            'taxi-direction': 'downward',
            'target-arrow-shape': 'none'
        }
    }
];

// An ESG-Fx vertex is an event together with its feature expression; drawing
// the event name alone makes the graph, and every image exported from it, look
// like a plain ESG. The expression goes on a second line, in display names,
// after the slash the notation writes between the two: an event and a feature
// can share a name (soda / soda), and without the slash that reads as a
// repetition.
function esgFxNodeLabel(node) {
    const name = node.data('label');
    const expression = node.data('featureExpression');
    if (node.data('isPseudoStart') || node.data('isPseudoEnd') || !expression) {
        return name;
    }
    return name + '\n/ ' + expandExpression(expression);
}

const esgFxStyle = [
    {
        selector: 'node',
        style: {
            'label': esgFxNodeLabel,
            'text-wrap': 'wrap',
            'line-height': 1.3,
            'background-color': '#334155',
            'shape': 'round-rectangle',
            'width': 'label',
            'height': 'label',
            'padding': '10px',
            'color': '#ffffff',
            'font-size': 12,
            'text-valign': 'center',
            'text-halign': 'center'
        }
    },
    {
        selector: 'node[?isPseudoStart]',
        style: {'background-color': '#16a34a', 'shape': 'round-diamond', 'width': 34, 'height': 34, 'font-size': 14}
    },
    {
        selector: 'node[?isPseudoEnd]',
        style: {'background-color': '#dc2626', 'shape': 'round-diamond', 'width': 34, 'height': 34, 'font-size': 14}
    },
    {
        selector: 'edge',
        style: {
            'width': 1.5,
            'line-color': '#94a3b8',
            'target-arrow-color': '#94a3b8',
            'target-arrow-shape': 'triangle',
            'arrow-scale': 0.9,
            'curve-style': 'bezier'
        }
    },
    {
        selector: '.dimmed',
        style: {'opacity': 0.2}
    },
    {
        selector: 'node.highlighted',
        style: {'background-color': '#ea580c', 'border-width': 3, 'border-color': '#7c2d12', 'z-index': 10}
    },
    {
        selector: 'edge.highlighted',
        style: {
            'line-color': '#ea580c',
            'target-arrow-color': '#ea580c',
            'width': 3,
            'opacity': 1,
            'z-index': 10
        }
    }
];

const VALIDATION_DEBOUNCE_MS = 300;
const DEFAULT_SAMPLE_SIZE = 5;

// The engine works in levels; a reader should not have to. Level L covers
// L-tuples of consecutive events: single events at 1, then couples, triples and
// quadruples.
const COVERAGE_NAMES = {
    1: 'Event coverage',
    2: 'Event-couple coverage',
    3: 'Event-triple coverage',
    4: 'Event-quadruple coverage'
};

function coverageNameFor(coverageLength) {
    return COVERAGE_NAMES[coverageLength] || 'Coverage';
}

// What each level actually covers, as a plain noun for the CSV. The engine
// reports this as "event" or "edge"; that is its internal vocabulary, not
// something an end user should have to read.
const COVERAGE_TYPE_NOUNS = {
    1: 'events',
    2: 'event couples',
    3: 'event triples',
    4: 'event quadruples'
};

function coverageTypeNoun(coverageLength) {
    return COVERAGE_TYPE_NOUNS[coverageLength] || 'events';
}

let featureModelGraph = null;
let esgFxGraph = null;
let currentSpl = null;
let currentFeatureLabels = {};
let currentExample = null;
let uploadedModel = null;
// Model loads are async. A slow one (a large model's validation) must not land
// after a later load and overwrite it — the display once showed one case study
// under another's name this way. Each load takes a ticket; only the latest one
// is allowed to apply its result.
let loadSequence = 0;
// The model the editor last pushed to the product panel, so a redundant edit
// does not re-apply and wipe the product selections for no reason.
let lastAppliedSignature = null;
let latestResult = null;
let allProducts = null;
// Wall-clock time of the last multi-product run, from the server; null after a
// single-product run, where the product's own time is the whole cost.
let runTotalTimeMs = null;
let lastGenerationMode = 'single';
let lastSampler = 'enumeration';
let drawMode = false;

const DRAW_HINT_IDS = ['feature-model-hint', 'esg-fx-hint'];
const DELETE_BUTTON_IDS = ['delete-feature-selection', 'delete-esg-selection'];

const tooltip = document.getElementById('tooltip');
const errorBanner = document.getElementById('error-banner');

function showError(message) {
    errorBanner.textContent = message;
    errorBanner.classList.remove('hidden');
}

function clearError() {
    errorBanner.classList.add('hidden');
}

// What an import changed about the model as it was written. Not an error: the
// model is loaded and its products are the same; the reader is told so that a
// model downloaded later does not surprise them.
const noticeBanner = document.getElementById('notice-banner');

function showNotice(lines) {
    noticeBanner.replaceChildren();
    const heading = document.createElement('p');
    heading.className = 'font-medium';
    heading.textContent = 'The model was imported. Note:';
    noticeBanner.appendChild(heading);
    const list = document.createElement('ul');
    list.className = 'list-disc pl-5 mt-1 space-y-1';
    lines.forEach((line) => {
        const item = document.createElement('li');
        item.textContent = line;
        list.appendChild(item);
    });
    noticeBanner.appendChild(list);
    noticeBanner.classList.remove('hidden');
}

function clearNotice() {
    noticeBanner.classList.add('hidden');
}

function setStat(id, value) {
    document.getElementById(id).textContent = value;
}

function hideTooltip() {
    tooltip.classList.add('hidden');
}

function showTooltip(text, event) {
    tooltip.textContent = text;
    tooltip.classList.remove('hidden');
    const point = event.originalEvent;
    tooltip.style.left = (point.clientX + 12) + 'px';
    tooltip.style.top = (point.clientY + 12) + 'px';
}

// Tailwind is the in-browser build (vendor/), which generates the stylesheet at
// runtime, so a graph can be constructed before its container has been given a
// height. Cytoscape caches the container size it saw, and every later fit would
// use that stale value — re-reading it first is what makes the fit stick.
function fitGraph(graph) {
    graph.resize();
    graph.fit(undefined, 24);
}

function buildGraph(containerId, elements, style, rankDir) {
    const graph = cytoscape({
        container: document.getElementById(containerId),
        elements: elements,
        style: style,
        layout: {name: 'dagre', rankDir: rankDir, nodeSep: 26, rankSep: 60, padding: 24},
        wheelSensitivity: 0.2
    });

    // Node widths follow their labels, which are only measured once the graph
    // has been rendered, so the fit has to wait for a frame after the layout
    // settles or it runs against dimensions that are not final.
    graph.one('layoutstop', () => requestAnimationFrame(() => fitGraph(graph)));
    return graph;
}

// The engine's feature models use short codes for some SPLs (SVM, e-Mail).
// featureLabels carries the human-readable name; the engine name is kept in the
// tooltip so the two are never confused.
function withDisplayLabels(nodes, featureLabels) {
    return nodes.map((node) => {
        const engineName = node.data.label;
        const label = featureLabels[engineName];
        return {
            data: Object.assign({}, node.data, {
                displayLabel: label || engineName,
                engineName: engineName
            })
        };
    });
}

function renderFeatureModel(model, featureLabels) {
    if (featureModelGraph) {
        featureModelGraph.destroy();
    }
    featureModelGraph = buildGraph(
        'feature-model',
        {nodes: withDisplayLabels(model.nodes, featureLabels), edges: model.edges},
        featureModelStyle,
        'TB');

    featureModelGraph.on('mouseover', 'node', (event) => {
        const data = event.target.data();
        const parts = [data.engineName];
        if (data.displayLabel !== data.engineName) {
            parts[0] = data.displayLabel + ' (' + data.engineName + ')';
        }
        parts.push(data.type + (data.isAbstract ? ', abstract' : ''));
        showTooltip(parts.join(' — '), event);
    });
    featureModelGraph.on('mouseout', 'node', hideTooltip);
}

function renderEsgFx(esgFx) {
    if (esgFxGraph) {
        esgFxGraph.destroy();
    }
    esgFxGraph = buildGraph('esg-fx', {nodes: esgFx.nodes, edges: esgFx.edges}, esgFxStyle, 'LR');

    esgFxGraph.on('mouseover', 'node', (event) => {
        const data = event.target.data();
        if (data.isPseudoStart || data.isPseudoEnd) {
            showTooltip(data.isPseudoStart ? 'pseudo start vertex' : 'pseudo end vertex', event);
            return;
        }
        const expression = expandExpression(data.featureExpression) || 'no feature expression';
        showTooltip(data.label + ' — ' + expression, event);
    });
    esgFxGraph.on('mouseout', 'node', hideTooltip);
}

// Names chosen by the user are looked up as own entries only: a feature may be
// called "toString" or "constructor", which a plain object also answers to.
function ownEntry(map, key) {
    return Object.prototype.hasOwnProperty.call(map, key) ? map[key] : undefined;
}

// The graph library keeps its vertices in a plain object under their names,
// so it cannot hold a feature called "constructor" or "toString". Such a name
// is refused with a message instead of failing inside the drawing.
function isReservedName(name) {
    return name in Object.prototype;
}

const RESERVED_NAME_ADVICE = ' is a name the drawing cannot hold (a built-in name of JavaScript); '
    + 'choose another name for the feature.';

function displayNameFor(featureName) {
    return ownEntry(currentFeatureLabels, featureName) || featureName;
}

// A feature expression is written over feature short codes ("!f"); this
// rewrites each code to its display label ("!free") while leaving the
// operators untouched, so what shows matches the names in the feature tree.
function expandExpression(expression) {
    if (!expression) {
        return expression;
    }
    return expression.replace(/[A-Za-z_][A-Za-z0-9_]*/g,
        (code) => ownEntry(currentFeatureLabels, code) || code);
}

// A feature is forced on when it is mandatory and everything above it is
// forced too, starting from the root. Or-group and alternative-group children
// are never forced individually — which of them to take is the user's choice,
// and the validator is what enforces the group's own rule.
function forcedFeatureNames(featureModel) {
    const typeOf = Object.create(null);
    let root = null;
    featureModel.nodes.forEach((node) => {
        typeOf[node.data.id] = node.data.type;
        if (node.data.type === 'root') {
            root = node.data.id;
        }
    });

    const childrenOf = Object.create(null);
    featureModel.edges.forEach((edge) => {
        (childrenOf[edge.data.source] = childrenOf[edge.data.source] || []).push(edge.data.target);
    });

    const forced = new Set();
    const queue = root === null ? [] : [root];
    while (queue.length) {
        const name = queue.shift();
        forced.add(name);
        (childrenOf[name] || []).forEach((child) => {
            if (typeOf[child] === 'mandatory') {
                queue.push(child);
            }
        });
    }
    return forced;
}

function createProductBlock() {
    const forced = forcedFeatureNames(currentExample.featureModel);

    const block = document.createElement('div');
    block.className = 'product-block rounded-md border border-slate-200 px-3 py-2.5';

    const header = document.createElement('div');
    header.className = 'flex items-center justify-between mb-2';

    const title = document.createElement('span');
    title.className = 'product-title text-sm font-medium';

    const remove = document.createElement('button');
    remove.type = 'button';
    remove.className = 'remove-product text-xs text-slate-500 hover:text-red-700';
    remove.textContent = 'Remove';
    remove.addEventListener('click', () => {
        block.remove();
        clearResults();
        renumberProducts();
        updateGenerateButton();
    });

    header.append(title, remove);

    const checkboxes = document.createElement('div');
    checkboxes.className = 'feature-checkboxes grid grid-cols-1 sm:grid-cols-2 gap-y-2 gap-x-4';

    currentExample.features.forEach((featureName) => {
        const label = document.createElement('label');
        label.className = 'inline-flex items-center gap-2 text-sm';

        const input = document.createElement('input');
        input.type = 'checkbox';
        input.value = featureName;
        input.addEventListener('change', () => scheduleValidation(block));

        if (forced.has(featureName)) {
            input.checked = true;
            input.disabled = true;
        }

        const text = document.createElement('span');
        const display = displayNameFor(featureName);
        text.textContent = display;

        // The engine name is what the API speaks, but printing it beside every
        // readable name is noise; hovering is enough to recover it.
        const notes = [];
        if (display !== featureName) {
            notes.push('engine name: ' + featureName);
        }
        if (input.disabled) {
            notes.push('mandatory in the feature model');
            const required = document.createElement('span');
            required.className = 'text-slate-400 ml-1';
            required.textContent = '— required';
            text.appendChild(required);
        }
        if (notes.length) {
            label.title = notes.join(' · ');
        }

        label.append(input, text);
        checkboxes.appendChild(label);
    });

    const status = document.createElement('div');
    status.className = 'validation-status text-sm mt-2';

    block.append(header, checkboxes, status);
    return block;
}

function productBlocks() {
    return Array.from(document.querySelectorAll('.product-block'));
}

// Only the removal control is per-product; the numbering has to be redone from
// scratch after one goes, and a single product needs no remove button at all.
function renumberProducts() {
    const blocks = productBlocks();
    blocks.forEach((block, index) => {
        block.querySelector('.product-title').textContent = 'Product ' + (index + 1);
        block.querySelector('.remove-product').classList.toggle('hidden', blocks.length === 1);
    });
}

function resetProducts() {
    const container = document.getElementById('products');
    container.replaceChildren(createProductBlock());
    renumberProducts();
}

// The API is handed every feature, not just the ticked ones, so it never has to
// infer a value for one the page left out.
function selectionOfBlock(block) {
    const selection = {};
    block.querySelectorAll('input[type="checkbox"]').forEach((input) => {
        selection[input.value] = input.checked;
    });
    return selection;
}

function selectedCoverageLength() {
    return Number(document.querySelector('input[name="coverage-length"]:checked').value);
}

// Requests name a bundled example or carry the uploaded files themselves.
// Nothing about an upload is kept on the server between requests, so the page
// holds the file contents and sends them every time.
function modelSourceBody() {
    return uploadedModel
        ? {featureModelXml: uploadedModel.featureModelXml, esgFxXml: uploadedModel.esgFxXml}
        : {splName: currentSpl};
}

function applyModelPayload(payload) {
    currentSpl = payload.name;
    currentExample = payload;
    currentFeatureLabels = payload.featureLabels || {};

    const reserved = ((payload.featureModel && payload.featureModel.nodes) || [])
        .map((node) => node.data.id).filter(isReservedName);
    if (reserved.length) {
        throw new Error(reserved[0] + RESERVED_NAME_ADVICE);
    }
    renderFeatureModel(payload.featureModel, currentFeatureLabels);
    renderEsgFx(payload.esgFx);
    renderConstraintList(payload.featureModelXml);
    resetProducts();

    // The count is exact where the server has a model counter. Where it has
    // not, a very large line is only walked up to a bound (the rest would
    // take minutes) and shown as "N+" so the panel still says something.
    // The text form is exact; the number may have lost digits in parsing once
    // a count passes 2^53, which a line of a few hundred features easily does.
    const exactCount = payload.configurationCountText
        ? BigInt(payload.configurationCountText) : payload.configurationCount;
    setStat('stat-configs', exactCount.toLocaleString()
        + (payload.configurationCountCapped ? '+' : ''));
    // Concrete features of the tree, root excluded: abstract features carry no
    // truth value, and the root is in every product, so neither is a choice.
    // This is how the thesis tables count. payload.features is not used here:
    // it is the set of names the feature expressions use, which can include an
    // abstract feature an event is labelled with (Tesla's root T, syngo.via's
    // modalities) and a concrete root (e-Mail, Bank Account).
    setStat('stat-features', payload.featureModel.nodes
        .filter((node) => node.data.type !== 'root' && !node.data.isAbstract).length);
    setStat('stat-vertices', payload.esgFx.nodes.length);
    setStat('stat-edges', payload.esgFx.edges.length);

    applyMode();
}

async function loadExample(name) {
    // A note belongs to the import it came with, not to the next model.
    clearNotice();
    clearError();
    hideTooltip();
    clearResults();
    uploadedModel = null;
    const token = ++loadSequence;
    try {
        const response = await fetch('/api/example/' + name);
        if (!response.ok) {
            const body = await response.json().catch(() => ({}));
            throw new Error(body.error || ('Request failed with status ' + response.status));
        }
        const payload = await response.json();
        if (token !== loadSequence) {
            return;
        }
        applyModelPayload(payload);
    } catch (error) {
        if (token === loadSequence) {
            showError('Could not load the example: ' + error.message);
        }
    }
}

async function loadUploadedModel(featureModelXml, esgFxXml) {
    clearError();
    hideTooltip();
    clearResults();
    const token = ++loadSequence;
    try {
        const response = await fetch('/api/model', {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({featureModelXml: featureModelXml, esgFxXml: esgFxXml})
        });
        const payload = await response.json();
        if (token !== loadSequence) {
            return;
        }
        if (!response.ok) {
            throw new Error(payload.error || ('Request failed with status ' + response.status));
        }
        uploadedModel = {featureModelXml: featureModelXml, esgFxXml: esgFxXml};
        applyModelPayload(payload);
    } catch (error) {
        if (token !== loadSequence) {
            return; // a newer model has been asked for since
        }
        uploadedModel = null;
        showError('Could not load the uploaded model: ' + error.message);
    }
}

const generateButton = document.getElementById('generate-button');
const downloadButton = document.getElementById('download-csv');

const VALIDATION_COLOURS = {
    valid: 'text-emerald-700',
    invalid: 'text-red-700',
    pending: 'text-slate-500'
};

function setBlockStatus(block, state, message) {
    const status = block.querySelector('.validation-status');
    status.className = 'validation-status text-sm mt-2 ' + VALIDATION_COLOURS[state];
    status.textContent = message;
    block.dataset.valid = state === 'valid' ? 'true' : 'false';
}

// Only a run for chosen products depends on the product blocks; a sample and
// a run over every product have no configuration to check here.
function updateGenerateButton() {
    if (currentMode() !== 'specific') {
        return;
    }
    const blocks = productBlocks();
    generateButton.disabled = blocks.length === 0
        || blocks.some((block) => block.dataset.valid !== 'true');
}

function currentMode() {
    return document.querySelector('input[name="generation-mode"]:checked').value;
}

// All-products mode has no configuration to choose or validate — the engine
// enumerates them — so the feature list and validation line step aside, and the
// only gate left is whether the model is small enough to answer in one request.
const GENERATE_LABELS = {
    specific: 'Generate tests',
    sampled: 'Generate for the sample',
    all: 'Generate for all products'
};

function applyMode() {
    const hint = document.getElementById('all-products-hint');
    const allRadio = document.querySelector('input[name="generation-mode"][value="all"]');

    const count = currentExample ? currentExample.configurationCount : 0;
    // All-products is bound by the feature count now, not a product count, so
    // the server settles whether it is allowed and the page reflects that.
    const overLimit = currentExample !== null && currentExample.allProductsAllowed === false;

    // Switching from a small example to one over the limit would otherwise
    // leave all-products selected but disabled, with the feature list hidden
    // and nothing to press. Sampling is the mode that still works there.
    allRadio.disabled = overLimit;
    if (overLimit && allRadio.checked) {
        document.querySelector('input[name="generation-mode"][value="sampled"]').checked = true;
    }

    const mode = currentMode();
    const needsFeatures = mode === 'specific';
    document.getElementById('feature-section').classList.toggle('hidden', !needsFeatures);
    document.getElementById('sample-settings').classList.toggle('hidden', mode !== 'sampled');
    generateButton.textContent = GENERATE_LABELS[mode];

    if (!currentExample) {
        return;
    }

    // The sample can never exceed the configuration space, so the input says so.
    // A value the user did not choose is re-derived rather than only clamped
    // down, or moving from a one-configuration model to a larger one would
    // silently leave the sample size at 1.
    const sampleSize = document.getElementById('sample-size');
    const ceiling = Math.max(1, Math.min(count, currentExample.maxSampleSize || count));
    sampleSize.max = ceiling;
    const desired = sampleSize.dataset.userSet ? Number(sampleSize.value) : DEFAULT_SAMPLE_SIZE;
    sampleSize.value = Math.max(1, Math.min(desired, ceiling));

    updateSamplerChoice();

    hint.classList.toggle('hidden', !(mode === 'all' || overLimit));
    if (overLimit) {
        hint.textContent = currentExample.allProductsBlockedReason
            || 'This model is too large for all-products — sample instead.';
    } else if (mode === 'all') {
        hint.textContent = 'Generates tests for all ' + count.toLocaleString()
            + (currentExample.configurationCountCapped ? '+' : '') + ' valid configurations.';
    }

    if (needsFeatures) {
        validateAllBlocks();
    } else {
        generateButton.disabled = mode === 'all' && overLimit;
    }
}

// UniGen is an external tool, so it is only offered when the server reports it.
function updateSamplerChoice() {
    const select = document.getElementById('sampler-select');
    const uniGenOption = select.querySelector('option[value="unigen"]');
    const available = Boolean(currentExample && currentExample.uniGenAvailable);

    uniGenOption.disabled = !available;
    if (!available && select.value === 'unigen') {
        select.value = 'enumeration';
    }

    // Enumeration lists the valid products before it draws from them. On a
    // large model that is most of the run, and on a small server it can pass
    // the time limit, so the hint says so before the run and not after it.
    const hint = document.getElementById('sampler-hint');
    const slowHere = select.value === 'enumeration' && available && modelIsLargeForEnumeration();
    hint.classList.toggle('text-amber-700', slowHere);
    hint.classList.toggle('text-slate-500', !slowHere);
    hint.textContent = select.value === 'unigen'
        ? 'Almost-uniform SAT sampling; does not enumerate, so it keeps working on large models.'
        : (slowHere
            ? 'Enumeration lists the valid products of the model before it draws the sample. '
                + 'On a model this large that can take minutes on a small server; UniGen does not list them.'
            : (available
                ? 'Uniform over valid configurations by enumeration; the same seed draws the same sample.'
                : 'Uniform by enumeration. UniGen is not installed on this server.'));
}

// More valid products than the tool counts by listing them (5,000).
const LARGE_FOR_ENUMERATION = 5000;

function modelIsLargeForEnumeration() {
    if (!currentExample) {
        return false;
    }
    return Boolean(currentExample.configurationCountCapped)
        || Number(currentExample.configurationCount) > LARGE_FOR_ENUMERATION;
}

// What to try after a run that reached the time limit.
function adviceAfterTimeout(mode, sampler) {
    if (mode === 'sampled' && sampler !== 'unigen') {
        return currentExample && currentExample.uniGenAvailable
            ? ' The enumeration-based sampler lists the valid products first, which is slow on a '
                + 'large model: choose UniGen as the sampler, or run the tool on a faster machine.'
            : ' Try a smaller sample, or run the tool on a faster machine with UniGen installed.';
    }
    if (mode === 'sampled') {
        return ' Try a smaller sample or a lower coverage criterion, or run the tool on a faster machine.';
    }
    return ' Try fewer products or a lower coverage criterion, or run the tool on a faster machine.';
}

document.getElementById('sampler-select').addEventListener('change', () => {
    clearResults();
    updateSamplerChoice();
});

function scheduleValidation(block) {
    setBlockStatus(block, 'pending', 'Checking configuration…');
    updateGenerateButton();
    // The timer belongs to the block: a change in another product must not
    // cancel the check of this one.
    clearTimeout(block.validationTimer);
    block.validationTimer = setTimeout(() => validateBlock(block), VALIDATION_DEBOUNCE_MS);
}

async function validateBlock(block) {
    if (!currentSpl) {
        return;
    }
    const ticket = block.validationTicket = (block.validationTicket || 0) + 1;
    try {
        const response = await fetch('/api/config/validate', {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify(Object.assign(modelSourceBody(), {featureSelection: selectionOfBlock(block)}))
        });
        const body = await response.json();
        if (block.validationTicket !== ticket) {
            return; // the selection changed while this answer was on its way
        }
        if (body.valid) {
            setBlockStatus(block, 'valid', 'Configuration is valid.');
        } else if (body.error) {
            // The check itself was refused (the server is busy, or the model is
            // not one it can read); that is not a verdict on the configuration.
            setBlockStatus(block, 'invalid', 'Could not validate the configuration: ' + body.error);
        } else {
            const broken = violatedConstraints(selectionOfBlock(block));
            setBlockStatus(block, 'invalid', (body.errors || ['Configuration is not valid.']).join(' ')
                + (broken.length ? ' Not satisfied: ' + broken.join('; ') + '.' : ''));
        }
    } catch (error) {
        if (block.validationTicket !== ticket) {
            return;
        }
        setBlockStatus(block, 'invalid', 'Could not validate the configuration: ' + error.message);
    }
    updateGenerateButton();
}

function validateAllBlocks() {
    productBlocks().forEach(validateBlock);
}

// Guards the backtracking search below against a pathological model; the walks
// we resolve for the bundled examples finish in well under a hundred steps.
const WALK_STEP_BUDGET = 20000;

function normalizeEventName(name) {
    return name.trim().replace(/\s+/g, '_');
}


// What a tester runs is a sequence of events, at every coverage level. The
// engine's triple and quadruple suites come as walks over tuples
// ("pay:change -> change:soda"); the server unfolds them (EventSequences.java)
// and sends both: eventSequences and eventCount are what is shown, counted and
// exported here.

// Event labels repeat across an ESG-Fx — SVM has two distinct 'take' vertices —
// so a sequence cannot be located by matching names one at a time. The walk is
// resolved by following real edges and backtracking out of dead ends, which
// also gives us the traversed edges rather than just the vertices.
function resolveWalk(graph, events) {
    if (!events.length) {
        return null;
    }
    let steps = 0;

    function extend(nodePath, edgePath) {
        if (nodePath.length === events.length) {
            return {nodes: nodePath, edges: edgePath};
        }
        if (++steps > WALK_STEP_BUDGET) {
            return null;
        }

        const wanted = events[nodePath.length];
        const outgoing = nodePath[nodePath.length - 1].outgoers('edge');

        for (let i = 0; i < outgoing.length; i++) {
            const edge = outgoing[i];
            const target = edge.target();
            if (normalizeEventName(target.data('label')) !== wanted) {
                continue;
            }
            const resolved = extend(nodePath.concat(target), edgePath.concat(edge));
            if (resolved) {
                return resolved;
            }
        }
        return null;
    }

    const startCandidates = graph.nodes().filter(
        (node) => normalizeEventName(node.data('label')) === events[0]);

    for (let i = 0; i < startCandidates.length; i++) {
        const resolved = extend([startCandidates[i]], []);
        if (resolved) {
            return resolved;
        }
    }
    return null;
}

function clearHighlight() {
    if (esgFxGraph) {
        esgFxGraph.elements().removeClass('highlighted dimmed');
    }
    document.querySelectorAll('#results-body tr').forEach((row) => {
        row.classList.remove('bg-orange-50');
    });
    document.getElementById('clear-highlight').disabled = true;
    document.getElementById('highlight-status').textContent = '';
}

function highlightSequence(events, row) {
    if (!esgFxGraph) {
        return;
    }
    clearHighlight();

    const resolved = resolveWalk(esgFxGraph, events);
    const status = document.getElementById('highlight-status');

    if (!resolved) {
        status.textContent = 'no matching path on this ESG-Fx';
        return;
    }

    esgFxGraph.elements().addClass('dimmed');
    esgFxGraph.collection(resolved.nodes.concat(resolved.edges))
        .removeClass('dimmed')
        .addClass('highlighted');

    row.classList.add('bg-orange-50');
    document.getElementById('clear-highlight').disabled = false;
    status.textContent = events.length + ' events highlighted';
}

function clearResults() {
    clearHighlight();
    latestResult = null;
    allProducts = null;
    runTotalTimeMs = null;
    downloadButton.disabled = true;
    document.getElementById('results').classList.add('hidden');
    document.getElementById('results-empty').classList.remove('hidden');
    document.getElementById('results-body').replaceChildren();
    document.getElementById('product-picker').classList.add('hidden');
}

function renderProductPicker(products) {
    const picker = document.getElementById('product-picker');
    const select = document.getElementById('product-select');
    select.replaceChildren();

    products.forEach((product, index) => {
        const enabled = Object.keys(product.featureSelection)
            .filter((name) => product.featureSelection[name])
            .map(displayNameFor);
        const option = document.createElement('option');
        option.value = index;
        option.textContent = product.productId + ' of ' + products.length
            + ' — ' + (enabled.length ? enabled.join(', ') : 'no features');
        select.appendChild(option);
    });

    picker.classList.remove('hidden');
}

// Times come from the server in whole milliseconds, and a small product is
// generated in less than one. "0 ms" reads as "not measured", so it is shown as
// what it is.
function formatDuration(ms) {
    if (ms < 1) {
        return '< 1 ms';
    }
    return ms < 1000 ? ms + ' ms' : (ms / 1000).toFixed(2) + ' s';
}

function renderResults(result) {
    latestResult = result;

    document.getElementById('result-coverage-label').textContent =
        coverageNameFor(result.coverageLength);
    document.getElementById('result-coverage').textContent =
        result.coveragePercentage.toFixed(2).replace(/\.00$/, '') + '%';
    document.getElementById('result-sequences').textContent = result.sequenceCount;
    document.getElementById('result-events').textContent = result.eventCount;
    // For a sample, all products or several products, the headline is what the
    // whole run took; the selected product's own generation time goes under it.
    const productTime = document.getElementById('result-product-time');
    if (allProducts && runTotalTimeMs !== null) {
        document.getElementById('result-time-label').textContent =
            'Total time (' + allProducts.length + ' products)';
        document.getElementById('result-time').textContent = formatDuration(runTotalTimeMs);
        productTime.textContent = 'This product: ' + formatDuration(result.generationTimeMs);
        productTime.classList.remove('hidden');
    } else {
        document.getElementById('result-time-label').textContent = 'Generation time';
        document.getElementById('result-time').textContent = formatDuration(result.generationTimeMs);
        productTime.classList.add('hidden');
    }
    document.getElementById('result-product').textContent = result.productId;

    const enabled = Object.keys(result.featureSelection)
        .filter((name) => result.featureSelection[name])
        .map(displayNameFor);
    document.getElementById('result-features').textContent =
        enabled.length ? enabled.join(', ') : 'no features selected';

    const body = document.getElementById('results-body');
    body.replaceChildren();
    result.eventSequences.forEach((walk, index) => {
        const row = document.createElement('tr');
        row.className = 'cursor-pointer hover:bg-slate-50';
        row.title = 'Highlight this sequence on the ESG-Fx';
        row.addEventListener('click', () => highlightSequence(walk, row));

        const number = document.createElement('td');
        number.className = 'px-4 py-2 text-slate-500 align-top';
        number.textContent = index + 1;

        const length = document.createElement('td');
        length.className = 'px-4 py-2 text-slate-500 align-top';
        length.textContent = walk.length;

        const events = document.createElement('td');
        events.className = 'px-4 py-2 font-mono text-xs';
        events.textContent = walk.join(' → ');

        row.append(number, length, events);
        body.appendChild(row);
    });

    document.getElementById('results-empty').classList.add('hidden');
    document.getElementById('results').classList.remove('hidden');
    downloadButton.disabled = false;
}

async function generate() {
    clearError();
    const mode = currentMode();
    const allMode = mode === 'all';
    generateButton.disabled = true;
    const originalLabel = generateButton.textContent;
    generateButton.textContent = 'Generating…';

    const blocks = productBlocks();
    const multi = mode === 'specific' && blocks.length > 1;
    let request;
    if (mode === 'sampled') {
        request = {url: '/api/generate/sampled',
            body: Object.assign(modelSourceBody(), {
                coverageLength: selectedCoverageLength(),
                sampleSize: Number(document.getElementById('sample-size').value),
                seed: Number(document.getElementById('sample-seed').value),
                sampler: document.getElementById('sampler-select').value
            })};
    } else if (allMode) {
        request = {url: '/api/generate/all',
            body: Object.assign(modelSourceBody(), {coverageLength: selectedCoverageLength()})};
    } else if (multi) {
        request = {url: '/api/generate/multi',
            body: Object.assign(modelSourceBody(),
                {coverageLength: selectedCoverageLength(), products: blocks.map(selectionOfBlock)})};
    } else {
        request = {url: '/api/generate',
            body: Object.assign(modelSourceBody(),
                {coverageLength: selectedCoverageLength(), featureSelection: selectionOfBlock(blocks[0])})};
    }

    try {
        const response = await fetch(request.url, {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify(request.body)
        });
        const body = await response.json();
        if (!response.ok) {
            const message = body.errors ? body.errors.join(' ') : (body.error || 'Generation failed.');
            throw new Error(message);
        }

        lastGenerationMode = mode === 'sampled' ? 'sampled' : (allMode ? 'all' : (multi ? 'multi' : 'single'));
        lastSampler = request.body.sampler || 'enumeration';
        if (mode === 'sampled' || allMode || multi) {
            allProducts = body.products;
            runTotalTimeMs = typeof body.totalTimeMs === 'number' ? body.totalTimeMs : null;
            renderProductPicker(allProducts);
            renderResults(allProducts[0]);
        } else {
            runTotalTimeMs = null;
            renderResults(body);
        }
    } catch (error) {
        clearResults();
        const timedOut = /timed out/i.test(error.message);
        showError('Could not generate tests: ' + error.message
            + (timedOut ? '.' + adviceAfterTimeout(mode, request.body.sampler || 'enumeration') : ''));
    } finally {
        generateButton.textContent = originalLabel;
        generateButton.disabled = false;
        // Disabled again if a product configuration is not valid.
        updateGenerateButton();
    }
}

const COVERAGE_FILE_NAMES = {1: 'event', 2: 'eventcouple', 3: 'eventtriple', 4: 'eventquadruple'};

// A bundled line downloads under its full name (Elevator, not El); a drawn or
// imported model under the name of its root feature.
function downloadNameOfModel() {
    let name = latestResult.splShortName;
    if (!uploadedModel) {
        const select = document.getElementById('example-select');
        const option = select.options[select.selectedIndex];
        name = option ? option.textContent.replace(/\s*\([^)]*\)\s*$/, '') : name;
    } else if (currentExample && currentExample.featureModel) {
        const root = currentExample.featureModel.nodes.filter((node) => node.data.type === 'root')[0];
        name = root ? root.data.id : name;
    }
    return name.trim().replace(/[^A-Za-z0-9_-]+/g, '') || 'model';
}

function csvCell(value) {
    return '"' + String(value).replace(/"/g, '""') + '"';
}

function downloadCsv() {
    if (!latestResult) {
        return;
    }
    // In all-products mode the export covers the whole run, not just the
    // product currently on screen.
    const products = allProducts || [latestResult];

    const rows = [['spl', 'productId', 'features', 'coverageLength', 'coverageType',
        'coveragePercentage', 'sequenceIndex', 'eventCount', 'sequence']];

    products.forEach((product) => {
        const enabled = Object.keys(product.featureSelection)
            .filter((name) => product.featureSelection[name]);
        product.eventSequences.forEach((events, index) => {
            rows.push([
                product.splShortName,
                product.productId,
                enabled.join(' '),
                product.coverageLength,
                coverageTypeNoun(product.coverageLength),
                product.coveragePercentage,
                index + 1,
                events.length,
                events.join(' -> ')
            ]);
        });
    });

    const csv = rows.map((row) => row.map(csvCell).join(',')).join('\n');
    const url = URL.createObjectURL(new Blob([csv], {type: 'text/csv;charset=utf-8'}));

    // U for UniGen, E for enumeration: two samples of the same size from the
    // same line would otherwise download under one name.
    const scope = lastGenerationMode === 'all' ? 'allProducts'
        : (lastGenerationMode === 'sampled'
            ? (lastSampler === 'unigen' ? 'U' : 'E') + 'sample' + products.length
            : (lastGenerationMode === 'multi' ? products.length + 'products'
                : 'P' + latestResult.productId));

    const link = document.createElement('a');
    link.href = url;
    link.download = downloadNameOfModel() + '_' + scope
        + '_' + COVERAGE_FILE_NAMES[latestResult.coverageLength] + '.csv';
    link.click();
    URL.revokeObjectURL(url);
}

generateButton.addEventListener('click', generate);
downloadButton.addEventListener('click', downloadCsv);
document.getElementById('clear-highlight').addEventListener('click', clearHighlight);
document.getElementById('coverage-length').addEventListener('change', clearResults);

document.getElementById('generation-mode').addEventListener('change', () => {
    clearResults();
    applyMode();
});

document.getElementById('add-product').addEventListener('click', () => {
    const block = createProductBlock();
    document.getElementById('products').appendChild(block);
    clearResults();
    renumberProducts();
    validateBlock(block);
});

document.getElementById('product-select').addEventListener('change', (event) => {
    clearHighlight();
    renderResults(allProducts[Number(event.target.value)]);
});

document.getElementById('example-select').addEventListener('change', (event) => {
    loadExample(event.target.value);
});

// Importing an existing model into the editor. There is no separate upload
// mode: a model comes in through the editor, so it can be edited or extended
// exactly like one drawn from scratch, and re-serialized on apply and download.
const importFeatureModelFile = document.getElementById('import-fm-file');
const importEsgFxFile = document.getElementById('import-esg-file');
const importButton = document.getElementById('import-model');

function updateImportButton() {
    importButton.disabled = !(importFeatureModelFile.files[0] && importEsgFxFile.files[0]);
}

[importFeatureModelFile, importEsgFxFile].forEach((input) => {
    input.addEventListener('change', updateImportButton);
});

importButton.addEventListener('click', async () => {
    importButton.disabled = true;
    clearError();
    clearNotice();
    try {
        const [featureModelXml, esgFxXml] = await Promise.all([
            importFeatureModelFile.files[0].text(),
            importEsgFxFile.files[0].text()
        ]);
        // The backend both validates the pair (including the DOCTYPE guard) and
        // returns it parsed. It also returns the feature model as FeatureIDE
        // XML, which is how the editor recovers the cross-tree constraints the
        // parsed graph does not carry; for a model imported as UVL that XML is
        // the server's translation, so the file as read here would not do.
        const response = await fetch('/api/model', {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({featureModelXml: featureModelXml, esgFxXml: esgFxXml})
        });
        const payload = await response.json();
        if (!response.ok) {
            throw new Error(payload.error || ('Request failed with status ' + response.status));
        }
        replaceEditorState(editorStateFromPayload(
            Object.assign({}, payload, {featureModelXml: payload.featureModelXml || featureModelXml})));
        refreshEditor();
        await applyEditorModel();
        if (payload.importNotes && payload.importNotes.length) {
            showNotice(payload.importNotes);
        }
    } catch (error) {
        showError('Could not import the model: ' + error.message);
    } finally {
        updateImportButton();
    }
});



function graphNamed(name) {
    return name === 'feature-model' ? featureModelGraph : esgFxGraph;
}

document.querySelectorAll('[data-fit]').forEach((button) => {
    button.addEventListener('click', () => {
        const graph = graphNamed(button.dataset.fit);
        if (graph) {
            fitGraph(graph);
        }
    });
});

// One press is a noticeable step without overshooting; Cytoscape clamps the
// result to the graph's own zoom limits, so the ends need no handling here.
const ZOOM_STEP = 1.3;

document.querySelectorAll('[data-zoom]').forEach((button) => {
    button.addEventListener('click', () => {
        const graph = graphNamed(button.dataset.zoom);
        if (!graph) {
            return;
        }
        const step = button.dataset.zoomDirection === 'in' ? ZOOM_STEP : 1 / ZOOM_STEP;
        // Anchored on the middle of the viewport rather than the graph's own
        // centre, so whatever is being looked at stays where it is.
        graph.zoom({
            level: graph.zoom() * step,
            renderedPosition: {x: graph.width() / 2, y: graph.height() / 2}
        });
    });
});

window.addEventListener('resize', () => {
    [featureModelGraph, esgFxGraph].filter(Boolean).forEach(fitGraph);
});


// ---------------------------------------------------------------------------
// Model editor (the Draw tab)
//
// The editor produces the same two files an upload would supply, so everything
// downstream — validation, the three generation modes, highlighting, CSV — runs
// unchanged.
//
// Two things the ESG-Fx format allows that a naive editor would get wrong:
// event names repeat (SVM has two `take` vertices, told apart by their feature
// expression), so edges reference vertices by id rather than by name; and a
// feature model's meaning includes its cross-tree constraints, so those are
// carried through an edit rather than dropped.
// ---------------------------------------------------------------------------

const PSEUDO_START = '[';
const PSEUDO_END = ']';

let editorState = null;
let nextEventId = 1;

function newEventId() {
    return 'v' + (nextEventId++);
}

function minimalModel() {
    const eventId = newEventId();
    return {
        features: [
            {name: 'NameOfSPL', parent: '', mandatory: true, abstract: true, childGroup: 'and'},
            {name: 'A', parent: 'NameOfSPL', mandatory: true, abstract: false, childGroup: 'and'}
        ],
        events: [{id: eventId, name: 'e1', expression: 'A'}],
        edges: [{source: PSEUDO_START, target: eventId}, {source: eventId, target: PSEUDO_END}],
        constraints: []
    };
}

function escapeXml(value) {
    return String(value)
        .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;').replace(/'/g, '&apos;');
}

function featureNames() {
    return editorState.features.map((feature) => feature.name).filter((name) => name);
}

/** Children keyed by parent name, in the order the user entered them. */
function childrenByParent() {
    const children = Object.create(null);
    editorState.features.forEach((feature) => {
        if (!feature.parent) {
            return;
        }
        (children[feature.parent] = children[feature.parent] || []).push(feature);
    });
    return children;
}

// FeatureIDE puts the group kind on the parent — <and>, <or>, <alt> — and so
// does the editor. Asking each child what kind of group it belongs to instead
// lets a parent's children disagree, which is not a model anyone can mean.
function groupTagOf(feature) {
    return feature.childGroup === 'or' ? 'or'
        : (feature.childGroup === 'alt' ? 'alt' : 'and');
}

/** How a feature reads in the diagram, which depends on the group it sits in. */
function displayTypeOf(feature, index, byName) {
    if (index === 0) {
        return 'root';
    }
    const parent = byName[feature.parent];
    const group = parent ? groupTagOf(parent) : 'and';
    if (group === 'or') {
        return 'or';
    }
    if (group === 'alt') {
        return 'alternative';
    }
    return feature.mandatory ? 'mandatory' : 'optional';
}

function featuresByName() {
    const byName = Object.create(null);
    editorState.features.forEach((feature) => {
        byName[feature.name] = feature;
    });
    return byName;
}

function serializeFeatureModel() {
    const children = childrenByParent();
    const byName = featuresByName();
    const root = editorState.features[0];

    const written = new Set();
    function emit(feature, isRoot, depth) {
        // editorProblems refuses a tree with a loop in it before this is
        // reached; this keeps a loop from ever becoming endless recursion.
        if (written.has(feature)) {
            throw new Error('feature ' + feature.name + ' is its own ancestor');
        }
        written.add(feature);
        const indent = '  '.repeat(depth + 2);
        const kids = children[feature.name] || [];
        const attributes = [];
        if (feature.abstract) {
            attributes.push('abstract="true"');
        }
        // The root is mandatory by convention; elsewhere the flag only means
        // anything inside an and-group, so it is written only there.
        const parent = byName[feature.parent];
        const inAndGroup = !parent || groupTagOf(parent) === 'and';
        if (isRoot || (inAndGroup && feature.mandatory)) {
            attributes.push('mandatory="true"');
        }
        attributes.push('name="' + escapeXml(feature.name) + '"');

        if (!kids.length) {
            return indent + '<feature ' + attributes.join(' ') + '/>';
        }
        const tag = groupTagOf(feature);
        return indent + '<' + tag + ' ' + attributes.join(' ') + '>\n'
            + kids.map((kid) => emit(kid, false, depth + 1)).join('\n') + '\n'
            + indent + '</' + tag + '>';
    }

    const rules = (editorState.constraints || []).map((constraint) => '    ' + constraint.rule);
    const constraintsBlock = rules.length
        ? '  <constraints>\n' + rules.join('\n') + '\n  </constraints>\n'
        : '';

    return '<?xml version="1.0" encoding="UTF-8" standalone="no"?>\n'
        + '<featureModel>\n  <struct>\n'
        + emit(root, true, 0) + '\n'
        + '  </struct>\n'
        + constraintsBlock
        + '</featureModel>\n';
}

function serializeEsgFx() {
    // mxCell ids: 0 and 1 are the model's own scaffolding.
    const cellIds = Object.create(null);
    cellIds[PSEUDO_START] = 2;
    cellIds[PSEUDO_END] = 3;
    editorState.events.forEach((event, index) => {
        cellIds[event.id] = 4 + index;
    });

    const cells = [];
    function vertex(cellId, name, x, y) {
        cells.push('<mxCell id="' + cellId + '" parent="1" style="fontSize=15" vertex="1">'
            + '<de.upb.adt.tsd.EventNode as="value" code="" description="" name="' + escapeXml(name) + '"/>'
            + '<mxGeometry as="geometry" height="30.0" width="80.0" x="' + x + '.0" y="' + y + '.0"/>'
            + '</mxCell>');
    }

    vertex(cellIds[PSEUDO_START], PSEUDO_START, 20, 300);
    vertex(cellIds[PSEUDO_END], PSEUDO_END, 20 + 140 * (editorState.events.length + 1), 300);
    editorState.events.forEach((event, index) => {
        // The parser splits the name on '/', so the expression is not optional.
        vertex(cellIds[event.id], event.name + '/' + event.expression,
            140 + 140 * index, 220 + 80 * (index % 3));
    });

    let edgeId = 4 + editorState.events.length;
    editorState.edges.forEach((edge) => {
        const source = cellIds[edge.source];
        const target = cellIds[edge.target];
        if (source === undefined || target === undefined) {
            return;
        }
        cells.push('<mxCell edge="1" id="' + (edgeId++) + '" parent="1" source="' + source
            + '" style="" target="' + target + '" value="">'
            + '<mxGeometry as="geometry" relative="1"/></mxCell>');
    });

    return '<?xml version="1.0" encoding="UTF-8"?><mxGraphModel><root>'
        + '<mxCell id="0"/><mxCell id="1" parent="0"/>'
        + cells.join('') + '</root></mxGraphModel>';
}

/** Pulls the <rule> elements out of a feature model file so they survive editing. */
function constraintsFromXml(xml) {
    if (!xml) {
        return [];
    }
    const parsed = new DOMParser().parseFromString(xml, 'application/xml');
    const serializer = new XMLSerializer();
    return Array.from(parsed.getElementsByTagName('rule')).map((rule) => ({
        rule: serializer.serializeToString(rule).replace(/\s+/g, ' ').trim(),
        label: describeRule(rule),
        editable: false
    }));
}

/** A readable summary where the rule is a shape the editor itself can produce. */
function describeRule(rule) {
    const implication = rule.firstElementChild;
    if (implication && implication.tagName === 'imp' && implication.children.length === 2) {
        const left = implication.children[0];
        const right = implication.children[1];
        if (left.tagName === 'var' && right.tagName === 'var') {
            return left.textContent + ' requires ' + right.textContent;
        }
        if (left.tagName === 'var' && right.tagName === 'not'
                && right.firstElementChild && right.firstElementChild.tagName === 'var') {
            return left.textContent + ' excludes ' + right.firstElementChild.textContent;
        }
    }
    return formatRuleElement(rule);
}

function describeRuleText(ruleXml) {
    const parsed = new DOMParser().parseFromString(ruleXml, 'application/xml');
    const rule = parsed.getElementsByTagName('rule')[0];
    return rule ? describeRule(rule) : 'constraint kept from the loaded model';
}

// A FeatureIDE rule as a formula a reader can check a configuration against.
// Nested uses of the same connective are written flat (a ∨ b ∨ c); anything
// else nested is parenthesised, so no precedence has to be remembered.
const RULE_CONNECTIVES = {imp: ' ⇒ ', eq: ' ⇔ ', conj: ' ∧ ', disj: ' ∨ '};

function formatRuleElement(rule, nameOf) {
    const shown = nameOf || ((name) => name);

    function operands(element, tag) {
        return Array.from(element.children).reduce((parts, child) =>
            parts.concat((tag === 'conj' || tag === 'disj') && child.tagName === tag
                ? operands(child, tag) : [child]), []);
    }

    function format(element, nested) {
        const tag = element.tagName;
        if (tag === 'var') {
            return shown(element.textContent.trim());
        }
        if (tag === 'not' && element.firstElementChild) {
            return '¬' + format(element.firstElementChild, true);
        }
        if (RULE_CONNECTIVES[tag] && element.children.length >= 2) {
            const text = operands(element, tag).map((child) => format(child, true))
                .join(RULE_CONNECTIVES[tag]);
            return nested ? '(' + text + ')' : text;
        }
        return 'constraint kept from the loaded model';
    }

    return rule.firstElementChild ? format(rule.firstElementChild, false)
        : 'constraint kept from the loaded model';
}

// The cross-tree constraints are part of the feature model: without them the
// tree alone does not say why a configuration is refused. They are listed under
// the tree, for a bundled model, an imported one and one being drawn alike.
function renderConstraintList(featureModelXml) {
    const panel = document.getElementById('feature-constraints');
    const list = document.getElementById('feature-constraint-list');
    list.replaceChildren();
    let rules = [];
    if (featureModelXml) {
        const parsed = new DOMParser().parseFromString(featureModelXml, 'application/xml');
        rules = Array.from(parsed.getElementsByTagName('rule'));
    }
    rules.forEach((rule) => {
        const item = document.createElement('li');
        item.className = 'font-mono';
        item.textContent = formatRuleElement(rule, displayNameFor);
        list.appendChild(item);
    });
    document.getElementById('stat-constraints').textContent = rules.length;
    panel.classList.toggle('hidden', rules.length === 0);
}

// The cross-tree constraints a selection breaks, as the formulas listed under
// the tree. A refusal then says which rule it comes from. A rule over a feature
// the selection gives no value for (an abstract one) is left out unless the
// features it does know already decide it; the server's answer is what counts.
function violatedConstraints(selection) {
    const xml = currentExample && currentExample.featureModelXml;
    if (!xml) {
        return [];
    }

    function valueOf(element) {
        const tag = element.tagName;
        const parts = Array.from(element.children).map(valueOf);
        if (tag === 'var') {
            const name = element.textContent.trim();
            return Object.prototype.hasOwnProperty.call(selection, name) ? Boolean(selection[name]) : null;
        }
        if (tag === 'not' && parts.length === 1) {
            return parts[0] === null ? null : !parts[0];
        }
        if (tag === 'conj') {
            return parts.some((part) => part === false) ? false
                : (parts.some((part) => part === null) ? null : true);
        }
        if (tag === 'disj') {
            return parts.some((part) => part === true) ? true
                : (parts.some((part) => part === null) ? null : false);
        }
        if (tag === 'imp' && parts.length === 2) {
            return parts[0] === false || parts[1] === true ? true
                : (parts[0] === null || parts[1] === null ? null : false);
        }
        if (tag === 'eq' && parts.length === 2) {
            return parts[0] === null || parts[1] === null ? null : parts[0] === parts[1];
        }
        return null;
    }

    const parsed = new DOMParser().parseFromString(xml, 'application/xml');
    return Array.from(parsed.getElementsByTagName('rule'))
        .filter((rule) => rule.firstElementChild && valueOf(rule.firstElementChild) === false)
        .map((rule) => formatRuleElement(rule, displayNameFor));
}

function constraintRule(kind, left, right) {
    return kind === 'requires'
        ? '<rule><imp><var>' + escapeXml(left) + '</var><var>' + escapeXml(right) + '</var></imp></rule>'
        : '<rule><imp><var>' + escapeXml(left) + '</var><not><var>' + escapeXml(right)
            + '</var></not></imp></rule>';
}

/** Problems the backend would only report as a parse failure or a confusing model. */
function editorProblems() {
    const problems = [];
    const names = featureNames();

    if (!editorState.features.length || !editorState.features[0].name) {
        problems.push('The first feature is the root and needs a name.');
    }
    if (new Set(names).size !== names.length) {
        problems.push('Feature names must be unique.');
    }
    editorState.features.slice(1).forEach((feature, index) => {
        if (!feature.parent) {
            problems.push('Feature ' + (feature.name || index + 2) + ' has no parent.');
        } else if (names.indexOf(feature.parent) < 0) {
            problems.push('Feature ' + feature.name + ' is under ' + feature.parent
                + ', which is not a feature.');
        }
    });
    // Every feature has to hang from the root. A feature that is its own
    // ancestor does not, and writing the tree out would never end.
    if (editorState.features.length && editorState.features[0].parent) {
        problems.push('The root feature ' + editorState.features[0].name + ' cannot be under another feature.');
    }
    const rootName = editorState.features.length ? editorState.features[0].name : '';
    editorState.features.slice(1).forEach((feature) => {
        if (feature.parent && feature.name && !isDescendantOf(feature.name, rootName)) {
            problems.push('Feature ' + feature.name + ' is not connected to the root '
                + rootName + '.');
        }
    });

    // Event names may repeat — the feature expression is what tells two
    // same-named vertices apart — so only the expression itself is checked.
    editorState.events.forEach((event) => {
        if (!event.name) {
            problems.push('An event has no name.');
        } else if (event.name === PSEUDO_START || event.name === PSEUDO_END) {
            problems.push('An event cannot be named ' + event.name + '.');
        } else if (event.name.indexOf('/') >= 0) {
            problems.push('Event names cannot contain "/".');
        }
        if (!event.expression) {
            problems.push('Event ' + (event.name || '?') + ' has no feature expression.');
        } else if (names.indexOf(event.expression.replace('!', '')) < 0) {
            problems.push('Event ' + (event.name || '?') + ' refers to unknown feature '
                + event.expression.replace('!', '') + '.');
        }
    });

    if (!editorState.events.length) {
        problems.push('The ESG-Fx needs at least one event.');
    }

    // A feature reaches the engine only through the events it labels, so a
    // concrete feature no event mentions cannot be part of any configuration.
    const labelled = new Set(editorState.events
        .filter((event) => event.expression)
        .map((event) => event.expression.replace('!', '')));
    editorState.features
        .filter((feature) => feature.name && !feature.abstract && !labelled.has(feature.name))
        .forEach((feature) => {
            problems.push('Feature ' + feature.name + ' labels no event. Give an event the '
                + 'expression ' + feature.name + ', or mark the feature abstract.');
        });
    if (!editorState.edges.some((edge) => edge.source === PSEUDO_START)) {
        problems.push('No edge leaves the pseudo start.');
    }
    if (!editorState.edges.some((edge) => edge.target === PSEUDO_END)) {
        problems.push('No edge reaches the pseudo end.');
    }
    return problems;
}

function editorSelect(options, value, onChange, extraClass) {
    const select = document.createElement('select');
    select.className = 'border border-slate-300 rounded px-2 py-1 text-xs bg-white ' + (extraClass || '');
    options.forEach((option) => {
        const element = document.createElement('option');
        element.value = option.value;
        element.textContent = option.label;
        select.appendChild(element);
    });
    select.value = value;
    // A narrow select cuts a long name short; the tooltip shows it in full.
    const showFullName = () => {
        select.title = select.selectedIndex >= 0 ? select.options[select.selectedIndex].textContent : '';
    };
    showFullName();
    select.addEventListener('change', () => {
        showFullName();
        onChange(select.value);
    });
    return select;
}

function editorInput(value, placeholder, onChange, extraClass, commitOnLeave) {
    const input = document.createElement('input');
    input.type = 'text';
    input.value = value;
    input.placeholder = placeholder;
    input.className = 'border border-slate-300 rounded px-2 py-1 text-xs ' + (extraClass || 'w-28');
    // A value other things refer to by name is taken when the field is left
    // (or Enter is pressed), not letter by letter: see renameFeature.
    input.addEventListener(commitOnLeave ? 'change' : 'input', () => onChange(input.value, input));
    return input;
}

// Children, feature expressions and constraints all refer to a feature by its
// name, so a rename has to follow through to them. It is applied once, with the
// finished name. Applied on every keystroke it passed through the half-typed
// names on the way: clearing the field made the name empty, and the next letter
// then renamed "the feature with no name", which is also what the root's empty
// parent looks like. The root became its own parent, and the model could no
// longer be written out or applied.
function renameFeature(feature, value, input) {
    const previous = feature.name;
    const name = value.trim();
    if (name === previous) {
        input.value = previous;
        return;
    }
    const taken = editorState.features.some((other) => other !== feature && other.name === name);
    if (!name || taken || isReservedName(name)) {
        input.value = previous;
        const status = document.getElementById('editor-status');
        status.className = 'px-4 py-3 border-t border-slate-200 text-sm text-red-700';
        status.textContent = !name ? 'A feature needs a name; it was left as ' + previous + '.'
            : taken ? 'There is already a feature named ' + name + '; the name was left as ' + previous + '.'
                : name + RESERVED_NAME_ADVICE + ' The name was left as ' + previous + '.';
        return;
    }
    feature.name = name;
    editorState.features.forEach((other) => {
        if (other !== feature && other.parent === previous) {
            other.parent = name;
        }
    });
    editorState.events.forEach((event) => {
        if (event.expression === previous) {
            event.expression = name;
        } else if (event.expression === '!' + previous) {
            event.expression = '!' + name;
        }
    });
    (editorState.constraints || []).forEach((constraint) => {
        if (constraint.editable) {
            if (constraint.left === previous) {
                constraint.left = name;
            }
            if (constraint.right === previous) {
                constraint.right = name;
            }
            constraint.rule = constraintRule(constraint.kind, constraint.left, constraint.right);
            constraint.label = constraint.left + ' ' + constraint.kind + ' ' + constraint.right;
        } else {
            // A rule kept as written still names the feature.
            constraint.rule = constraint.rule.replace(/(<var>)([^<]+)(<\/var>)/g,
                (match, open, variable, close) =>
                    open + (variable.trim() === escapeXml(previous) ? escapeXml(name) : variable) + close);
            constraint.label = describeRuleText(constraint.rule);
        }
    });
    refreshEditor();
}

function removeButton(onClick) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'text-xs text-slate-400 hover:text-red-700 px-1 shrink-0';
    button.textContent = '✕';
    button.addEventListener('click', onClick);
    return button;
}

function renderFeatureEditorRows() {
    const container = document.getElementById('feature-rows');
    container.replaceChildren();
    const names = featureNames();
    const byName = featuresByName();
    const children = childrenByParent();

    editorState.features.forEach((feature, index) => {
        const row = document.createElement('div');
        // One line a feature: the name and the parent give way when the column is
        // narrow, the rest keeps its width. Only a narrow window wraps the row.
        row.className = 'flex flex-wrap min-[720px]:flex-nowrap items-center gap-2';

        row.appendChild(editorInput(feature.name, 'name',
            (value, input) => renameFeature(feature, value, input), 'w-28 min-w-[4rem] shrink', true));

        if (index === 0) {
            const rootTag = document.createElement('span');
            rootTag.className = 'text-xs text-slate-400 whitespace-nowrap shrink-0';
            rootTag.textContent = 'root';
            row.appendChild(rootTag);
        } else {
            const under = document.createElement('span');
            under.className = 'text-xs text-slate-400 whitespace-nowrap shrink-0';
            under.textContent = 'under';
            row.appendChild(under);

            const parentSelect = editorSelect(
                // Not itself and nothing below it: either would cut the subtree
                // off from the root.
                names.filter((name) => !isDescendantOf(name, feature.name))
                    .map((name) => ({value: name, label: name})),
                feature.parent, (value) => { feature.parent = value; scheduleEditorChange(); },
                'max-w-[10rem] min-w-[4rem] shrink');
            parentSelect.title = feature.parent;
            row.appendChild(parentSelect);

            // Mandatory versus optional is only a choice inside an and-group; in an
            // or-group or an alternative-group the group itself decides.
            const parent = byName[feature.parent];
            if (!parent || groupTagOf(parent) === 'and') {
                row.appendChild(editorSelect([
                    {value: 'mandatory', label: 'mandatory'},
                    {value: 'optional', label: 'optional'}
                ], feature.mandatory ? 'mandatory' : 'optional', (value) => {
                    feature.mandatory = value === 'mandatory';
                    scheduleEditorChange();
                }, 'shrink-0'));
            } else {
                const memberOf = document.createElement('span');
                memberOf.className = 'text-xs text-slate-400 whitespace-nowrap shrink-0';
                memberOf.textContent = groupTagOf(parent) === 'or' ? 'in or-group' : 'in alternative-group';
                row.appendChild(memberOf);
            }
        }

        // Offered on every feature, so a group can be declared before its members
        // exist; it only takes effect once the feature has children.
        const forms = document.createElement('span');
        forms.className = 'text-xs text-slate-400 whitespace-nowrap shrink-0';
        forms.textContent = 'children';
        const childGroup = editorSelect([
            {value: 'and', label: 'and-group'},
            {value: 'or', label: 'or-group'},
            {value: 'alt', label: 'alternative-group'}
        ], groupTagOf(feature), (value) => { feature.childGroup = value; scheduleEditorChange(); }, 'shrink-0');
        childGroup.title = 'What this feature\'s own children make up';
        row.append(forms, childGroup);

        const abstractLabel = document.createElement('label');
        abstractLabel.className = 'inline-flex items-center gap-1 text-xs text-slate-600 whitespace-nowrap shrink-0';
        const abstractBox = document.createElement('input');
        abstractBox.type = 'checkbox';
        abstractBox.checked = feature.abstract;
        abstractBox.addEventListener('change', () => {
            feature.abstract = abstractBox.checked;
            scheduleEditorChange();
        });
        abstractLabel.append(abstractBox, document.createTextNode('abstract'));
        row.appendChild(abstractLabel);

        if (index > 0) {
            row.appendChild(removeButton(() => {
                editorState.features = editorState.features.filter((other) => other !== feature);
                editorState.features.forEach((other) => {
                    if (other.parent === feature.name) {
                        other.parent = editorState.features[0].name;
                    }
                });
                refreshEditor();
            }));
        }

        container.appendChild(row);
    });
}

function renderConstraintRows() {
    const container = document.getElementById('constraint-rows');
    container.replaceChildren();
    const names = featureNames().map((name) => ({value: name, label: name}));

    function refresh(constraint) {
        constraint.rule = constraintRule(constraint.kind, constraint.left, constraint.right);
        constraint.label = constraint.left + ' ' + constraint.kind + ' ' + constraint.right;
        scheduleEditorChange();
    }

    (editorState.constraints || []).forEach((constraint) => {
        const row = document.createElement('div');
        row.className = 'flex flex-wrap items-center gap-2';

        if (constraint.editable) {
            row.appendChild(editorSelect(names, constraint.left,
                (value) => { constraint.left = value; refresh(constraint); }));
            row.appendChild(editorSelect([
                {value: 'requires', label: 'requires'},
                {value: 'excludes', label: 'excludes'}
            ], constraint.kind, (value) => { constraint.kind = value; refresh(constraint); }));
            row.appendChild(editorSelect(names, constraint.right,
                (value) => { constraint.right = value; refresh(constraint); }));
        } else {
            // Anything richer than requires/excludes is kept exactly as written
            // rather than approximated, so the model keeps its meaning.
            const label = document.createElement('span');
            label.className = 'text-xs text-slate-600';
            label.textContent = constraint.label;
            const kept = document.createElement('span');
            kept.className = 'text-xs text-slate-400';
            kept.textContent = '— kept as written';
            row.append(label, kept);
        }

        row.appendChild(removeButton(() => {
            editorState.constraints = editorState.constraints.filter((other) => other !== constraint);
            renderEditor();
            scheduleEditorChange();
        }));

        container.appendChild(row);
    });
}

/** Same name twice needs the expression alongside it to be tellable apart. */
function vertexLabel(event) {
    const duplicated = editorState.events.filter((other) => other.name === event.name).length > 1;
    return duplicated ? event.name + '/' + event.expression : event.name;
}

function renderEventAndEdgeRows() {
    const eventRows = document.getElementById('event-rows');
    const edgeRows = document.getElementById('edge-rows');
    eventRows.replaceChildren();
    edgeRows.replaceChildren();

    const expressionOptions = [];
    featureNames().forEach((name) => {
        expressionOptions.push({value: name, label: name});
        expressionOptions.push({value: '!' + name, label: '!' + name});
    });

    editorState.events.forEach((event) => {
        const row = document.createElement('div');
        row.className = 'flex items-center gap-2';

        row.appendChild(editorInput(event.name, 'event', (value, input) => {
            const name = value.trim();
            if (name !== event.name && vertexExists(name, event.expression, event)) {
                input.value = event.name;
                showEditorRefusal('There is already a vertex ' + name + ' / ' + event.expression
                    + '; the event was left as ' + event.name + '.');
                return;
            }
            event.name = name;
            refreshEditor();
        }, 'min-w-[5rem] flex-1', true));

        const slash = document.createElement('span');
        slash.className = 'text-xs text-slate-400';
        slash.textContent = '/';
        row.appendChild(slash);

        row.appendChild(editorSelect(expressionOptions, event.expression, (value) => {
            if (vertexExists(event.name, value, event)) {
                renderEditor();
                showEditorRefusal('There is already a vertex ' + event.name + ' / ' + value
                    + '; the feature expression was left as ' + event.expression + '.');
                return;
            }
            event.expression = value;
            scheduleEditorChange();
        }, 'max-w-[7rem] min-w-[4rem] shrink'));

        row.appendChild(removeButton(() => {
            editorState.events = editorState.events.filter((other) => other !== event);
            editorState.edges = editorState.edges.filter(
                (edge) => edge.source !== event.id && edge.target !== event.id);
            renderEditor();
            scheduleEditorChange();
        }));

        eventRows.appendChild(row);
    });

    const vertexOptions = [{value: PSEUDO_START, label: PSEUDO_START}]
        .concat(editorState.events.map((event) => ({value: event.id, label: vertexLabel(event)})))
        .concat([{value: PSEUDO_END, label: PSEUDO_END}]);

    editorState.edges.forEach((edge) => {
        // A grid rather than a wrapping row: with long event names (Tesla's
        // "Long Range Rear-Wheel Drive") a wrapping row put the target on the
        // next line, so the list no longer read as source -> target pairs.
        const row = document.createElement('div');
        row.className = 'grid grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)_auto] items-center gap-2';

        row.appendChild(editorSelect(vertexOptions, edge.source,
            (value) => changeEdgeEnd(edge, 'source', value), 'w-full min-w-0'));

        const arrow = document.createElement('span');
        arrow.className = 'text-xs text-slate-400';
        arrow.textContent = '→';
        row.appendChild(arrow);

        row.appendChild(editorSelect(vertexOptions, edge.target,
            (value) => changeEdgeEnd(edge, 'target', value), 'w-full min-w-0'));

        row.appendChild(removeButton(() => {
            editorState.edges = editorState.edges.filter((other) => other !== edge);
            renderEditor();
            scheduleEditorChange();
        }));

        edgeRows.appendChild(row);
    });
}

// A vertex is an event together with its feature expression. The same event
// may appear under different expressions (e2 / F4 and e2 / !F4), but not twice
// under the same one. This is checked where a vertex is edited, not on the
// model as a whole: a model imported with such a repetition stays usable.
function vertexExists(name, expression, except) {
    return editorState.events.some((event) =>
        event !== except && event.name === name && event.expression === expression);
}

function edgeExists(source, target, except) {
    return editorState.edges.some((edge) =>
        edge !== except && edge.source === source && edge.target === target);
}

function editorVertexName(id) {
    const event = editorState.events.filter((candidate) => candidate.id === id)[0];
    return event ? vertexLabel(event) : id;
}

function showEditorRefusal(message) {
    const status = document.getElementById('editor-status');
    status.className = 'px-4 py-3 border-t border-slate-200 text-sm text-red-700';
    status.textContent = message;
}

// An ESG-Fx has at most one edge from one vertex to another: a second one adds
// no behaviour. A row that would repeat an existing edge is put back.
function changeEdgeEnd(edge, end, value) {
    const source = end === 'source' ? value : edge.source;
    const target = end === 'target' ? value : edge.target;
    if (edgeExists(source, target, edge)) {
        renderEditor();
        showEditorRefusal('There is already an edge from ' + editorVertexName(source) + ' to '
            + editorVertexName(target) + '; the edge was left as it was.');
        return;
    }
    edge[end] = value;
    scheduleEditorChange();
}

// A new edge row starts as an edge that is not there yet.
function addEdgeRow() {
    const ids = editorState.events.map((event) => event.id);
    const sources = [PSEUDO_START].concat(ids);
    const targets = [PSEUDO_END].concat(ids);
    for (let s = 0; s < sources.length; s++) {
        for (let t = 0; t < targets.length; t++) {
            if (sources[s] !== targets[t] && !edgeExists(sources[s], targets[t])) {
                editorState.edges.push({source: sources[s], target: targets[t]});
                refreshEditor();
                return;
            }
        }
    }
    showEditorRefusal('Every edge these vertices can have is already drawn.');
}

function renderEditor() {
    renderFeatureEditorRows();
    renderConstraintRows();
    renderEventAndEdgeRows();
}

let editorTimer = null;

function scheduleEditorChange() {
    clearTimeout(editorTimer);
    editorTimer = setTimeout(refreshEditor, VALIDATION_DEBOUNCE_MS);
}

function reportEditorProblems() {
    const status = document.getElementById('editor-status');
    const problems = editorProblems();
    const applyButton = document.getElementById('apply-model');

    if (problems.length) {
        status.className = 'px-4 py-3 border-t border-slate-200 text-sm text-red-700';
        status.textContent = problems[0]
            + (problems.length > 1 ? ' (+' + (problems.length - 1) + ' more)' : '');
        applyButton.disabled = true;
        applyButton.classList.add('opacity-40', 'cursor-not-allowed');
    } else {
        status.className = 'px-4 py-3 border-t border-slate-200 text-sm text-slate-500';
        // The ESG-Fx panel counts vertices, pseudo start and end included; the
        // same number is given here so the two do not seem to disagree.
        const counted = (count, noun) => count + ' ' + noun + (count === 1 ? '' : 's');
        status.textContent = counted(editorState.features.length, 'feature') + ', '
            + counted(editorState.events.length, 'event') + ' ('
            + (editorState.events.length + 2) + ' vertices with [ and ]), '
            + counted(editorState.edges.length, 'edge') + ', '
            + counted((editorState.constraints || []).length, 'constraint')
            + '. Valid — the product panel follows the drawing as you edit.';
        applyButton.disabled = false;
        applyButton.classList.remove('opacity-40', 'cursor-not-allowed');
    }
    return problems.length === 0;
}

async function applyEditorModel() {
    if (!reportEditorProblems()) {
        return;
    }
    const featureModelXml = serializeFeatureModel();
    const esgFxXml = serializeEsgFx();
    lastAppliedSignature = featureModelXml + '\u0000' + esgFxXml;
    await loadUploadedModel(featureModelXml, esgFxXml);
    // loadUploadedModel draws the model the backend parsed; in draw mode the
    // canvas belongs to the editor, so it is put back.
    if (drawMode) {
        renderEditorGraphs();
    }
}

/** Rebuilds editor state from a loaded model, so a bundled example can be edited. */
function editorStateFromPayload(payload) {
    const reserved = ((payload.featureModel && payload.featureModel.nodes) || [])
        .map((node) => node.data.id).filter(isReservedName);
    if (reserved.length) {
        throw new Error(reserved[0] + RESERVED_NAME_ADVICE);
    }
    // The bundled SVM and e-Mail feature models name features with short codes
    // (s, t, f); the readable labels (soda, tea, free) are what the rest of the
    // tool shows. When such a model is opened for editing, carry those readable
    // names into the model itself, so the editor is not left showing the codes.
    // Models whose features are already spelled out (Elevator) have no labels
    // and are untouched.
    const labels = payload.featureLabels || {};
    const rename = (name) =>
        (name && Object.prototype.hasOwnProperty.call(labels, name)) ? labels[name] : name;
    const renameExpression = (expression) => expression
        ? expression.replace(/[A-Za-z_][A-Za-z0-9_]*/g, (token) => rename(token))
        : expression;

    const parentOf = Object.create(null);
    payload.featureModel.edges.forEach((edge) => {
        parentOf[edge.data.target] = edge.data.source;
    });

    // The backend reports the group kind on each child; the editor keeps it on
    // the parent, so it is folded back up here.
    const typeOf = Object.create(null);
    payload.featureModel.nodes.forEach((node) => {
        typeOf[node.data.id] = node.data.type;
    });

    const childGroupOf = Object.create(null);
    payload.featureModel.edges.forEach((edge) => {
        const childType = typeOf[edge.data.target];
        if (childType === 'or' || childType === 'alternative') {
            childGroupOf[edge.data.source] = childType === 'or' ? 'or' : 'alt';
        }
    });

    const features = payload.featureModel.nodes.map((node) => ({
        name: rename(node.data.id),
        parent: rename(parentOf[node.data.id] || ''),
        mandatory: node.data.type === 'root' || node.data.type === 'mandatory',
        abstract: Boolean(node.data.isAbstract),
        childGroup: childGroupOf[node.data.id] || 'and'
    }));

    // Vertex ids carry over from the payload, so edges keep pointing at the same
    // vertex even where two of them share an event name.
    const idOf = Object.create(null);
    const events = [];
    payload.esgFx.nodes.forEach((node) => {
        if (node.data.isPseudoStart) {
            idOf[node.data.id] = PSEUDO_START;
        } else if (node.data.isPseudoEnd) {
            idOf[node.data.id] = PSEUDO_END;
        } else {
            const id = newEventId();
            idOf[node.data.id] = id;
            events.push({id: id, name: node.data.label,
                expression: renameExpression(node.data.featureExpression || '')});
        }
    });

    const seenEdges = new Set();
    const edges = payload.esgFx.edges.map((edge) => ({
        source: idOf[edge.data.source],
        target: idOf[edge.data.target]
    })).filter((edge) => {
        const key = edge.source + '\u0000' + edge.target;
        const repeated = seenEdges.has(key);
        seenEdges.add(key);
        return !repeated;
    });

    // Constraints name features too; rename the variables inside each rule and
    // re-derive its label from the renamed rule so the two stay in step.
    const constraints = constraintsFromXml(payload.featureModelXml).map((constraint) => {
        const renamedRule = constraint.rule.replace(
            /(<var>)([^<]+)(<\/var>)/g, (match, open, name, close) => open + rename(name.trim()) + close);
        let label = constraint.label;
        const reparsed = new DOMParser().parseFromString(renamedRule, 'application/xml');
        const ruleElement = reparsed.getElementsByTagName('rule')[0];
        if (ruleElement) {
            label = describeRule(ruleElement);
        }
        return {rule: renamedRule, label: label, editable: constraint.editable};
    });

    return {
        features: features,
        events: events,
        edges: edges,
        constraints: constraints
    };
}

document.getElementById('add-feature').addEventListener('click', () => {
    addFeatureUnder(editorState.features[0].name);
});

document.getElementById('add-event').addEventListener('click', addEventVertex);

document.getElementById('add-edge').addEventListener('click', addEdgeRow);

document.getElementById('add-constraint').addEventListener('click', () => {
    const names = featureNames();
    if (names.length < 2) {
        return;
    }
    const left = names[names.length - 2];
    const right = names[names.length - 1];
    editorState.constraints = editorState.constraints || [];
    editorState.constraints.push({
        kind: 'requires', left: left, right: right,
        rule: constraintRule('requires', left, right),
        label: left + ' requires ' + right,
        editable: true
    });
    refreshEditor();
});

document.getElementById('sample-size').addEventListener('input', (event) => {
    event.target.dataset.userSet = 'true';
});

// The field's max only stops the arrows; a typed number goes past it. It is
// brought back into range when the field is left, so the limit is seen here
// and not as a refused request.
document.getElementById('sample-size').addEventListener('change', (event) => {
    const input = event.target;
    const ceiling = Number(input.max) || 1;
    const typed = Math.floor(Number(input.value));
    input.value = Math.max(1, Math.min(Number.isFinite(typed) ? typed : 1, ceiling));
    document.getElementById('sample-size-hint').textContent = typed > ceiling
        ? 'At most ' + ceiling.toLocaleString() + ' here.' : '';
});

// ---- Downloading the drawn model -----------------------------------------

// Files of a drawn model are named after its root feature, which is the name
// of the product line: Elevator_FM.xml, Elevator_ESG-Fx.xml.
function editorFileName(suffix) {
    const root = editorState && editorState.features.length ? editorState.features[0].name : '';
    const name = String(root || '').trim().replace(/[^A-Za-z0-9_-]+/g, '');
    return (name ? name + '_' : '') + suffix;
}

function triggerDownload(filename, blob) {
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.click();
    URL.revokeObjectURL(url);
}

function dataUrlToBlob(dataUrl) {
    const [meta, base64] = dataUrl.split(',');
    const mime = meta.match(/:(.*?);/)[1];
    const binary = atob(base64);
    const bytes = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) {
        bytes[i] = binary.charCodeAt(i);
    }
    return new Blob([bytes], {type: mime});
}

function graphFor(which) {
    return which === 'fm' ? featureModelGraph : esgFxGraph;
}

// Browsers refuse canvases past a size limit (Chrome: 32,767 px a side and
// about 268 million pixels; Safari less) and hand back an empty image instead
// of failing. The whole syngo.via ESG-Fx at 2x is past it, so the scale is
// lowered until the image fits these more conservative bounds.
const MAX_IMAGE_SIDE = 16000;
const MAX_IMAGE_PIXELS = 64000000;

// A white background and a 2x scale so the raster reads cleanly: JPG has no
// transparency, and PDF and slides both look better than a screen-resolution
// grab.
function graphImageDataUrl(graph, format) {
    const box = graph.elements().boundingBox();
    const width = Math.max(box.w, 1);
    const height = Math.max(box.h, 1);
    const scale = Math.min(2, MAX_IMAGE_SIDE / width, MAX_IMAGE_SIDE / height,
        Math.sqrt(MAX_IMAGE_PIXELS / (width * height)));
    const options = {full: true, scale: scale, bg: '#ffffff'};
    const dataUrl = format === 'jpg' ? graph.jpg(options) : graph.png(options);
    if (!dataUrl || dataUrl.indexOf('base64,') < 0) {
        throw new Error('the browser could not draw the graph as an image');
    }
    return dataUrl;
}

// PDF pages cannot be larger than 14,400 pt a side, so a large image is
// placed on a page scaled down to fit; the image keeps its full resolution.
const MAX_PDF_PAGE_SIDE = 14400;

function saveGraphImage(which, format) {
    const graph = graphFor(which);
    if (!graph) {
        return;
    }
    const name = which === 'fm' ? 'FeatureModel' : 'ESG-Fx';
    if (format === 'pdf') {
        // JPEG, not PNG: jsPDF embeds a JPEG as it is, but decodes a PNG into
        // one string of raw pixels, which for syngo.via's ESG-Fx (about
        // 12,600 x 20,300 px) is past the browser's string limit.
        const jpg = graphImageDataUrl(graph, 'jpg');
        const image = new Image();
        image.onload = () => {
            // This runs after the caller's try has returned, so errors are
            // reported here or the download would silently not happen.
            try {
                const jsPdf = window.jspdf && window.jspdf.jsPDF;
                if (!jsPdf) {
                    throw new Error('the PDF library did not load');
                }
                const pageScale = Math.min(1, MAX_PDF_PAGE_SIDE / Math.max(image.width, image.height));
                const pageWidth = image.width * pageScale;
                const pageHeight = image.height * pageScale;
                const orientation = pageWidth >= pageHeight ? 'landscape' : 'portrait';
                const pdf = new jsPdf({orientation, unit: 'pt', format: [pageWidth, pageHeight]});
                pdf.addImage(jpg, 'JPEG', 0, 0, pageWidth, pageHeight);
                pdf.save(editorFileName(name + '.pdf'));
            } catch (error) {
                showError('Could not prepare the download: ' + error.message + '.');
            }
        };
        image.onerror = () => showError('Could not prepare the download: the graph image could not be read.');
        image.src = jpg;
        return;
    }
    triggerDownload(editorFileName(name + '.' + format), dataUrlToBlob(graphImageDataUrl(graph, format)));
}

// UVL is written by the server, which also reads it: one translator, so what
// is downloaded here is what an import of it gives back.
async function downloadFeatureModelAsUvl() {
    clearError();
    try {
        const response = await fetch('/api/model/uvl', {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({featureModelXml: serializeFeatureModel()})
        });
        const payload = await response.json();
        if (!response.ok) {
            throw new Error(payload.error || ('Request failed with status ' + response.status));
        }
        triggerDownload(editorFileName('FM.uvl'), new Blob([payload.uvl], {type: 'text/plain;charset=utf-8'}));
    } catch (error) {
        showError('Could not download the model: ' + error.message);
    }
}

document.getElementById('editor-download').addEventListener('change', (event) => {
    const choice = event.target.value;
    event.target.value = '';
    if (!choice) {
        return;
    }
    // A half-drawn model can fail to serialize (no root yet, a feature that is
    // its own ancestor); say so rather than letting the download quietly not
    // happen.
    try {
        if (choice === 'fm-xml') {
            triggerDownload(editorFileName('FM.xml'), new Blob([serializeFeatureModel()],
                {type: 'application/xml;charset=utf-8'}));
            return;
        }
        if (choice === 'fm-uvl') {
            downloadFeatureModelAsUvl();
            return;
        }
        if (choice === 'esg-xml') {
            triggerDownload(editorFileName('ESG-Fx.xml'), new Blob([serializeEsgFx()],
                {type: 'application/xml;charset=utf-8'}));
            return;
        }
        const [which, format] = choice.split('-');
        saveGraphImage(which, format);
    } catch (error) {
        const problems = editorProblems();
        showError('Could not prepare the download: ' + error.message + '.'
            + (problems.length ? ' ' + problems[0] : ''));
    }
});

document.getElementById('apply-model').addEventListener('click', applyEditorModel);

document.getElementById('editor-preset').addEventListener('change', async (event) => {
    const preset = event.target.value;
    event.target.value = '';
    if (!preset) {
        return;
    }
    if (preset === 'minimal') {
        replaceEditorState(minimalModel());
    } else {
        try {
            const response = await fetch('/api/example/' + preset);
            const payload = await response.json();
            if (!response.ok) {
                throw new Error(payload.error || ('Request failed with status ' + response.status));
            }
            replaceEditorState(editorStateFromPayload(payload));
        } catch (error) {
            showError('Could not load the model: ' + error.message);
            return;
        }
    }
    refreshEditor();
});

const ACTIVE_TAB_CLASSES = ['border-slate-900', 'text-slate-900', 'font-medium'];
const IDLE_TAB_CLASSES = ['border-transparent', 'text-slate-500'];

function selectSource(source) {
    document.querySelectorAll('.source-tab').forEach((tab) => {
        const active = tab.dataset.source === source;
        tab.classList.remove(...(active ? IDLE_TAB_CLASSES : ACTIVE_TAB_CLASSES));
        tab.classList.add(...(active ? ACTIVE_TAB_CLASSES : IDLE_TAB_CLASSES));
    });

    document.getElementById('example-picker').classList.toggle('hidden', source !== 'example');
    document.getElementById('editor').classList.toggle('hidden', source !== 'draw');

    setDrawMode(source === 'draw');

    if (source === 'example') {
        loadExample(document.getElementById('example-select').value);
    } else if (source === 'draw') {
        if (!editorState) {
            editorState = minimalModel();
        }
        if (editorBaseline === null) {
            editorBaseline = JSON.stringify(editorState);
        }
        updateHistoryButtons();
        renderEditor();
        reportEditorProblems();
        // Drawn straight away, so the canvas shows the model being edited rather
        // than whichever example was on screen until the apply comes back.
        renderEditorGraphs();
        applyEditorModel();
    }
}

document.querySelectorAll('.source-tab').forEach((tab) => {
    tab.addEventListener('click', () => selectSource(tab.dataset.source));
});

const modelInfo = document.getElementById('model-info');

function toggleModelInfo(open) {
    modelInfo.classList.toggle('hidden', !open);
}

['open-model-info', 'open-model-info-mark'].forEach((id) => {
    document.getElementById(id).addEventListener('click', () => toggleModelInfo(true));
});
document.getElementById('close-model-info').addEventListener('click', () => toggleModelInfo(false));
modelInfo.addEventListener('click', (event) => {
    if (event.target === modelInfo) {
        toggleModelInfo(false);
    }
});

const helpInfo = document.getElementById('help-info');

function toggleHelpInfo(open) {
    helpInfo.classList.toggle('hidden', !open);
}

document.getElementById('open-help').addEventListener('click', () => toggleHelpInfo(true));
// From the help straight to the explanation of the model: one dialog at a time.
document.getElementById('open-model-info-from-help').addEventListener('click', () => {
    toggleHelpInfo(false);
    toggleModelInfo(true);
});
document.getElementById('close-help').addEventListener('click', () => toggleHelpInfo(false));
helpInfo.addEventListener('click', (event) => {
    if (event.target === helpInfo) {
        toggleHelpInfo(false);
    }
});

document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') {
        toggleModelInfo(false);
        toggleHelpInfo(false);
    }
});

// ---------------------------------------------------------------------------
// Drag-and-drop editing
//
// In draw mode the two panels stop being a read-only view of what the backend
// parsed and become the editor's own canvas: they render straight from
// editorState, so a change shows up without a round trip. The form stays the
// place for exact values (names, expressions, relations); the canvas is for
// structure. Both write to the same state, and serialization is untouched.
// ---------------------------------------------------------------------------


function editorFeatureElements() {
    const byName = featuresByName();
    const nodes = editorState.features.filter((feature) => feature.name).map((feature, index) => ({
        data: {
            id: feature.name,
            label: feature.name,
            displayLabel: feature.name,
            engineName: feature.name,
            type: displayTypeOf(feature, index, byName),
            isAbstract: feature.abstract
        }
    }));
    const names = new Set(nodes.map((node) => node.data.id));
    const edges = editorState.features
        .filter((feature) => feature.parent && names.has(feature.parent) && names.has(feature.name))
        .map((feature) => ({
            data: {
                id: feature.parent + '->' + feature.name,
                source: feature.parent,
                target: feature.name
            }
        }));
    return {nodes: nodes, edges: edges};
}

function editorEsgFxElements() {
    const nodes = [{data: {id: PSEUDO_START, label: PSEUDO_START, isPseudoStart: true}}]
        .concat(editorState.events.map((event) => ({
            data: {
                id: event.id,
                label: event.name,
                featureExpression: event.expression
            }
        })))
        .concat([{data: {id: PSEUDO_END, label: PSEUDO_END, isPseudoEnd: true}}]);

    const known = new Set(nodes.map((node) => node.data.id));
    const edges = editorState.edges
        .filter((edge) => known.has(edge.source) && known.has(edge.target))
        .map((edge, index) => ({
            data: {id: 'e' + index, source: edge.source, target: edge.target}
        }));
    return {nodes: nodes, edges: edges};
}

/** Nudges a name that is already taken, so a new node never collides. */
function uniqueName(base, taken) {
    if (taken.indexOf(base) < 0) {
        return base;
    }
    let suffix = 2;
    while (taken.indexOf(base + suffix) >= 0) {
        suffix++;
    }
    return base + suffix;
}

function addFeatureUnder(parentName) {
    const name = uniqueName('F' + (editorState.features.length + 1), featureNames());
    editorState.features.push({
        name: name,
        parent: parentName || editorState.features[0].name,
        mandatory: false,
        abstract: false,
        childGroup: 'and'
    });
    refreshEditor();
}

function addEventVertex() {
    const names = featureNames();
    editorState.events.push({
        id: newEventId(),
        name: uniqueName('e' + (editorState.events.length + 1),
            editorState.events.map((event) => event.name)),
        expression: names.length ? names[names.length - 1] : ''
    });
    refreshEditor();
}

/** Removing a feature hands its children to the root rather than orphaning them. */
function removeFeature(name, keepForLater) {
    if (!editorState.features.length || editorState.features[0].name === name) {
        return;
    }
    editorState.features = editorState.features.filter((feature) => feature.name !== name);
    const rootName = editorState.features[0].name;
    editorState.features.forEach((feature) => {
        if (feature.parent === name) {
            feature.parent = rootName;
        }
    });
    if (!keepForLater) {
        refreshEditor();
    }
}

function addEsgEdge(source, target) {
    const exists = editorState.edges.some(
        (edge) => edge.source === source && edge.target === target);
    if (!exists) {
        editorState.edges.push({source: source, target: target});
    }
    refreshEditor();
}

// Undo and redo for the editor: the rows and both canvases write to the one
// editorState, so a step back is the state as it was before the last change.
// refreshEditor is where every change ends up, so that is where it is recorded.
const EDITOR_HISTORY_LIMIT = 200;
let editorUndoStack = [];
let editorRedoStack = [];
let editorBaseline = null;

// The model without its internal vertex ids, which differ from one load to the
// next: loading the model that is already in the editor is not a change.
function editorContentKey(state) {
    const indexOf = Object.create(null);
    state.events.forEach((event, index) => { indexOf[event.id] = index; });
    const end = (id) => Object.prototype.hasOwnProperty.call(indexOf, id) ? indexOf[id] : id;
    return JSON.stringify([state.features,
        state.events.map((event) => [event.name, event.expression]),
        state.edges.map((edge) => [end(edge.source), end(edge.target)]),
        state.constraints || []]);
}

function replaceEditorState(next) {
    if (!editorState || editorContentKey(next) !== editorContentKey(editorState)) {
        editorState = next;
    }
}

function recordEditorState() {
    const snapshot = JSON.stringify(editorState);
    if (editorBaseline !== null && snapshot !== editorBaseline) {
        editorUndoStack.push(editorBaseline);
        if (editorUndoStack.length > EDITOR_HISTORY_LIMIT) {
            editorUndoStack.shift();
        }
        editorRedoStack = [];
    }
    editorBaseline = snapshot;
    updateHistoryButtons();
}

function updateHistoryButtons() {
    [['editor-undo', editorUndoStack], ['editor-redo', editorRedoStack]].forEach(([id, stack]) => {
        const button = document.getElementById(id);
        button.disabled = stack.length === 0;
        button.classList.toggle('opacity-40', stack.length === 0);
        button.classList.toggle('cursor-not-allowed', stack.length === 0);
    });
}

function stepEditorHistory(from, to) {
    if (!editorState) {
        return;
    }
    // A change still waiting on the typing pause is recorded first, so the
    // step goes back over it and not past it.
    clearTimeout(editorTimer);
    recordEditorState();
    const stack = from === 'undo' ? editorUndoStack : editorRedoStack;
    if (!stack.length) {
        return;
    }
    (to === 'redo' ? editorRedoStack : editorUndoStack).push(editorBaseline);
    editorBaseline = stack.pop();
    editorState = JSON.parse(editorBaseline);
    refreshEditor();
}

function undoEditor() {
    stepEditorHistory('undo', 'redo');
}

function redoEditor() {
    stepEditorHistory('redo', 'undo');
}

/** Re-renders form, canvas and problem report from the current state. */
function refreshEditor() {
    if (editorState.features.length) {
        editorState.features[0].parent = '';
    }
    recordEditorState();
    renderEditor();
    const valid = reportEditorProblems();
    if (drawMode) {
        renderEditorGraphs();
        // Keep the product panel in step with the drawing: the moment the model
        // is valid, apply it so the features, mandatory locks, constraints and
        // configuration count on the right reflect what was drawn. An invalid
        // model cannot apply, and the message under the editor says why.
        if (valid) {
            autoApplyEditor();
        }
    }
}

// Applies the drawn model when it has actually changed since the last apply, so
// ordinary edits sync the product panel without a redundant round trip (which
// would also clear the product selections for no reason).
function autoApplyEditor() {
    const signature = serializeFeatureModel() + '\u0000' + serializeEsgFx();
    if (signature !== lastAppliedSignature) {
        applyEditorModel();
    }
}

function attachFeatureEditing(graph) {
    graph.on('dbltap', (event) => {
        if (event.target === graph) {
            addFeatureUnder(editorState.features[0].name);
        }
    });

    // Dropping a feature on top of another reparents it. Cytoscape has no notion
    // of that on its own, so the drop target is whatever node the dragged one
    // was released over.
    graph.on('dragfree', 'node', (event) => {
        const dragged = event.target;
        const feature = editorState.features.filter((f) => f.name === dragged.id())[0];
        if (!feature || feature === editorState.features[0]) {
            renderEditorGraphs();
            return;
        }

        const position = dragged.position();
        const target = graph.nodes().filter((node) => {
            if (node.id() === dragged.id()) {
                return false;
            }
            const box = node.boundingBox();
            return position.x >= box.x1 && position.x <= box.x2
                && position.y >= box.y1 && position.y <= box.y2;
        })[0];

        // Reparenting under one's own descendant would detach the subtree.
        if (target && !isDescendantOf(target.id(), feature.name)) {
            feature.parent = target.id();
            refreshEditor();
        } else {
            renderEditorGraphs();
        }
    });
}

function isDescendantOf(candidate, ancestor) {
    let current = candidate;
    const seen = new Set();
    while (current && !seen.has(current)) {
        if (current === ancestor) {
            return true;
        }
        seen.add(current);
        const feature = editorState.features.filter((f) => f.name === current)[0];
        current = feature ? feature.parent : null;
    }
    return false;
}

const GHOST_NODE_ID = '__connect_ghost';
const GHOST_EDGE_ID = '__connect_ghost_edge';

// The pseudo start has nothing before it and the pseudo end nothing after it,
// and a self-loop is not an event following itself.
function canConnect(sourceId, targetId) {
    return sourceId !== targetId && targetId !== PSEUDO_START && sourceId !== PSEUDO_END;
}

/** The real node under a point, ignoring the drag's own scaffolding. */
function nodeAt(graph, position, excludeIds) {
    return graph.nodes().filter((node) => {
        if (excludeIds.indexOf(node.id()) >= 0) {
            return false;
        }
        const box = node.boundingBox();
        return position.x >= box.x1 && position.x <= box.x2
            && position.y >= box.y1 && position.y <= box.y2;
    })[0];
}

// Drag-to-connect, written directly rather than through the edgehandles
// extension: its browser bundle expects two lodash helpers as externals and
// silently fails to register without them. Vertices are positioned by the
// layout rather than by hand, so every drag on this canvas means "connect".
function attachEsgFxEditing(graph) {
    graph.autoungrabify(true);

    let connectSource = null;

    function clearGesture() {
        graph.getElementById(GHOST_EDGE_ID).remove();
        graph.getElementById(GHOST_NODE_ID).remove();
        connectSource = null;
    }

    graph.on('dbltap', (event) => {
        if (event.target === graph) {
            addEventVertex();
        }
    });

    graph.on('mousedown', 'node', (event) => {
        const node = event.target;
        if (node.id() === PSEUDO_END) {
            return;
        }
        connectSource = node;
        graph.add([
            {group: 'nodes', data: {id: GHOST_NODE_ID}, position: Object.assign({}, event.position),
                classes: 'connect-ghost', selectable: false, grabbable: false},
            {group: 'edges', data: {id: GHOST_EDGE_ID, source: node.id(), target: GHOST_NODE_ID},
                classes: 'connect-ghost-edge', selectable: false}
        ]);
    });

    graph.on('mousemove', (event) => {
        if (!connectSource) {
            return;
        }
        const ghost = graph.getElementById(GHOST_NODE_ID);
        if (ghost.nonempty()) {
            ghost.position(event.position);
        }
    });

    graph.on('mouseup', (event) => {
        if (!connectSource) {
            return;
        }
        const source = connectSource;
        const position = event.position;
        clearGesture();

        const target = nodeAt(graph, position, [GHOST_NODE_ID, source.id()]);
        if (target && canConnect(source.id(), target.id())) {
            addEsgEdge(source.id(), target.id());
            return;
        }
        // Released on the vertex it started from: a click, not a connection.
        // The connect gesture takes the press that would otherwise select the
        // vertex, so the selection is made here; without it a vertex could not
        // be picked for "Delete selected".
        const box = source.boundingBox();
        if (position.x >= box.x1 && position.x <= box.x2
                && position.y >= box.y1 && position.y <= box.y2) {
            // After the library has finished with this release: it treats
            // it as a click on the empty canvas and clears the selection.
            setTimeout(() => {
                graph.elements().unselect();
                source.select();
                updateDeleteButtons();
            }, 0);
        }
    });

    // A drag released outside the canvas would otherwise leave the ghost behind.
    graph.on('mouseout', (event) => {
        if (connectSource && event.target === graph) {
            clearGesture();
        }
    });
}

function selectionOf(graph) {
    return graph.$(':selected');
}

function updateDeleteButtons() {
    const featureSelected = featureModelGraph ? selectionOf(featureModelGraph).length > 0 : false;
    const esgSelected = esgFxGraph ? selectionOf(esgFxGraph).length > 0 : false;
    document.getElementById('delete-feature-selection').disabled = !featureSelected;
    document.getElementById('delete-esg-selection').disabled = !esgSelected;
    [['delete-feature-selection', featureSelected], ['delete-esg-selection', esgSelected]]
        .forEach(([id, enabled]) => {
            const button = document.getElementById(id);
            button.classList.toggle('opacity-40', !enabled);
            button.classList.toggle('cursor-not-allowed', !enabled);
        });
}

function deleteEsgSelection() {
    if (!esgFxGraph) {
        return;
    }
    const selected = selectionOf(esgFxGraph);
    selected.filter('edge').forEach((edge) => {
        editorState.edges = editorState.edges.filter(
            (candidate) => !(candidate.source === edge.source().id()
                && candidate.target === edge.target().id()));
    });
    selected.filter('node').forEach((node) => {
        if (node.id() !== PSEUDO_START && node.id() !== PSEUDO_END) {
            editorState.events = editorState.events.filter((event) => event.id !== node.id());
            editorState.edges = editorState.edges.filter(
                (edge) => edge.source !== node.id() && edge.target !== node.id());
        }
    });
    refreshEditor();
}

function deleteFeatureSelection() {
    if (!featureModelGraph) {
        return;
    }
    // One refresh for the whole selection, so that it is one step to undo.
    selectionOf(featureModelGraph).filter('node').forEach((node) => removeFeature(node.id(), true));
    refreshEditor();
}

const editorGraphStyle = featureModelStyle.concat([
    {selector: 'node:selected', style: {'border-width': 4, 'border-color': '#ea580c', 'border-opacity': 1}},
    {selector: 'edge:selected', style: {'line-color': '#ea580c', 'width': 3}},
    {selector: '.connect-ghost', style: {'width': 1, 'height': 1, 'opacity': 0, 'label': ''}},
    {selector: '.connect-ghost-edge', style: {
        'line-color': '#ea580c', 'target-arrow-color': '#ea580c', 'width': 3, 'line-style': 'dashed'
    }}
]);

const editorEsgStyle = esgFxStyle.concat([
    {selector: 'node:selected', style: {'border-width': 4, 'border-color': '#ea580c', 'border-opacity': 1}},
    {selector: 'edge:selected', style: {'line-color': '#ea580c', 'target-arrow-color': '#ea580c', 'width': 3}},
    {selector: '.connect-ghost', style: {'width': 1, 'height': 1, 'opacity': 0, 'label': ''}},
    {selector: '.connect-ghost-edge', style: {
        'line-color': '#ea580c', 'target-arrow-color': '#ea580c', 'width': 3, 'line-style': 'dashed'
    }}
]);

function renderEditorGraphs() {
    if (featureModelGraph) {
        featureModelGraph.destroy();
    }
    if (esgFxGraph) {
        esgFxGraph.destroy();
    }

    featureModelGraph = buildGraph('feature-model', editorFeatureElements(), editorGraphStyle, 'TB');
    esgFxGraph = buildGraph('esg-fx', editorEsgFxElements(), editorEsgStyle, 'LR');

    attachFeatureEditing(featureModelGraph);
    attachEsgFxEditing(esgFxGraph);

    [featureModelGraph, esgFxGraph].forEach((graph) => {
        graph.on('select unselect', updateDeleteButtons);
    });

    esgFxGraph.on('mouseover', 'node', (event) => {
        const data = event.target.data();
        if (data.isPseudoStart || data.isPseudoEnd) {
            showTooltip(data.isPseudoStart ? 'pseudo start vertex' : 'pseudo end vertex', event);
            return;
        }
        showTooltip(data.label + ' — ' + (expandExpression(data.featureExpression) || 'no feature expression'), event);
    });
    esgFxGraph.on('mouseout', 'node', hideTooltip);

    updateDeleteButtons();
}

function setDrawMode(enabled) {
    drawMode = enabled;
    DRAW_HINT_IDS.forEach((id) => document.getElementById(id).classList.toggle('hidden', !enabled));
    DELETE_BUTTON_IDS.forEach((id) => document.getElementById(id).classList.toggle('hidden', !enabled));
    if (enabled) {
        updateDeleteButtons();
    }
}

document.getElementById('delete-feature-selection').addEventListener('click', deleteFeatureSelection);
document.getElementById('delete-esg-selection').addEventListener('click', deleteEsgSelection);

document.getElementById('editor-undo').addEventListener('click', undoEditor);
document.getElementById('editor-redo').addEventListener('click', redoEditor);

// Ctrl/Cmd+Z and Ctrl/Cmd+Shift+Z (or Ctrl+Y). Inside a text field the keys
// keep their usual meaning there.
document.addEventListener('keydown', (event) => {
    if (!drawMode || !(event.ctrlKey || event.metaKey)) {
        return;
    }
    const key = event.key.toLowerCase();
    if (key !== 'z' && key !== 'y') {
        return;
    }
    const tag = document.activeElement ? document.activeElement.tagName : '';
    if (tag === 'INPUT' || tag === 'TEXTAREA') {
        return;
    }
    event.preventDefault();
    if (key === 'y' || event.shiftKey) {
        redoEditor();
    } else {
        undoEditor();
    }
});

document.addEventListener('keydown', (event) => {
    if (!drawMode || (event.key !== 'Delete' && event.key !== 'Backspace')) {
        return;
    }
    // Backspace inside a text field means backspace, not delete-node.
    const tag = document.activeElement ? document.activeElement.tagName : '';
    if (tag === 'INPUT' || tag === 'SELECT' || tag === 'TEXTAREA') {
        return;
    }
    event.preventDefault();
    deleteEsgSelection();
    deleteFeatureSelection();
});

// The first model is loaded once the listeners above are in place.
// It sits last so it cannot reach a `let` or `const` further down the file,
// which would throw and take every listener after it with it.
//
// The tabs read draw, then case studies. A first visit is most useful looking
// at a worked model, so a case study is what loads.
selectSource('example');
