(function() {
  // Vendored beside this script (highlight.js 11.8.0, common build) so highlighting works offline.
  // Resolved against this script's own URL, not the page's, because pages load it from any depth.
  const HIGHLIGHT_URL = new URL(
    "highlight-11.8.0.min.js",
    (document.currentScript && document.currentScript.src) || location.href
  ).href;
  let highlightPromise = null;
  let forthRegistered = false;
  let morphoRegistered = false;
  let clojureRegistered = false;
  let rectslRegistered = false;
  let glslRegistered = false;
  let slangRegistered = false;
  let mojoRegistered = false;

  // A declared `data-lang` that highlight.js does not know is rendered PLAIN, never guessed.
  //
  // `highlightLine` colours one line at a time, so the old `hljs.highlightAuto` fallback was
  // re-detecting the language for every line independently, from a single line of context. On a GLSL
  // push-constant block that produced a different guess per line, and the text inside `// ...` was
  // tokenised as code and lit up as keywords -- because none of the guessed languages comment with
  // `//`. Two lines of the same block rendered correctly and three did not, which reads as a theme
  // bug rather than a lexer one.
  //
  // Measured, not guessed at, on the exact block from `gpu_state.md` against this same 11.8.0 common
  // build. `hljs.getLanguage("glsl")` is false, so every line took the fallback, and the fallback
  // returned a DIFFERENT language per line:
  //
  //     layout(push_constant) uniform dat {                    -> scss
  //     State   state;        // this frame's half ...         -> cpp
  //     State   prevState;    // last frame's half - read      -> cpp
  //     Anchors anchors;      // written once, read every ...  -> perl
  //     Heat    heat;         // zero-initialised, device- ... -> perl
  //
  // Perl is the one that does the visible damage: `read` and `local` are Perl keywords and Perl
  // comments with `#`, so those two words lit up *inside* a `//` comment while the two lines that
  // happened to guess cpp rendered perfectly. Same block, five lines, three languages.
  //
  // The CDN bundle above is highlight.js's *common* build (~38 languages). It has kotlin, bash,
  // javascript, python, swift, csharp, json, yaml, ruby and plaintext -- so those fences are fine --
  // but it does NOT have glsl, and it cannot have this repo's own languages. Guessing on those is
  // worse than not colouring them: unhighlighted code is obviously unhighlighted, whereas confidently
  // mis-highlighted code puts keywords inside comments and gives the reader no way to tell.
  //
  // To add a language, either register a grammar (see forth, morpho and clojure below, all three
  // wired up in `registerFieldLanguages`) or alias it here to a built-in whose lexical shape
  // genuinely matches -- same comment syntax above all.
  const LANGUAGE_ALIASES = {
    // GLSL used to be aliased to `cpp` here, on the grounds that it is C's lexical family: `//` and
    // `/* */` comments, braces, semicolons, C numeric literals. That is true and it is also the
    // floor rather than the ceiling -- cpp knows none of the vocabulary that carries meaning in a
    // shader, so `vec3`, `uniform`, `layout`, `gl_LaunchIDEXT` and `#version` all rendered as plain
    // identifiers and a 25-line fence came out with four blue words in it. `registerGlslLanguage`
    // below replaces the alias; the entry is gone rather than overridden, because
    // `resolveLanguage` consults this map *first* and an alias would win over the real grammar.
    // StackSL *is* a Forth: `: name ... ;` definitions, postfix words, a data stack. The grammar
    // registered below was written for it -- its FIELD_WORDS list is Field's own vocabulary
    // (`fline`, `vec2`, `plot-stack`, `println`), which is why aliasing here rather than writing a
    // second grammar is the honest move. It is not exact: StackSL's local marks (`=name`, `>name`,
    // `<name`) and property reads (`?pc.knobs`) are not Forth and fall through as plain text, which
    // is the right failure -- uncoloured, not miscoloured.
    stacksl: "forth"
  };

  // Slang fences and exported .slang properties use the editor's lexical vocabulary
  // (src/commonMain/resources/slang.js), plus the cooperative-vector types/calls in
  // Field's learned.slang. Keep this separate from GLSL: float3, resource generics,
  // SV_ semantics and [shader]/[[vk::binding]] attributes have different spellings.
  function registerSlangLanguage() {
    if (!window.hljs || slangRegistered || hljs.getLanguage("slang")) {
      slangRegistered = true;
      return;
    }
    hljs.registerLanguage("slang", function(hljs) {
      const KEYWORDS = [
        "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue",
        "return", "discard", "struct", "class", "interface", "namespace", "typedef", "using",
        "public", "private", "internal", "static", "extern", "inline", "const", "volatile",
        "precise", "uniform", "groupshared", "in", "out", "inout", "nointerpolation",
        "noperspective", "row_major", "column_major", "import", "module", "extension",
        "var", "let", "enum", "where", "associatedtype", "__generic", "__init", "this"
      ];
      const TYPES = [
        "void", "vector", "matrix", "SamplerState", "SamplerComparisonState",
        "Buffer", "RWBuffer", "StructuredBuffer", "RWStructuredBuffer",
        "AppendStructuredBuffer", "ConsumeStructuredBuffer", "ByteAddressBuffer", "RWByteAddressBuffer",
        "ConstantBuffer", "ParameterBlock", "RaytracingAccelerationStructure", "RayQuery",
        "CoopVec", "CoopVecComponentType", "CoopVecMatrixLayout"
      ];
      const FUNCTIONS = [
        "abs", "acos", "all", "any", "asin", "atan", "atan2", "ceil", "clamp", "cos", "cosh",
        "cross", "ddx", "ddy", "determinant", "distance", "dot", "exp", "exp2", "floor", "fmod",
        "frac", "fwidth", "isfinite", "isinf", "isnan", "length", "lerp", "log", "log2", "max",
        "min", "mul", "normalize", "pow", "reflect", "refract", "round", "rsqrt", "saturate",
        "sign", "sin", "sincos", "sinh", "smoothstep", "sqrt", "step", "tan", "tanh", "transpose",
        "trunc", "asfloat", "asint", "asuint", "f16tof32", "f32tof16",
        "GroupMemoryBarrierWithGroupSync", "DeviceMemoryBarrierWithGroupSync",
        "InterlockedAdd", "InterlockedCompareExchange",
        "coopVecMatMul", "coopVecMatMulAdd", "coopVecLoad", "coopVecStore"
      ];
      // Calls with generic arguments, e.g. coopVecMatMulAdd<half,32>(...), still
      // get a function token. A variable named `max` is not a builtin call.
      const callSuffix = "(?=\\s*(?:<[^;{}\\n()]*>)?\\s*\\()";
      const builtinCall = new RegExp("\\b(?:" + FUNCTIONS.join("|") + ")\\b" + callSuffix);
      const userCall = new RegExp("\\b(?!(?:" + KEYWORDS.join("|") + ")\\b)[A-Za-z_]\\w*" + callSuffix);
      const number = { scope: "number", match: /\b0[xX][0-9a-fA-F]+[uUlL]*\b|(?:\b\d+\.\d*|\.\d+|\b\d+)(?:[eE][-+]?\d+)?[fFhHuUlL]*/, relevance: 0 };
      const attributeContents = [hljs.QUOTE_STRING_MODE, hljs.C_LINE_COMMENT_MODE, hljs.C_BLOCK_COMMENT_MODE, number];
      return {
        name: "Slang",
        keywords: { keyword: KEYWORDS.join(" "), type: TYPES.join(" "), literal: "true false null" },
        contains: [
          hljs.C_LINE_COMMENT_MODE, hljs.C_BLOCK_COMMENT_MODE,
          hljs.QUOTE_STRING_MODE, hljs.APOS_STRING_MODE,
          { scope: "meta", begin: /^[ \t]*#[ \t]*[A-Za-z_]\w*/, end: /$/, contains: attributeContents },
          { scope: "meta", begin: /\[\[/, end: /\]\]/, contains: attributeContents },
          // Match declaration attributes, not arbitrary array subscripts such as pixels[id].
          { scope: "meta", begin: /\[(?:shader|numthreads|earlydepthstencil|domain|partitioning|outputtopology|outputcontrolpoints|patchconstantfunc|maxtessfactor|unroll|loop|branch|flatten|ForceUnroll|Differentiable|BackwardDerivative|ForwardDerivative)\b/, end: /\]/, contains: attributeContents },
          { scope: "built_in", match: /\bSV_[A-Za-z_]\w*\b/, relevance: 0 },
          { scope: "type", match: /\b(?:bool|int|uint|half|float|double)(?:[1-4](?:x[1-4])?)?\b|\b(?:u?int(?:8|16|32|64)|float(?:16|32|64))_t\b/, relevance: 0 },
          { scope: "type", match: /\b(?:RW)?Texture(?:1D|2D|3D|Cube)(?:MS)?(?:Array)?\b/, relevance: 0 },
          // Types must precede calls, so float3(...) and CoopVec<half,16>(...) stay types.
          { scope: "type", match: new RegExp("\\b(?:" + TYPES.join("|") + ")\\b"), relevance: 0 },
          { scope: "built_in", match: builtinCall, relevance: 0 },
          { scope: "title.function", match: userCall, relevance: 0 },
          number
        ]
      };
    });
    slangRegistered = true;
  }

  /**
   * Resolve a fence's declared language to a grammar highlight.js actually has, or null.
   * Returning null means "render plain" -- it is a deliberate outcome, not a failure.
   */
  function resolveLanguage(language) {
    if (!language) return null;
    const key = String(language).toLowerCase();
    const mapped = LANGUAGE_ALIASES[key] || key;
    return hljs.getLanguage(mapped) ? mapped : null;
  }

  function registerForthLanguage() {
    if (!window.hljs || forthRegistered || hljs.getLanguage("forth")) {
      forthRegistered = true;
      return;
    }

    hljs.registerLanguage("forth", function(hljs) {
      const BUILTINS = [
        "!", "+!", ",", ".", ".r", "*", "*/", "*/mod", "+", "1+", "1-", "-", "/", "/mod", "2!",
        "2*", "2/", "2@", "2drop", "2dup", "2over", "2swap", "<", "<>", "=", ">", ">body",
        ">in", ">number", ">r", "?", "?do", "?dup", "@", "abs", "accept", "again", "align",
        "aligned", "allot", "and", "base", "begin", "bl", "blank", "c!", "c,", "c@", "case",
        "catch", "cell+", "cells", "char", "chars", "constant", "count", "cr", "create", "depth",
        "do", "does>", "drop", "dup", "else", "emit", "endcase", "endof", "evaluate", "execute",
        "exit", "false", "fill", "find", "fm/mod", "forget", "here", "hold", "i", "if", "immediate",
        "invert", "j", "leave", "literal", "loop", "lshift", "max", "min", "mod", "move", "negate",
        "nip", "of", "or", "over", "pick", "postpone", "r>", "r@", "recurse", "repeat", "roll",
        "rot", "rshift", "s>d", "see", "sm/rem", "source", "space", "spaces", "state", "swap",
        "then", "throw", "true", "tuck", "type", "u.", "u<", "u.r", "um*", "um/mod", "until",
        "variable", "while", "within", "word", "words", "xor"
      ];
      const FIELD_WORDS = [
        "@?", "@?!", "bar", "class-for", "cubicto", "cubicto3", "display", "display-channel",
        "fline", "fline-close", "fline-color", "fline-filled", "fline-lineto-v2",
        "fline-lineto-v3", "fline-moveto-v2", "fline-moveto-v3", "fline-node-color",
        "fline-stroked", "fline-thickness", "frame", "html", "lineto", "lineto3", "moveto",
        "moveto3", "newInstance", "plot-stack", "println", "stack-display", "str", "str+",
        "vec2", "vec2*", "vec2+", "vec2-", "vec2@y", "vec2@x", "vec2dot", "vec2len",
        "vec2norm", "vec3", "vec4", "watch"
      ];
      const WORD_BOUNDARY = "(?=\\s|$)";

      return {
        name: "Forth",
        aliases: ["forth", "fth", "fs"],
        case_insensitive: true,
        keywords: {
          keyword: "if else then begin while repeat until again do ?do loop +loop leave case of endof endcase recurse exit",
          built_in: BUILTINS.join(" ") + " " + FIELD_WORDS.join(" "),
          literal: "true false"
        },
        contains: [
          hljs.COMMENT("\\\\", "$"),
          hljs.COMMENT("\\(", "\\)"),
          {
            scope: "string",
            begin: "\\bs\\\"",
            end: "\\\"",
            relevance: 0
          },
          {
            scope: "string",
            begin: "\\.\\\"",
            end: "\\\"",
            relevance: 0
          },
          {
            scope: "title",
            begin: "(:|variable|constant|create|value)\\s+",
            end: WORD_BOUNDARY,
            excludeBegin: true
          },
          {
            scope: "number",
            begin: "[-+]?\\b(?:0x[0-9a-f]+|\\d+(?:\\.\\d+)?(?:e[-+]?\\d+)?)\\b",
            relevance: 0
          }
        ]
      };
    });
    forthRegistered = true;
  }

  // PostScript, for `data-lang=postscript` fences. Not aliased to `forth`: PostScript comments with
  // `%`, strings are balanced `( … )`, and `/name` is a literal name, none of which Forth shares.
  // The word lists match the editor grammar (src/commonMain/resources/postscript.js): control words
  // and the graphics operators of afield.lang.postscript, plus the stack, arithmetic and dictionary
  // operators the interpreter defines. An unlisted word falls through as plain text.
  let postscriptRegistered = false;
  function registerPostScriptLanguage() {
    if (!window.hljs || postscriptRegistered || hljs.getLanguage("postscript")) {
      postscriptRegistered = true;
      return;
    }

    hljs.registerLanguage("postscript", function(hljs) {
      const PS_WORD = /[^\s\[\]{}()\/%<>]+/;
      return {
        name: "PostScript",
        aliases: ["ps", "eps"],
        case_insensitive: false,
        keywords: {
          $pattern: PS_WORD,
          keyword: "if ifelse for repeat loop exit forall exec def begin end bind",
          built_in:
            "newpath moveto rmoveto lineto rlineto curveto rcurveto arc arcn closepath stroke fill " +
            "eofill gsave grestore translate rotate scale setlinewidth setgray setrgbcolor sethsbcolor " +
            "showpage currentpoint initmatrix " +
            "dup pop exch copy index roll clear count mark cleartomark counttomark " +
            "add sub mul div idiv mod neg abs sqrt sin cos atan exp ln log floor ceiling round truncate " +
            "rand srand eq ne gt ge lt le and or not xor array length get put aload astore dict load " +
            "store known where = == print pstack stack",
          literal: "true false null"
        },
        contains: [
          hljs.COMMENT("%", "$"),
          { scope: "string", begin: /\(/, end: /\)/, contains: ["self"], relevance: 0 },
          { scope: "symbol", begin: /\/[^\s\[\]{}()\/%<>]+/, relevance: 0 },
          {
            scope: "number",
            begin: /[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?(?![^\s\[\]{}()\/%<>])/,
            relevance: 0
          }
        ]
      };
    });
    postscriptRegistered = true;
  }

  // Logo, for `data-lang=logo` fences: `;` comments, `"word`, `:variable`. The word lists match the
  // editor grammar (src/commonMain/resources/logo.js).
  let logoRegistered = false;
  function registerLogoLanguage() {
    if (!window.hljs || logoRegistered || hljs.getLanguage("logo")) {
      logoRegistered = true;
      return;
    }

    hljs.registerLanguage("logo", function(hljs) {
      const LOGO_WORD = /[^\s\[\](){}":;+\-*\/=<>]+/;
      return {
        name: "Logo",
        aliases: ["lgo"],
        case_insensitive: true,
        keywords: {
          $pattern: LOGO_WORD,
          keyword: "to end if ifelse test iftrue ift iffalse iff repeat forever for dotimes while until " +
            "do.while do.until stop output op run runresult catch throw error make name local " +
            "localmake launch instant wait stopall ignore define erase er map map.se filter reduce " +
            "foreach cascade apply invoke",
          built_in:
            "forward fd back bk backward right rt left lt setpos setxy setx sety setheading seth home " +
            "arc circle pos xcor ycor heading towards distance mousepos buttonp button? penup pu " +
            "pendown pd setpencolor setpc setpensize hue pencolor pc pensize pendownp pendown? filled " +
            "label setlabelheight showturtle st hideturtle ht shownp shown? clean clearscreen cs " +
            "setbackground setbg background bg setscreen window wrap fence setspeed speed timer tell " +
            "ask each who turtles say said slider boxprop setboxprop showstack hidestack print pr " +
            "show type word list sentence se fput lput first last butfirst bf butlast bl item count " +
            "pick reverse remove remdup iseq rseq member uppercase lowercase char ascii gensym array " +
            "setitem listtoarray arraytolist equalp equal? notequalp notequal? lessp less? greaterp " +
            "greater? lessequalp lessequal? greaterequalp greaterequal? emptyp empty? wordp word? " +
            "listp list? arrayp array? numberp number? memberp member? substringp substring? beforep " +
            "before? and or not sum difference product quotient minus remainder modulo int round abs " +
            "sqrt power exp ln log10 sin cos arctan pi random rerandom thing namep name? names " +
            "procedures procedurep procedure? definedp defined? primitivep primitive? text copydef " +
            "ern erall pprop gprop remprop plist repcount",
          literal: "true false"
        },
        contains: [
          hljs.COMMENT(";", "$", { relevance: 0 }),
          { scope: "string", begin: /"\|[^|]*\|/, relevance: 0 },
          { scope: "string", begin: /"[^\s\[\](){};]*/, relevance: 0 },
          { scope: "variable", begin: /:[^\s\[\](){}":;+\-*\/=<>]+/, relevance: 0 },
          {
            begin: [/^[ \t]*to/, /[ \t]+/, LOGO_WORD],
            beginScope: { 1: "keyword", 3: "title.function" },
            relevance: 0
          },
          { scope: "number", begin: /(?:\d+\.?\d*|\.\d+)(?:e[+-]?\d+)?(?![^\s\[\](){};+\-*\/=<>])/, relevance: 0 }
        ]
      };
    });
    logoRegistered = true;
  }

  // MorphoHDL, for `data-lang=morpho` fences. Python-shaped but not Python: `@morpho` is the only
  // decorator, SPLIT/CAT/LSLICE are language primitives rather than library calls, and truth tables
  // are written as underscore-grouped binary (0b1001_0110) that a Python lexer breaks in half.
  // `# main ...` is Field's directive -- invisible to morpho's own tokenizer, so worth marking here.
  function registerMorphoLanguage() {
    if (!window.hljs || morphoRegistered || hljs.getLanguage("morpho")) {
      morphoRegistered = true;
      return;
    }

    hljs.registerLanguage("morpho", function(hljs) {
      return {
        name: "MorphoHDL",
        aliases: ["morpho", "morphohdl"],
        keywords: {
          keyword: "def return",
          built_in: "LUT SPLIT CAT REPEAT LSLICE HSLICE",
          literal: "ZERO ONE VOID"
        },
        contains: [
          { scope: "meta", begin: "#\\s*main\\b", end: "$", relevance: 10 },
          hljs.COMMENT("#", "$"),
          { scope: "meta", begin: "@morpho\\b", relevance: 10 },
          { scope: "params", begin: "\\bfallback\\b(?=\\s*=)", relevance: 0 },
          {
            scope: "title.function",
            begin: "\\bdef\\s+",
            end: "(?=\\()",
            excludeBegin: true,
            relevance: 0
          },
          {
            scope: "number",
            begin: "\\b(?:0b[01_]+|0x[0-9a-fA-F_]+|\\d[\\d_]*)\\b",
            relevance: 0
          }
        ]
      };
    });
    morphoRegistered = true;
  }

  // Clojure, for `data-lang=clojure` fences. highlight.js's common build does not carry it -- the
  // list in the comment at the top of this file is the measured one -- so without this a Clojure
  // fence renders as plain text, and `resolveLanguage` would be right to refuse to guess.
  //
  // Written rather than aliased because nothing in the common build is lexically a Lisp: `;` to end
  // of line is a comment in none of them, `:keyword` is a label or a ternary in most, and the two
  // shapes a Clojure box in Field is *full* of -- `(.moveTo f 0 0 0)` and `ClojureInterface/thisBox`
  // -- are punctuation everywhere else. Those two get their own rules below, which is the part a
  // stock Clojure grammar would not have.
  //
  // Deliberately not attempted: rainbow parens. `highlightLine` colours one line at a time, so
  // nesting depth at the start of a line is not knowable here. The editor does do it (Monaco's
  // `bracketPairColorization`, on in BootstrapMonacoInit.kt), which is why the Clojure page shows
  // an editor capture rather than claiming it for the fences.
  function registerClojureLanguage() {
    if (!window.hljs || clojureRegistered || hljs.getLanguage("clojure")) {
      clojureRegistered = true;
      return;
    }

    hljs.registerLanguage("clojure", function(hljs) {
      // Clojure symbol characters, minus `/` so that `str/join` reads as one token that is then not
      // a keyword -- which is the correct outcome, since `join` is not a core name.
      const SYMBOL = "[a-zA-Z_!<>*?+=$%&|.-][a-zA-Z0-9_!<>*?+=$%&|.'#-]*";
      return {
        name: "Clojure",
        aliases: ["clj", "edn"],
        keywords: {
          $pattern: SYMBOL,
          keyword:
            "def defn defn- defmacro defmulti defmethod defrecord defprotocol deftype defonce " +
            "fn let letfn loop recur if if-not if-let when when-not when-let cond condp case do " +
            "doseq dotimes for while ns require import refer in-ns var quote try catch finally " +
            "throw set! new reify extend-type extend-protocol binding with-open doto " +
            "-> ->> as-> some-> some->> cond-> cond->> and or not",
          literal: "true false nil",
          built_in:
            "map mapv mapcat filter remove reduce reductions into conj cons assoc assoc-in dissoc " +
            "update update-in get get-in first second last rest next take take-while drop " +
            "drop-while range repeat repeatedly iterate cycle count sort sort-by group-by " +
            "frequencies partition partition-all interleave interpose concat reverse distinct " +
            "apply comp partial juxt identity constantly str format pr-str print println prn " +
            "keys vals seq vec set list hash-map zipmap empty? some every? contains? " +
            "inc dec min max mod rem quot abs even? odd? nil? instance? type class"
        },
        contains: [
          // `#!` only as a first line, which is why it is anchored; `;` anywhere.
          { scope: "comment", begin: "(^#!|;)", end: "$", relevance: 0 },
          // `#_` elides the form after it. Only the reader macro is marked: colouring the elided
          // form needs paren matching, which a line-at-a-time highlighter does not have.
          { scope: "meta", begin: "#_", relevance: 10 },
          { scope: "regexp", begin: '#"', end: '"', contains: [hljs.BACKSLASH_ESCAPE], relevance: 10 },
          hljs.QUOTE_STRING_MODE,
          // `:keyword`, `::auto-resolved`, `:ns/qualified`. hljs's own Lisp grammars scope these
          // `symbol`, and the docs theme colours that distinctly from `keyword`.
          { scope: "symbol", begin: "::?" + SYMBOL + "(?:/" + SYMBOL + ")?", relevance: 0 },
          // Character literals, including the named ones. Before the number rule: `\1` is a char.
          {
            scope: "string",
            begin: "\\\\(?:newline|space|tab|formfeed|backspace|return|u[0-9a-fA-F]{4}|.)",
            relevance: 0
          },
          // Ratios (1/2), bigints (42N), bigdecimals (1.5M) and hex, none of which a C-family
          // number rule gets right.
          {
            scope: "number",
            begin: "\\b-?(?:0[xX][0-9a-fA-F]+|\\d+/\\d+|\\d+(?:\\.\\d*)?(?:[eE][-+]?\\d+)?[MN]?)\\b",
            relevance: 0
          },
          // `^:private`, `^String`, `#^{:doc "…"}`.
          { scope: "meta", begin: "#?\\^:?" + SYMBOL, relevance: 0 },
          // The name a `def*` form defines, rather than the definer: `(defn polyline [pts] …)`
          // should read as a definition of `polyline`. hljs 11's multi-class `begin` array.
          {
            begin: [/\(/, /def[a-z-]*|fn/, /\s+/, new RegExp(SYMBOL)],
            beginScope: { 2: "keyword", 4: "title.function" },
            relevance: 0
          },
          // Interop, which is most of what a Field box does: `(.moveTo f …)`, `(.getChildren b)`.
          { scope: "built_in", begin: "\\.[a-zA-Z][a-zA-Z0-9_]*\\b", relevance: 0 },
          // A capitalised name used as a class: `FLine.`, `ClojureInterface/thisBox`, `Math/PI`.
          { scope: "title.class", begin: "\\b[A-Z][a-zA-Z0-9_]*(?=[./])", relevance: 0 }
        ]
      };
    });
    clojureRegistered = true;
  }

  // RectSL, for `data-lang=rectsl` fences. Written rather than aliased to `forth` (which is how
  // StackSL is handled above) because the two differ on the one thing that matters most: RectSL
  // comments with `#` and Forth does not, so a Forth alias would tokenise every `# eight petals
  // fanned around a centre` as code and light up `centre`-shaped words inside it -- the exact
  // failure the note at the top of this file measured on GLSL-as-perl.
  //
  // The valuable part is lexical rather than a word list. RectSL says what a word does in its
  // spelling: `->name` is a mutator, and the cheatsheet's own Model section leads with "the arrow
  // is part of the word, not optional punctuation". So the mutator rule is a regex, not a list,
  // and a word added to the language is coloured correctly on the day it is added. `'( … )`
  // quotes, `0x` colour literals, `"ids"` and `#` comments are likewise shape, not vocabulary.
  //
  // The word list below is the ordinary (non-arrow) vocabulary, generated from the `word("…")`
  // registrations in `src/jvmMain/kotlin/afield/rectsl/` -- 229 of them, which is every word the
  // VM has. An unlisted word falls through as plain text, which is the right failure: uncoloured,
  // not miscoloured.
  //
  // Deliberately not attempted: colouring a whole `'( … )` quote as a unit, and the editor's
  // amber/blue split between operator words and structural ones. Both need more than a line of
  // context -- a quote spans lines and `highlightLine` colours one at a time -- and the editor
  // does do them (`src/commonMain/resources/rectsl.js`, decoration-based, whole-buffer).
  function registerRectSLLanguage() {
    if (!window.hljs || rectslRegistered || hljs.getLanguage("rectsl")) {
      rectslRegistered = true;
      return;
    }

    hljs.registerLanguage("rectsl", function(hljs) {
      // A RectSL word may end in `?`, `!`, `*` or `+` (`atom?`, `tcb!`, `time*`, `value+`) and may
      // carry digits and hyphens inside it (`f0`, `ease-in-out`, `kolakoski-gaps`).
      const WORD = /[a-z][a-z0-9-]*[?!*+]?/;
      return {
        name: "RectSL",
        aliases: ["rect-sl"],
        case_insensitive: false,
        keywords: {
          $pattern: WORD,
          keyword:
            // scene tree, selection, and the words that walk or filter it
            "rect group end end-group id rect? group? copy clone copy-deep clone-deep " +
            "all roots selected children descendants rects groups tagged tagged? each map filter where " +
            // loops, arrays, and the per-copy context they publish
            "times repeat range apply defer i n loop-count array grid radial arc spiral phyllotaxis sunflower " +
            "f f0 fc ic col row cols rows colc rowc " +
            // the Functions bridge
            "ease ease-in ease-out ease-in-out ease-smoothstep smooth gaussian noise fbm sample reflect tile " +
            // tracks, and reading a channel's curve back out
            "tcb linear hold tcb! track linear-track hold-track track-ref free-param " +
            "x-track y-track w-track h-track rot-track rotation-track scale-x-track scale-y-track " +
            "alpha-track z-track layer-track " +
            "delay-time scale-time reverse-time loop-time pingpong-time time+ time* snap-time " +
            "value+ value* clamp-values keys-before keys-after keys-between " +
            // data and the chart / plotting layers
            "data linspace normalize extent dmin dmax data-len data-at data-map colormap cmap " +
            "bars heat heatmap scatter axes line plot area points colorbar legend " +
            // the musical layer: clock, events, patterns, and their transforms
            "beats cycles cycle-secs scene-cycles pat strip t dur cyc step atom atom? param param? " +
            "mini sine cosine saw isaw tri square rand perlin nums texts segment pat-range " +
            "quantise quantize bipolar euclid kolakoski kolakoski-gaps hold-pat " +
            "fast slow rev palindrome iter iter-back ply stut linger pat-rot shuffle degrade-by " +
            "swing swing-by press press-by pat-delay every off superimpose inside outside " +
            "sometimes-by stack-pat cat-pat " +
            // stack shuffles and scalar math
            "dup drop swap over add sub mul div mod pow min max neg negate abs floor ceil fract " +
            "sqrt sin cos clamp sat saturate mix lerp smoothstep eq neq lt lte gt gte and or not",
          // Red, with the numbers: `pi` and `tau` are constants, and the unit and fit words are
          // the closest thing the language has to an enum. None is a registered word -- `->wall`
          // and `->fit` read them forward out of the source -- so they exist only here.
          literal: "pi tau meters meter m pixels pixel px abstract units unit contain cover stretch"
        },
        contains: [
          // `#` to end of line, which also covers the `#rectsl` header -- it *is* a comment.
          { scope: "comment", begin: /#/, end: /$/, relevance: 0 },
          hljs.QUOTE_STRING_MODE,
          // The mutators, by shape rather than by name. Ends with an optional `*` for `->opacity*`.
          { scope: "symbol", begin: /->[a-z][a-z0-9-]*\*?/, relevance: 10 },
          // A quote's delimiters. Only the delimiters: what is inside them is ordinary RectSL and
          // should keep reading as itself.
          { scope: "symbol", begin: /'\(|\)/, relevance: 10 },
          // Paint, which the editor also colours as a writer rather than as vocabulary.
          { scope: "symbol", begin: /\b(?:solid|rgba?|material)\b/, relevance: 0 },
          // Colour literals, before the number rule so `0xffaa33` is not read as `0` then a word.
          { scope: "number", begin: /\b0[xX][0-9a-fA-F]+\b/, relevance: 10 },
          { scope: "number", begin: /-?\b(?:\d+\.\d*|\.\d+|\d+)(?:[eE][-+]?\d+)?\b/, relevance: 0 },
          // The symbolic operators, longest first so `<=` is not read as `<` then `=`. `=` is also
          // the optional separator inside a track key (`0=0.2`), which is the same colour either way.
          { scope: "operator", begin: /<=|>=|!=|<>|[-+*/<>=]/, relevance: 0 },
          // `: name … ;` — the name being defined, and the delimiters that frame a definition or
          // close a rect body.
          {
            begin: [/:/, /\s+/, WORD],
            beginScope: { 1: "operator", 3: "title.function" },
            relevance: 10
          },
          { scope: "operator", begin: /;/, relevance: 0 }
        ]
      };
    });
    rectslRegistered = true;
  }

  // GLSL, for `data-lang=glsl` fences -- 56 of them across field_probes, gpu_state, path_tracing,
  // ray_tracing_examples, neural_particles, flow_grain, afield_four_graphics and the chain pages.
  // The common highlight.js build has no glsl at all; this file used to alias it to `cpp`, which
  // got the comments, braces and numbers right and then stopped. Everything that carries meaning in
  // a shader -- the types, the storage and layout qualifiers, the `gl_` builtins, the preprocessor,
  // the builtin function library -- is vocabulary cpp does not have, so it all fell through as
  // plain identifiers.
  //
  // The vocabulary is mirrored from the editor's own GLSL grammar,
  // `src/commonMain/resources/glsl.js` (Monarch, `bithero/glsl`), so a fence and the editor agree
  // about what a word is. Where that grammar lists a family exhaustively -- 180-odd sampler,
  // texture and image types -- this one matches the family by shape instead, because the list is
  // generated in spelling (`isampler2DArrayShadow` is prefix + dimension + array + shadow) and a
  // regex cannot go stale the way a transcribed list can.
  //
  // Three things here that a stock GLSL grammar would not have:
  //
  //   - Field's template spans. `{% property "fieldProbe" %}` and `{{ pc.dec }}` are how a Field
  //     shader pulls in a preamble or a generated block, they appear in the docs corpus more often
  //     than any GLSL builtin except `vec3`, and they are not GLSL -- so they are scoped `meta`,
  //     the same colour as the `#` preprocessor, which is what they are the Field-side equivalent
  //     of. The editor colours them too (`delimiter.template`).
  //   - `field…` helpers as builtins, by shape (`fieldProbe`, `fieldStatsRecord`,
  //     `fieldStatsQuantile`). Inside a GLSL fence, an identifier spelled that way came from an
  //     injected Field preamble, so it is a builtin from the shader author's point of view. Shape
  //     rather than a list, for the same reason as the sampler types.
  //   - Layout qualifier names. `set`, `binding`, `push_constant`, `std430`, `local_size_x`,
  //     `rgba8`, `buffer_reference` are meaningful only inside `layout(…)` and are not keywords
  //     anywhere else, so they are scoped `attr` and only within the parens.
  //
  // A builtin function is only coloured as one when it is *called* (`BUILTIN_CALL` requires the
  // open paren). `texture` is the builtin, `texture2D` is a type, and `length`, `data` and `mix`
  // are all plausible variable names in this corpus -- gating on the paren keeps a variable named
  // `normal` from reading as `normalize`'s cousin.
  //
  function registerGlslLanguage() {
    if (!window.hljs || glslRegistered || hljs.getLanguage("glsl")) {
      glslRegistered = true;
      return;
    }

    hljs.registerLanguage("glsl", function(hljs) {
      // Control flow and declaration structure, plus the storage, precision and interpolation
      // qualifiers -- `storage` and `keywords` in the editor's grammar, one colour here because a
      // fence has fewer colours than an editor theme does.
      const KEYWORDS = [
        "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue",
        "return", "discard", "struct", "subroutine",
        "in", "out", "inout", "uniform", "buffer", "shared", "layout", "attribute", "varying",
        "precision", "highp", "mediump", "lowp", "const", "centroid", "sample", "patch",
        "smooth", "flat", "noperspective", "coherent", "volatile", "restrict", "readonly",
        "writeonly",
        // Vulkan ray tracing storage classes: the qualifier that makes a variable a hit attribute
        // or a ray payload. GLSL 4.6 + GL_EXT_ray_tracing.
        "hitAttributeEXT", "rayPayloadEXT", "rayPayloadInEXT", "callableDataEXT",
        "callableDataInEXT", "shaderRecordEXT"
      ];

      // The scalar types and the handful of opaque ones that are not spelled as a family. The
      // vector, matrix, sampler, texture and image families are matched by shape below.
      const TYPES = [
        "void", "bool", "int", "uint", "float", "double", "atomic_uint",
        "accelerationStructureEXT", "rayQueryEXT"
      ];

      // GLSL 4.6's builtin function library, in the order the spec groups it.
      const BUILTIN_FUNCTIONS = [
        // angle and trigonometry, exponential
        "radians", "degrees", "sin", "cos", "tan", "asin", "acos", "atan", "sinh", "cosh", "tanh",
        "asinh", "acosh", "atanh", "pow", "exp", "log", "exp2", "log2", "sqrt", "inversesqrt",
        // common
        "abs", "sign", "floor", "trunc", "round", "roundEven", "ceil", "fract", "mod", "modf",
        "min", "max", "clamp", "mix", "step", "smoothstep", "isnan", "isinf", "fma", "frexp",
        "ldexp", "floatBitsToInt", "floatBitsToUint", "intBitsToFloat", "uintBitsToFloat",
        // packing
        "packUnorm2x16", "packSnorm2x16", "packUnorm4x8", "packSnorm4x8", "unpackUnorm2x16",
        "unpackSnorm2x16", "unpackUnorm4x8", "unpackSnorm4x8", "packHalf2x16", "unpackHalf2x16",
        "packDouble2x32", "unpackDouble2x32",
        // geometry and matrices
        "length", "distance", "dot", "cross", "normalize", "faceforward", "reflect", "refract",
        "matrixCompMult", "outerProduct", "transpose", "determinant", "inverse",
        // vector relational
        "lessThan", "lessThanEqual", "greaterThan", "greaterThanEqual", "equal", "notEqual",
        "any", "all", "not",
        // integer
        "uaddCarry", "usubBorrow", "umulExtended", "imulExtended", "bitfieldExtract",
        "bitfieldInsert", "bitfieldReverse", "bitCount", "findLSB", "findMSB",
        // texture and image
        "textureSize", "textureQueryLod", "textureQueryLevels", "textureSamples", "texture",
        "textureProj", "textureLod", "textureOffset", "texelFetch", "texelFetchOffset",
        "textureProjOffset", "textureLodOffset", "textureProjLod", "textureProjLodOffset",
        "textureGrad", "textureGradOffset", "textureProjGrad", "textureProjGradOffset",
        "textureGather", "textureGatherOffset", "textureGatherOffsets",
        "imageSize", "imageSamples", "imageLoad", "imageStore", "imageAtomicAdd", "imageAtomicMin",
        "imageAtomicMax", "imageAtomicAnd", "imageAtomicOr", "imageAtomicXor",
        "imageAtomicExchange", "imageAtomicCompSwap", "subpassLoad",
        // derivatives and interpolation
        "dFdx", "dFdy", "dFdxFine", "dFdyFine", "dFdxCoarse", "dFdyCoarse", "fwidth", "fwidthFine",
        "fwidthCoarse", "interpolateAtCentroid", "interpolateAtSample", "interpolateAtOffset",
        // atomics, barriers, invocation control
        "atomicAdd", "atomicMin", "atomicMax", "atomicAnd", "atomicOr", "atomicXor",
        "atomicExchange", "atomicCompSwap", "atomicCounter", "atomicCounterIncrement",
        "atomicCounterDecrement", "barrier", "memoryBarrier", "memoryBarrierAtomicCounter",
        "memoryBarrierBuffer", "memoryBarrierShared", "memoryBarrierImage", "groupMemoryBarrier",
        "emitVertex", "endPrimitive",
        // Vulkan ray tracing and debug printf
        "traceRayEXT", "reportIntersectionEXT", "ignoreIntersectionEXT", "terminateRayEXT",
        "executeCallableEXT", "rayQueryInitializeEXT", "rayQueryProceedEXT",
        "rayQueryTerminateEXT", "rayQueryGetIntersectionTEXT",
        "rayQueryGetIntersectionTypeEXT", "debugPrintfEXT"
      ];

      // The words Field's own template tags are built from -- `templateWords` in the editor grammar.
      const TEMPLATE_WORDS = [
        "if", "else", "elif", "elseif", "endif", "for", "endfor", "while", "endwhile",
        "include", "copyPC"
      ];

      // The scalar types are a mode rather than a `keywords` entry because a `contains` rule wins
      // over keyword matching, and the rule that colours a call (`USER_CALL`) would otherwise take
      // `int(x)`, `uint(bits)` and `float(n)` -- GLSL's constructor-syntax casts, which the corpus
      // is full of -- and colour them as functions the shader defines.
      const SCALAR_TYPE = new RegExp("\\b(?:" + TYPES.join("|") + ")\\b");
      // `vec3`, `ivec4`, `mat4`, `dmat3x2`. One regex rather than 40 entries.
      const VECTOR_OR_MATRIX_TYPE = /\b(?:[ibud]?vec[234]|d?mat[234](?:x[234])?)\b/;
      // `sampler2D`, `isampler2DArray`, `image2D`, `texture2DMSArray`, `usampler2DRectShadow`,
      // `subpassInputMS`, and bare `sampler`/`samplerShadow` for a separate-sampler binding. The
      // longer spellings come first so `samplerShadow` is not read as `sampler` plus a word.
      const OPAQUE_TYPE =
        /\b(?:[iu]?(?:sampler|texture|image)(?:1D|2D|3D|Cube|Buffer|2DRect)(?:Array)?(?:Shadow|MS(?:Array)?)?|[iu]?subpassInput(?:MS)?|samplerShadow|sampler)\b/;
      const BUILTIN_CALL = new RegExp("\\b(?:" + BUILTIN_FUNCTIONS.join("|") + ")(?=\\s*\\()");
      const TEMPLATE_WORD = new RegExp("\\b(?:" + TEMPLATE_WORDS.join("|") + ")\\b");
      // A call that is not a builtin and not a type constructor. The control-flow words are
      // followed by `(` too, and a `contains` rule wins over keyword matching, so they have to be
      // excluded here or `if (` would render as a function named `if`.
      const USER_CALL =
        /\b(?!(?:if|for|while|switch|return|do|else|layout|struct)\b)[A-Za-z_]\w*(?=\s*\()/;

      return {
        name: "GLSL",
        aliases: ["vert", "frag", "comp", "geom", "rgen", "rchit", "rahit", "rmiss", "rint"],
        case_insensitive: false,
        keywords: {
          keyword: KEYWORDS.join(" "),
          literal: "true false"
        },
        contains: [
          hljs.C_LINE_COMMENT_MODE,
          hljs.C_BLOCK_COMMENT_MODE,
          // Field's template expression and tag spans, delimiters included: not GLSL, and the
          // reader should be able to see that at a glance.
          {
            scope: "meta",
            begin: /\{\{/,
            end: /\}\}/,
            relevance: 10,
            contains: [
              hljs.QUOTE_STRING_MODE,
              { scope: "attr", match: /[A-Za-z_][\w.]*/ }
            ]
          },
          {
            scope: "meta",
            begin: /\{%/,
            end: /%\}/,
            relevance: 10,
            contains: [
              hljs.QUOTE_STRING_MODE,
              { scope: "keyword", match: TEMPLATE_WORD },
              { scope: "attr", match: /[A-Za-z_][\w.]*/ }
            ]
          },
          // The preprocessor: `#version 460`, `#extension … : require`, `#include "…"`, and the
          // conditional family. Coloured as one span, with the version number and the include path
          // keeping their own colours inside it.
          {
            scope: "meta",
            begin: /^[ \t]*#[ \t]*[a-z_]+/,
            end: /$/,
            relevance: 10,
            contains: [
              hljs.QUOTE_STRING_MODE,
              { scope: "string", begin: /</, end: />/ },
              { scope: "number", match: /\b\d+\b/ }
            ]
          },
          // `gl_FragCoord`, `gl_LaunchIDEXT`, `gl_RayFlagsOpaqueEXT`. By prefix, because the `gl_`
          // namespace is reserved for exactly this and every extension adds to it.
          { scope: "built_in", match: /\bgl_[A-Za-z_]\w*/, relevance: 10 },
          // Field's injected helpers, from `{% property "fieldProbe" %}` and friends.
          { scope: "built_in", match: /\bfield(?:Probe|Stats)[A-Za-z0-9_]*/, relevance: 10 },
          // `layout(set = 0, binding = 1, std430)`. The qualifier names are `attr` and only here.
          {
            begin: [/\blayout\b/, /[ \t]*/, /\(/],
            beginScope: { 1: "keyword" },
            end: /\)/,
            relevance: 10,
            contains: [
              { scope: "attr", match: /\b[a-z_]\w*\b/ },
              { scope: "number", match: /\b\d+\b/ }
            ]
          },
          { scope: "type", match: SCALAR_TYPE, relevance: 0 },
          { scope: "type", match: VECTOR_OR_MATRIX_TYPE, relevance: 0 },
          { scope: "type", match: OPAQUE_TYPE, relevance: 0 },
          { scope: "built_in", match: BUILTIN_CALL, relevance: 0 },
          // `struct Payload {` — the name being declared.
          {
            begin: [/\bstruct\b/, /\s+/, /[A-Za-z_]\w*/],
            beginScope: { 1: "keyword", 3: "type" },
            relevance: 10
          },
          { scope: "title.function", match: USER_CALL, relevance: 0 },
          // An UpperCamel identifier that is not a call: in this corpus that is a struct or an
          // interface block -- `State state;`, `Material material;`, `Payload payload;`. A
          // heuristic, and the one place this grammar guesses: an UpperCamel *function* declared
          // without a call site on the same line would read as a type. Accepted because the
          // struct-heavy pages (gpu_state, path_tracing) are the ones that need it, and because
          // being read as a type is a near miss rather than a keyword inside a comment.
          { scope: "type", match: /\b[A-Z][A-Za-z0-9_]*\b/, relevance: 0 },
          // C numeric literals, with GLSL's `u`/`f`/`lf` suffixes. `1.0f`, `3u`, `0xffu`, `1e-3`.
          {
            scope: "number",
            match: /\b0[xX][0-9a-fA-F]+[uU]?|\b\d+[uU]\b|(?:\b\d+\.\d*|\.\d+|\b\d+)(?:[eE][-+]?\d+)?(?:[fF]|lf|LF)?/,
            relevance: 0
          }
        ]
      };
    });
    glslRegistered = true;
  }

  /**
   * Register every grammar this repo adds to highlight.js.
   *
   * One function because there are three call sites and they used to disagree: `highlightLine`
   * registered Forth only, so a `data-lang=morpho` fence rendered plain unless `ensureHighlight`
   * had run first. Adding a language should be one edit, not three.
   */
  function registerFieldLanguages() {
    registerForthLanguage();
    registerPostScriptLanguage();
    registerLogoLanguage();
    registerMorphoLanguage();
    registerClojureLanguage();
    registerRectSLLanguage();
    registerGlslLanguage();
    registerSlangLanguage();
    registerFieldMLLanguage();
    registerMojoLanguage();
    registerReferenceLanguages();
  }

  // Mojo, for `data-lang=mojo` fences. Python-shaped, so `#` comments and Python's strings, but not
  // Python: `var`, `struct`, `comptime`, `raises`, `abi`, `ref`/`mut`/`out`/`deinit` are keywords,
  // the SIMD and fixed-width numeric types are the vocabulary, and `def f[w: Int](i: Int) {var b}:`
  // carries parameters in brackets and a capture list in braces. The word lists mirror the editor's
  // Monarch grammar (src/commonMain/resources/mojo.js), Field's prelude (field.mojo) included.
  function registerMojoLanguage() {
    if (!window.hljs || mojoRegistered || hljs.getLanguage("mojo")) {
      mojoRegistered = true;
      return;
    }

    hljs.registerLanguage("mojo", function(hljs) {
      return {
        name: "Mojo",
        aliases: ["mojo"],
        keywords: {
          keyword:
            "def fn struct trait enum union extension comptime alias var ref mut out owned deinit read " +
            "raises abi thin capturing if elif else for in while break continue return pass try except " +
            "finally raise with as match case from import and or not is lambda del assert where",
          type:
            "String Int UInt Bool Float16 Float32 Float64 Int8 Int16 Int32 Int64 UInt8 UInt16 UInt32 " +
            "UInt64 SIMD DType List Dict Set Optional Error Pointer OpaquePointer StringSpan StaticString " +
            "Span Tuple Lines Buffer",
          built_in:
            "print len range abs min max round sqrt sin cos tan exp log pi vectorize " +
            "display buffer number set_number slider frame now show",
          literal: "True False None Self self"
        },
        contains: [
          hljs.HASH_COMMENT_MODE,
          { scope: "string", begin: /[tf]?"""/, end: /"""/, contains: [hljs.BACKSLASH_ESCAPE] },
          { scope: "string", begin: /[tf]?"/, end: /"/, illegal: /\n/, contains: [hljs.BACKSLASH_ESCAPE] },
          { scope: "string", begin: /[tf]?'/, end: /'/, illegal: /\n/, contains: [hljs.BACKSLASH_ESCAPE] },
          { scope: "meta", begin: /@[A-Za-z_]\w*/ },
          { match: [/\b(?:def|fn)/, /\s+/, /[A-Za-z_]\w*/], scope: { 1: "keyword", 3: "title.function" } },
          { match: [/\b(?:struct|trait)/, /\s+/, /[A-Za-z_]\w*/], scope: { 1: "keyword", 3: "title.class" } },
          {
            scope: "number",
            begin: /\b(?:0x[0-9a-fA-F_]+|0b[01_]+|\d[\d_]*(?:\.\d+)?(?:[eE][+-]?\d+)?)\b/,
            relevance: 0
          }
        ]
      };
    });
    mojoRegistered = true;
  }

  function registerReferenceLanguages() {
    if (!window.hljs) return;
    // Keep Kotlin's string/comment handling; add lexical call and type tokens for
    // short signatures and prose inline code, where the standard grammar otherwise colours
    // almost nothing.
    if (!hljs.getLanguage("kotlin-reference")) {
      hljs.registerLanguage("kotlin-reference", function(hljs) {
        const kotlin = hljs.getLanguage("kotlin").rawDefinition();
        return {
          ...kotlin,
          name: "Kotlin reference",
          contains: [...kotlin.contains,
            { className: "title.function", match: /\b(?!if\b|when\b|for\b|while\b|catch\b)[A-Za-z_]\w*(?=\s*\()/ },
            { className: "type", match: /\b[A-Z][A-Za-z0-9_]*/ },
            { className: "punctuation", match: /[().,{}\[\]:;]/ }
          ]
        };
      });
    }
    if (!hljs.getLanguage("petri")) {
      hljs.registerLanguage("petri", function(hljs) {
        return {
          name: "Petri notation",
          keywords: { keyword: "step event timed order priority round-robin random carry black swap stack cat fastcat rev palindrome degrade fast2 slow2 sum inc count" },
          contains: [hljs.C_LINE_COMMENT_MODE, hljs.QUOTE_STRING_MODE, hljs.APOS_STRING_MODE,
            { className: "meta", match: /#petri\b|!(?:timing|grid|conflict|seed)\b/ },
            { className: "attr", match: /\b(?:delay|pri|w)(?==)/ },
            { className: "number", match: /#?-?\b\d+(?:\.\d+)?(?:\/\d+)?/ },
            { className: "operator", match: /-\[|\]->|=>|[@:^+*~&=,]/ }
          ]
        };
      });
    }
    if (!hljs.getLanguage("fnrewrite")) {
      hljs.registerLanguage("fnrewrite", function(hljs) {
        return {
          name: "Function rewrite",
          contains: [hljs.C_LINE_COMMENT_MODE, hljs.HASH_COMMENT_MODE,
            { begin: /@\{|\$\{/, end: /\}/, subLanguage: "kotlin",
              contains: [{ begin: /\{/, end: /\}/, contains: ["self"] }] },
            hljs.QUOTE_STRING_MODE, hljs.C_NUMBER_MODE,
            { className: "variable", match: /\?[A-Za-z_]\w*/ },
            { className: "operator", match: /=>|->|==|!=|>=|<=|[>|&!*=+\/-]/ },
            { className: "title.function", match: /\b[A-Za-z_]\w*(?=\s*\()/ }
          ]
        };
      });
    }
  }

  // Match FieldML's tokenizer, including nested (* ... *) comments. OCaml's
  // grammar is not a substitute: FieldML also has // comments and its own types.
  function registerFieldMLLanguage() {
    if (!window.hljs || hljs.getLanguage("fieldml")) return;
    hljs.registerLanguage("fieldml", function(hljs) {
      return {
        name: "FieldML",
        keywords: {
          keyword: "let in fun if then else type match with",
          literal: "true false",
          type: "Int Float Bool String Unit Vec2 Vec3 Vec4 FLine Host"
        },
        contains: [
          hljs.C_LINE_COMMENT_MODE,
          hljs.COMMENT(/\(\*/, /\*\)/, { contains: ["self"] }),
          hljs.QUOTE_STRING_MODE,
          { className: "number", match: /\b\d+(?:\.\d+)?/ },
          { className: "type", match: /'[a-z][\w']*|\b[A-Z][\w']*/ },
          { className: "operator", match: /\|>|->|==|!=|<=|>=|&&|\|\||\+\+|::|[=+*\/<>-]/ }
        ]
      };
    });
  }

  function ensureHighlight() {
    if (window.hljs) {
      registerFieldLanguages();
      return Promise.resolve();
    }
    if (highlightPromise) return highlightPromise;
    highlightPromise = new Promise((resolve, reject) => {
      const script = document.createElement("script");
      script.src = HIGHLIGHT_URL;
      script.referrerPolicy = "no-referrer";
      script.onload = () => {
        registerFieldLanguages();
        resolve();
      };
      script.onerror = (err) => reject(err);
      document.head.appendChild(script);
    }).catch((err) => {
      console.warn("highlight.js failed to load", err);
    });
    return highlightPromise;
  }

  function normalizeBlock(text) {
    if (!text) return "";
    const lines = text.replace(/\r\n?/g, "\n").split("\n");
    while (lines.length && lines[0].trim() === "") lines.shift();
    while (lines.length && lines[lines.length - 1].trim() === "") lines.pop();
    let indent = null;
    for (const line of lines) {
      if (!line.trim()) continue;
      const match = line.match(/^\s*/);
      const spaces = match ? match[0].length : 0;
      indent = indent === null ? spaces : Math.min(indent, spaces);
    }
    if (indent && indent > 0) {
      return lines.map((l) => l.slice(indent)).join("\n");
    }
    return lines.join("\n");
  }

  function toLines(text) {
    if (!text) return [];
    const arr = text.split("\n");
    if (arr.length && arr[0] === "") arr.shift();
    if (arr.length && arr[arr.length - 1] === "") arr.pop();
    return arr;
  }

  // Parse `:::fold [label]` / `:::endfold` region markers out of a static block. The marker
  // lines are removed (they never render or execute); the enclosed lines stay in the code and
  // are recorded as a collapsible region [start, end) in the CLEANED line indexing.
  function parseFoldMarkers(code) {
    const beginRe = /^\s*:::fold(?:\s+(.*\S))?\s*$/;
    const endRe = /^\s*:::endfold\s*$/;
    const lines = toLines(code);
    const out = [];
    const regions = [];
    let open = null;
    let id = 0;
    for (const line of lines) {
      const begin = line.match(beginRe);
      if (begin) {
        open = { start: out.length, label: (begin[1] || "").trim() };
        continue;
      }
      if (endRe.test(line)) {
        if (open) {
          regions.push({ id: id++, start: open.start, end: out.length, label: open.label });
          open = null;
        }
        continue;
      }
      out.push(line);
    }
    if (open) regions.push({ id: id++, start: open.start, end: out.length, label: open.label });
    return { code: out.join("\n"), regions };
  }

  function diffMyers(a, b) {
    const N = a.length;
    const M = b.length;
    const max = N + M;
    const offset = max;
    const V = new Array(2 * max + 1).fill(-1);
    const trace = [];

    V[offset + 1] = 0;

    for (let d = 0; d <= max; d++) {
      const Vd = V.slice();
      trace.push(Vd);
      for (let k = -d; k <= d; k += 2) {
        const idx = offset + k;
        let x;
        if (k === -d || (k !== d && V[idx - 1] < V[idx + 1])) {
          x = V[idx + 1];
        } else {
          x = V[idx - 1] + 1;
        }
        let y = x - k;
        while (x < N && y < M && a[x] === b[y]) {
          x += 1;
          y += 1;
        }
        V[idx] = x;
        if (x >= N && y >= M) {
          trace[trace.length - 1] = V.slice();
          return backtrack(trace, a, b, offset);
        }
      }
    }
    return [];
  }

  function backtrack(trace, a, b, offset) {
    let x = a.length;
    let y = b.length;
    const ops = [];

    for (let d = trace.length - 1; d >= 0; d--) {
      const V = trace[d];
      const k = x - y;
      const idx = offset + k;
      let prevK;
      if (k === -d || (k !== d && V[idx - 1] < V[idx + 1])) {
        prevK = k + 1;
      } else {
        prevK = k - 1;
      }
      const prevX = V[offset + prevK];
      const prevY = prevX - prevK;

      while (x > prevX && y > prevY) {
        ops.push({ type: "equal", line: a[x - 1] });
        x -= 1;
        y -= 1;
      }

      if (d === 0) break;

      if (x === prevX) {
        ops.push({ type: "insert", line: b[prevY] });
        y -= 1;
      } else {
        ops.push({ type: "delete", line: a[prevX] });
        x -= 1;
      }
    }

    return ops.reverse();
  }

  function inlineReplacement(before, after) {
    const tokens = (line) => line.match(/[\p{L}\p{N}_]+|\s+|[^\s]/gu) || [];
    const edits = diffMyers(tokens(before), tokens(after));
    const unchanged = edits.reduce((count, edit) => {
      return count + (edit.type === "equal" ? edit.line.replace(/\s/g, "").length : 0);
    }, 0);
    const length = Math.max(before.replace(/\s/g, "").length, after.replace(/\s/g, "").length);
    if (unchanged < 4 || unchanged < length * 0.6) return [];
    return edits.filter((edit) => edit.type !== "delete")
      .map((edit) => ({ type: edit.type, text: edit.line }));
  }

  function matchReplacementLines(deletes, inserts) {
    const matches = new Map();
    // Large or ambiguous rewrites read better as line changes.
    if (deletes.length * inserts.length > 128) return matches;
    const candidates = [];
    const oldCounts = new Map();
    const newCounts = new Map();
    for (const [oldIndex, before] of deletes.entries()) {
      for (const [newIndex, after] of inserts.entries()) {
        const segments = inlineReplacement(before, after);
        if (!segments.length) continue;
        candidates.push({ oldIndex, newIndex, segments });
        oldCounts.set(oldIndex, (oldCounts.get(oldIndex) || 0) + 1);
        newCounts.set(newIndex, (newCounts.get(newIndex) || 0) + 1);
      }
    }
    const unique = candidates.filter(({ oldIndex, newIndex }) =>
      oldCounts.get(oldIndex) === 1 && newCounts.get(newIndex) === 1);
    for (const { oldIndex, newIndex, segments } of unique) {
      if (unique.some((other) => (other.oldIndex - oldIndex) * (other.newIndex - newIndex) < 0)) continue;
      matches.set(newIndex, segments);
    }
    return matches;
  }

  function buildSteps(from, to) {
    const a = toLines(from);
    const b = toLines(to);
    const ses = diffMyers(a, b);

    const stepsOut = [];
    let cursor = 0;
    let sourceIndex = 0;
    for (let i = 0; i < ses.length;) {
      const op = ses[i];
      if (op.type === "equal") {
        cursor += 1;
        sourceIndex += 1;
        i += 1;
        continue;
      }

      const deletes = [];
      const inserts = [];
      while (i < ses.length && ses[i].type !== "equal") {
        const edit = ses[i++];
        (edit.type === "delete" ? deletes : inserts).push(edit.line);
      }
      const kind = deletes.length ? (inserts.length ? "replace" : "delete") : "insert";
      const inline = matchReplacementLines(deletes, inserts);
      stepsOut.push({ kind, index: cursor, sourceIndex, deletes, inserts, inline });
      sourceIndex += deletes.length;
      cursor += inserts.length;
    }

    return stepsOut;
  }

  function escapeHtml(str) {
    return str
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function highlightLine(line, language) {
    if (!window.hljs) return escapeHtml(line === "" ? "\u00a0" : line);
    registerFieldLanguages();
    const source = line === "" ? " " : line;
    const resolved = resolveLanguage(language);
    // No guessing: an unknown declared language renders as escaped plain text. See LANGUAGE_ALIASES.
    // An empty line takes the same non-breaking space the no-hljs path above uses, so a blank
    // line in an unhighlighted fence keeps its height instead of collapsing.
    if (!resolved) return escapeHtml(line === "" ? "\u00a0" : line);
    const html = hljs.highlight(source, { language: resolved, ignoreIllegals: true }).value;
    return line === "" ? html.replace(" ", "&nbsp;") : html;
  }

  // Highlights the fence as one source so multi-line constructs (`/* … */`, raw strings) keep
  // their scope on continuation lines, then splits hljs's HTML at newlines, closing the spans open
  // at each break and reopening them on the next line so every line stays self-contained.
  function highlightLines(lines, language) {
    if (!window.hljs) return lines.map((line) => highlightLine(line, language));
    registerFieldLanguages();
    const resolved = resolveLanguage(language);
    if (!resolved) return lines.map((line) => highlightLine(line, language));
    const html = hljs.highlight(lines.join("\n"), { language: resolved, ignoreIllegals: true }).value;
    const out = [];
    const open = [];
    let current = "";
    const tag = /<span[^>]*>|<\/span>|\n/g;
    let last = 0;
    let m;
    while ((m = tag.exec(html)) !== null) {
      current += html.slice(last, m.index);
      last = tag.lastIndex;
      if (m[0] === "\n") {
        out.push(current + "</span>".repeat(open.length));
        current = open.join("");
      } else if (m[0] === "</span>") {
        open.pop();
        current += m[0];
      } else {
        open.push(m[0]);
        current += m[0];
      }
    }
    out.push(current + html.slice(last));
    return out.map((h, i) => (lines[i] === "" ? h + "&nbsp;" : h));
  }

  // A line that carries no code -- blank, or nothing but comment -- gets no line number, so the
  // gutter counts only the lines a reader would step through. Numbering is not compacted: the
  // numbered lines keep their real positions.
  const proseProbe = typeof document !== "undefined" ? document.createElement("div") : null;
  function isProseLine(line, html) {
    if (line.trim() === "") return true;
    if (!html || !proseProbe) return false;
    proseProbe.innerHTML = html;
    let commentText = "";
    for (const c of proseProbe.querySelectorAll(".hljs-comment")) {
      if (!c.parentElement.closest(".hljs-comment")) commentText += c.textContent;
    }
    return commentText.trim() !== "" && commentText.replace(/\s/g, "") === proseProbe.textContent.replace(/\s/g, "");
  }

  function applyInlineToHighlighted(html, segments) {
    const container = document.createElement("div");
    container.innerHTML = html === "" ? "&nbsp;" : html;
    let segIdx = 0;
    let segOffset = 0;

    function walk(node) {
      if (segIdx >= segments.length) return;
      if (node.nodeType === Node.TEXT_NODE) {
        const text = node.nodeValue || "";
        const parts = [];
        let pos = 0;
        while (pos < text.length && segIdx < segments.length) {
          const seg = segments[segIdx];
          const remainingSeg = seg.text.length - segOffset;
          const remainingText = text.length - pos;
          const take = Math.min(remainingSeg, remainingText);
          const chunk = text.slice(pos, pos + take);

          if (seg.type === "insert") {
            const span = document.createElement("span");
            span.className = "ch-ins";
            span.textContent = chunk;
            parts.push(span);
          } else {
            parts.push(document.createTextNode(chunk));
          }

          pos += take;
          segOffset += take;
          if (segOffset >= seg.text.length) {
            segIdx += 1;
            segOffset = 0;
          }
        }
        if (pos < text.length) {
          parts.push(document.createTextNode(text.slice(pos)));
        }

        const parent = node.parentNode;
        if (parent) {
          for (const part of parts) parent.insertBefore(part, node);
          parent.removeChild(node);
        }
      } else if (node.nodeType === Node.ELEMENT_NODE) {
        const children = Array.from(node.childNodes);
        for (const child of children) walk(child);
      }
    }

    walk(container);
    return container.innerHTML;
  }

  class DiffPlayer {
    constructor(container, options) {
      this.container = container;
      this.language = options.language || "kotlin";
      // The line number the block's first line carries. 1 for an ordinary example; for a fence cut
      // out of a real file it is where that fence starts, so the gutter reads as the file does.
      this.startLine = Number.isFinite(options.startLine) && options.startLine > 0
        ? options.startLine
        : 1;
      this.codeStart = options.before || "";
      this.codeEnd = options.after ?? options.before ?? "";
      // Pull out :::fold/:::endfold regions before anything else counts lines or diffs.
      const foldStart = parseFoldMarkers(this.codeStart);
      const foldEnd = parseFoldMarkers(this.codeEnd);
      this.codeStart = foldStart.code;
      this.codeEnd = foldEnd.code;
      this.foldsBefore = foldStart.regions;
      this.foldsAfter = foldEnd.regions;
      this.showFullCode = false;
      this.expandedGaps = new Set();
      this.staticMode = Boolean(options.static) || this.codeStart === this.codeEnd;
      this.steps = this.staticMode ? [] : buildSteps(this.codeStart, this.codeEnd);
      this.markers = new Map();
      this.inlineHighlights = new Map();
      this.stateLines = toLines(this.codeStart);
      this.appliedSteps = 0;
      this.isPlaying = false;
      if (options.showFinalFirst !== false && this.steps.length) {
        this.fastForwardToEnd();
      }
      this.buildDom();
      this.render(this.stateLines);
      ensureHighlight().then(() => this.render(this.stateLines));
    }

    buildDom() {
      const wrap = document.createElement("div");
      wrap.className = "code-diff-shell";
      const codeWrap = document.createElement("div");
      codeWrap.className = "code-diff-wrap";

      const actions = document.createElement("div");
      actions.className = this.staticMode ? "code-diff-actions-bottom" : "code-diff-toolbar";
      this.copyBtn = document.createElement("button");
      this.copyBtn.type = "button";
      this.copyBtn.className = "code-diff-copy";
      this.copyBtn.title = "Copy to clipboard";
      this.copyBtn.setAttribute("aria-label", "Copy code");

      if (!this.staticMode) {
        this.playBtn = document.createElement("button");
        this.playBtn.type = "button";
        this.playBtn.className = "code-diff-btn code-diff-play";
        this.playBtn.title = "Replay changes";
        this.playBtn.setAttribute("aria-label", this.playBtn.title);
        this.playBtn.addEventListener("click", () => this.play());
        actions.appendChild(this.playBtn);

        this.fullCodeBtn = document.createElement("button");
        this.fullCodeBtn.type = "button";
        this.fullCodeBtn.className = "code-diff-btn code-diff-full";
        this.fullCodeBtn.addEventListener("click", () => {
          this.showFullCode = !this.showFullCode;
          this.expandedGaps.clear();
          this.render(this.stateLines);
        });
        actions.appendChild(this.fullCodeBtn);
      }
      actions.appendChild(this.copyBtn);

      const pre = document.createElement("pre");
      pre.className = "code-diff-pre";
      const code = document.createElement("code");
      code.className = "hljs";
      pre.appendChild(code);

      codeWrap.appendChild(actions);
      codeWrap.appendChild(pre);
      wrap.appendChild(codeWrap);
      this.container.appendChild(wrap);

      this.codeEl = code;
      this.preEl = pre;

      this.copyBtn.addEventListener("click", () => this.copy());
      this.container.classList.toggle("code-diff-static", this.staticMode);
    }

    contextGaps(lineCount) {
      if (!this.steps.length) return [];
      const gaps = [];
      const context = 3;
      const lastApplied = this.steps[this.appliedSteps - 1];
      const offset = lastApplied ? lastApplied.index + lastApplied.inserts.length
        - lastApplied.sourceIndex - lastApplied.deletes.length : 0;
      let visibleEnd = 0;
      for (const [idx, step] of this.steps.entries()) {
        const applied = idx < this.appliedSteps;
        const start = applied ? step.index : step.sourceIndex + offset;
        const count = applied ? step.inserts.length : step.deletes.length;
        if (start - context - visibleEnd >= 3) gaps.push({ start: visibleEnd, end: start - context });
        visibleEnd = Math.max(visibleEnd, Math.min(lineCount, start + count + context));
      }
      if (lineCount - visibleEnd >= 3) gaps.push({ start: visibleEnd, end: lineCount });
      return gaps;
    }

    render(lines, opts = {}) {
      const inserted = new Set(opts.inserted || []);
      const deleting = new Set(opts.deleting || []);
      const closing = new Set(opts.closing || []);
      const markers = new Map(this.markers);
      if (opts.markers) {
        for (const [k, v] of opts.markers.entries()) markers.set(k, v);
      }
      const hasAnyMarker = markers.size > 0;
      const useHl = Boolean(window.hljs);
      const highlightedLines = useHl ? highlightLines(lines, this.language) : null;

      const renderLine = (idx) => {
        const line = lines[idx];
        const segments = this.inlineHighlights.get(idx);
        let content;

        if (segments && segments.length) {
          const base = highlightedLines
            ? highlightedLines[idx]
            : escapeHtml(line === "" ? "\u00a0" : line);
          content = applyInlineToHighlighted(base, segments);
        } else if (highlightedLines) {
          const safe = highlightedLines[idx];
          content = safe === "" ? "&nbsp;" : safe;
        } else {
          content = escapeHtml(line === "" ? "\u00a0" : line);
        }

        let cls = "code-diff-line";
        if (closing.has(idx)) cls += " closing";
        else if (deleting.has(idx)) cls += " deleting";
        else if (inserted.has(idx)) cls += " inserted";
        const marker = markers.get(idx) || "";
        const markerHtml = marker ? `<span class="marker ${marker}"></span>` : "";
        cls += marker ? " with-marker" : " no-marker";
        const lineNo = isProseLine(line, highlightedLines && highlightedLines[idx]) ? "" : idx + this.startLine;
        return `<div class="${cls}"><span class="line-no">${lineNo}</span>${markerHtml}<span class="code-text">${content}</span></div>`;
      };

      const explicit = this.appliedSteps === this.steps.length ? this.foldsAfter
        : this.appliedSteps === 0 ? this.foldsBefore : [];
      const gaps = this.contextGaps(lines.length).filter((gap) =>
        !explicit.some((r) => r.start < gap.end && r.end > gap.start));
      const regions = [
        ...explicit.map((r) => ({ ...r, key: `region:${r.id}` })),
        ...gaps.map((gap) => ({ ...gap, key: `gap:${gap.start}:${gap.end}` })),
      ].filter((r) => !this.showFullCode && !this.expandedGaps.has(r.key)).sort((a, b) => a.start - b.start);

      const visible = [];
      let idx = 0;
      for (const r of regions) {
        while (idx < r.start) visible.push(renderLine(idx++));
        const count = r.end - r.start;
        const quantity = `${count} line${count === 1 ? "" : "s"}`;
        const label = r.label ? `${escapeHtml(r.label)} (${quantity})`
          : r.key.startsWith("gap:") ? `Show ${count} unchanged lines` : `Show ${quantity}`;
        visible.push(`<button type="button" class="code-diff-fold fold-region" data-fold="${r.key}"><span class="fold-icon" aria-hidden="true">+</span> ${label}</button>`);
        idx = r.end;
      }
      while (idx < lines.length) visible.push(renderLine(idx++));

      this.codeEl.className = `hljs language-${this.language}`;
      this.codeEl.innerHTML = visible.join("");
      this.preEl.classList.toggle("has-markers", hasAnyMarker);
      if (this.fullCodeBtn) {
        this.fullCodeBtn.hidden = !gaps.length && !explicit.length && !this.showFullCode;
        this.fullCodeBtn.title = this.showFullCode ? "Show changes" : "Show full code";
        this.fullCodeBtn.setAttribute("aria-label", this.fullCodeBtn.title);
      }

      this.codeEl.querySelectorAll(".code-diff-fold").forEach((button) => {
        button.addEventListener("click", () => {
          this.expandedGaps.add(button.dataset.fold);
          this.render(this.stateLines);
        });
      });
    }

    copy() {
      const text = this.codeEnd;
      const done = () => this.showCopyFeedback();
      const fail = () => this.copyFallback(text, done);
      if (navigator.clipboard?.writeText) {
        navigator.clipboard.writeText(text).then(done).catch(fail);
      } else {
        fail();
      }
    }

    copyFallback(text, cb) {
      const ta = document.createElement("textarea");
      ta.value = text;
      document.body.appendChild(ta);
      ta.select();
      document.execCommand("copy");
      document.body.removeChild(ta);
      if (cb) cb();
    }

    showCopyFeedback() {
      if (!this.copyBtn) return;
      this.copyBtn.classList.add("copied");
      clearTimeout(this.copyTimer);
      this.copyTimer = setTimeout(() => {
        this.copyBtn.classList.remove("copied");
      }, 900);
    }

    flash(kind) {
      this.preEl.classList.remove("flash-insert", "flash-delete");
      if (kind) this.preEl.classList.add(kind === "insert" ? "flash-insert" : "flash-delete");
      setTimeout(() => this.preEl.classList.remove("flash-insert", "flash-delete"), 280);
    }

    play() {
      if (this.isPlaying || this.staticMode) return;
      this.stateLines = toLines(this.codeStart);
      this.markers.clear();
      this.inlineHighlights.clear();
      this.expandedGaps.clear();
      this.appliedSteps = 0;
      this.isPlaying = true;
      this.playBtn.disabled = true;
      this.playBtn.title = "Replaying changes";
      this.playBtn.setAttribute("aria-label", this.playBtn.title);
      this.render(this.stateLines);
      setTimeout(() => this.runStep(0), 420);
    }

    runStep(idx) {
      if (this.staticMode || this.steps.length === 0) {
        this.render(this.stateLines);
        this.playBtn.disabled = false;
        return;
      }
      if (idx >= this.steps.length) {
        this.stateLines = toLines(this.codeEnd);
        this.render(this.stateLines);
        this.flash("insert");
        this.isPlaying = false;
        this.playBtn.disabled = false;
        this.playBtn.title = "Replay changes";
        this.playBtn.setAttribute("aria-label", this.playBtn.title);
        return;
      }

      const step = this.steps[idx];

      const finish = (delay) => {
        this.appliedSteps = idx + 1;
        setTimeout(() => this.runStep(idx + 1), delay);
      };

      if (step.kind === "delete") {
        const delIdx = Array.from({ length: step.deletes.length }, (_, k) => step.index + k);
        const markers = new Map(delIdx.map((i) => [i, "marker-delete"]));
        delIdx.forEach((i) => this.markers.set(i, "marker-delete"));
        this.render(this.stateLines, { deleting: delIdx, markers });
        this.flash("delete");
        setTimeout(() => {
          this.render(this.stateLines, { closing: delIdx, markers });
          setTimeout(() => {
            this.applyStep(step);
            finish(360);
            this.render(this.stateLines);
          }, 240);
        }, 420);
        return;
      }

      const reveal = () => {
        const inserted = this.applyStep(step);
        finish(480);
        this.render(this.stateLines, { inserted });
        this.flash("insert");
      };
      if (step.kind === "replace") {
        const removing = step.deletes.map((_, k) => step.index + k);
        const markers = new Map(removing.map((row) => [row, "marker-delete"]));
        this.render(this.stateLines, { deleting: removing, markers });
        setTimeout(reveal, 420);
      } else {
        reveal();
      }
    }

    applyStep(step) {
      const { index, deletes, inserts, inline } = step;
      for (let k = 0; k < deletes.length; k++) {
        this.markers.delete(index + k);
        this.inlineHighlights.delete(index + k);
      }
      this.stateLines.splice(index, deletes.length, ...inserts);
      this.shiftMarkers(index, deletes.length, inserts.length);
      this.shiftInlineHighlights(index, deletes.length, inserts.length);
      const inserted = [];
      for (const [k] of inserts.entries()) {
        const row = index + k;
        const segments = inline.get(k);
        if (segments) {
          this.inlineHighlights.set(row, segments);
          this.markers.set(row, "marker-replace");
        } else {
          this.markers.set(row, "marker-insert");
          inserted.push(row);
        }
      }
      return inserted;
    }

    shiftMarkers(start, removed, added) {
      if (added === removed) return;
      const delta = added - removed;
      const entries = Array.from(this.markers.entries()).sort((a, b) => a[0] - b[0]);
      this.markers.clear();
      for (const [idx, val] of entries) {
        if (idx < start) {
          this.markers.set(idx, val);
        } else if (idx >= start + removed) {
          this.markers.set(idx + delta, val);
        }
      }
    }

    shiftInlineHighlights(start, removed, added) {
      if (added === removed) return;
      const delta = added - removed;
      const entries = Array.from(this.inlineHighlights.entries()).sort((a, b) => a[0] - b[0]);
      this.inlineHighlights.clear();
      for (const [idx, val] of entries) {
        if (idx < start) {
          this.inlineHighlights.set(idx, val);
        } else if (idx >= start + removed) {
          this.inlineHighlights.set(idx + delta, val);
        }
      }
    }

    fastForwardToEnd() {
      for (const step of this.steps) this.applyStep(step);
      this.appliedSteps = this.steps.length;
    }
  }

  function extractCode(container) {
    const beforeNode = container.querySelector('pre[data-state="before"], pre[data-role="before"]');
    const afterNode = container.querySelector('pre[data-state="after"], pre[data-role="after"]');
    const singleNode = container.querySelector('pre[data-state="single"], pre[data-state="only"], pre[data-role="single"], pre[data-role="only"]');

    if (!beforeNode && !afterNode && !singleNode) return null;

    const lang = container.dataset.language || container.dataset.lang || "kotlin";
    const declaredStart = parseInt(container.dataset.startLine, 10);
    const startLine = Number.isFinite(declaredStart) && declaredStart > 0 ? declaredStart : 1;

    if (singleNode) {
      const text = normalizeBlock(singleNode.textContent || "");
      singleNode.hidden = true;
      return { before: text, after: text, language: lang, static: true, startLine };
    }

    if (beforeNode && !afterNode) {
      const text = normalizeBlock(beforeNode.textContent || "");
      beforeNode.hidden = true;
      return { before: text, after: text, language: lang, static: true, startLine };
    }

    if (!beforeNode || !afterNode) return null;

    const before = normalizeBlock(beforeNode.textContent || "");
    const after = normalizeBlock(afterNode.textContent || "");
    beforeNode.hidden = true;
    afterNode.hidden = true;
    return { before, after, language: lang, startLine };
  }

  function mountAll() {
    const nodes = document.querySelectorAll(".code-diff-player:not([data-code-diff-bound])");
    nodes.forEach((node) => mountOne(node));
    highlightReferences();
  }

  // Two kinds of inline code are coloured here, by the same grammar and palette:
  //
  //  - cells of a `[data-code-lang]` reference table, in the language the author declared on the
  //    table's container (`kotlin`, `fieldml`, `petri`, ...);
  //  - prose inline code, which is Kotlin by default. The build decides which spans that covers:
  //    `mark_inline_code_html` in public/docs_hooks.py puts `data-code-lang="kotlin"` on each one it
  //    classifies as code, and leaves paths, URLs, flags, shell commands, key chords, single bare
  //    words and the site's other notations (EDN, StackSL, Petri, FieldML, Clojure) plain. Nothing
  //    is guessed here: a span without the attribute is never highlighted.
  async function highlightReferences() {
    const references = document.querySelectorAll(
      "[data-code-lang] td code:not(.highlight):not([data-reference-highlighted]), " +
      "code[data-code-lang]:not(.highlight):not([data-reference-highlighted])"
    );
    if (!references.length) return;
    await ensureHighlight();
    if (!window.hljs) return;
    references.forEach((code) => {
      // The nearest declaration wins: the span's own (prose code), else its table's container.
      const declared = code.closest("[data-code-lang]").dataset.codeLang;
      const language = resolveLanguage(declared === "kotlin" ? "kotlin-reference" : declared);
      if (!language) return;
      code.innerHTML = hljs.highlight(code.textContent, { language, ignoreIllegals: true }).value;
      code.classList.add("hljs");
      code.dataset.referenceHighlighted = "true";
    });
  }

  function mountOne(node, opts) {
    if (!node || node.dataset.codeDiffBound === "true") return null;
    const data = extractCode(node);
    if (!data) return null;
    node.dataset.codeDiffBound = "true";
    const player = new DiffPlayer(node, { ...data, ...(opts || {}) });
    return player;
  }

  window.CodeDiffPlayer = {
    mountAll,
    mountOne,
    DiffPlayer,
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => mountAll());
  } else {
    mountAll();
  }
})();
