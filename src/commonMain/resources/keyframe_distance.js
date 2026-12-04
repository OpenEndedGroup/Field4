/* Look inspector's distance panel. The server supplies one dissimilarity matrix for every view. */
function createKeyframeDistancePanel({ request, choose, format, escape }) {
    const panel = document.createElement("section");
    panel.className = "kb-distance";
    panel.innerHTML = `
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
        <div class="kb-distance-view">
            <label>View <select aria-label="Distance view">
                <option value="graph">Neighbour graph</option>
                <option value="tree">Cluster tree</option>
                <option value="tsne">3D t-SNE</option>
            </select></label>
            <label class="kb-distance-group" hidden><input type="checkbox" checked> Separate trees by schema</label>
        </div>
        <div class="kb-distance-status" role="status"></div>
        <div class="kb-distance-schemas"></div>
        <div class="kb-distance-plot">
            <canvas aria-label="Look distance plot"></canvas>
        </div>
        <div class="kb-distance-neighbours">
            <label>Compare with <select aria-label="Compare with"></select></label>
            <div class="kb-distance-breakdown"></div>
        </div>`;
    const form = panel.querySelector("form");
    const view = panel.querySelector(".kb-distance-view select");
    const group = panel.querySelector(".kb-distance-group");
    const message = panel.querySelector(".kb-distance-status");
    const schemaLegend = panel.querySelector(".kb-distance-schemas");
    const plot = panel.querySelector(".kb-distance-plot");
    const canvas = panel.querySelector("canvas");
    const comparison = panel.querySelector(".kb-distance-neighbours");
    const compare = comparison.querySelector("select");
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
            project: view.value === "tsne"
        };
        result = null;
        message.textContent = "Measuring looks…";
        plot.hidden = comparison.hidden = schemaLegend.hidden = true;
        try {
            const reply = await request("distance", {fileId: reference, distance});
            if (number !== requestNumber) return;
            if (view.value === "tsne" && !distance.project) {
                void measure();
                return;
            }
            result = reply.result;
            projected = distance.project;
            graph = tree = hover = null;
            const center = result.ids.indexOf(result.centerId);
            const sorted = [...result.neighbours].sort((a, b) => atCenter(a.id) - atCenter(b.id));
            let previous = compare.value;
            if (previous === "") previous = String(sorted[0]?.id ?? "");
            compare.replaceChildren(...sorted.map(neighbour =>
                new Option(`${files.get(neighbour.id).relative} · ${format(atCenter(neighbour.id))}`, String(neighbour.id))));
            if (sorted.some(neighbour => String(neighbour.id) === previous)) compare.value = previous;
            comparison.hidden = center < 0 || sorted.length === 0;
            showBreakdown();
            show();
        } catch (error) {
            if (number !== requestNumber) return;
            result = null;
            message.textContent = error.message || String(error);
        }
    }

    function atCenter(id) {
        return result.matrix[result.ids.indexOf(result.centerId)][result.ids.indexOf(id)];
    }

    function showBreakdown() {
        const neighbour = result?.neighbours.find(item => String(item.id) === compare.value);
        if (!neighbour) {
            breakdown.replaceChildren();
            return;
        }
        breakdown.innerHTML = neighbour.lanes.length
            ? `<ul>${neighbour.lanes.map(lane =>
                `<li><span>${escape(lane.name)}</span><span>${escape(lane.kind)}</span><span>${escape(format(lane.distance))}</span></li>`).join("")}</ul>`
            : "No lanes contribute at these weights.";
    }

    function show() {
        group.hidden = view.value !== "tree";
        if (!result) return;
        const {ids, centerId, referenceId, coordinates} = result;
        const schemas = [...new Set(ids.map(id => files.get(id).schemaVersion))];
        schemaLegend.hidden = schemas.length < 2;
        schemaLegend.innerHTML = schemas.map(schema => {
            const index = collection.schemaVersions.indexOf(schema);
            return `<span style="color:${colors[index % colors.length]}">● Schema ${schema}</span>`;
        }).join(" · ");
        plot.hidden = ids.length === 0 || (view.value === "tsne" && !coordinates);
        if (!ids.length) {
            message.textContent = "No looks match the filters.";
        } else if (view.value === "tsne" && !coordinates) {
            message.textContent = "3D t-SNE needs four or more looks and at least one nonzero distance.";
        } else {
            const referenceInfo = referenceId !== null && centerId !== referenceId
                ? ` · reference ${files.get(referenceId).relative} is outside the filter` : "";
            const help = view.value === "tsne" ? " · drag to orbit" : view.value === "tree" ? " · average linkage" : "";
            message.textContent = `${ids.length} looks · center ${files.get(centerId).relative}${referenceInfo}${help}`;
            draw();
        }
    }

    function draw() {
        if (!result || plot.hidden) return;
        const width = plot.clientWidth;
        if (!width) return;
        const height = view.value === "tree" ? Math.max(160, 34 + result.ids.length * 18) : 300;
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
        if (view.value === "tree") drawTree(width);
        else if (view.value === "tsne") drawProjection(width, height);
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
        if (label || focused || id === hover) {
            context.fillStyle = focused ? "#ef9f27" : "#dedede";
            context.textAlign = right || x < canvas.clientWidth * 0.63 ? "left" : "right";
            const offset = context.textAlign === "left" ? radius + 5 : -radius - 5;
            context.fillText(files.get(id).relative, x + offset, y, canvas.clientWidth * 0.45);
        }
        hits.push({id, x, y, radius: radius + 7});
    }

    function drawGraph(width, height) {
        graph ??= arrangeLookGraph(result.matrix, result.ids.indexOf(result.centerId));
        const extent = Math.max(1, ...graph.positions.map(p => Math.hypot(p.x, p.y)));
        const size = Math.min(width * 0.46, height * 0.42) / extent;
        const positions = graph.positions.map(p => ({x: width / 2 + p.x * size, y: height / 2 + p.y * size}));
        for (const [i, j] of graph.edges) {
            const a = positions[i], b = positions[j];
            line(a.x, a.y, b.x, b.y);
        }
        positions.forEach((p, i) => point(i, p.x, p.y, 4));
    }

    function drawProjection(width, height) {
        const coordinates = result.coordinates;
        if (!coordinates) return;
        const extent = Math.max(1e-6, ...coordinates.map(p => Math.hypot(...p)));
        const size = Math.min(width, height) * 0.42 / extent;
        const sinY = Math.sin(yaw), cosY = Math.cos(yaw), sinP = Math.sin(pitch), cosP = Math.cos(pitch);
        const points = coordinates.map(([x, y, z], i) => {
            const side = x * cosY - z * sinY;
            const depth = x * sinY + z * cosY;
            return {i, x: width / 2 + side * size, y: height / 2 + (y * cosP - depth * sinP) * size,
                depth: (y * sinP + depth * cosP) / extent};
        }).sort((a, b) => a.depth - b.depth);
        points.forEach(p => point(p.i, p.x, p.y, 4 + 1.5 * p.depth));
    }

    function drawTree(width) {
        if (!tree) {
            const groups = new Map();
            result.ids.forEach((id, index) => {
                const schema = group.querySelector("input").checked ? files.get(id).schemaVersion : null;
                if (!groups.has(schema)) groups.set(schema, []);
                groups.get(schema).push(index);
            });
            tree = [...groups.values()].map(indices => clusterLooks(result.matrix, indices));
        }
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
            return {x, y: (a.y + b.y) / 2};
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
    view.addEventListener("change", () => {
        if (view.value === "tsne" && !projected) void measure();
        else show();
    });
    group.querySelector("input").addEventListener("change", () => { tree = null; draw(); });
    compare.addEventListener("change", showBreakdown);
    const observer = new ResizeObserver(draw);
    observer.observe(plot);

    function hit(event) {
        const rect = canvas.getBoundingClientRect();
        const x = event.clientX - rect.left, y = event.clientY - rect.top;
        return [...hits].reverse().find(p => Math.hypot(x - p.x, y - p.y) <= p.radius)?.id ?? null;
    }

    canvas.addEventListener("pointerdown", event => {
        drag = {x: event.clientX, y: event.clientY, moved: false};
        canvas.setPointerCapture(event.pointerId);
    });
    canvas.addEventListener("pointermove", event => {
        if (drag && view.value === "tsne") {
            const dx = event.clientX - drag.x, dy = event.clientY - drag.y;
            if (!drag.moved && Math.hypot(dx, dy) < 3) return;
            drag = {x: event.clientX, y: event.clientY, moved: true};
            yaw += dx / 120;
            pitch += dy / 120;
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
        if (!drag?.moved && id != null) choose(id, event.shiftKey);
        drag = null;
    });
    return {panel, sync, dispose() {
        requestNumber++;
        observer.disconnect();
        panel.remove();
    }};
}

function arrangeLookGraph(matrix, center) {
    const n = matrix.length;
    const edges = [];
    const seen = new Set();
    for (let i = 0; i < n; i++) {
        const neighbours = matrix[i].map((distance, j) => ({distance, j})).filter(p => p.j !== i)
            .sort((a, b) => a.distance - b.distance).slice(0, 3);
        for (const {j} of neighbours) {
            const pair = [Math.min(i, j), Math.max(i, j)];
            if (seen.has(pair.join(","))) continue;
            seen.add(pair.join(","));
            edges.push(pair);
        }
    }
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
