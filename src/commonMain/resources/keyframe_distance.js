function keyframeLabel(filename) {
    return filename.replace(/([^/])\.json$/i, "$1");
}

/* Look inspector's distance panel. The server supplies one dissimilarity matrix for every view. */
function createKeyframeDistancePanel({ request, choose, format, escape }) {
    const panel = document.createElement("section");
    panel.className = "kb-distance";
    panel.innerHTML = `
        <div class="kb-distance-view" role="group" aria-label="Distance view">
            <button class="kb-btn" type="button" data-view="graph" aria-pressed="true">Neighbours</button>
            <button class="kb-btn" type="button" data-view="tsne" aria-pressed="false">3D map</button>
            <button class="kb-btn" type="button" data-view="tree" aria-pressed="false">Families</button>
            <button class="kb-btn kb-distance-frame" type="button">Frame all</button>
        </div>
        <details class="kb-distance-controls">
            <summary>Filters and weights</summary>
            <form>
                <label>Schema <select name="schema"></select></label>
                <label>Name regex <input name="namePattern" type="text" spellcheck="false"></label>
                <label>Changed lane regex <input name="changedLanePattern" type="text" spellcheck="false"></label>
                <label>Numeric scale <select name="scale"><option value="standardized">Z-score</option><option value="raw">Raw units</option></select></label>
                <label>Source scale <select name="sourceScale"><option value="normalized">Fraction of tokens</option><option value="raw">Edit count</option></select></label>
                <label>Numeric <input name="numericWeight" type="number" min="0" max="1000" step="any" value="1" required></label>
                <label>Source <input name="sourceWeight" type="number" min="0" max="1000" step="any" value="1" required></label>
                <label>Other <input name="otherWeight" type="number" min="0" max="1000" step="any" value="1" required></label>
                <button class="kb-btn" type="submit">Measure</button>
            </form>
        </details>
        <div class="kb-distance-status" role="status"></div>
        <div class="kb-distance-schemas"></div>
        <div class="kb-distance-workspace">
            <div class="kb-distance-scene">
                <div class="kb-distance-group" hidden>
                    <label><input name="schemaGroups" type="checkbox" checked> Separate trees by schema</label>
                    <label>Families <input name="familyCount" type="range" min="1" max="1" value="8"><output></output></label>
                </div>
                <div class="kb-distance-plot">
                    <canvas aria-label="Look distance plot"></canvas>
                </div>
                <div class="kb-distance-families" aria-label="Families" hidden></div>
            </div>
            <div class="kb-distance-neighbours">
                <div class="kb-distance-ranking" aria-label="Nearest looks"></div>
                <div class="kb-distance-inspect">
                    <span class="kb-distance-name"></span>
                    <button class="kb-btn kb-distance-center" type="button">Use as reference</button>
                </div>
                <div class="kb-distance-breakdown"></div>
            </div>
        </div>`;
    const form = panel.querySelector("form");
    const filtersSummary = panel.querySelector(".kb-distance-controls summary");
    const views = [...panel.querySelectorAll("[data-view]")];
    const frame = panel.querySelector(".kb-distance-frame");
    const group = panel.querySelector(".kb-distance-group");
    const message = panel.querySelector(".kb-distance-status");
    const schemaLegend = panel.querySelector(".kb-distance-schemas");
    const plot = panel.querySelector(".kb-distance-plot");
    const canvas = panel.querySelector("canvas");
    const comparison = panel.querySelector(".kb-distance-neighbours");
    const ranking = comparison.querySelector(".kb-distance-ranking");
    const name = comparison.querySelector(".kb-distance-name");
    const center = comparison.querySelector(".kb-distance-center");
    const familyList = panel.querySelector(".kb-distance-families");
    const familyCount = group.querySelector("[name=familyCount]");
    const schemaGroups = group.querySelector("[name=schemaGroups]");
    const familyCountOutput = group.querySelector("output");
    const breakdown = panel.querySelector(".kb-distance-breakdown");
    const context = canvas.getContext("2d");
    const colors = ["#79c5ee", "#ddad76", "#b7a3e2", "#a0c88e", "#ee93a1", "#86c7c3"];
    let files = new Map();
    let collection = null;
    let reference = null;
    let requestNumber = 0;
    let result = null;
    let graph = null;
    let tree = null;
    let hits = [];
    let hover = null;
    let drag = null;
    let pitch = 0.32;
    let yaw = 0.44;
    let projected = false;
    let view = "graph";
    let inspected = null;
    let familyTarget = 8;
    let frontier = new Set();
    let zoom = 1;
    let panX = 0;
    let panY = 0;

    function sync(nextCollection, nextReference) {
        if (collection !== nextCollection) {
            const select = form.elements.schema;
            const prior = select.value;
            select.replaceChildren(new Option("All", ""), ...nextCollection.schemaVersions.map(v => new Option(String(v), String(v))));
            if ([...select.options].some(option => option.value === prior)) select.value = prior;
            files = new Map(nextCollection.files.map(file => [file.id, file]));
        } else if (reference === nextReference) {
            return;
        }
        collection = nextCollection;
        reference = nextReference;
        void measure();
    }

    async function measure() {
        const number = ++requestNumber;
        if (!form.reportValidity()) return;
        const os = form.elements;
        const distance = {
            schema: os.schema.value === "" ? null : Number(os.schema.value),
            namePattern: os.namePattern.value,
            changedLanePattern: os.changedLanePattern.value,
            standardize: os.scale.value === "standardized",
            normalizeSource: os.sourceScale.value === "normalized",
            numericWeight: os.numericWeight.valueAsNumber,
            sourceWeight: os.sourceWeight.valueAsNumber,
            otherWeight: os.otherWeight.valueAsNumber,
            project: view === "tsne"
        };
        const filters = Number(distance.schema !== null) + Number(!!distance.namePattern) + Number(!!distance.changedLanePattern);
        filtersSummary.textContent = filters ? `Filters and weights · ${filters} active` : "Filters and weights";
        result = null;
        message.textContent = "Measuring looks…";
        plot.hidden = comparison.hidden = schemaLegend.hidden = familyList.hidden = true;
        try {
            const reply = await request("distance", {fileId: reference, distance});
            if (number !== requestNumber) return;
            if (view === "tsne" && !distance.project) {
                void measure();
                return;
            }
            result = reply.result;
            projected = distance.project;
            graph = tree = hover = null;
            const sorted = [...result.neighbours].sort((a, b) => atCenter(a.id) - atCenter(b.id));
            if (!sorted.some(item => item.id === inspected)) inspected = sorted[0]?.id ?? null;
            ranking.innerHTML = sorted.map(({id}) =>
                `<button type="button" data-look="${id}" title="${escape(files.get(id).relative)}">
                    <span>${escape(labelFor(id))}</span><span>${escape(format(atCenter(id)))}</span>
                </button>`).join("");
            comparison.hidden = sorted.length === 0;
            inspect(inspected, true);
            show();
        } catch (error) {
            if (number !== requestNumber) return;
            result = null;
            message.textContent = error.message || String(error);
        }
    }

    function labelFor(id) {
        return keyframeLabel(files.get(id).relative);
    }

    function atCenter(id) {
        return result.matrix[result.ids.indexOf(result.centerId)][result.ids.indexOf(id)];
    }

    function inspect(id, reveal = false) {
        const neighbour = result?.neighbours.find(item => item.id === id);
        if (!neighbour) return;
        inspected = id;
        for (const button of ranking.querySelectorAll("[data-look]")) {
            const active = Number(button.dataset.look) === id;
            button.setAttribute("aria-pressed", String(active));
            if (active && reveal && button.offsetHeight) {
                const row = button.getBoundingClientRect();
                const list = ranking.getBoundingClientRect();
                if (row.top < list.top) ranking.scrollTop += row.top - list.top;
                if (row.bottom > list.bottom) ranking.scrollTop += row.bottom - list.bottom;
            }
        }
        name.textContent = labelFor(id);
        name.title = files.get(id).relative;
        breakdown.innerHTML = neighbour.lanes.length
            ? `<ul>${neighbour.lanes.map(lane =>
                `<li><span>${escape(lane.name)}</span><span>${escape(lane.kind)}</span><span>${escape(format(lane.distance))}</span></li>`).join("")}</ul>`
            : "No lanes contribute at these weights.";
        draw();
    }

    function frameAll() {
        zoom = 1;
        panX = panY = 0;
        draw();
    }

    function show() {
        panel.dataset.view = view;
        group.hidden = view !== "tree";
        frame.hidden = view === "tree";
        familyList.hidden = view !== "tree" || !result?.ids.length;
        if (!result) return;
        if (view === "tree" && result.ids.length) updateFamilies();
        const {ids, centerId, referenceId, coordinates} = result;
        const schemas = [...new Set(ids.map(id => files.get(id).schemaVersion))];
        schemaLegend.hidden = schemas.length < 2;
        schemaLegend.innerHTML = schemas.map(schema => {
            const index = collection.schemaVersions.indexOf(schema);
            return `<span style="color:${colors[index % colors.length]}">● Schema ${schema}</span>`;
        }).join(" · ");
        plot.hidden = ids.length === 0 || (view === "tsne" && !coordinates);
        if (!ids.length) {
            message.textContent = "No looks match the filters.";
        } else if (view === "tsne" && !coordinates) {
            message.textContent = "3D t-SNE needs four or more looks and at least one nonzero distance.";
        } else {
            const referenceInfo = referenceId !== null && centerId !== referenceId
                ? ` · reference ${labelFor(referenceId)} is outside the filter` : "";
            if (view === "graph") graph ??= arrangeLookGraph(result.matrix, ids.indexOf(centerId));
            const help = view === "tsne" ? " · drag to orbit" : view === "tree" ? " · average linkage" :
                ` · ${graph.edges.length} ${graph.edges.length === 1 ? "link" : "links"} · double-click a look to re-center`;
            message.textContent = `${ids.length} looks · center ${labelFor(centerId)}${referenceInfo}${help}`;
            draw();
        }
    }

    function draw() {
        if (!result || plot.hidden) return;
        const width = plot.clientWidth;
        if (!width) return;
        const height = view === "tree" ? Math.max(160, 34 + result.ids.length * 18) : 300;
        const ratio = window.devicePixelRatio || 1;
        if (canvas.width !== Math.round(width * ratio) || canvas.height !== Math.round(height * ratio)) {
            canvas.width = Math.round(width * ratio);
            canvas.height = Math.round(height * ratio);
            canvas.style.height = `${height}px`;
        }
        context.setTransform(ratio, 0, 0, ratio, 0, 0);
        context.clearRect(0, 0, width, height);
        context.font = "11px " + getComputedStyle(canvas).fontFamily;
        context.textBaseline = "middle";
        hits = [];
        if (view === "tree") drawTree(width);
        else if (view === "tsne") drawProjection(width, height);
        else drawGraph(width, height);
    }

    function color(index) {
        const schema = files.get(result.ids[index]).schemaVersion;
        return colors[collection.schemaVersions.indexOf(schema) % colors.length];
    }

    function line(x1, y1, x2, y2, style = "#41474c") {
        context.strokeStyle = style;
        context.beginPath();
        context.moveTo(x1, y1);
        context.lineTo(x2, y2);
        context.stroke();
    }

    function point(index, x, y, radius, label = false, right = false) {
        const id = result.ids[index];
        const focused = id === result.centerId;
        context.fillStyle = focused ? "#ef9f27" : color(index);
        context.beginPath();
        context.arc(x, y, radius + (focused ? 2 : 0), 0, Math.PI * 2);
        context.fill();
        if (id === inspected && !focused) {
            context.strokeStyle = "#ef9f27";
            context.stroke();
        }
        if (label || focused || id === hover || id === inspected) {
            context.fillStyle = focused ? "#ef9f27" : "#dedede";
            context.textAlign = right || x < canvas.clientWidth * 0.63 ? "left" : "right";
            const offset = context.textAlign === "left" ? radius + 5 : -radius - 5;
            context.fillText(labelFor(id), x + offset, y, canvas.clientWidth * 0.45);
        }
        hits.push({id, x, y, radius: radius + 7});
    }

    function drawGraph(width, height) {
        if (!graph) return;
        const extent = Math.max(1, ...graph.positions.map(p => Math.hypot(p.x, p.y)));
        const size = Math.min(width * 0.46, height * 0.42) / extent * zoom;
        const positions = graph.positions.map(p => ({x: width / 2 + panX + p.x * size, y: height / 2 + panY + p.y * size}));
        const active = result.ids.indexOf(hover ?? inspected);
        for (const [i, j] of graph.edges) {
            const a = positions[i], b = positions[j];
            const emphasized = i === active || j === active;
            line(a.x, a.y, b.x, b.y, emphasized ? "#8a929c" : "#343b43");
        }
        positions.forEach((p, i) => point(i, p.x, p.y, 4));
    }

    function drawProjection(width, height) {
        const coordinates = result.coordinates;
        if (!coordinates) return;
        const extent = Math.max(1e-6, ...coordinates.map(p => Math.hypot(...p)));
        const size = Math.min(width, height) * 0.42 / extent * zoom;
        const sinY = Math.sin(yaw), cosY = Math.cos(yaw), sinP = Math.sin(pitch), cosP = Math.cos(pitch);
        const points = coordinates.map(([x, y, z], i) => {
            const side = x * cosY - z * sinY;
            const depth = x * sinY + z * cosY;
            return {i, x: width / 2 + panX + side * size, y: height / 2 + panY + (y * cosP - depth * sinP) * size,
                depth: (y * sinP + depth * cosP) / extent};
        }).sort((a, b) => a.depth - b.depth);
        points.forEach(p => point(p.i, p.x, p.y, 4 + 1.5 * p.depth));
    }

    function updateFamilies() {
        if (!tree) {
            const groups = new Map();
            result.ids.forEach((id, index) => {
                const schema = schemaGroups.checked ? files.get(id).schemaVersion : null;
                if (!groups.has(schema)) groups.set(schema, []);
                groups.get(schema).push(index);
            });
            tree = [...groups.values()].map(indices => clusterLooks(result.matrix, indices));
        }
        familyCount.min = String(tree.length);
        familyCount.max = String(result.ids.length);
        familyCount.value = String(Math.min(result.ids.length, Math.max(tree.length, familyTarget)));
        const groups = cutLookFamilies(tree, familyCount.valueAsNumber);
        frontier = new Set(groups);
        familyCountOutput.value = String(groups.length);
        familyList.innerHTML = groups.map(node => {
            const members = lookFamilyLeaves(node);
            const schemas = new Set(members.map(i => files.get(result.ids[i]).schemaVersion));
            const schema = schemas.size === 1 ? `Schema ${[...schemas][0]} · ` : "";
            const chips = members.map(i => {
                const id = result.ids[i];
                return `<button class="kb-btn" type="button" data-look="${id}" title="${escape(files.get(id).relative)}">${escape(labelFor(id))}</button>`;
            }).join("");
            return `<details class="kb-distance-family"${members.includes(result.ids.indexOf(inspected)) ? " open" : ""}>
                <summary>${schema}${members.length} ${members.length === 1 ? "look" : "looks"} · joins at ${escape(format(node.height))}</summary>
                <div>${chips}</div>
            </details>`;
        }).join("");
    }

    function drawTree(width) {
        const maxHeight = Math.max(...tree.map(root => root.height));
        const leafX = width * 0.54;
        let nextY = 20;
        function branch(node) {
            if (!node.children) {
                const y = nextY;
                nextY += 18;
                point(node.index, leafX, y, 3, true, true);
                return {x: leafX, y};
            }
            const [a, b] = node.children.map(branch);
            const x = leafX - (leafX - 14) * node.height / (maxHeight || 1);
            line(x, a.y, a.x, a.y);
            line(x, b.y, b.x, b.y);
            line(x, a.y, x, b.y);
            const y = (a.y + b.y) / 2;
            if (frontier.has(node)) {
                context.fillStyle = "#ef9f27";
                context.fillRect(x - 2, y - 2, 4, 4);
            }
            return {x, y};
        }
        tree.forEach(branch);
        context.fillStyle = "#aaa";
        context.textAlign = "left";
        context.fillText(format(maxHeight), 14, nextY + 1);
        context.fillText("0", leafX, nextY + 1);
    }

    form.addEventListener("submit", event => {
        event.preventDefault();
        void measure();
    });
    for (const button of views) button.addEventListener("click", () => {
        if (view === button.dataset.view) return;
        view = button.dataset.view;
        for (const option of views) option.setAttribute("aria-pressed", String(option === button));
        zoom = 1;
        panX = panY = 0;
        if (view === "tsne" && !projected) void measure();
        else show();
    });
    frame.addEventListener("click", frameAll);
    schemaGroups.addEventListener("change", () => { tree = null; show(); });
    familyCount.addEventListener("input", () => { familyTarget = familyCount.valueAsNumber; updateFamilies(); draw(); });
    for (const list of [ranking, familyList]) list.addEventListener("click", event => {
        const button = event.target.closest("[data-look]");
        if (button) inspect(Number(button.dataset.look), list === familyList);
    });
    center.addEventListener("click", () => {
        if (inspected == null) return;
        frameAll();
        choose(inspected, false);
    });
    const observer = new ResizeObserver(draw);
    observer.observe(plot);

    function hit(event) {
        const rect = canvas.getBoundingClientRect();
        const x = event.clientX - rect.left, y = event.clientY - rect.top;
        return [...hits].reverse().find(p => Math.hypot(x - p.x, y - p.y) <= p.radius)?.id ?? null;
    }

    canvas.addEventListener("pointerdown", event => {
        if (view === "tree" && event.button !== 0) return;
        drag = {x: event.clientX, y: event.clientY, moved: false, pan: event.button === 2};
        canvas.setPointerCapture(event.pointerId);
    });
    canvas.addEventListener("pointermove", event => {
        if (drag && (drag.pan || view === "tsne")) {
            const dx = event.clientX - drag.x, dy = event.clientY - drag.y;
            if (!drag.moved && Math.hypot(dx, dy) < 3) return;
            if (drag.pan) { panX += dx; panY += dy; }
            else { yaw += dx / 120; pitch += dy / 120; }
            drag.x = event.clientX;
            drag.y = event.clientY;
            drag.moved = true;
            draw();
        } else {
            const id = hit(event);
            if (hover !== id) {
                hover = id;
                canvas.title = id == null ? "" : `${files.get(id).relative} · schema ${files.get(id).schemaVersion}`;
                draw();
            }
        }
    });
    canvas.addEventListener("pointerleave", () => { hover = null; draw(); });
    canvas.addEventListener("pointercancel", () => { drag = null; });
    canvas.addEventListener("pointerup", event => {
        const id = hit(event);
        if (!drag?.moved && event.button === 0 && id != null) {
            if (event.shiftKey) choose(id, true);
            else inspect(id, true);
        }
        drag = null;
    });
    canvas.addEventListener("dblclick", event => {
        const id = hit(event);
        if (id == null) return;
        frameAll();
        choose(id, false);
    });
    canvas.addEventListener("contextmenu", event => {
        if (view !== "tree") event.preventDefault();
    });
    canvas.addEventListener("wheel", event => {
        if (view === "tree") return;
        event.preventDefault();
        zoom = Math.min(6, Math.max(0.5, zoom * Math.exp(-event.deltaY / 500)));
        draw();
    }, {passive: false});
    return {panel, sync, dispose() {
        requestNumber++;
        observer.disconnect();
        panel.remove();
    }};
}

function connectedLookEdges(matrix, center) {
    const n = matrix.length;
    // Prim's tree gives the minimum distance cutoff at which every look is reachable.
    const edges = [];
    const connected = new Set([center]);
    const treeNeighbours = matrix.map(() => new Set());
    const distance = [...matrix[center]];
    const parent = Array(n).fill(center);
    let cutoff = 0;
    while (connected.size < n) {
        let next = -1;
        for (let i = 0; i < n; i++) {
            if (!connected.has(i) && (next < 0 || distance[i] < distance[next])) next = i;
        }
        const from = parent[next];
        edges.push([from, next]);
        treeNeighbours[from].add(next);
        treeNeighbours[next].add(from);
        cutoff = Math.max(cutoff, distance[next]);
        connected.add(next);
        for (let i = 0; i < n; i++) {
            if (!connected.has(i) && matrix[next][i] < distance[i]) {
                distance[i] = matrix[next][i];
                parent[i] = next;
            }
        }
    }

    // Add a local shortcut only when both endpoints choose it. An outlying look can raise
    // the connectivity cutoff, but the extra degree per look remains at most one.
    const closest = matrix.map((row, i) => {
        let next = -1;
        for (let j = 0; j < n; j++) {
            if (i === j || treeNeighbours[i].has(j) || row[j] > cutoff) continue;
            if (next < 0 || row[j] < row[next]) next = j;
        }
        return next;
    });
    closest.forEach((j, i) => {
        if (j > i && closest[j] === i) edges.push([i, j]);
    });
    return edges;
}

function arrangeLookGraph(matrix, center) {
    const n = matrix.length;
    const edges = connectedLookEdges(matrix, center);
    const upper = Math.max(...matrix[center]) || 1;
    const globalUpper = Math.max(...matrix.map(row => Math.max(...row))) || 1;
    const targets = matrix[center].map(distance => 0.12 + 0.88 * Math.sqrt(distance / upper));
    const positions = targets.map((r, i) => ({
        x: i === center ? 0 : r * Math.cos(i * 2.39996),
        y: i === center ? 0 : r * Math.sin(i * 2.39996)
    }));
    for (let step = 0; step < 75; step++) {
        const force = positions.map(() => ({x: 0, y: 0}));
        function between(i, j, magnitude) {
            const dx = positions[j].x - positions[i].x, dy = positions[j].y - positions[i].y;
            const d = Math.max(1e-6, Math.hypot(dx, dy));
            const f = magnitude(d) / d;
            force[i].x += dx * f;
            force[i].y += dy * f;
            force[j].x -= dx * f;
            force[j].y -= dy * f;
        }
        for (let i = 0; i < n; i++) {
            for (let j = i + 1; j < n; j++) {
                between(i, j, d => -0.0015 / (d * d + 0.015));
            }
            if (i !== center) between(center, i, d => (d - targets[i]) * 0.8);
        }
        for (const [i, j] of edges) {
            if (i === center || j === center) continue;
            between(i, j, d => (d - (0.12 + Math.sqrt(matrix[i][j] / globalUpper) * 0.4)) * 0.13);
        }
        const rate = 0.14 * (1 - step / 85);
        positions.forEach((p, i) => {
            if (i === center) return;
            p.x += force[i].x * rate;
            p.y += force[i].y * rate;
        });
    }
    return {positions, edges};
}

function clusterLooks(matrix, indices) {
    const n = indices.length;
    const active = indices.map(index => ({index, height: 0, size: 1}));
    const distances = indices.map(i => indices.map(j => matrix[i][j]));
    while (active.filter(Boolean).length > 1) {
        let a = -1, b = -1, best = Infinity;
        for (let i = 0; i < n; i++) {
            if (!active[i]) continue;
            for (let j = i + 1; j < n; j++) {
                if (active[j] && distances[i][j] < best) {
                    a = i;
                    b = j;
                    best = distances[i][j];
                }
            }
        }
        const left = active[a], right = active[b];
        const size = left.size + right.size;
        for (let i = 0; i < n; i++) {
            if (!active[i] || i === a || i === b) continue;
            distances[a][i] = distances[i][a] = (left.size / size) * distances[a][i] + (right.size / size) * distances[b][i];
        }
        active[a] = {children: [left, right], height: best, size};
        active[b] = null;
    }
    return active.find(Boolean);
}

function cutLookFamilies(roots, count) {
    const families = [...roots];
    while (families.length < count) {
        let split = -1;
        for (let i = 0; i < families.length; i++) {
            const node = families[i];
            if (node.children && (split < 0 || node.height > families[split].height)) split = i;
        }
        if (split < 0) break;
        families.splice(split, 1, ...families[split].children);
    }
    return families;
}

function lookFamilyLeaves(node) {
    return node.children ? node.children.flatMap(lookFamilyLeaves) : [node.index];
}
