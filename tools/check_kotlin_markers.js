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
    const property = 'prop<Int>(selectedId) = 0\nfun drawTrace() { fun select(id: Int) { selectedId = id }\nselect(1) }\n'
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
    await check(property + 'println(selectedId + missingId)', 'missingId')
    await check(property + 'selectedId = "bad"', '"bad"')
    await check('prop<Int>(selectedId', 'd') // missing ')' at end of input
    await check('prop<Int>(countHere, "bad")', '"bad"')
    await check('prop<UnknownType>(thingHere) = 1', 'UnknownType')
    await check('rootProp<Int>(sharedId) = 0\nroot.sharedId = 1\nprintln(missingId)', 'missingId')
    await check('propUp<List<Int>>(ids, listOf(1))\nids = listOf(2)\nprintln(missingId)', 'missingId')
    await check('prop(paths) = listOf(listOf(1))\npaths = listOf(listOf(2))\npaths[0][0].badMember', 'badMember')
    await check('rootProp(shared) = listOf(1)\nroot.shared[0] + 1\npropDown(bpm) = 90\nbpm + shared.badMember', 'badMember')
    await check('rootProp(shared) = listOf(1)\nroot.shared[0].badMember', 'badMember')
    await check('prop(paths) = listOf(1)\npaths = "bad"', '"bad"')
    for (let i = 0; i < 12; i++) await check(`println(unknown${i})`, `unknown${i}`)
    model.setValue(valid + 'println(obsolete)')
    await pause(310)
    await check('println(currentError)', 'currentError')
    model.setValue(valid + property + 'println(numbers)')
    await pause(1500)
    if (markers().length) throw Error(JSON.stringify(markers()))
    return timings
})()
