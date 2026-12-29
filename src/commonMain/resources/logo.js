define("bithero/logo", ["require", "vs/editor/editor.api"], function (require, monacoModule) {
    "use strict";

    // Logo as a Logo box (afield.lang.logo.LogoExecution) holds it: `;` comments, `"word`, `:variable`,
    // numbers, `[lists]`, and the procedures the interpreter has built in. No `@word` inside a rule regex --
    // Monarch reads that as an attribute reference and throws while compiling.
    var monaco = monacoModule && monacoModule.default ? monacoModule.default : monacoModule;
    var languageId = "logo";

    monaco.languages.register({
        id: languageId,
        extensions: [".logo", ".lgo", ".lg"],
        aliases: ["Logo", "logo"]
    });

    monaco.languages.setLanguageConfiguration(languageId, {
        comments: { lineComment: ";" },
        brackets: [["[", "]"], ["(", ")"], ["{", "}"]],
        autoClosingPairs: [{ open: "[", close: "]" }, { open: "(", close: ")" }, { open: "{", close: "}" }],
        surroundingPairs: [{ open: "[", close: "]" }, { open: "(", close: ")" }],
        indentationRules: {
            increaseIndentPattern: /^\s*to\s/i,
            decreaseIndentPattern: /^\s*end\s*$/i
        },
        folding: { markers: { start: /^\s*to\s/i, end: /^\s*end\b/i } }
    });

    var control = [
        "to", "end", "if", "ifelse", "test", "iftrue", "ift", "iffalse", "iff", "repeat", "forever", "for", "dotimes",
        "while", "until", "do.while", "do.until", "stop", "output", "op", "run", "runresult", "catch", "throw", "error",
        "make", "name", "local", "localmake", "launch", "instant", "wait", "stopall", "ignore", "define", "erase", "er",
        "map", "map.se", "filter", "reduce", "foreach", "cascade", "apply", "invoke"
    ];
    var turtle = [
        "forward", "fd", "back", "bk", "backward", "right", "rt", "left", "lt", "setpos", "setxy", "setx", "sety",
        "setheading", "seth", "home", "arc", "circle", "pos", "xcor", "ycor", "heading", "towards", "distance",
        "mousepos", "buttonp", "button?", "penup", "pu", "pendown", "pd", "setpencolor", "setpc", "setpensize", "hue",
        "pencolor", "pc", "pensize", "pendownp", "pendown?", "filled", "label", "setlabelheight", "showturtle", "st",
        "hideturtle", "ht", "shownp", "shown?", "clean", "clearscreen", "cs", "setbackground", "setbg", "background", "bg",
        "setscreen", "window", "wrap", "fence", "setspeed", "speed", "timer", "tell", "ask", "each", "who", "turtles",
        "say", "said", "slider", "boxprop", "setboxprop", "showstack", "hidestack"
    ];
    // Words, lists, numbers and tests: what the interpreter has besides.
    var operators = [
        "print", "pr", "show", "type", "word", "list", "sentence", "se", "fput", "lput", "first", "last", "butfirst", "bf",
        "butlast", "bl", "item", "count", "pick", "reverse", "remove", "remdup", "iseq", "rseq", "member", "uppercase",
        "lowercase", "char", "ascii", "gensym", "array", "setitem", "listtoarray", "arraytolist", "equalp", "equal?",
        "notequalp", "notequal?", "lessp", "less?", "greaterp", "greater?", "lessequalp", "lessequal?", "greaterequalp",
        "greaterequal?", "emptyp", "empty?", "wordp", "word?", "listp", "list?", "arrayp", "array?", "numberp", "number?",
        "memberp", "member?", "substringp", "substring?", "beforep", "before?", "and", "or", "not", "true", "false",
        "sum", "difference", "product", "quotient", "minus", "remainder", "modulo", "int", "round", "abs", "sqrt",
        "power", "exp", "ln", "log10", "sin", "cos", "arctan", "pi", "random", "rerandom", "thing", "namep", "name?",
        "names", "procedures", "procedurep", "procedure?", "definedp", "defined?", "primitivep", "primitive?", "text",
        "copydef", "ern", "erall", "pprop", "gprop", "remprop", "plist", "repcount"
    ];

    monaco.languages.setMonarchTokensProvider(languageId, {
        tokenPostfix: ".logo",
        ignoreCase: true,
        control: control,
        turtle: turtle,
        operators: operators,
        tokenizer: {
            root: [
                [/;.*$/, "comment"],
                [/(to)(\s+)([^\s\[\](){}":;]+)/, ["keyword.control", "white", "entity.name.function"]],
                [/"\|[^|]*\|/, "string"],
                [/"(?:\\.|[^\s\[\](){};\\])*/, "string"],
                [/:[^\s\[\](){}":;+\-*\/=<>]+/, "variable.name"],
                [/(?:\d+\.?\d*|\.\d+)(?:e[+-]?\d+)?(?![^\s\[\](){};+\-*\/=<>])/, "number"],
                [/\?\d*(?![^\s\[\](){};+\-*\/=<>])/, "variable.name"],
                [/[\[\](){}]/, "delimiter.bracket"],
                [/[+\-*\/=<>]+/, "operator"],
                [/[^\s\[\](){}":;+\-*\/=<>]+/, {
                    cases: {
                        "@control": "keyword.control",
                        "@turtle": "keyword",
                        "@operators": "type",
                        "@default": "identifier"
                    }
                }],
                [/\s+/, "white"],
                [/./, "identifier"]
            ]
        }
    });
});
