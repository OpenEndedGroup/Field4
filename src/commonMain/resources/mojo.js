// Mojo (Modular's language, written against 1.3) for Monaco: the `mojo` language id that a Mojo
// box's `code_language` ("Mojo", lower-cased) selects. Python-shaped, plus Mojo's own keywords:
// `struct`, `trait`, `comptime`, `var`, argument conventions (`mut`, `out`, `ref`, `deinit`),
// effects (`raises`, `abi`, `thin`), and `t"..."` template strings.
//
// Decorators match `[@]` rather than a bare `@`: Monarch reads `@word` inside a rule as a reference
// to an attribute of this definition and throws, which leaves the AMD module unsettled (see
// bootstrapMonaco.js, which now loads each grammar on its own for that reason).
define("bithero/mojo", ["require", "vs/editor/editor.api"], function (require, monacoModule) {
    "use strict";

    var monaco = monacoModule && monacoModule.default ? monacoModule.default : monacoModule;
    var languageId = "mojo";

    monaco.languages.register({
        id: languageId,
        extensions: [".mojo", ".🔥"],
        aliases: ["Mojo", "mojo"]
    });

    monaco.languages.setLanguageConfiguration(languageId, {
        comments: { lineComment: "#" },
        brackets: [["{", "}"], ["[", "]"], ["(", ")"]],
        autoClosingPairs: [
            { open: "{", close: "}" },
            { open: "[", close: "]" },
            { open: "(", close: ")" },
            { open: "\"", close: "\"", notIn: ["string", "comment"] },
            { open: "'", close: "'", notIn: ["string", "comment"] }
        ],
        surroundingPairs: [
            { open: "{", close: "}" },
            { open: "[", close: "]" },
            { open: "(", close: ")" },
            { open: "\"", close: "\"" },
            { open: "'", close: "'" }
        ],
        onEnterRules: [
            {
                beforeText: /:\s*(#.*)?$/,
                action: { indentAction: monaco.languages.IndentAction.Indent }
            }
        ],
        folding: { offSide: true }
    });

    monaco.languages.setMonarchTokensProvider(languageId, {
        tokenPostfix: ".mojo",
        defaultToken: "",

        keywords: [
            "def", "fn", "struct", "trait", "enum", "union", "extension", "comptime", "alias", "var",
            "ref", "mut", "out", "owned", "deinit", "read", "raises", "abi", "thin", "capturing",
            "if", "elif", "else", "for", "in", "while", "break", "continue", "return", "pass",
            "try", "except", "finally", "raise", "with", "as", "guard", "match", "case",
            "from", "import", "and", "or", "not", "is", "lambda", "del", "assert", "where"
        ],

        constants: ["True", "False", "None", "Self", "self"],

        builtins: [
            "print", "len", "range", "abs", "min", "max", "round", "String", "Int", "UInt", "Bool",
            "Float16", "Float32", "Float64", "Int8", "Int16", "Int32", "Int64", "UInt8", "UInt16",
            "UInt32", "UInt64", "SIMD", "DType", "List", "Dict", "Set", "Optional", "Error",
            "Pointer", "OpaquePointer", "StringSpan", "StaticString", "Span", "Tuple",
            // Field's prelude (field.mojo)
            "display", "buffer", "number", "set_number", "slider", "frame", "now", "show", "Lines", "Buffer"
        ],

        brackets: [
            { open: "{", close: "}", token: "delimiter.curly" },
            { open: "[", close: "]", token: "delimiter.bracket" },
            { open: "(", close: ")", token: "delimiter.parenthesis" }
        ],

        tokenizer: {
            root: [
                { include: "@whitespace" },
                { include: "@numbers" },
                { include: "@strings" },

                [/[@][A-Za-z_][\w.]*/, "tag"],

                [/[,:;.]/, "delimiter"],
                [/[{}\[\]()]/, "@brackets"],
                [/->|\^|[-+*\/%=<>!&|~]+/, "operator"],

                [/[A-Za-z_]\w*/, {
                    cases: {
                        "@keywords": "keyword",
                        "@constants": "keyword",
                        "@builtins": "type.identifier",
                        "@default": "identifier"
                    }
                }]
            ],

            whitespace: [
                [/\s+/, "white"],
                [/#.*$/, "comment"]
            ],

            numbers: [
                [/0[xX][0-9a-fA-F_]+/, "number.hex"],
                [/0[bB][01_]+/, "number.binary"],
                [/0[oO][0-7_]+/, "number.octal"],
                [/\d[\d_]*\.\d*([eE][-+]?\d+)?/, "number.float"],
                [/\.\d+([eE][-+]?\d+)?/, "number.float"],
                [/\d[\d_]*[eE][-+]?\d+/, "number.float"],
                [/\d[\d_]*/, "number"]
            ],

            strings: [
                [/[tT]?"""/, "string", "@tripleDouble"],
                [/[tT]?'''/, "string", "@tripleSingle"],
                [/[tT]?"/, "string", "@double"],
                [/[tT]?'/, "string", "@single"]
            ],

            tripleDouble: [
                [/[^"\\]+/, "string"],
                [/\\./, "string.escape"],
                [/"""/, "string", "@pop"],
                [/"/, "string"]
            ],
            tripleSingle: [
                [/[^'\\]+/, "string"],
                [/\\./, "string.escape"],
                [/'''/, "string", "@pop"],
                [/'/, "string"]
            ],
            double: [
                [/[^"\\{]+/, "string"],
                [/\{[^}]*\}/, "string.escape"],
                [/\{/, "string"],
                [/\\./, "string.escape"],
                [/"/, "string", "@pop"]
            ],
            single: [
                [/[^'\\{]+/, "string"],
                [/\{[^}]*\}/, "string.escape"],
                [/\{/, "string"],
                [/\\./, "string.escape"],
                [/'/, "string", "@pop"]
            ]
        }
    });
});
