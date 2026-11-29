package com.xinyirun.scm.common.utils.formula;

/**
 * 计算列定义：列名、公式原文与显示格式。
 *
 * 与前端 render/types.ts 的 CalcDef 同名同字段，两边读同一份列设置；
 * 后端只做求值与 SQL 编译，不保存 format 以外的展示样式。
 */
public class CalcDef {

    /** 计算列名，公式里用 [名称] 引用 */
    private String name;

    /** 公式原文 */
    private String expression;

    /** 显示格式：text 文本、number 两位小数、money 金额；缺省按文本 */
    private String format = "text";

    public CalcDef() {
    }

    public CalcDef(String name, String expression) {
        this.name = name;
        this.expression = expression;
    }

    public CalcDef(String name, String expression, String format) {
        this.name = name;
        this.expression = expression;
        this.format = format;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getExpression() {
        return expression;
    }

    public void setExpression(String expression) {
        this.expression = expression;
    }

    public String getFormat() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }
}
