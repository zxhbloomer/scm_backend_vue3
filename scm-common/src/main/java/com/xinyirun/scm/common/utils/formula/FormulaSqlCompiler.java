package com.xinyirun.scm.common.utils.formula;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 计算列排序下推：把公式编译成 SQL 表达式。
 *
 * 解析复用 {@link FormulaEvaluator#parse(String)} 的语法树，不再单独写一套解析器，
 * 保证「保存时校验、前端求值、后端排序下推」三处对同一个公式的理解一致。
 *
 * 编译分两步：先按语法树生成 SQL，再用产物 token 白名单扫一遍。白名单只约束产物，
 * 输入侧认哪些函数由 FormulaEvaluator 的 17 个函数白名单决定，两者不要混为一谈。
 *
 * 计算列可以互相引用（与前端一致）：传进来的 {@code calcs} 命中某个引用名时，就地把该计算列的
 * 表达式展开，展开结果整体加一层括号保证运算优先级；展开深度上限 10 层，超过或成环直接放弃。
 *
 * 下推只是排序的增强项：任何一步走不通都返回 null，由调用方降级为不排序并打 warn，
 * 不把异常抛到接口层（列表不能因为一个公式编不过就整页报错）。
 */
public final class FormulaSqlCompiler {

    /** 产物里允许出现的 SQL 关键字与函数名 */
    private static final Set<String> ALLOWED_WORDS = Set.of(
            "CASE", "WHEN", "THEN", "ELSE", "END",
            "AND", "OR", "NOT", "IS", "NULL",
            "CONCAT", "ROUND", "ABS", "COALESCE",
            "CHAR_LENGTH", "UPPER", "LOWER", "LEFT", "RIGHT", "SUBSTRING", "LEAST", "GREATEST",
            "FLOOR", "MOD", "TRIM", "REPLACE", "DATEDIFF", "CAST", "AS", "DECIMAL", "CHAR");

    /** MySQL 没有同名函数、必须改名的几个；其余函数在 MySQL 里同名同义 */
    private static final Map<String, String> RENAMED_FUNCTIONS = Map.of(
            "LEN", "CHAR_LENGTH",
            "MID", "SUBSTRING",
            "MIN", "LEAST",
            "MAX", "GREATEST",
            "INT", "FLOOR",
            "MOD", "MOD",
            "TRIM", "TRIM",
            "SUBSTITUTE", "REPLACE",
            "DAYS", "DATEDIFF");

    /** 允许原样下推的函数；IF、AND、OR、NOT、ISBLANK 结构不同，单独生成 */
    private static final Set<String> SAME_NAME_FUNCTIONS = Set.of(
            "CONCAT", "ROUND", "ABS", "COALESCE", "UPPER", "LOWER", "LEFT", "RIGHT");

    /** 计算列互引的展开深度上限，与前端求值的 MAX_DEPTH 保持一致 */
    private static final int MAX_CALC_DEPTH = 10;

    /** 表别名最长长度，防止映射出一个超长的怪名字 */
    private static final int MAX_ALIAS_LENGTH = 32;

    private FormulaSqlCompiler() {
    }

    /**
     * 把公式编译成 SQL 表达式，不展开被引用的计算列。
     *
     * @param expression 公式原文，形如 {@code [amount] * 1.13}；空白或 null 直接返回 null
     * @param columnOf   把方括号里的字段名换成物理列，例如 {@code name -> "t." + name}
     * @returns 编译好的 SQL 表达式；解析失败、函数不在下推范围、列名映射不可信、产物未通过 token 白名单时返回 null
     */
    public static String toSql(String expression, Function<String, String> columnOf) {
        return toSql(expression, null, columnOf);
    }

    /**
     * 把公式编译成 SQL 表达式，并展开被引用的计算列。
     *
     * @param expression 公式原文
     * @param calcs      整份计算列定义，按名称索引；为 null 表示不展开。命中即展开（后端不知道行字段全集，
     *                   所以同名时优先按计算列处理，这与前端「行字段优先」有差异，仅在同名场景可见）
     * @param columnOf   把字段名换成物理列
     * @returns 编译好的 SQL 表达式；成环、展开超过 10 层或任一步编不过都返回 null
     */
    public static String toSql(String expression, Map<String, CalcDef> calcs, Function<String, String> columnOf) {
        if (expression == null || expression.trim().isEmpty() || columnOf == null) {
            return null;
        }
        String sql;
        try {
            Context context = new Context(calcs, columnOf);
            sql = compile(context, FormulaEvaluator.parse(expression).ast, 0);
        } catch (RuntimeException ex) {
            // 编不过就交给调用方降级，异常不往上抛
            return null;
        }
        return isSafeSql(sql) ? sql : null;
    }

    private static String compile(Context context, FormulaEvaluator.Node node, int depth) {
        if (node == null) {
            throw new NotCompilable();
        }
        switch (node.kind) {
            case LITERAL:
                return literal(node.value);
            case IDENTIFIER:
                return identifier(context, node, depth);
            case UNARY:
                return unary(context, node, depth);
            case BINARY:
                return binary(context, node, depth);
            case CALL:
                return call(context, node, depth);
            default:
                throw new NotCompilable();
        }
    }

    private static String identifier(Context context, FormulaEvaluator.Node node, int depth) {
        if (node.fieldName != null) {
            return reference(context, node.fieldName, depth);
        }
        String keyword = node.name == null ? "" : node.name.toUpperCase(Locale.ROOT);
        // 前端把 TRUE/FALSE/NULL 当字面量，SQL 侧用等价的数值与 NULL，避免产物里多出白名单外的词
        if ("TRUE".equals(keyword)) {
            return "1";
        }
        if ("FALSE".equals(keyword)) {
            return "0";
        }
        if ("NULL".equals(keyword)) {
            return "NULL";
        }
        return reference(context, node.name, depth);
    }

    /** 先看是不是被引用的计算列（命中就展开），否则按物理列映射 */
    private static String reference(Context context, String name, int depth) {
        if (name == null || name.trim().isEmpty()) {
            throw new NotCompilable();
        }
        String trimmed = name.trim();
        CalcDef calc = context.calcs.get(trimmed);
        if (calc != null) {
            return expand(context, trimmed, calc, depth);
        }
        return context.column(trimmed);
    }

    private static String expand(Context context, String name, CalcDef calc, int depth) {
        if (context.visiting.contains(name)) {
            throw new NotCompilable();
        }
        if (depth >= MAX_CALC_DEPTH) {
            throw new NotCompilable();
        }
        String expression = calc.getExpression();
        if (expression == null || expression.trim().isEmpty()) {
            throw new NotCompilable();
        }
        context.visiting.add(name);
        try {
            // 展开结果整体加括号：调用处可能是 [计算列] * 2，不加括号会改变运算优先级
            return "(" + compile(context, FormulaEvaluator.parse(expression).ast, depth + 1) + ")";
        } finally {
            context.visiting.remove(name);
        }
    }

    private static String unary(Context context, FormulaEvaluator.Node node, int depth) {
        String target = compile(context, node.operand, depth);
        if ("!".equals(node.operator)) {
            return "(NOT " + target + ")";
        }
        if ("-".equals(node.operator) || "+".equals(node.operator)) {
            return node.operator + target;
        }
        throw new NotCompilable();
    }

    private static String binary(Context context, FormulaEvaluator.Node node, int depth) {
        String left = compile(context, node.left, depth);
        String right = compile(context, node.right, depth);
        String operator = node.operator == null ? "" : node.operator;
        if ("&".equals(operator)) {
            return "CONCAT(" + textOperand(left) + ", " + textOperand(right) + ")";
        }
        String sqlOperator;
        if ("=".equals(operator) || "==".equals(operator)) {
            sqlOperator = "=";
        } else if ("!=".equals(operator) || "<>".equals(operator)) {
            sqlOperator = "<>";
        } else if ("+".equals(operator) || "-".equals(operator) || "*".equals(operator) || "/".equals(operator)
                || ">".equals(operator) || "<".equals(operator) || ">=".equals(operator) || "<=".equals(operator)) {
            sqlOperator = operator;
        } else {
            throw new NotCompilable();
        }
        return left + " " + sqlOperator + " " + right;
    }

    private static String call(Context context, FormulaEvaluator.Node node, int depth) {
        String name = node.name == null ? "" : node.name.toUpperCase(Locale.ROOT);
        List<FormulaEvaluator.Node> args = node.arguments == null ? List.of() : node.arguments;
        if ("IFS".equals(name)) {
            // 「≥2 且偶数」只能用区间表达，arity 表帮不上，这里自己判；判错会让 CASE 生成一半条件
            if (args.size() < 2 || args.size() % 2 != 0) {
                throw new NotCompilable();
            }
            StringBuilder builder = new StringBuilder("CASE");
            for (int index = 0; index < args.size(); index += 2) {
                builder.append(" WHEN ").append(compile(context, args.get(index), depth))
                        .append(" THEN ").append(compile(context, args.get(index + 1), depth));
            }
            // 全不成立返回空串，和前端「不用 #N/A」完全一致；写 NULL 会在 DESC 排序时露馅
            return builder.append(" ELSE '' END").toString();
        }
        if ("VALUE".equals(name)) {
            requireArity(name, args, 1);
            // 字面量不是合法十进制时 MySQL 会静默转 0，前端报 #VALUE!，这种情况直接放弃下推
            requireDecimalLiteral(args.get(0));
            return "CAST(" + compile(context, args.get(0), depth) + " AS DECIMAL(30,10))";
        }
        if ("MOD".equals(name)) {
            requireArity(name, args, 2);
            // MySQL 的 MOD(a, 0) 返回 NULL 而不是报错，字面量 0 就放弃排序
            if (isZeroLiteral(args.get(1))) {
                throw new NotCompilable();
            }
        }
        if ("SUBSTITUTE".equals(name)) {
            requireArity(name, args, 3);
            // 查找串是空串时 MySQL 原样返回、前端报 #VALUE!，直接放弃
            if (isEmptyTextLiteral(args.get(1))) {
                throw new NotCompilable();
            }
        }
        if ("DAYS".equals(name)) {
            requireArity(name, args, 2);
            // DATEDIFF 遇到非法日期返回 NULL 而不报错，字面量不是日期就放弃
            requireDateLiteral(args.get(0));
            requireDateLiteral(args.get(1));
        }
        if ("IF".equals(name)) {
            requireArity(name, args, 3);
            return "CASE WHEN " + compile(context, args.get(0), depth)
                    + " THEN " + compile(context, args.get(1), depth)
                    + " ELSE " + compile(context, args.get(2), depth) + " END";
        }
        if ("AND".equals(name) || "OR".equals(name)) {
            if (args.isEmpty()) {
                throw new NotCompilable();
            }
            StringBuilder builder = new StringBuilder("(");
            for (int index = 0; index < args.size(); index++) {
                if (index > 0) {
                    builder.append(' ').append(name).append(' ');
                }
                builder.append(compile(context, args.get(index), depth));
            }
            return builder.append(')').toString();
        }
        if ("NOT".equals(name)) {
            requireArity(name, args, 1);
            return "(NOT " + compile(context, args.get(0), depth) + ")";
        }
        if ("ISBLANK".equals(name)) {
            requireArity(name, args, 1);
            // 前端判「null、undefined 或空串」，SQL 侧用同一口径，不去判 N 个空格；
            // 必须加 CAST(... AS CHAR)：MySQL 里 0 = '' 成立，只写 x = '' 会把数值 0 判成空
            String target = compile(context, args.get(0), depth);
            return "(" + target + " IS NULL OR CAST(" + target + " AS CHAR) = '')";
        }
        String sqlName;
        if (RENAMED_FUNCTIONS.containsKey(name)) {
            sqlName = RENAMED_FUNCTIONS.get(name);
        } else if (SAME_NAME_FUNCTIONS.contains(name)) {
            sqlName = name;
        } else {
            throw new NotCompilable();
        }
        if (args.isEmpty()) {
            throw new NotCompilable();
        }
        // MySQL 的 LEAST/GREATEST 至少两个参数；单参时退化成表达式本身，语义等价且不必赌库的宽容度
        if (args.size() == 1 && ("MIN".equals(name) || "MAX".equals(name))) {
            return compile(context, args.get(0), depth);
        }
        StringBuilder builder = new StringBuilder(sqlName).append('(');
        for (int index = 0; index < args.size(); index++) {
            if (index > 0) {
                builder.append(", ");
            }
            String compiled = compile(context, args.get(index), depth);
            builder.append("CONCAT".equals(sqlName) ? textOperand(compiled) : compiled);
        }
        return builder.append(')').toString();
    }

    private static void requireArity(String name, List<FormulaEvaluator.Node> args, int expected) {
        if (args.size() != expected) {
            throw new NotCompilable();
        }
    }

    /** 文本拼接的操作数包一层 COALESCE：MySQL 的 CONCAT(a, NULL) 会拼成 NULL，前端拼出 a */
    private static String textOperand(String sql) {
        return "COALESCE(" + sql + ", '')";
    }

    /** 字面量文本；不是字面量返回 null */
    private static String textLiteral(FormulaEvaluator.Node node) {
        if (node.kind == FormulaEvaluator.Node.Kind.LITERAL && node.value instanceof String) {
            return (String) node.value;
        }
        return null;
    }

    /** 空字符串字面量：SUBSTITUTE 的查找串为空时前端报 #VALUE!，MySQL 原样返回 */
    private static boolean isEmptyTextLiteral(FormulaEvaluator.Node node) {
        String text = textLiteral(node);
        return text != null && text.isEmpty();
    }

    /** 数字 0 字面量：MOD 除数为 0 时前端报 #DIV/0!，MySQL 返回 NULL */
    private static boolean isZeroLiteral(FormulaEvaluator.Node node) {
        return node.kind == FormulaEvaluator.Node.Kind.LITERAL
                && node.value instanceof Number
                && ((Number) node.value).doubleValue() == 0D;
    }

    /** VALUE 的参数是字面量但不是十进制数字时放弃下推（MySQL 会静默转 0） */
    private static void requireDecimalLiteral(FormulaEvaluator.Node node) {
        String text = textLiteral(node);
        if (text == null) {
            return;
        }
        if (!text.trim().matches("^[+-]?(\\d+(\\.\\d+)?|\\.\\d+)$")) {
            throw new NotCompilable();
        }
    }

    /** DAYS 的参数是字面量但不是日期时放弃下推（DATEDIFF 会返回 NULL） */
    private static void requireDateLiteral(FormulaEvaluator.Node node) {
        String text = textLiteral(node);
        if (text == null) {
            return;
        }
        if (!text.trim().matches("^\\d{4}-\\d{1,2}-\\d{1,2}([ T]\\d{1,2}:\\d{1,2}(:\\d{1,2})?)?$")) {
            throw new NotCompilable();
        }
    }

    private static String literal(Object value) {
        if (value == null) {
            return "NULL";
        }
        if (value instanceof Boolean flag) {
            return flag ? "1" : "0";
        }
        if (value instanceof Number number) {
            double raw = number.doubleValue();
            if (Double.isNaN(raw) || Double.isInfinite(raw)) {
                throw new NotCompilable();
            }
            // 整数不带小数点：10 与 10.0 在 MySQL 里等值，少一次隐式转换更好读
            return BigDecimal.valueOf(raw).stripTrailingZeros().toPlainString();
        }
        String text = String.valueOf(value);
        // 反斜杠在 MySQL 里是转义符，分号是语句分隔符：落进字面量也不下推，直接放弃排序
        if (text.indexOf('\\') >= 0 || text.indexOf(';') >= 0) {
            throw new NotCompilable();
        }
        return "'" + text.replace("'", "''") + "'";
    }

    /**
     * 产物 token 白名单：只认列引用、数字、字符串字面量、四则与比较运算、括号逗号，
     * 以及 CASE/WHEN/THEN/ELSE/END 与前面列出的函数名。注释符、分号、反斜杠、子查询都会在这里被挡下。
     */
    private static boolean isSafeSql(String sql) {
        if (sql == null || sql.isEmpty()) {
            return false;
        }
        // # 在 MySQL 里也是行注释，但它可以合法出现在字符串字面量里，所以只在前置检查里挡分号、
        // 反斜杠与成对/成套的注释符；落在字面量之外的 # 由下面的字符扫描拒绝
        if (sql.contains(";") || sql.contains("--") || sql.contains("/*") || sql.contains("*/")
                || sql.contains("\\")) {
            return false;
        }
        int index = 0;
        while (index < sql.length()) {
            char current = sql.charAt(index);
            if (current == ' ') {
                index++;
                continue;
            }
            if (current == '\'') {
                index = skipString(sql, index);
                if (index < 0) {
                    return false;
                }
                continue;
            }
            if ("()+-*/,=<>".indexOf(current) >= 0) {
                index++;
                continue;
            }
            if (current >= '0' && current <= '9') {
                index++;
                while (index < sql.length() && ((sql.charAt(index) >= '0' && sql.charAt(index) <= '9') || sql.charAt(index) == '.')) {
                    index++;
                }
                continue;
            }
            if (isWordStart(current)) {
                int end = index;
                while (end < sql.length() && isWordPart(sql.charAt(end))) {
                    end++;
                }
                String word = sql.substring(index, end);
                if (end < sql.length() && sql.charAt(end) == '.') {
                    // 列引用：一层点号，前缀是表别名而不是关键字
                    int columnEnd = end + 1;
                    while (columnEnd < sql.length() && isWordPart(sql.charAt(columnEnd))) {
                        columnEnd++;
                    }
                    boolean aliasOk = word.length() <= MAX_ALIAS_LENGTH
                            && !ALLOWED_WORDS.contains(word.toUpperCase(Locale.ROOT));
                    if (columnEnd == end + 1 || !aliasOk) {
                        return false;
                    }
                    index = columnEnd;
                    continue;
                }
                if (!ALLOWED_WORDS.contains(word.toUpperCase(Locale.ROOT))) {
                    return false;
                }
                index = end;
                continue;
            }
            return false;
        }
        return true;
    }

    /** 从单引号字面量的起始位置扫到结束位置之后；内部两个单引号算转义，未闭合返回 -1 */
    private static int skipString(String sql, int start) {
        int index = start + 1;
        while (index < sql.length()) {
            char current = sql.charAt(index);
            if (current == '\'') {
                if (index + 1 < sql.length() && sql.charAt(index + 1) == '\'') {
                    index += 2;
                    continue;
                }
                return index + 1;
            }
            index++;
        }
        return -1;
    }

    /** 只认 ASCII 标识符：宁可拒绝中文列名让调用方去映射物理列，也不放全角字符绕过白名单 */
    private static boolean isWordStart(char value) {
        return (value >= 'a' && value <= 'z') || (value >= 'A' && value <= 'Z') || value == '_';
    }

    private static boolean isWordPart(char value) {
        return isWordStart(value) || (value >= '0' && value <= '9') || value == '$';
    }

    /** 一次编译的上下文：计算列定义、列名映射与当前展开链 */
    private static final class Context {

        private final Map<String, CalcDef> calcs;

        private final Function<String, String> columnOf;

        /** 正在展开的计算列名，用来识别成环 */
        private final Set<String> visiting = new LinkedHashSet<>();

        private Context(Map<String, CalcDef> calcs, Function<String, String> columnOf) {
            this.calcs = calcs == null ? Map.of() : calcs;
            this.columnOf = columnOf;
        }

        private String column(String name) {
            String mapped = columnOf.apply(name);
            if (mapped == null || mapped.trim().isEmpty()) {
                throw new NotCompilable();
            }
            return mapped.trim();
        }
    }

    /** 编译期专用：任何一步编不下去都抛它，由 toSql 统一转成 null */
    private static final class NotCompilable extends RuntimeException {
        private NotCompilable() {
            super("公式不能下推成 SQL");
        }
    }
}
