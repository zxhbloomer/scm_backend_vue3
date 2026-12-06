package com.xinyirun.scm.common.utils.formula;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 列设置里自定义列的计算公式：解析、白名单检查与受限求值。
 *
 * 口径与前端 src/components/30_table/ExTable/render/formatFormula.ts 逐条一致：
 * 同一份公式在浏览器里算成什么，这里就算成什么，差异一律按前端的写法修。
 *
 * 不用脚本引擎、不做反射调用：表达式来自使用者在列设置里填的内容，一旦能执行任意代码，
 * 等于把整页都交出去。解析只产出下面 {@link Node} 这一棵语法树，求值按节点类型逐个算，
 * 词汇表固定为二元 / 一元运算符与 {@link #FUNCTION_ARITY} 里的 25 个函数。
 *
 * 求值边界把异常换成 #VALUE! / #DIV/0! / #NAME? / #CYCLE / #NUM! 五种标记字符串，
 * 一个格子出错只影响这一格，不打断整张列表。
 */
public final class FormulaEvaluator {

    /** 表达式长度上限：与前端 FORMULA_MAX_LENGTH 一致，保存校验与这里同口径 */
    public static final int FORMULA_MAX_LENGTH = 1200;

    /** 求值失败的标记：值类型不对 */
    public static final String ERR_VALUE = "#VALUE!";

    /** 求值失败的标记：除数为 0 */
    public static final String ERR_DIV0 = "#DIV/0!";

    /** 求值失败的标记：找不到字段或函数 */
    public static final String ERR_NAME = "#NAME?";

    /** 求值失败的标记：计算列互相引用成环 */
    public static final String ERR_CYCLE = "#CYCLE";

    /** 求值失败的标记：结果超出数值范围 */
    public static final String ERR_NUM = "#NUM!";

    /** 五种错误标记，供渲染层判断一个值是不是公式错误 */
    public static final Set<String> ERROR_CODES =
            Collections.unmodifiableSet(new HashSet<>(List.of(ERR_VALUE, ERR_DIV0, ERR_NAME, ERR_CYCLE, ERR_NUM)));

    /** 计算列之间互相引用的层级上限，防止一列套一列绕不完 */
    private static final int MAX_DEPTH = 10;

    /** 表达式自身的嵌套层数上限；它与计算列引用链是两回事，混用一个计数会让长表达式误报 */
    private static final int MAX_NODE_DEPTH = 32;

    /** 函数参数个数规则：min、max（max 用 Integer.MAX_VALUE 表示不限）；下限 1 也拦空参 */
    private static final Map<String, int[]> FUNCTION_ARITY = new LinkedHashMap<>();

    /** 参数个数不对时给用户看的说明，与前端 FUNCTION_ARITY 的 message 一致 */
    private static final Map<String, String> FUNCTION_MESSAGES = new LinkedHashMap<>();

    static {
        arity("IF", 3, 3, "IF 需要三个参数：条件、成立值、否则值");
        arity("AND", 1, Integer.MAX_VALUE, "AND 至少需要一个参数");
        arity("OR", 1, Integer.MAX_VALUE, "OR 至少需要一个参数");
        arity("NOT", 1, 1, "NOT 只能有一个参数");
        arity("ISBLANK", 1, 1, "ISBLANK 只能有一个参数");
        arity("COALESCE", 1, Integer.MAX_VALUE, "COALESCE 至少需要一个参数");
        arity("ROUND", 1, 2, "ROUND 只接受一到两个参数");
        arity("ABS", 1, 1, "ABS 只能有一个参数");
        arity("MIN", 1, Integer.MAX_VALUE, "MIN 至少需要一个参数");
        arity("MAX", 1, Integer.MAX_VALUE, "MAX 至少需要一个参数");
        arity("CONCAT", 1, Integer.MAX_VALUE, "CONCAT 至少需要一个参数");
        arity("LEN", 1, 1, "LEN 只能有一个参数");
        arity("UPPER", 1, 1, "UPPER 只能有一个参数");
        arity("LOWER", 1, 1, "LOWER 只能有一个参数");
        arity("LEFT", 2, 2, "LEFT 需要两个参数：文本、字符数");
        arity("RIGHT", 2, 2, "RIGHT 需要两个参数：文本、字符数");
        arity("MID", 3, 3, "MID 需要三个参数：文本、起点、字符数");
        arity("IFS", 2, Integer.MAX_VALUE, "IFS 的条件和值要成对出现");
        arity("INT", 1, 1, "INT 只能有一个参数");
        arity("MOD", 2, 2, "MOD 需要两个参数：被除数、除数");
        arity("TRIM", 1, 1, "TRIM 只能有一个参数");
        arity("SUBSTITUTE", 3, 3, "SUBSTITUTE 需要三个参数：文本、查找、替换");
        arity("VALUE", 1, 1, "VALUE 只能有一个参数");
        arity("DAYS", 2, 2, "DAYS 需要两个参数：结束日期、开始日期");
        arity("COMPANY_CORE", 1, 1, "COMPANY_CORE 只能有一个参数");
    }

    private static void arity(String name, int min, int max, String message) {
        FUNCTION_ARITY.put(name, new int[]{min, max});
        FUNCTION_MESSAGES.put(name, message);
    }

    private FormulaEvaluator() {
    }

    // ------------------------------------------------------------------
    // 对外入口
    // ------------------------------------------------------------------

    /**
     * 求一条公式在一行数据上的结果。
     *
     * @param expression 表达式原文，字段用方括号引用，例如 [price] * [qty]
     * @param row 当前行数据，键是列名；值为 null 也算「有这个字段」
     * @param calcs 本列的计算列定义，供公式用 [名称] 引用；可为 null
     * @return 计算结果；计算出错时返回五种错误标记之一
     */
    public static Object evaluate(String expression, Map<String, Object> row, Map<String, CalcDef> calcs) {
        try {
            return runFormula(expression, row, calcs);
        } catch (FormulaException error) {
            return error.code;
        } catch (RuntimeException error) {
            // 兜底：任何未预料的异常都不该打断列表渲染，按值类型错误处理
            return ERR_VALUE;
        }
    }

    /**
     * 判断一个值是不是公式求值产生的错误标记。
     *
     * @param raw 待判断的值；null 与普通文本都返回 null
     * @return 是错误标记时返回该标记本身，否则返回 null
     */
    public static String errorOf(String raw) {
        return raw != null && ERROR_CODES.contains(raw) ? raw : null;
    }

    /**
     * 只做解析与白名单检查，不接触数据；设计器的「检查」按钮与保存前校验用它。
     *
     * @param expression 表达式原文
     * @throws RuntimeException 公式为空、过长、语法不合法、出现不支持的写法或嵌套过深时抛出，消息为中文
     */
    public static void checkSyntax(String expression) {
        ParsedFormula parsed = parse(expression);
        if (depthOf(parsed.ast) > MAX_NODE_DEPTH) {
            throw new FormulaException(ERR_VALUE, "公式嵌套层级过深");
        }
    }

    /**
     * 把公式解析成语法树，供本类求值与公式 SQL 编译共用；结果按原文缓存。
     *
     * @param expression 表达式原文
     * @return 语法树与方括号里的字段名表
     * @throws RuntimeException 公式为空、过长、语法不合法或出现不支持的写法时抛出，消息为中文
     */
    public static ParsedFormula parse(String expression) {
        String source = expression == null ? "" : expression.trim();
        if (source.isEmpty()) {
            throw new FormulaException(ERR_VALUE, "公式不能为空");
        }
        if (source.length() > FORMULA_MAX_LENGTH) {
            throw new FormulaException(ERR_VALUE, "公式过长，最多" + FORMULA_MAX_LENGTH + "字符");
        }
        ParsedFormula cached = AST_CACHE.get(source);
        if (cached != null) {
            return cached;
        }
        ParsedFormula parsed = new Parser(source).parseAll();
        if (AST_CACHE.size() >= AST_CACHE_LIMIT) {
            AST_CACHE.clear();
        }
        AST_CACHE.put(source, parsed);
        return parsed;
    }

    /** 解析结果：语法树与方括号里的原始字段名 */
    public static final class ParsedFormula {

        /** 语法树根节点 */
        public final Node ast;

        /** 方括号字段的原始名称，占位标识 __f0 按这里的下标取回 */
        public final List<String> names;

        ParsedFormula(Node ast, List<String> names) {
            this.ast = ast;
            this.names = Collections.unmodifiableList(names);
        }
    }

    /** 语法树节点：只有字面量、字段、一元、二元与函数调用五种形状 */
    public static final class Node {

        /** 节点种类 */
        public enum Kind {
            /** 字面量：数字、文本、TRUE/FALSE 由标识符分支处理 */
            LITERAL,
            /** 字段或计算列引用 */
            IDENTIFIER,
            /** 一元运算 */
            UNARY,
            /** 二元运算 */
            BINARY,
            /** 函数调用 */
            CALL
        }

        public final Kind kind;
        public final String operator;
        public final String name;
        /** 方括号字段的原始名；不带方括号的标识符为 null */
        public final String fieldName;
        public final Object value;
        public final Node left;
        public final Node right;
        public final Node operand;
        public final List<Node> arguments;

        private Node(Kind kind, String operator, String name, String fieldName, Object value,
                     Node left, Node right, Node operand, List<Node> arguments) {
            this.kind = kind;
            this.operator = operator;
            this.name = name;
            this.fieldName = fieldName;
            this.value = value;
            this.left = left;
            this.right = right;
            this.operand = operand;
            this.arguments = arguments == null ? List.of() : arguments;
        }

        static Node literal(Object value) {
            return new Node(Kind.LITERAL, null, null, null, value, null, null, null, null);
        }

        static Node identifier(String name, String fieldName) {
            return new Node(Kind.IDENTIFIER, null, name, fieldName, null, null, null, null, null);
        }

        static Node unary(String operator, Node operand) {
            return new Node(Kind.UNARY, operator, null, null, null, null, null, operand, null);
        }

        static Node binary(String operator, Node left, Node right) {
            return new Node(Kind.BINARY, operator, null, null, null, left, right, null, null);
        }

        static Node call(String name, List<Node> arguments) {
            return new Node(Kind.CALL, null, name, null, null, null, null, null, arguments);
        }
    }

    // ------------------------------------------------------------------
    // 词法与语法：递归下降，运算符优先级与前端 jsep 一致
    // ------------------------------------------------------------------

    /** 解析结果缓存容量上限；超过就整份清空重建，不做 LRU，避免为了淘汰一次再维护一把锁 */
    private static final int AST_CACHE_LIMIT = 512;

    /**
     * 解析结果缓存：同一表达式在进程内只解析一次。
     *
     * 本类是 Spring 单例调用的工具类，会被并发请求同时进入，所以用 ConcurrentHashMap；
     * 容量到了直接 clear 再重建——解析结果可以从原文重新算，清空不会算错，只会多解析几次。
     */
    private static final java.util.concurrent.ConcurrentHashMap<String, ParsedFormula> AST_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 带错误码的求值异常；只在内部抛出，边界处换成标记字符串 */
    private static final class FormulaException extends RuntimeException {

        private final String code;

        FormulaException(String code, String message) {
            super(message);
            this.code = code;
        }
    }

    /** 手写解析器：先把方括号字段换成占位标识，再按优先级递归下降 */
    private static final class Parser {

        private final String text;
        private int pos;
        private final List<String> names = new ArrayList<>();

        Parser(String text) {
            this.text = text;
        }

        ParsedFormula parseAll() {
            Node node = parseBinary(0);
            skipBlank();
            if (pos < text.length()) {
                throw new FormulaException(ERR_VALUE, "公式写法有误：多出的内容 " + text.substring(pos));
            }
            return new ParsedFormula(node, names);
        }

        private void skipBlank() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos += 1;
            }
        }

        private char peek() {
            return pos < text.length() ? text.charAt(pos) : '\0';
        }

        /** 读一个二元运算符；两字符的优先，避免把 >= 拆成 > 与 = */
        private String peekOperator() {
            if (pos + 1 < text.length()) {
                String two = text.substring(pos, pos + 2);
                if (">=".equals(two) || "<=".equals(two) || "!=".equals(two) || "==".equals(two) || "<>".equals(two)) {
                    return two;
                }
            }
            char current = peek();
            if (current == '+' || current == '-' || current == '*' || current == '/'
                    || current == '&' || current == '>' || current == '<' || current == '=') {
                return String.valueOf(current);
            }
            return null;
        }

        /** 二元运算符优先级：与前端 jsep 的取值一致，数字越大结合越紧 */
        private static int precedence(String operator) {
            switch (operator) {
                case "*":
                case "/":
                    return 10;
                case "+":
                case "-":
                    return 9;
                case ">":
                case "<":
                case ">=":
                case "<=":
                    return 7;
                case "==":
                case "=":
                case "!=":
                case "<>":
                    return 6;
                case "&":
                    return 5;
                default:
                    return -1;
            }
        }

        private Node parseBinary(int minPrecedence) {
            Node left = parseUnary();
            while (true) {
                skipBlank();
                String operator = peekOperator();
                if (operator == null) {
                    return left;
                }
                int precedence = precedence(operator);
                if (precedence < minPrecedence) {
                    return left;
                }
                pos += operator.length();
                Node right = parseBinary(precedence + 1);
                left = Node.binary(operator, left, right);
            }
        }

        private Node parseUnary() {
            skipBlank();
            char current = peek();
            if (current == '-' || current == '+' || current == '!') {
                pos += 1;
                return Node.unary(String.valueOf(current), parseUnary());
            }
            return parsePrimary();
        }

        private Node parsePrimary() {
            skipBlank();
            if (pos >= text.length()) {
                throw new FormulaException(ERR_VALUE, "公式写法有误：内容不完整");
            }
            char current = peek();
            if (current == '(') {
                pos += 1;
                Node inner = parseBinary(0);
                skipBlank();
                if (peek() != ')') {
                    throw new FormulaException(ERR_VALUE, "公式写法有误：括号没有闭合");
                }
                pos += 1;
                return inner;
            }
            if (current == '[') {
                return parseField();
            }
            if (current == '"' || current == '\'') {
                return Node.literal(parseString(current));
            }
            if (Character.isDigit(current) || current == '.') {
                return Node.literal(parseNumber());
            }
            if (isIdentifierStart(current)) {
                return parseIdentifier();
            }
            throw new FormulaException(ERR_VALUE, "公式里有不支持的字符：" + current);
        }

        private Node parseField() {
            pos += 1;
            int close = text.indexOf(']', pos);
            if (close < 0) {
                throw new FormulaException(ERR_VALUE, "公式写法有误：方括号没有闭合");
            }
            String name = text.substring(pos, close).trim();
            pos = close + 1;
            // 全数字的方括号是下标写法，前端同样按不支持的写法拒绝，不当字段名
            if (name.isEmpty() || isAllDigits(name)) {
                throw new FormulaException(ERR_VALUE, "公式里有不支持的写法：下标");
            }
            checkTrailingAccess(name);
            names.add(name);
            return Node.identifier("__f" + (names.size() - 1), name);
        }

        private Node parseIdentifier() {
            int start = pos;
            while (pos < text.length() && isIdentifierPart(text.charAt(pos))) {
                pos += 1;
            }
            String name = text.substring(start, pos);
            int save = pos;
            skipBlank();
            if (peek() == '(') {
                pos += 1;
                List<Node> arguments = parseArguments();
                String upper = name.toUpperCase(Locale.ROOT);
                int[] range = FUNCTION_ARITY.get(upper);
                if (range == null) {
                    throw new FormulaException(ERR_NAME, "公式里有不支持的函数：" + name);
                }
                if (arguments.size() < range[0] || arguments.size() > range[1]) {
                    throw new FormulaException(ERR_VALUE, FUNCTION_MESSAGES.get(upper));
                }
                // IFS 是成对的「条件, 值」，arity 只能表达个数区间，偶数这一条在这里补判
                if ("IFS".equals(upper) && arguments.size() % 2 != 0) {
                    throw new FormulaException(ERR_VALUE, FUNCTION_MESSAGES.get(upper));
                }
                return Node.call(upper, arguments);
            }
            pos = save;
            checkTrailingAccess(name);
            return Node.identifier(name, null);
        }

        /**
         * 字段或标识符后面紧跟点号、下标时的处理，与前端逐条对齐。
         *
         * 前端先把方括号换成占位标识再交给 jsep：数字下标会解析成成员访问被白名单拒绝（#VALUE!）；
         * 两个方括号挨着写会粘成一个占位符，前端专门提示「拼接请写 &」，同样是 #VALUE!。
         */
        private void checkTrailingAccess(String baseName) {
            int save = pos;
            skipBlank();
            char current = peek();
            if (current == '.') {
                throw new FormulaException(ERR_VALUE, "公式里有不支持的写法：成员访问");
            }
            if (current == '[') {
                int close = text.indexOf(']', pos + 1);
                if (close < 0) {
                    throw new FormulaException(ERR_VALUE, "公式写法有误：方括号没有闭合");
                }
                String inner = text.substring(pos + 1, close).trim();
                if (isAllDigits(inner)) {
                    throw new FormulaException(ERR_VALUE, "公式里有不支持的写法：下标");
                }
                // 两个字段挨着写不是下标，是漏了运算符；把话说明白，别让人去猜「找不到计算列」
                throw new FormulaException(ERR_VALUE,
                        "两个字段之间缺少运算符，拼接请写 &，例如 [a] & \"-\" & [b]");
            }
            pos = save;
        }

        private List<Node> parseArguments() {
            List<Node> arguments = new ArrayList<>();
            skipBlank();
            if (peek() == ')') {
                pos += 1;
                return arguments;
            }
            while (true) {
                arguments.add(parseBinary(0));
                skipBlank();
                char current = peek();
                if (current == ',') {
                    pos += 1;
                    continue;
                }
                if (current == ')') {
                    pos += 1;
                    return arguments;
                }
                throw new FormulaException(ERR_VALUE, "公式写法有误：函数参数括号没有闭合");
            }
        }

        private String parseString(char quote) {
            pos += 1;
            StringBuilder builder = new StringBuilder();
            while (pos < text.length()) {
                char current = text.charAt(pos);
                pos += 1;
                if (current == '\\') {
                    if (pos >= text.length()) {
                        break;
                    }
                    char escaped = text.charAt(pos);
                    pos += 1;
                    if (escaped == 'n') {
                        builder.append('\n');
                    } else if (escaped == 't') {
                        builder.append('\t');
                    } else if (escaped == 'r') {
                        builder.append('\r');
                    } else if (escaped == 'u' && pos + 4 <= text.length()) {
                        builder.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                        pos += 4;
                    } else {
                        builder.append(escaped);
                    }
                    continue;
                }
                if (current == quote) {
                    return builder.toString();
                }
                builder.append(current);
            }
            throw new FormulaException(ERR_VALUE, "公式写法有误：引号没有闭合");
        }

        private Double parseNumber() {
            int start = pos;
            while (pos < text.length() && (Character.isDigit(text.charAt(pos)) || text.charAt(pos) == '.')) {
                pos += 1;
            }
            if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                int save = pos;
                pos += 1;
                if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) {
                    pos += 1;
                }
                int digitsStart = pos;
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                    pos += 1;
                }
                if (digitsStart == pos) {
                    pos = save;
                }
            }
            String raw = text.substring(start, pos);
            try {
                return Double.parseDouble(raw);
            } catch (NumberFormatException error) {
                throw new FormulaException(ERR_VALUE, "公式写法有误：数字 " + raw);
            }
        }

        private static boolean isAllDigits(String text) {
            for (int index = 0; index < text.length(); index += 1) {
                if (!Character.isDigit(text.charAt(index))) {
                    return false;
                }
            }
            return !text.isEmpty();
        }

        private static boolean isIdentifierStart(char current) {
            return Character.isLetter(current) || current == '_' || current == '$';
        }

        private static boolean isIdentifierPart(char current) {
            return Character.isLetterOrDigit(current) || current == '_' || current == '$';
        }
    }

    // ------------------------------------------------------------------
    // 求值
    // ------------------------------------------------------------------

    /** 求值上下文：带着已算出的计算列结果，避免同一行里重复计算 */
    private static final class EvalScope {

        final Map<String, Object> row;
        final Map<String, CalcDef> calcs;
        final Map<String, Object> values = new HashMap<>();
        final Set<String> visiting = new HashSet<>();

        EvalScope(Map<String, Object> row, Map<String, CalcDef> calcs) {
            this.row = row == null ? Map.of() : row;
            this.calcs = calcs == null ? Map.of() : calcs;
        }
    }

    private static Object runFormula(String expression, Map<String, Object> row, Map<String, CalcDef> calcs) {
        ParsedFormula parsed = parse(expression);
        if (depthOf(parsed.ast) > MAX_NODE_DEPTH) {
            throw new FormulaException(ERR_VALUE, "公式嵌套层级过深");
        }
        return evalNode(parsed.ast, new EvalScope(row, calcs), 0);
    }

    /** 按名称取计算列的值；同名计算不存在时报 #NAME?，成环时报 #CYCLE */
    private static Object readCalc(String name, EvalScope scope, int depth) {
        if (scope.values.containsKey(name)) {
            return scope.values.get(name);
        }
        if (scope.visiting.contains(name)) {
            throw new FormulaException(ERR_CYCLE, "计算列「" + name + "」自己引用了自己");
        }
        CalcDef calc = scope.calcs.get(name);
        if (calc == null) {
            throw new FormulaException(ERR_NAME, "没有找到计算列「" + name + "」");
        }
        scope.visiting.add(name);
        try {
            Object value = evalCalc(calc, scope, depth + 1);
            scope.values.put(name, value);
            return value;
        } finally {
            scope.visiting.remove(name);
        }
    }

    /** 求一条计算列的值 */
    private static Object evalCalc(CalcDef calc, EvalScope scope, int depth) {
        if (depth > MAX_DEPTH) {
            throw new FormulaException(ERR_CYCLE, "计算列互相引用层级过深");
        }
        ParsedFormula parsed = parse(calc.getExpression());
        if (depthOf(parsed.ast) > MAX_NODE_DEPTH) {
            throw new FormulaException(ERR_VALUE, "公式嵌套层级过深");
        }
        return evalNode(parsed.ast, scope, depth);
    }

    /** 表达式本身的嵌套层数 */
    private static int depthOf(Node node) {
        if (node == null) {
            return 0;
        }
        if (node.kind == Node.Kind.UNARY) {
            return 1 + depthOf(node.operand);
        }
        if (node.kind == Node.Kind.CALL) {
            int max = 0;
            for (Node argument : node.arguments) {
                max = Math.max(max, depthOf(argument));
            }
            return 1 + max;
        }
        if (node.kind == Node.Kind.BINARY) {
            return 1 + Math.max(depthOf(node.left), depthOf(node.right));
        }
        return 1;
    }

    /** 节点在提示里的称呼：字段节点给 [名称]，其余给「表达式」 */
    private static String nodeLabel(Node node) {
        if (node == null || node.kind != Node.Kind.IDENTIFIER) {
            return "表达式";
        }
        return "[" + (node.fieldName != null ? node.fieldName : node.name) + "]";
    }

    private static Object evalNode(Node node, EvalScope scope, int depth) {
        switch (node.kind) {
            case LITERAL:
                return node.value;
            case IDENTIFIER:
                return evalIdentifier(node, scope, depth);
            case UNARY: {
                Object value = evalNode(node.operand, scope, depth);
                if ("-".equals(node.operator)) {
                    return -toNumber(value, nodeLabel(node.operand));
                }
                if ("+".equals(node.operator)) {
                    return toNumber(value, nodeLabel(node.operand));
                }
                return !truthy(value);
            }
            case CALL:
                return evalCall(node, scope, depth);
            default:
                return evalBinary(node, scope, depth);
        }
    }

    private static Object evalIdentifier(Node node, EvalScope scope, int depth) {
        if (node.fieldName != null) {
            // 方括号名先当行字段，行里没有再看是不是计算列，这样 [名称] 两种引用写法一致
            if (scope.row.containsKey(node.fieldName)) {
                return scope.row.get(node.fieldName);
            }
            return readCalc(node.fieldName, scope, depth);
        }
        // 不用方括号直接写英文列名：先按行字段取，取不到再当计算列
        if (scope.row.containsKey(node.name)) {
            return scope.row.get(node.name);
        }
        // TRUE / FALSE / NULL 按字面量处理：使用者照 Excel 写，不必额外配字段
        String keyword = node.name.toUpperCase(Locale.ROOT);
        if ("TRUE".equals(keyword)) {
            return Boolean.TRUE;
        }
        if ("FALSE".equals(keyword)) {
            return Boolean.FALSE;
        }
        if ("NULL".equals(keyword)) {
            return null;
        }
        return readCalc(node.name, scope, depth);
    }

    /** 求函数调用；参数个数已在解析时卡住；IF、AND、OR 与 COALESCE 只求真正用到的那几支 */
    private static Object evalCall(Node node, EvalScope scope, int depth) {
        List<Node> arguments = node.arguments;
        String name = node.name;
        if ("IF".equals(name)) {
            return truthy(evalNode(arguments.get(0), scope, depth))
                    ? evalNode(arguments.get(1), scope, depth)
                    : evalNode(arguments.get(2), scope, depth);
        }
        if ("IFS".equals(name)) {
            // 逐对短路：条件不成立才继续下一对；全不成立返回空串，与前端口径一致
            for (int index = 0; index + 1 < arguments.size(); index += 2) {
                if (truthy(evalNode(arguments.get(index), scope, depth))) {
                    return evalNode(arguments.get(index + 1), scope, depth);
                }
            }
            return "";
        }
        if ("AND".equals(name)) {
            for (Node argument : arguments) {
                if (!truthy(evalNode(argument, scope, depth))) {
                    return Boolean.FALSE;
                }
            }
            return Boolean.TRUE;
        }
        if ("OR".equals(name)) {
            for (Node argument : arguments) {
                if (truthy(evalNode(argument, scope, depth))) {
                    return Boolean.TRUE;
                }
            }
            return Boolean.FALSE;
        }
        if ("COALESCE".equals(name)) {
            for (Node argument : arguments) {
                Object value = evalNode(argument, scope, depth);
                if (value != null && !"".equals(value)) {
                    return value;
                }
            }
            return null;
        }
        List<Object> values = new ArrayList<>(arguments.size());
        for (Node argument : arguments) {
            values.add(evalNode(argument, scope, depth));
        }
        if ("NOT".equals(name)) {
            return !truthy(values.get(0));
        }
        if ("ISBLANK".equals(name)) {
            Object value = values.get(0);
            return value == null || "".equals(value);
        }
        if ("ABS".equals(name)) {
            return Math.abs(toNumber(values.get(0), nodeLabel(arguments.get(0))));
        }
        if ("ROUND".equals(name)) {
            double raw = toNumber(values.get(0), nodeLabel(arguments.get(0)));
            // 小数位取 0 到 8，超出范围按边界截断，不抛错
            int digits = values.size() > 1
                    ? Math.min(8, Math.max(0, toInteger(values.get(1), nodeLabel(arguments.get(1)))))
                    : 0;
            return roundTo(raw, digits);
        }
        if ("MIN".equals(name) || "MAX".equals(name)) {
            List<Double> numbers = new ArrayList<>();
            for (int index = 0; index < values.size(); index += 1) {
                Object value = values.get(index);
                if (value == null || "".equals(value)) {
                    continue;
                }
                numbers.add(toNumber(value, nodeLabel(arguments.get(index))));
            }
            if (numbers.isEmpty()) {
                throw new FormulaException(ERR_NUM, name + " 的参数里没有数字");
            }
            double result = numbers.get(0);
            for (Double number : numbers) {
                result = "MIN".equals(name) ? Math.min(result, number) : Math.max(result, number);
            }
            return result;
        }
        if ("CONCAT".equals(name)) {
            StringBuilder builder = new StringBuilder();
            for (Object value : values) {
                builder.append(toText(value));
            }
            return builder.toString();
        }
        if ("LEN".equals(name)) {
            return chars(values.get(0)).size();
        }
        if ("UPPER".equals(name)) {
            return toText(values.get(0)).toUpperCase(Locale.ROOT);
        }
        if ("LOWER".equals(name)) {
            return toText(values.get(0)).toLowerCase(Locale.ROOT);
        }
        if ("LEFT".equals(name)) {
            int count = Math.max(0, toInteger(values.get(1), nodeLabel(arguments.get(1))));
            List<String> text = chars(values.get(0));
            return String.join("", text.subList(0, Math.min(count, text.size())));
        }
        if ("RIGHT".equals(name)) {
            int count = Math.max(0, toInteger(values.get(1), nodeLabel(arguments.get(1))));
            List<String> text = chars(values.get(0));
            if (count >= text.size()) {
                return String.join("", text);
            }
            return String.join("", text.subList(text.size() - count, text.size()));
        }
        if ("INT".equals(name)) {
            // 向下取整：-1.2 得 -2。不能复用 toInteger，它按向 0 截断，是给 MID 起点用的
            return Math.floor(toNumber(values.get(0), nodeLabel(arguments.get(0))));
        }
        if ("MOD".equals(name)) {
            double divisor = toNumber(values.get(1), nodeLabel(arguments.get(1)));
            if (divisor == 0D) {
                throw new FormulaException(ERR_DIV0, nodeLabel(arguments.get(1)) + " 是 0，不能作除数");
            }
            // 符号跟随被除数：-7 % 3 得 -1，与前端 JS % 和 MySQL MOD 一致
            return ensureFinite(toNumber(values.get(0), nodeLabel(arguments.get(0))) % divisor);
        }
        if ("TRIM".equals(name)) {
            // 只去首尾半角空格：String.trim 会连制表符与换行一起吃掉，strip 按 Unicode 空白判定
            return toText(values.get(0)).replaceAll("^ +| +$", "");
        }
        if ("SUBSTITUTE".equals(name)) {
            String find = toText(values.get(1));
            if (find.isEmpty()) {
                throw new FormulaException(ERR_VALUE, "SUBSTITUTE 的查找文本不能是空串");
            }
            // 字面量替换，不是正则：String.replace 两个参数时按字面量处理
            return toText(values.get(0)).replace(find, toText(values.get(2)));
        }
        if ("VALUE".equals(name)) {
            return parseDecimal(toText(values.get(0)), nodeLabel(arguments.get(0)));
        }
        if ("DAYS".equals(name)) {
            return daysBetween(values.get(0), values.get(1), arguments);
        }
        if ("COMPANY_CORE".equals(name)) {
            return companyCore(toText(values.get(0)));
        }
        // 剩下的只有 MID：起点从 1 开始，越界返回空串
        int start = Math.max(1, toInteger(values.get(1), nodeLabel(arguments.get(1))));
        int count = Math.max(0, toInteger(values.get(2), nodeLabel(arguments.get(2))));
        List<String> text = chars(values.get(0));
        int from = Math.min(start - 1, text.size());
        int to = Math.min(from + count, text.size());
        return String.join("", text.subList(from, to));
    }

    /** 求二元运算：比较走三档，算术与拼接按各自规则 */
    private static Object evalBinary(Node node, EvalScope scope, int depth) {
        String operator = node.operator;
        Object left = evalNode(node.left, scope, depth);
        Object right = evalNode(node.right, scope, depth);
        if ("&".equals(operator)) {
            return toText(left) + toText(right);
        }
        // = 与 <> 永远按文本比："2" = 2 成立，"02" = 2 不成立
        if ("=".equals(operator) || "==".equals(operator)) {
            return toText(left).equals(toText(right));
        }
        if ("!=".equals(operator) || "<>".equals(operator)) {
            return !toText(left).equals(toText(right));
        }
        if (">".equals(operator) || "<".equals(operator) || ">=".equals(operator) || "<=".equals(operator)) {
            int order = compareValues(left, right);
            if (">".equals(operator)) {
                return order > 0;
            }
            if ("<".equals(operator)) {
                return order < 0;
            }
            if (">=".equals(operator)) {
                return order >= 0;
            }
            return order <= 0;
        }
        double leftNumber = toNumber(left, nodeLabel(node.left));
        double rightNumber = toNumber(right, nodeLabel(node.right));
        if ("/".equals(operator)) {
            if (rightNumber == 0D) {
                throw new FormulaException(ERR_DIV0, nodeLabel(node.right) + " 是 0，不能作除数");
            }
            return ensureFinite(leftNumber / rightNumber);
        }
        if ("-".equals(operator)) {
            return ensureFinite(leftNumber - rightNumber);
        }
        if ("*".equals(operator)) {
            return ensureFinite(leftNumber * rightNumber);
        }
        return ensureFinite(leftNumber + rightNumber);
    }

    // ------------------------------------------------------------------
    // 取值与比较：与前端同名函数逐条对应
    // ------------------------------------------------------------------

    /** 取一个值参与运算时的数字形态；转不出数字就报 #VALUE!，不静默当 0 */
    private static double toNumber(Object value, String label) {
        if (value instanceof Number) {
            double number = ((Number) value).doubleValue();
            if (Double.isFinite(number)) {
                return number;
            }
            throw new FormulaException(ERR_VALUE, label + " 不是数字");
        }
        if (value instanceof String) {
            String text = ((String) value).trim();
            if (!text.isEmpty()) {
                try {
                    double number = Double.parseDouble(text);
                    if (Double.isFinite(number)) {
                        return number;
                    }
                } catch (NumberFormatException ignored) {
                    // 落到下面统一报 #VALUE!
                }
            }
        }
        throw new FormulaException(ERR_VALUE, label + " 不是数字");
    }

    /**
     * 取公司名里的品牌核心词，口径与前端 formatFormula.ts 的 companyCore 一致。
     *
     * 五步清洗：去括号及内容、去行政区划前缀、去组织形式后缀、去行业词后缀、去首尾空格。
     * 剥完为空返回空串，不做截断，也不猜简称。
     */
    private static String companyCore(String text) {
        String name = text == null ? "" : text;
        name = name.replaceAll("[（(][^）)]*[）)]", "");
        // 通用写法放在城市名单前：名单里的「深圳」会先吃掉两字，剩「市华为」这种半截
        name = name.replaceFirst("^([\\u4e00-\\u9fa5]{2,3}(省|市|区|县)|中国|北京|上海|天津|重庆|广东|深圳|杭州|江苏|浙江|四川|成都|湖北|武汉)", "");
        name = name.replaceFirst("(股份有限公司|有限责任公司|集团有限公司|有限公司|集团|股份|工作室|事务所|中心|厂)$", "");
        name = name.replaceFirst("(网络科技|信息科技|电子科技|生物科技|科技|信息技术|软件|网络|贸易|商贸|实业|投资|文化传媒|传媒|咨询|管理|工程|物流)$", "");
        return name.trim();
    }

    /** 取一个值参与比较或拼接时的文本形态；空值按空串处理 */
    private static String toText(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? "true" : "false";
        }
        if (value instanceof Number) {
            return numberText(((Number) value).doubleValue());
        }
        return String.valueOf(value);
    }

    /** 数字转文本：整数不带小数点，其余取最短可还原写法，与 JS 的 String(number) 对齐 */
    private static String numberText(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e21) {
            return String.valueOf((long) value);
        }
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /** 判断真假：数字 0、空串、空值与 false 为假，其余为真 */
    private static boolean truthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue() != 0D;
        }
        return !toText(value).isEmpty();
    }

    /** 四舍五入到指定位数，0.5 一律远离 0（与 SQL ROUND、前端 roundTo 一致） */
    private static double roundTo(double value, int digits) {
        if (Math.abs(value) >= 1e15) {
            return value;
        }
        double factor = Math.pow(10, digits);
        double scaled = value * factor;
        return (Math.signum(scaled) * Math.round(Math.abs(scaled))) / factor;
    }

    /** 能转成数字就返回数字，否则返回 null；空值不算数字 */
    private static Double toNumericOrNull(Object value) {
        if (value instanceof Number) {
            double number = ((Number) value).doubleValue();
            return Double.isFinite(number) ? number : null;
        }
        if (value instanceof String) {
            String text = ((String) value).trim();
            if (text.isEmpty()) {
                return null;
            }
            try {
                double number = Double.parseDouble(text);
                return Double.isFinite(number) ? number : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /** 日期字面形态：2025-7-2、2025-07-02、2025-07-02 08:30、2025-07-02 08:30:00 都算 */
    private static final java.util.regex.Pattern DATE_PATTERN =
            java.util.regex.Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:[ T](\\d{1,2}):(\\d{1,2})(?::(\\d{1,2}))?)?$");

    /** 把日期文本归一化成 YYYY-MM-DD HH:mm:ss，不做时区换算；不是日期返回 null */
    private static String toDateText(Object value) {
        if (!(value instanceof String)) {
            return null;
        }
        java.util.regex.Matcher matched = DATE_PATTERN.matcher(((String) value).trim());
        if (!matched.matches()) {
            return null;
        }
        int month = Integer.parseInt(matched.group(2));
        int day = Integer.parseInt(matched.group(3));
        int hour = matched.group(4) == null ? 0 : Integer.parseInt(matched.group(4));
        int minute = matched.group(5) == null ? 0 : Integer.parseInt(matched.group(5));
        int second = matched.group(6) == null ? 0 : Integer.parseInt(matched.group(6));
        if (month < 1 || month > 12 || day < 1 || day > 31) {
            return null;
        }
        if (hour > 23 || minute > 59 || second > 59) {
            return null;
        }
        return matched.group(1) + '-' + pad(month) + '-' + pad(day) + ' ' + pad(hour) + ':' + pad(minute) + ':' + pad(second);
    }

    private static String pad(int number) {
        return number < 10 ? "0" + number : String.valueOf(number);
    }

    /** 十进制文本：可带正负号与小数点，不接受科学计数法、千分位、货币符号与百分号 */
    private static final Pattern DECIMAL_PATTERN = Pattern.compile("^[+-]?(\\d+(\\.\\d+)?|\\.\\d+)$");

    /** VALUE 的实现：先按十进制正则校验，再转 double；不合规报 #VALUE! */
    private static double parseDecimal(String text, String label) {
        String trimmed = text == null ? "" : text.trim();
        if (!DECIMAL_PATTERN.matcher(trimmed).matches()) {
            throw new FormulaException(ERR_VALUE, label + " 不是十进制数字");
        }
        return Double.parseDouble(trimmed);
    }

    /** DAYS 的实现：两端归一成日期后截到日相减，任一参数不是日期报 #VALUE! */
    private static double daysBetween(Object end, Object start, List<Node> arguments) {
        LocalDate endDate = toLocalDate(end);
        if (endDate == null) {
            throw new FormulaException(ERR_VALUE, nodeLabel(arguments.get(0)) + " 不是日期");
        }
        LocalDate startDate = toLocalDate(start);
        if (startDate == null) {
            throw new FormulaException(ERR_VALUE, nodeLabel(arguments.get(1)) + " 不是日期");
        }
        return ChronoUnit.DAYS.between(startDate, endDate);
    }

    /** 归一后的日期文本取前 10 位（YYYY-MM-DD）解析；不是日期返回 null */
    private static LocalDate toLocalDate(Object value) {
        String normalized = toDateText(value);
        if (normalized == null) {
            return null;
        }
        return LocalDate.parse(normalized.substring(0, 10));
    }

    /** 按 Unicode 码点比较两个字符串；码点序与 UTF-16 码元序只在补充平面字符上不同 */
    private static int compareCodePoints(String left, String right) {
        int leftIndex = 0;
        int rightIndex = 0;
        while (leftIndex < left.length() && rightIndex < right.length()) {
            int leftPoint = left.codePointAt(leftIndex);
            int rightPoint = right.codePointAt(rightIndex);
            if (leftPoint != rightPoint) {
                return leftPoint < rightPoint ? -1 : 1;
            }
            leftIndex += Character.charCount(leftPoint);
            rightIndex += Character.charCount(rightPoint);
        }
        if (leftIndex >= left.length() && rightIndex >= right.length()) {
            return 0;
        }
        return leftIndex < left.length() ? 1 : -1;
    }

    /**
     * 三档比较：先试数字，再试日期，最后按文本。
     *
     * = 与 <> 不走这里，它们永远按文本比。
     */
    private static int compareValues(Object left, Object right) {
        Double leftNumber = toNumericOrNull(left);
        Double rightNumber = toNumericOrNull(right);
        if (leftNumber != null && rightNumber != null) {
            double leftRounded = roundTo(leftNumber, 6);
            double rightRounded = roundTo(rightNumber, 6);
            if (leftRounded == rightRounded) {
                return 0;
            }
            return leftRounded < rightRounded ? -1 : 1;
        }
        String leftDate = toDateText(left);
        String rightDate = toDateText(right);
        if (leftDate != null && rightDate != null) {
            return leftDate.compareTo(rightDate);
        }
        return compareCodePoints(toText(left), toText(right));
    }

    /** 文本函数的字符序：按 Unicode 码点切分，中文与 emoji 都算一个字符 */
    private static List<String> chars(Object value) {
        String text = toText(value);
        List<String> result = new ArrayList<>();
        int index = 0;
        while (index < text.length()) {
            int point = text.codePointAt(index);
            result.add(new String(Character.toChars(point)));
            index += Character.charCount(point);
        }
        return result;
    }

    /** 取一个整数参数；小数直接截断（向 0 取整），转不出数字报 #VALUE! */
    private static int toInteger(Object value, String label) {
        return (int) toNumber(value, label);
    }

    /** 结果必须是有限数，否则报 #NUM! */
    private static double ensureFinite(double value) {
        if (!Double.isFinite(value)) {
            throw new FormulaException(ERR_NUM, "结果超出范围");
        }
        return value;
    }
}
