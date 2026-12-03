// The LLMs page and Welcome's LLM panel, read-only: every use has a picker of the right kind, the
// registration form shows the fields each kind takes, and nothing is saved.
const waitFor = async (check, message) => {
    for (let i = 0; i < 100; i++) {
        if (check()) return;
        await new Promise(resolve => setTimeout(resolve, 100));
    }
    throw new Error(message);
};
const check = (value, message) => { if (!value) throw new Error(message); };
const open = async (src) => {
    document.getElementById("llms-regression-frame")?.remove();
    const frame = document.createElement("iframe");
    frame.id = "llms-regression-frame";
    frame.src = src;
    frame.style.cssText = "position:fixed;inset:0;width:100%;height:100%;border:0;z-index:2147483000";
    const loaded = new Promise(resolve => frame.addEventListener("load", resolve, {once: true}));
    document.body.appendChild(frame);
    await Promise.race([loaded, new Promise((_, reject) => setTimeout(() => reject(new Error(`${src} did not load`)), 15000))]);
    return frame;
};
try {
    let frame = await open("/llms.html");
    let d = frame.contentDocument;
    await waitFor(() => d.querySelector("table.uses select"), "the uses table did not render");
    check(!/\[object /.test(d.getElementById("registrations").textContent), "a registration card rendered as text");
    check(d.querySelectorAll("#registrations .reg").length >= 4, "the registrations did not render as cards");
    for (const use of ["agent", "lander.fixer", "docs.revise", "handoff", "routines", "ai4.chat", "ai4.box-names", "tools.cold-reader"]) {
        check(d.getElementById(`use-${use}`), `no row for ${use}`);
    }
    check(d.querySelector('[id^="use-routine."]'), "no row for any routine");
    const options = (use) => [...d.getElementById(`use-${use}`).querySelectorAll("option")].map(o => o.value).filter(Boolean);
    const regs = frame.contentWindow.llmsState.registrations;
    await waitFor(() => frame.contentWindow.llmsState, "the page has no registry state");
    check(options("lander.fixer").every(n => regs[n].kind === "cli"), "an API registration is offered to a coding-agent use");
    check(options("ai4.box-names").every(n => regs[n].kind === "api"), "a CLI is offered to an AI4 use");
    check(options("agent").includes("pi"), "Pi is not offered as a coding agent");
    const kind = d.getElementById("llm-add-kind");
    const shown = (id) => !d.getElementById(id).closest("div").hidden;
    kind.value = "api:local"; kind.dispatchEvent(new Event("change"));
    check(shown("llm-add-base-url"), "an endpoint registration has no base URL field");
    kind.value = "cli:pi"; kind.dispatchEvent(new Event("change"));
    check(!shown("llm-add-base-url"), "a CLI registration asks for a base URL");
    const effortValues = [...d.getElementById("llm-add-effort").options].map(o => o.value);
    check(effortValues.includes("off") && effortValues.includes("max"), "Pi's thinking levels are not offered");
    d.getElementById("llm-add-name").value = "";
    [...d.querySelectorAll("#add button")].find(b => b.textContent === "Register").click();
    await waitFor(() => d.querySelector("#add .status-line").textContent.includes("Give it a name"), "an unnamed registration was not refused");

    frame = await open("/welcome");
    d = frame.contentDocument;
    await waitFor(() => d.getElementById("llm-registry-panel") && !d.getElementById("llm-registry-panel").hidden, "Welcome shows no LLM panel");
    check(d.getElementById("ai-legacy-settings").hidden, "Welcome still shows the old provider form beside the registry");
    check(d.querySelectorAll("#llm-registry-uses select").length === 3, "Welcome's LLM panel lacks its three pickers");
    const panel = d.getElementById("ai-settings-details");
    panel.open = true;
    panel.scrollIntoView({block: "start"});
    return {ok: true, checks: ["every use has a row", "pickers offer the right kind", "pi offered", "form fields per kind", "unnamed refused", "welcome panel"]};
} catch (error) {
    return {ok: false, reason: String(error?.message || error)};
}
