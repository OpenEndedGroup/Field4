// Run in a scratch Kotlin box with the completion sidecar enabled:
// field_backdoor.py --with-playwright --command 'new-box --name Diagnostics' \
//   --command 'editor-open @last --property code' \
//   --command 'page-eval --body --file tools/check_kotlin_markers.js --timeout 100'
return (async () => {
    const editor = window.globalEditor
    const model = editor.getModel()
    const markers = () => window.monaco.editor.getModelMarkers({owner: "field-kotlin", resource: model.uri})
    const pause = ms => new Promise(resolve => setTimeout(resolve, ms))
    const valid = 'val f = FLine()\nf.moveTo(1.0, 2.0)\nval numbers: List<Int> = [1,2,3]\nprintln(name)\n'
    const timings = []
    async function check(line, expected, timeout = 5000) {
        const start = performance.now()
        model.setValue(valid + line)
        while (!markers().length && performance.now() - start < timeout) await pause(20)
        const errors = markers()
        const marked = errors.map(m => model.getValueInRange(m))
        if (marked.length !== 1 || marked[0] !== expected) {
            throw Error(JSON.stringify({line, expected, marked, errors}))
        }
        timings.push({line, ms: Math.round(performance.now() - start), message: errors[0].message})
    }
    await check('f.badMethod()', 'badMethod', 75000)
    await check('val b =', '=')
    await check('println("🎁"); println(missingName)', 'missingName')
    await check('val wrong: String = 123', '123')
    for (let i = 0; i < 12; i++) await check(`println(unknown${i})`, `unknown${i}`)
    model.setValue(valid + 'println(obsolete)')
    await pause(310)
    await check('println(currentError)', 'currentError')
    model.setValue(valid + 'println(numbers)')
    await pause(1500)
    if (markers().length) throw Error(JSON.stringify(markers()))
    return timings
})()
